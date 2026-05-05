package com.omnidoc.pro.ui.viewer

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.pro.data.FileRepository
import com.omnidoc.pro.engine.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class SearchMatch(
    val page: Int,
    val bounds: RectF,
    val snippet: String = ""
)

data class ViewerUiState(
    val isLoading: Boolean = false, val copyProgress: Float = 0f,
    val error: String? = null, val fileName: String = "", val mimeType: String = "", val fileSize: Long = 0L,
    // PDF
    val totalPages: Int = 0, val currentPage: Int = 1, val fileUri: String = "",
    // Content
    val textContent: String? = null, val imageUri: String? = null,
    val docxContent: DocxContent? = null, val xlsxContent: XlsxContent? = null, val pptxContent: PptxContent? = null,
    val currentSlide: Int = 0, val currentSheet: Int = 0,
    // Search
    val searchQuery: String = "", val searchActive: Boolean = false,
    val searchResults: List<SearchMatch> = emptyList(), val currentSearchIndex: Int = -1,
    val isTextIndexing: Boolean = false, val textIndexProgress: Int = 0,
    // UI
    val bookmarks: Set<Int> = emptySet(), val isNightMode: Boolean = false,
    val pageTextData: Map<Int, PageTextData> = emptyMap(),
    // Editing
    val isEditMode: Boolean = false, val editedDocx: MutableList<DocParagraph>? = null,
    val editedXlsx: MutableList<MutableList<MutableList<CellData>>>? = null,
    val editedPptx: MutableList<SlideData>? = null,
    val hasUnsavedChanges: Boolean = false, val saveMessage: String? = null
)

@HiltViewModel
class ViewerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val fileRepository: FileRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ViewerUiState())
    val state: StateFlow<ViewerUiState> = _state.asStateFlow()


    private var currentFile: File? = null
    private var screenW = 1080
    private var renderJob: Job? = null
    private var preloadJob: Job? = null
    private var searchJob: Job? = null
    private var textJob: Job? = null

    init {
        try {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            screenW = m.widthPixels
        } catch (_: Exception) {}
    }

    fun loadFile(uriString: String) {
        viewModelScope.launch {
            try {
                if (uriString.startsWith("/")) {
                    val file = File(uriString)
                    if (!file.exists() || file.length() == 0L) { _state.update { it.copy(isLoading = false, error = "File not found.") }; return@launch }
                    _state.update { it.copy(isLoading = true, error = null, fileName = file.name, mimeType = guessMime(uriString), fileSize = file.length()) }
                    loadLocal(file, guessMime(uriString))
                } else {
                    val uri = Uri.parse(uriString)
                    // Try to take persistable permission first
                    try { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
                    
                    val meta = withContext(Dispatchers.IO) { runCatching { fileRepository.queryMetadata(uri) }.getOrNull() }
                    // Fallback metadata if query fails
                    val name = meta?.name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document"
                    val mime = meta?.mimeType ?: guessMime(name)
                    val size = meta?.size ?: 0L
                    
                    _state.update { it.copy(isLoading = true, error = null, fileName = name, mimeType = mime, fileSize = size, copyProgress = 0.02f) }
                    val local = withContext(Dispatchers.IO) { copyToCache(uri) }
                    if (local == null || !local.exists() || local.length() == 0L) {
                        _state.update { it.copy(isLoading = false, error = "Cannot open file. Please try opening from Files app.") }
                        return@launch
                    }
                    loadLocal(local, mime.lowercase())
                }
            } catch (e: Exception) {
                android.util.Log.e("OmniDoc", "loadFile error: ${e.message}", e)
                _state.update { it.copy(isLoading = false, error = "Error: ${e.message}") }
            }
        }
    }

    private suspend fun loadLocal(file: File, mime: String) = withContext(Dispatchers.IO) {
        val n = _state.value.fileName; val m = _state.value.mimeType; val s = _state.value.fileSize
        currentFile = file
        try {
            val ext = file.extension.lowercase()
            when {
                ext == "pdf" || mime.contains("pdf") -> openPdf(file, n, m, s)
                ext == "docx" || mime.contains("wordprocessing") -> {
                    val c = DocRenderer.renderDocx(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, docxContent = c)
                }
                ext == "doc" || mime.contains("msword") -> {
                    val c = DocRenderer.renderDoc(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, docxContent = c)
                }
                ext == "xlsx" || mime.contains("spreadsheet") -> {
                    val c = DocRenderer.renderXlsx(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, xlsxContent = c, currentSheet = c.activeSheetIndex)
                }
                ext == "xls" || mime.contains("ms-excel") -> {
                    val c = DocRenderer.renderXls(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, xlsxContent = c)
                }
                ext == "pptx" || mime.contains("presentation") -> {
                    val c = DocRenderer.renderPptx(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, pptxContent = c)
                }
                ext == "ppt" || mime.contains("ms-powerpoint") -> {
                    val c = DocRenderer.renderPpt(file)
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, pptxContent = c)
                }
                mime.startsWith("image/") || ext in listOf("jpg","jpeg","png","gif","webp","bmp") ->
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, imageUri = "file://${file.absolutePath}")
                else -> {
                    val maxR = (2L * 1024 * 1024).coerceAtMost(file.length()).toInt()
                    val bytes = ByteArray(maxR); file.inputStream().use { it.read(bytes, 0, maxR) }
                    _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, textContent = String(bytes, Charsets.UTF_8))
                }
            }
        } catch (e: Exception) { _state.update { it.copy(isLoading = false, error = "Error: ${e.message}") } }
    }

    // ── PDF ──
    private fun openPdf(file: File, n: String, m: String, s: Long) {
        try {
            val fd = android.os.ParcelFileDescriptor.open(file, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = android.graphics.pdf.PdfRenderer(fd)
            val pageCount = renderer.pageCount
            renderer.close()
            fd.close()
            _state.value = ViewerUiState(fileName = n, mimeType = m, fileSize = s, totalPages = pageCount, currentPage = 1, fileUri = file.absolutePath)
        } catch (e: Exception) {
            _state.update { it.copy(isLoading = false, error = "Cannot open PDF: ${e.message}") }
        }
    }

    fun updateCurrentPage(page: Int) {
        val total = _state.value.totalPages
        if (total == 0) return
        val p = page.coerceIn(1, total)
        if (p != _state.value.currentPage) {
            _state.update { it.copy(currentPage = p) }
        }
    }

    fun goToPage(target: Int) {
        val total = _state.value.totalPages; if (total == 0) return
        val page = target.coerceIn(1, total)
        _state.update { it.copy(currentPage = page) }
    }
    fun nextPage() = goToPage(_state.value.currentPage + 1)
    fun prevPage() = goToPage(_state.value.currentPage - 1)

    private fun startTextIndexingIfNeeded() {
        val s = _state.value
        if (s.pageTextData.isNotEmpty() || s.isTextIndexing) return
        val file = currentFile ?: return
        if (s.totalPages == 0) return

        _state.update { it.copy(isTextIndexing = true, textIndexProgress = 0) }

        textJob?.cancel()
        textJob = viewModelScope.launch(Dispatchers.IO) {
            val textMap = mutableMapOf<Int, PageTextData>()
            var document: com.tom_roush.pdfbox.pdmodel.PDDocument? = null

            try {
                document = com.tom_roush.pdfbox.pdmodel.PDDocument.load(
                    file,
                    com.tom_roush.pdfbox.io.MemoryUsageSetting.setupTempFileOnly()
                )
                val extractor = PdfTextExtractor()
                extractor.sortByPosition = true
                extractor.addMoreFormatting = false
                val batchSize = 5

                for (pageNum in 1..s.totalPages) {
                    if (!isActive) break
                    val rt = Runtime.getRuntime()
                    val availMem = rt.maxMemory() - rt.totalMemory() + rt.freeMemory()
                    if (availMem < 30 * 1024 * 1024) { 
                        System.gc()
                        delay(500)
                        val avail2 = rt.maxMemory() - rt.totalMemory() + rt.freeMemory()
                        if (avail2 < 20 * 1024 * 1024) break
                    }

                    try {
                        val pdPage = document.getPage(pageNum - 1)
                        val pageW  = pdPage.mediaBox.width
                        val pageH  = pdPage.mediaBox.height

                        extractor.clearChars()
                        extractor.setPageDimensions(pageW, pageH)
                        extractor.startPage = pageNum
                        extractor.endPage = pageNum
                        val plainText = extractor.getText(document)
                        val charBoxes = extractor.chars

                        if (plainText.isNotBlank() || charBoxes.isNotEmpty()) {
                            textMap[pageNum] = PageTextData(plainText.trim(), charBoxes)
                        }
                    } catch (e: Exception) {}

                    if (pageNum % batchSize == 0 || pageNum == s.totalPages) {
                        val snapshot = HashMap(textMap)
                        _state.update { it.copy(pageTextData = snapshot, textIndexProgress = pageNum) }
                        delay(10)
                    }
                }
            } catch (e: Exception) {} finally {
                try { document?.close() } catch (_: Exception) {}
                if (textMap.isNotEmpty()) _state.update { it.copy(pageTextData = textMap, isTextIndexing = false) }
                else _state.update { it.copy(isTextIndexing = false) }
            }
        }
    }

    // ── EDITING ──
    fun toggleEditMode() {
        val s = _state.value
        if (!s.isEditMode) {
            val editDocx = s.docxContent?.paragraphs?.toMutableList()
            val editXlsx = s.xlsxContent?.sheets?.map { sh -> sh.rows.map { r -> r.toMutableList() }.toMutableList() }?.toMutableList()
            val editPptx = s.pptxContent?.slides?.toMutableList()
            _state.update { it.copy(isEditMode = true, editedDocx = editDocx, editedXlsx = editXlsx, editedPptx = editPptx) }
        } else {
            _state.update { it.copy(isEditMode = false) }
        }
    }

    fun editDocxParagraph(index: Int, newText: String) {
        _state.value.editedDocx?.let { list ->
            if (index in list.indices) { list[index] = list[index].copy(text = newText); _state.update { it.copy(hasUnsavedChanges = true) } }
        }
    }
    fun addDocxParagraph(afterIndex: Int, text: String) {
        _state.value.editedDocx?.let { list ->
            list.add((afterIndex + 1).coerceAtMost(list.size), DocParagraph(text))
            _state.update { it.copy(hasUnsavedChanges = true) }
        }
    }
    fun deleteDocxParagraph(index: Int) {
        _state.value.editedDocx?.let { list ->
            if (index in list.indices && list.size > 1) { list.removeAt(index); _state.update { it.copy(hasUnsavedChanges = true) } }
        }
    }
    fun editXlsxCell(sheetIdx: Int, rowIdx: Int, colIdx: Int, newValue: String) {
        _state.value.editedXlsx?.let { sheets ->
            val sheet = sheets.getOrNull(sheetIdx) ?: return
            val row = sheet.getOrNull(rowIdx) ?: return
            if (colIdx in row.indices) { row[colIdx] = row[colIdx].copy(value = newValue); _state.update { it.copy(hasUnsavedChanges = true) } }
        }
    }
    fun editSlideTitle(index: Int, newTitle: String) {
        _state.value.editedPptx?.let { list ->
            if (index in list.indices) { list[index] = list[index].copy(title = newTitle); _state.update { it.copy(hasUnsavedChanges = true) } }
        }
    }
    fun editSlideBullet(slideIdx: Int, bulletIdx: Int, newText: String) {
        _state.value.editedPptx?.let { list ->
            if (slideIdx in list.indices) {
                val bullets = list[slideIdx].bullets.toMutableList()
                if (bulletIdx in bullets.indices) { bullets[bulletIdx] = newText; list[slideIdx] = list[slideIdx].copy(bullets = bullets); _state.update { it.copy(hasUnsavedChanges = true) } }
            }
        }
    }

    fun saveDocument() {
        viewModelScope.launch(Dispatchers.IO) {
            val file = currentFile ?: return@launch
            val ext = file.extension.lowercase()
            _state.update { it.copy(isLoading = true, saveMessage = null) }
            val output = File(file.parentFile, "edited_${System.currentTimeMillis()}.${ext}")
            val ok = when {
                ext == "docx" && _state.value.editedDocx != null -> DocRenderer.saveDocx(file, _state.value.editedDocx!!, output)
                ext == "xlsx" && _state.value.editedXlsx != null -> {
                    val xlsxContent = _state.value.xlsxContent ?: return@launch
                    val newSheets = _state.value.editedXlsx!!.mapIndexed { i, rows ->
                        val name = xlsxContent.sheets.getOrNull(i)?.name ?: "Sheet ${i+1}"
                        SheetData(name, rows.map { it.toList() }, rows.maxOfOrNull { it.size } ?: 0)
                    }
                    DocRenderer.saveXlsx(file, newSheets, output)
                }
                ext == "pptx" && _state.value.editedPptx != null -> DocRenderer.savePptx(file, _state.value.editedPptx!!, output)
                else -> false
            }
            _state.update { it.copy(isLoading = false, hasUnsavedChanges = if (ok) false else it.hasUnsavedChanges, saveMessage = if (ok) "Saved: ${output.name}" else "Save failed") }
        }
    }

    fun shareDocument() {
        val file = currentFile ?: return
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = _state.value.mimeType.ifEmpty { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {}
    }

    fun getAllText(): String {
        val s = _state.value
        return when {
            s.docxContent != null -> s.docxContent.paragraphs.joinToString("\n") { it.text }
            s.pptxContent != null -> s.pptxContent.slides.joinToString("\n\n") { "--- ${it.title} ---\n${it.bullets.joinToString("\n")}" }
            s.xlsxContent != null -> s.xlsxContent.sheets.joinToString("\n\n") { sh -> sh.name + "\n" + sh.rows.joinToString("\n") { r -> r.joinToString("\t") { it.value } } }
            s.textContent != null -> s.textContent
            s.pageTextData.isNotEmpty() -> s.pageTextData.entries.sortedBy { it.key }.joinToString("\n\n") { "--- Page ${it.key} ---\n${it.value.plainText}" }
            else -> ""
        }
    }

    // ── SEARCH ──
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

    fun setSearchQuery(q: String) {
        _state.update { it.copy(searchQuery = q) }
        if (q.isBlank()) { _state.update { it.copy(searchResults = emptyList(), currentSearchIndex = -1) }; return }
        searchJob?.cancel()
        searchJob = viewModelScope.launch { delay(250); if (!isActive) return@launch; doSearch(q) }
    }
    private fun doSearch(query: String) {
        val s = _state.value; val results = mutableListOf<SearchMatch>(); val q = query.lowercase().trim()
        if (q.isEmpty()) { _state.update { it.copy(searchResults = emptyList(), currentSearchIndex = -1) }; return }

        // PDF text search
        if (s.pageTextData.isNotEmpty()) {
            val qLen = q.length
            for ((page, data) in s.pageTextData.entries.sortedBy { it.key }) {
                val chars = data.charBoxes
                if (chars.size < qLen) continue

                val charString = chars.joinToString("") { it.char }.lowercase()
                var pos = 0
                while (pos <= charString.length - qLen) {
                    val foundAt = charString.indexOf(q, pos)
                    if (foundAt < 0) break

                    val matchedBoxes = chars.subList(foundAt, (foundAt + qLen).coerceAtMost(chars.size))
                    val unionRect    = unionNormRect(matchedBoxes)

                    if (unionRect != null) {
                        val snippetStart = (foundAt - 15).coerceAtLeast(0)
                        val snippetEnd   = (foundAt + qLen + 15).coerceAtMost(chars.size)
                        val snippet      = chars.subList(snippetStart, snippetEnd).joinToString("") { it.char }
                        results.add(SearchMatch(page = page, bounds = unionRect, snippet = snippet))
                    }
                    pos = foundAt + qLen.coerceAtLeast(1)
                }
            }
        }

        // PPTX search
        s.pptxContent?.slides?.forEach { sl ->
            val text = (sl.title + " " + sl.bullets.joinToString(" ")).lowercase()
            var idx = 0; while (true) { idx = text.indexOf(q, idx); if (idx < 0) break; results.add(SearchMatch(sl.slideNumber, RectF())); idx += q.length.coerceAtLeast(1) }
        }
        // DOCX search
        s.docxContent?.paragraphs?.forEachIndexed { i, p ->
            val text = p.text.lowercase(); var idx = 0
            while (true) { idx = text.indexOf(q, idx); if (idx < 0) break; results.add(SearchMatch(i + 1, RectF())); idx += q.length.coerceAtLeast(1) }
        }
        // XLSX search
        s.xlsxContent?.sheets?.getOrNull(s.currentSheet)?.rows?.forEachIndexed { i, row ->
            row.forEach { cell -> val text = cell.value.lowercase(); var idx = 0
                while (true) { idx = text.indexOf(q, idx); if (idx < 0) break; results.add(SearchMatch(i + 1, RectF())); idx += q.length.coerceAtLeast(1) } }
        }

        _state.update { it.copy(searchResults = results, currentSearchIndex = if (results.isNotEmpty()) 0 else -1) }
        if (results.isNotEmpty()) {
            val first = results.first()
            if (s.totalPages > 0) goToPage(first.page)
            else if (s.pptxContent != null) _state.update { it.copy(currentSlide = first.page - 1) }
        }
    }
    fun nextSearchResult() { 
        val s = _state.value; if (s.searchResults.isEmpty()) return
        val n = (s.currentSearchIndex+1) % s.searchResults.size
        _state.update { it.copy(currentSearchIndex = n) }
        val res = s.searchResults[n]
        if (s.totalPages > 0) goToPage(res.page)
        else if (s.pptxContent != null) _state.update { it.copy(currentSlide = res.page - 1) }
    }
    fun prevSearchResult() { 
        val s = _state.value; if (s.searchResults.isEmpty()) return
        val p = if (s.currentSearchIndex <= 0) s.searchResults.size-1 else s.currentSearchIndex-1
        _state.update { it.copy(currentSearchIndex = p) }
        val res = s.searchResults[p]
        if (s.totalPages > 0) goToPage(res.page)
        else if (s.pptxContent != null) _state.update { it.copy(currentSlide = res.page - 1) }
    }
    fun toggleSearch() {
        val wasActive = _state.value.searchActive
        _state.update { it.copy(searchActive = !wasActive, searchQuery = if (wasActive) "" else it.searchQuery, searchResults = if (wasActive) emptyList() else it.searchResults, currentSearchIndex = -1) }
        if (!wasActive && _state.value.totalPages > 0) {
            startTextIndexingIfNeeded()
        }
    }

    // ── NAV ──
    fun nextSlide() { _state.update { s -> s.copy(currentSlide = (s.currentSlide+1).coerceAtMost((s.pptxContent?.slides?.size ?: 1)-1)) } }
    fun prevSlide() { _state.update { s -> s.copy(currentSlide = (s.currentSlide-1).coerceAtLeast(0)) } }
    fun selectSheet(i: Int) { _state.update { it.copy(currentSheet = i) } }
    fun toggleBookmark(p: Int) { _state.update { s -> s.copy(bookmarks = if (p in s.bookmarks) s.bookmarks - p else s.bookmarks + p) } }
    fun toggleNightMode() = _state.update { it.copy(isNightMode = !it.isNightMode) }
    fun clearSaveMessage() = _state.update { it.copy(saveMessage = null) }

    private fun copyToCache(uri: Uri): File? {
        return try {
            val mime = _state.value.mimeType.lowercase()
            val fileName = _state.value.fileName.lowercase()
            val ext = when {
                mime.contains("pdf") || fileName.endsWith(".pdf") -> "pdf"
                mime.contains("wordprocessing") || fileName.endsWith(".docx") -> "docx"
                mime.contains("msword") || fileName.endsWith(".doc") -> "doc"
                mime.contains("spreadsheet") || fileName.endsWith(".xlsx") -> "xlsx"
                mime.contains("ms-excel") || fileName.endsWith(".xls") -> "xls"
                mime.contains("presentation") || fileName.endsWith(".pptx") -> "pptx"
                mime.contains("ms-powerpoint") || fileName.endsWith(".ppt") -> "ppt"
                mime.startsWith("text") || fileName.endsWith(".txt") -> "txt"
                mime.startsWith("image") -> fileName.substringAfterLast('.', "jpg")
                else -> fileName.substringAfterLast('.', "bin")
            }
            val dir = File(context.cacheDir, "omnidoc").also { it.mkdirs() }
            val dest = File(dir, "doc_${System.currentTimeMillis()}.$ext")
            val inputStream = context.contentResolver.openInputStream(uri)
            if (inputStream == null) return null
            inputStream.use { inp ->
                dest.outputStream().buffered(131072).use { out ->
                    val buf = ByteArray(131072); var n: Int; var w = 0L
                    val t = _state.value.fileSize.takeIf { it > 0 } ?: 0L
                    while (inp.read(buf).also { n = it } != -1) {
                        out.write(buf, 0, n); w += n
                        if (t > 0 && w % (256*1024) == 0L) _state.update { it.copy(copyProgress = (w.toFloat()/t).coerceIn(0f,0.9f)) }
                    }
                }
            }
            if (dest.length() > 0) dest else null
        } catch (e: Exception) { null }
    }
    private fun guessMime(p: String) = when (p.substringAfterLast('.').lowercase()) { "pdf"->"application/pdf"; "docx"->"application/vnd.openxmlformats-officedocument.wordprocessingml.document"; "doc"->"application/msword"; "xlsx"->"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; "xls"->"application/vnd.ms-excel"; "pptx"->"application/vnd.openxmlformats-officedocument.presentationml.presentation"; "ppt"->"application/vnd.ms-powerpoint"; "txt"->"text/plain"; "jpg","jpeg"->"image/jpeg"; "png"->"image/png"; else->"application/octet-stream" }
    override fun onCleared() { super.onCleared(); renderJob?.cancel(); preloadJob?.cancel(); searchJob?.cancel(); textJob?.cancel() }
}
