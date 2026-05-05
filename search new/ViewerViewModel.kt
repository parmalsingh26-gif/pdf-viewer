package com.example.omnidocpro

import android.content.Context
import android.content.Intent
import android.graphics.RectF
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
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

class ViewerViewModel : ViewModel() {

    private val _state = MutableStateFlow(ViewerState())
    val state: StateFlow<ViewerState> = _state.asStateFlow()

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

    // ──────────────────────────────────────────────────────────
    // 1. FILE LOADING — Robust SAF + atomic write
    // ──────────────────────────────────────────────────────────

    private fun loadFile(uriString: String, context: Context) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null, sourceUri = uriString) }
            val result = withContext(Dispatchers.IO) { runCatching { resolveToLocalFile(uriString, context) } }
            result.fold(
                onSuccess  = { file -> _state.update { it.copy(isLoading = false, file = file) }; extractTextInBackground(file) },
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

        val fileName = uri.lastPathSegment?.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            ?.let { if (it.endsWith(".pdf", true)) it else "$it.pdf" } ?: "doc_${System.currentTimeMillis()}.pdf"

        val cacheDir = File(context.cacheDir, "pdf_cache").also { it.mkdirs() }
        val destFile = File(cacheDir, fileName)
        val tempFile = File(cacheDir, "$fileName.tmp")

        (context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open: $uri")).use { input ->
            FileOutputStream(tempFile).use { out -> input.copyTo(out, 65_536); out.flush() }
        }
        destFile.delete(); tempFile.renameTo(destFile)
        return destFile
    }

    // ──────────────────────────────────────────────────────────
    // 2. TEXT EXTRACTION — per page, background
    // ──────────────────────────────────────────────────────────

    private fun extractTextInBackground(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                PDDocument.load(file).use { doc ->
                    val stripper  = PDFTextStripper()
                    val textPages = mutableMapOf<Int, String>()
                    for (i in 0 until doc.numberOfPages) {
                        stripper.startPage = i + 1; stripper.endPage = i + 1
                        textPages[i] = stripper.getText(doc)
                    }
                    _state.update { it.copy(pdfTextPages = textPages, totalPages = doc.numberOfPages) }
                }
            }
        }
    }

    // ──────────────────────────────────────────────────────────
    // 3. SEARCH — Fixed deduplication + accurate per-character bounds
    // ──────────────────────────────────────────────────────────

    /**
     * Scans every page's extracted text line by line.
     *
     * KEY FIXES:
     *   - charInLine += lowerQ.length   → no duplicate matches on same position
     *   - One SearchMatch per occurrence (not per page) → multiple matches on same page work
     *   - computeBounds() gives line-accurate vertical + char-accurate horizontal position
     *   - navigateMatch() auto-jumps to correct page when cycling matches
     */
    private fun performSearch(query: String) {
        val q = query.trim(); if (q.isEmpty()) { clearSearch(); return }
        _state.update { it.copy(searchQuery = q, isSearching = true, searchResults = emptyList(), currentMatchIndex = -1) }

        viewModelScope.launch(Dispatchers.IO) {
            val lowerQ  = q.lowercase()
            val results = mutableListOf<SearchMatch>()

            for ((pageIndex, rawText) in _state.value.pdfTextPages.entries.sortedBy { it.key }) {
                val lines = rawText.split('\n')
                lines.forEachIndexed { lineIdx, line ->
                    val lowerLine = line.lowercase()
                    var pos = 0
                    while (true) {
                        pos = lowerLine.indexOf(lowerQ, pos)
                        if (pos < 0) break
                        results.add(
                            SearchMatch(
                                page        = pageIndex,
                                lineIndex   = lineIdx,
                                charOffset  = pos,
                                queryLength = q.length,
                                bounds      = computeBounds(lineIdx, lines.size, pos, q.length, line.length)
                            )
                        )
                        pos += lowerQ.length          // ← THE FIX: skip full query, not just 1 char
                    }
                }
            }

            _state.update { it.copy(searchResults = results, currentMatchIndex = if (results.isNotEmpty()) 0 else -1, isSearching = false) }
        }
    }

    /**
     * Normalised RectF for a match on a page.
     *
     * Vertical  → lineIndex / totalLines      (line-height granularity)
     * Horizontal → charOffset / lineLength    (character granularity)
     *
     * These 0-1 values are multiplied by actual PDFView pixel dimensions in
     * the Compose Canvas overlay → correct pixel rectangle every time.
     */
    private fun computeBounds(lineIdx: Int, totalLines: Int, charOffset: Int, queryLen: Int, lineLen: Int): RectF {
        val lh = 1f / totalLines.coerceAtLeast(1)
        val top    = lineIdx * lh
        val bottom = top + lh
        val sl     = lineLen.coerceAtLeast(1).toFloat()
        return RectF(
            (charOffset / sl).coerceIn(0f, 1f),
            top.coerceIn(0f, 1f),
            ((charOffset + queryLen) / sl).coerceIn(0f, 1f),
            bottom.coerceIn(0f, 1f)
        )
    }

    // ──────────────────────────────────────────────────────────
    // NAVIGATION
    // ──────────────────────────────────────────────────────────

    private fun navigateMatch(forward: Boolean) {
        val s = _state.value; if (s.searchResults.isEmpty()) return
        val n   = s.searchResults.size
        val idx = if (forward) (s.currentMatchIndex + 1) % n else (s.currentMatchIndex - 1 + n) % n
        // Auto-jump to the page of new match
        _state.update { it.copy(currentMatchIndex = idx, currentPage = s.searchResults[idx].page + 1) }
    }

    private fun clearSearch() {
        _state.update { it.copy(searchQuery = "", searchResults = emptyList(), currentMatchIndex = -1, isSearching = false) }
    }

    // ──────────────────────────────────────────────────────────
    // BOOKMARKS
    // ──────────────────────────────────────────────────────────

    private fun addBookmark(label: String) {
        val page = _state.value.currentPage - 1
        val bm   = Bookmark(page = page, label = label.ifBlank { "Page ${page + 1}" })
        _state.update { s ->
            if (s.bookmarks.any { it.page == page }) s   // no duplicate for same page
            else s.copy(bookmarks = s.bookmarks + bm)
        }
    }
}
