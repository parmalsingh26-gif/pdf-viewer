package com.example.omnidocpro

import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class ViewerViewModel : ViewModel() {

    private val _state = MutableStateFlow(ViewerState())
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onIntent(intent: ViewerIntent) {
        when (intent) {
            is ViewerIntent.LoadFile       -> loadFile(intent.uriString, intent.context)
            is ViewerIntent.Search         -> performSearch(intent.query)
            is ViewerIntent.NextMatch      -> navigateMatch(forward = true)
            is ViewerIntent.PrevMatch      -> navigateMatch(forward = false)
            is ViewerIntent.ClearSearch    -> clearSearch()
            is ViewerIntent.PageChanged    -> _state.update { it.copy(currentPage = intent.page + 1) }
            is ViewerIntent.AddBookmark    -> addBookmark(intent.label)
            is ViewerIntent.RemoveBookmark -> _state.update { s -> s.copy(bookmarks = s.bookmarks.filter { it.id != intent.id }) }
            is ViewerIntent.JumpToBookmark -> _state.update { it.copy(currentPage = intent.bookmark.page + 1) }
            is ViewerIntent.SetNightMode   -> _state.update { it.copy(nightMode = intent.mode) }
            is ViewerIntent.ZoomChanged    -> _state.update { it.copy(zoomLevel = intent.zoom) }
            is ViewerIntent.ToggleThumbs   -> _state.update { it.copy(showThumbs = !it.showThumbs) }
        }
    }

    // ══════════════════════════════════════════════════════════════
    // FILE LOADING — Robust SAF + atomic write
    // ══════════════════════════════════════════════════════════════

    private fun loadFile(uriString: String, context: Context) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, sourceUri = uriString, pageTextData = emptyMap(), searchResults = emptyList(), currentMatchIndex = -1) }
            val result = withContext(Dispatchers.IO) { runCatching { resolveToLocalFile(uriString, context) } }
            result.fold(
                onSuccess  = { file -> _state.update { it.copy(isLoading = false, file = file) }; extractAllPages(file) },
                onFailure  = { e   -> _state.update { it.copy(isLoading = false, error = "Load failed: ${e.localizedMessage}") } }
            )
        }
    }

    private fun resolveToLocalFile(uriString: String, context: Context): File {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val f = File(requireNotNull(uri.path)); if (f.exists()) return f
            throw IOException("File not found: ${f.absolutePath}")
        }
        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: SecurityException) {}

        val fileName = uri.lastPathSegment
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.let { if (it.endsWith(".pdf", true)) it else "$it.pdf" }
            ?: "doc_${System.currentTimeMillis()}.pdf"

        val cacheDir = File(context.cacheDir, "pdf_cache").also { it.mkdirs() }
        val destFile = File(cacheDir, fileName)
        val tempFile = File(cacheDir, "$fileName.tmp")

        (context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open: $uri")).use { input ->
            FileOutputStream(tempFile).use { out -> input.copyTo(out, 65_536); out.flush() }
        }
        destFile.delete(); tempFile.renameTo(destFile)
        return destFile
    }

    // ══════════════════════════════════════════════════════════════
    // TEXT EXTRACTION — TextPosition based, ALL pages, all chars
    //
    // Yeh sabse important part hai.
    // PDFBox ka TextPosition callback use karta hai jo har character
    // ki EXACT x, y, width, height deta hai PDF coordinate space mein.
    // Isse highlight bilkul word pe aata hai, approximate nahi.
    // ══════════════════════════════════════════════════════════════

    private fun extractAllPages(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                PDDocument.load(file).use { doc ->
                    val pageCount = doc.numberOfPages
                    _state.update { it.copy(totalPages = pageCount) }

                    val extractor = PdfTextExtractor()
                    extractor.sortByPosition = true          // left-to-right, top-to-bottom order
                    extractor.addMoreFormatting = false      // clean output

                    for (i in 0 until pageCount) {
                        // Get PDF page dimensions (in points: 1 pt = 1/72 inch)
                        val pdPage = doc.getPage(i)
                        val pageW  = pdPage.mediaBox.width
                        val pageH  = pdPage.mediaBox.height

                        extractor.clearChars()
                        extractor.setPageDimensions(pageW, pageH)
                        extractor.startPage = i + 1
                        extractor.endPage   = i + 1

                        val plainText = extractor.getText(doc)   // triggers writeString callbacks
                        val charBoxes = extractor.chars

                        val pageData = PageTextData(
                            plainText = plainText,
                            charBoxes = charBoxes,
                        )

                        // Update state progressively — search can start before full extraction
                        _state.update { s ->
                            s.copy(
                                pageTextData       = s.pageTextData + (i to pageData),
                                extractionProgress = (i + 1).toFloat() / pageCount,
                            )
                        }
                    }
                }
            }.onFailure { e ->
                _state.update { it.copy(error = "Extraction failed: ${e.localizedMessage}") }
            }
        }
    }

    // ══════════════════════════════════════════════════════════════
    // SEARCH — Character-level exact matching with pixel bounds
    //
    // Algorithm:
    // 1. Har page ke charBoxes list mein consecutive characters dhundho
    //    jo query string se match karte hain (case-insensitive)
    // 2. Match mila toh un saare charBoxes ka UNION bounding box nikalo
    // 3. Woh bounding box already normalised [0..1] hai (toNormRect())
    //    with Y-flip for Android coordinate system
    // 4. Overlay mein ise directly × pdfViewWidth/Height se pixels milte hain
    //
    // Kyun yeh sahi hai:
    //   - PDF rendering engine bhi yahi positions use karta hai
    //   - Toh highlight aur text exactly overlap karte hain
    //   - Koi line-height approximation nahi, exact character bounds hain
    // ══════════════════════════════════════════════════════════════

    private fun performSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) { clearSearch(); return }

        searchJob?.cancel()
        _state.update { it.copy(searchQuery = q, isSearching = true, searchResults = emptyList(), currentMatchIndex = -1) }

        searchJob = viewModelScope.launch(Dispatchers.Default) {
            val lowerQ   = q.lowercase()
            val qLen     = lowerQ.length
            val results  = mutableListOf<SearchMatch>()
            val pages    = _state.value.pageTextData

            for ((pageIndex, pageData) in pages.entries.sortedBy { it.key }) {
                val chars     = pageData.charBoxes
                val charCount = chars.size
                if (charCount < qLen) continue

                // Build a lowercase string of all chars for fast indexOf scanning
                val charString = chars.joinToString("") { it.char }.lowercase()

                var pos = 0
                while (pos <= charString.length - qLen) {
                    val foundAt = charString.indexOf(lowerQ, pos)
                    if (foundAt < 0) break

                    // Compute union bounding box of all matched characters
                    val matchedBoxes = chars.subList(foundAt, (foundAt + qLen).coerceAtMost(chars.size))
                    val unionRect    = unionNormRect(matchedBoxes)

                    if (unionRect != null) {
                        // Build a small snippet for context (chars around the match)
                        val snippetStart = (foundAt - 15).coerceAtLeast(0)
                        val snippetEnd   = (foundAt + qLen + 15).coerceAtMost(chars.size)
                        val snippet      = chars.subList(snippetStart, snippetEnd).joinToString("") { it.char }

                        results.add(SearchMatch(page = pageIndex, bounds = unionRect, snippet = snippet))
                    }

                    // Advance past this match (no duplicates at same position)
                    pos = foundAt + qLen
                }
            }

            val newIndex = if (results.isNotEmpty()) 0 else -1
            _state.update { it.copy(searchResults = results, currentMatchIndex = newIndex, isSearching = false) }
        }
    }

    /**
     * Union of all CharBox normalised rects.
     * Returns null if list is empty or all boxes are zero-size.
     */
    private fun unionNormRect(boxes: List<PdfTextExtractor.CharBox>): RectF? {
        if (boxes.isEmpty()) return null
        var left   = Float.MAX_VALUE
        var top    = Float.MAX_VALUE
        var right  = Float.MIN_VALUE
        var bottom = Float.MIN_VALUE

        boxes.forEach { box ->
            val r = box.toNormRect()
            if (r.left   < left)   left   = r.left
            if (r.top    < top)    top     = r.top
            if (r.right  > right)  right   = r.right
            if (r.bottom > bottom) bottom  = r.bottom
        }

        return if (left < right && top < bottom) RectF(left, top, right, bottom) else null
    }

    // ══════════════════════════════════════════════════════════════
    // NAVIGATION
    // ══════════════════════════════════════════════════════════════

    private fun navigateMatch(forward: Boolean) {
        val s = _state.value; if (s.searchResults.isEmpty()) return
        val n   = s.searchResults.size
        val idx = if (forward) (s.currentMatchIndex + 1) % n else (s.currentMatchIndex - 1 + n) % n
        // Auto-jump to the page containing the new active match
        _state.update { it.copy(currentMatchIndex = idx, currentPage = s.searchResults[idx].page + 1) }
    }

    private fun clearSearch() {
        searchJob?.cancel()
        _state.update { it.copy(searchQuery = "", searchResults = emptyList(), currentMatchIndex = -1, isSearching = false) }
    }

    // ══════════════════════════════════════════════════════════════
    // BOOKMARKS
    // ══════════════════════════════════════════════════════════════

    private fun addBookmark(label: String) {
        val page = _state.value.currentPage - 1
        val bm   = Bookmark(page = page, label = label.ifBlank { "Page ${page + 1}" })
        _state.update { s ->
            if (s.bookmarks.any { it.page == page }) s
            else s.copy(bookmarks = s.bookmarks + bm)
        }
    }
}
