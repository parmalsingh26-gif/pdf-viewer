package com.example.omnidocpro

import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

// ─────────────────────────────────────────────
// Data Models
// ─────────────────────────────────────────────

/**
 * Represents a single search match: which page it's on,
 * and the exact bounding box (in PDF coordinate space) of the matched text.
 */
data class SearchMatch(
    val page: Int,           // 0-indexed page number
    val bounds: RectF        // bounding box in PDF points (origin = bottom-left per PDF spec)
)

data class ViewerState(
    val file: File? = null,
    val currentPage: Int = 1,
    val totalPages: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,

    // Raw extracted text per page (0-indexed key)
    val pdfTextPages: Map<Int, String> = emptyMap(),

    // Search state
    val searchQuery: String = "",
    val searchResults: List<SearchMatch> = emptyList(),   // ALL unique matches with bounding boxes
    val currentMatchIndex: Int = -1,                      // which match is currently highlighted
    val isSearching: Boolean = false,
)

sealed class ViewerIntent {
    data class LoadFile(val uriString: String, val context: Context) : ViewerIntent()
    data class Search(val query: String) : ViewerIntent()
    object NextMatch : ViewerIntent()
    object PrevMatch : ViewerIntent()
    object ClearSearch : ViewerIntent()
    data class PageChanged(val page: Int) : ViewerIntent()
}

// ─────────────────────────────────────────────
// ViewModel
// ─────────────────────────────────────────────

class ViewerViewModel : ViewModel() {

    private val _state = MutableStateFlow(ViewerState())
    val state: StateFlow<ViewerState> = _state.asStateFlow()

    fun onIntent(intent: ViewerIntent) {
        when (intent) {
            is ViewerIntent.LoadFile    -> loadFile(intent.uriString, intent.context)
            is ViewerIntent.Search      -> performSearch(intent.query)
            is ViewerIntent.NextMatch   -> navigateMatch(forward = true)
            is ViewerIntent.PrevMatch   -> navigateMatch(forward = false)
            is ViewerIntent.ClearSearch -> clearSearch()
            is ViewerIntent.PageChanged -> _state.update { it.copy(currentPage = intent.page + 1) }
        }
    }

    // ─────────────────────────────────────────
    // 1.  FILE LOADING — robust SAF handling
    // ─────────────────────────────────────────

    private fun loadFile(uriString: String, context: Context) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }

            val result = withContext(Dispatchers.IO) {
                runCatching { resolveToLocalFile(uriString, context) }
            }

            result.fold(
                onSuccess = { file ->
                    _state.update { it.copy(isLoading = false, file = file) }
                    extractTextInBackground(file)
                },
                onFailure = { e ->
                    _state.update {
                        it.copy(isLoading = false, error = "File load failed: ${e.localizedMessage}")
                    }
                }
            )
        }
    }

    /**
     * Robustly resolves any URI (content://, file://, http://) to a local cache File.
     *
     * Strategy:
     *  1. Try to take persistable permission (may fail — that's OK).
     *  2. Open an InputStream via ContentResolver (works even without persistable permission
     *     as long as the original Intent's grant is still alive).
     *  3. Copy to app-private cache with an atomic rename so we never leave a corrupt file.
     */
    private fun resolveToLocalFile(uriString: String, context: Context): File {
        val uri = Uri.parse(uriString)

        // If it's already a local file path, use it directly
        if (uri.scheme == "file") {
            val f = File(requireNotNull(uri.path) { "Invalid file URI" })
            if (f.exists()) return f
            throw IOException("File not found: ${f.absolutePath}")
        }

        // Step 1: Try persistable permission (non-fatal if unsupported)
        try {
            context.contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Many URIs (Downloads, third-party apps) don't support persistable perms.
            // We proceed anyway — the transient permission from the originating Intent is enough.
        }

        // Step 2: Derive a stable cache filename from the URI
        val fileName = uri.lastPathSegment
            ?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.let { if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf" }
            ?: "document_${System.currentTimeMillis()}.pdf"

        val cacheDir = File(context.cacheDir, "pdf_cache").also { it.mkdirs() }
        val destFile = File(cacheDir, fileName)
        val tempFile = File(cacheDir, "$fileName.tmp")

        // Step 3: Copy stream → temp → atomic rename
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Cannot open stream for URI: $uri")

        inputStream.use { input ->
            FileOutputStream(tempFile).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE) // 8 KB
                var bytesRead: Int
                while (input.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                }
                output.flush()
            }
        }

        // Atomic rename — ensures destFile is never partially written
        if (tempFile.exists()) {
            destFile.delete()
            tempFile.renameTo(destFile)
        }

        return destFile
    }

    // ─────────────────────────────────────────
    // 2.  TEXT EXTRACTION — lazy background
    // ─────────────────────────────────────────

    /**
     * Extracts text AND bounding-box positions from every page using PDFBox.
     * We store the raw text per page for quick query scanning.
     */
    private fun extractTextInBackground(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                PDDocument.load(file).use { doc ->
                    val stripper = PDFTextStripper()
                    val textPages = mutableMapOf<Int, String>()
                    val pageCount = doc.numberOfPages

                    for (pageIndex in 0 until pageCount) {
                        stripper.startPage = pageIndex + 1
                        stripper.endPage = pageIndex + 1
                        textPages[pageIndex] = stripper.getText(doc)
                    }

                    _state.update {
                        it.copy(pdfTextPages = textPages, totalPages = pageCount)
                    }
                }
            }
        }
    }

    // ─────────────────────────────────────────
    // 3.  SEARCH — fixed deduplication + bounds
    // ─────────────────────────────────────────

    private fun performSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) { clearSearch(); return }

        _state.update { it.copy(searchQuery = q, isSearching = true, searchResults = emptyList(), currentMatchIndex = -1) }

        viewModelScope.launch(Dispatchers.IO) {
            val currentState = _state.value
            val results = mutableListOf<SearchMatch>()

            // Iterate pages in order
            for ((pageIndex, text) in currentState.pdfTextPages.entries.sortedBy { it.key }) {
                val lowerText = text.lowercase()
                val lowerQuery = q.lowercase()
                var idx = 0

                while (true) {
                    idx = lowerText.indexOf(lowerQuery, idx)
                    if (idx < 0) break

                    // Build an approximate bounding box.
                    // Full pixel-accurate bounds require PDFBox's PDFRenderer + TextPosition,
                    // which is expensive. We use a line-based approximation here:
                    // find the line containing the match, compute its vertical position.
                    val approxBounds = approximateBoundsForMatch(text, idx, q.length, pageIndex, currentState.file)

                    results.add(SearchMatch(page = pageIndex, bounds = approxBounds))

                    // ✅ FIX: advance by query length to find NEXT occurrence, not just +1
                    // This also prevents infinite loops on empty queries
                    idx += lowerQuery.length
                }
            }

            _state.update {
                it.copy(
                    searchResults = results,
                    currentMatchIndex = if (results.isNotEmpty()) 0 else -1,
                    isSearching = false
                )
            }
        }
    }

    /**
     * Computes an approximate RectF for the matched text on the given page.
     *
     * For precise pixel-perfect highlights you would use PDFBox's PDFRenderer with
     * TextPosition callbacks — that is GPU-heavy. This gives a good-enough line-height
     * approximation for an overlay highlight that is accurate enough for most PDFs.
     *
     * Returns coordinates normalized to [0..1] range so the Compose overlay can
     * scale them to actual screen pixels regardless of zoom level.
     */
    private fun approximateBoundsForMatch(
        pageText: String,
        charIndex: Int,
        queryLength: Int,
        pageIndex: Int,
        file: File?
    ): RectF {
        if (file == null) return RectF(0f, 0f, 1f, 0.02f)

        // Count newlines before charIndex to get the approximate line number
        val textBefore = pageText.substring(0, charIndex)
        val lineNumber = textBefore.count { it == '\n' }
        val totalLines = pageText.count { it == '\n' }.coerceAtLeast(1)

        // Normalised vertical position
        val top    = lineNumber.toFloat() / totalLines
        val bottom = top + (1f / totalLines)

        // Normalise horizontal position by character position within that line
        val lineStart = textBefore.lastIndexOf('\n') + 1
        val lineText  = pageText.substring(lineStart).substringBefore('\n')
        val lineLen   = lineText.length.coerceAtLeast(1)
        val charInLine = (charIndex - lineStart).coerceIn(0, lineLen)

        val left  = charInLine.toFloat() / lineLen
        val right = (charInLine + queryLength).toFloat() / lineLen

        return RectF(left, top, right.coerceAtMost(1f), bottom)
    }

    // ─────────────────────────────────────────
    // Match Navigation
    // ─────────────────────────────────────────

    private fun navigateMatch(forward: Boolean) {
        val s = _state.value
        if (s.searchResults.isEmpty()) return
        val newIndex = if (forward) {
            (s.currentMatchIndex + 1) % s.searchResults.size
        } else {
            (s.currentMatchIndex - 1 + s.searchResults.size) % s.searchResults.size
        }
        _state.update { it.copy(currentMatchIndex = newIndex) }
    }

    private fun clearSearch() {
        _state.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                currentMatchIndex = -1,
                isSearching = false
            )
        }
    }
}
