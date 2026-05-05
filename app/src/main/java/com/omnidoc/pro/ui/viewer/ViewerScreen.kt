package com.omnidoc.pro.ui.viewer

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidoc.pro.ui.theme.*
import kotlinx.coroutines.delay

private val ColorActiveMatch   = Color(0xFFFFD600)
private val ColorSamePageMatch = Color(0xFFFF7A00)
private val ColorActiveAlpha   = 0.90f
private val ColorSamePageAlpha = 0.50f

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHighlight(match: SearchMatch, pdfW: Float, pageRenderH: Float, pageOffsetY: Float, isActive: Boolean) {
    val color = if (isActive) ColorActiveMatch.copy(alpha = ColorActiveAlpha)
                else          ColorSamePageMatch.copy(alpha = ColorSamePageAlpha)
    val left   = match.bounds.left   * pdfW
    val top    = pageOffsetY + match.bounds.top    * pageRenderH
    val right  = match.bounds.right  * pdfW
    val bottom = pageOffsetY + match.bounds.bottom * pageRenderH

    drawRect(color = color, topLeft = Offset(left, top), size = Size(right - left, bottom - top))

    if (isActive) {
        drawRect(
            color   = Color(0xFFCC9900),
            topLeft = Offset(left, top),
            size    = Size(right - left, bottom - top),
            style   = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
        )
    }
}

@Composable
fun ViewerScreen(uriString: String, onBack: () -> Unit, vm: ViewerViewModel = hiltViewModel()) {
    LaunchedEffect(uriString) { vm.loadFile(uriString) }
    val state by vm.state.collectAsStateWithLifecycle()
    var uiVisible by remember { mutableStateOf(true) }
    var showPageJump by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val isPdf = state.totalPages > 0
    val canEdit = state.docxContent != null || state.xlsxContent != null || state.pptxContent != null
    val context = LocalContext.current

    var keepScreenOn by remember { mutableStateOf(false) }
    DisposableEffect(keepScreenOn) {
        val window = (context as? Activity)?.window
        if (keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    val snack = remember { SnackbarHostState() }
    LaunchedEffect(state.saveMessage) { state.saveMessage?.let { snack.showSnackbar(it); vm.clearSaveMessage() } }

    Box(Modifier.fillMaxSize().background(Background)) {
        when {
            state.isLoading -> LoadingView(state.copyProgress, state.fileName)
            state.error != null -> ErrorView(state.error!!, onBack)
            isPdf && state.fileUri.isNotEmpty() -> PdfCanvas(state, vm) { uiVisible = !uiVisible }
            state.docxContent != null -> DocxViewer(state.docxContent!!, state.searchQuery, state.isNightMode, state.isEditMode, state.editedDocx, vm)
            state.xlsxContent != null -> XlsxViewer(state.xlsxContent!!, state.currentSheet, vm::selectSheet, state.searchQuery, state.isEditMode, state.editedXlsx, vm)
            state.pptxContent != null -> PptxViewer(state.pptxContent!!, state.currentSlide, vm::nextSlide, vm::prevSlide, state.isEditMode, state.editedPptx, vm)
            state.textContent != null -> TextViewer(state.textContent!!, state.searchQuery, state.isNightMode)
            state.imageUri != null -> ImageViewer(state.imageUri!!)
        }

        AnimatedVisibility(visible = uiVisible || !isPdf, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(), modifier = Modifier.align(Alignment.TopCenter)) {
            Column {
                Surface(color = Surface, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = OnBackground) }
                        Text(state.fileName.ifEmpty { "Document" }, color = OnBackground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
                        if (canEdit) {
                            IconButton(onClick = { vm.toggleEditMode() }) {
                                Icon(if (state.isEditMode) Icons.Rounded.EditOff else Icons.Rounded.Edit, null, tint = if (state.isEditMode) Primary else OnBackground)
                            }
                        }
                        if (state.isEditMode && state.hasUnsavedChanges) {
                            IconButton(onClick = { vm.saveDocument() }) { Icon(Icons.Rounded.Save, null, tint = Color(0xFF2E7D32)) }
                        }
                        if (isPdf) {
                            IconButton(onClick = { vm.toggleBookmark(state.currentPage) }) {
                                Icon(
                                    if (state.bookmarks.contains(state.currentPage)) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    null, tint = if (state.bookmarks.contains(state.currentPage)) Color(0xFFFF9800) else OnBackground
                                )
                            }
                        }
                        IconButton(onClick = { vm.toggleSearch() }) { Icon(if (state.searchActive) Icons.Rounded.SearchOff else Icons.Rounded.Search, null, tint = if (state.searchActive) Primary else OnBackground) }
                        Box {
                            IconButton(onClick = { showMenu = true }) { Icon(Icons.Rounded.MoreVert, null, tint = OnBackground) }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }, containerColor = Surface) {
                                DropdownMenuItem(text = { Text("Share", color = OnBackground) }, onClick = { showMenu = false; vm.shareDocument() }, leadingIcon = { Icon(Icons.Rounded.Share, null, tint = Primary) })
                                DropdownMenuItem(text = { Text("Copy All Text", color = OnBackground) }, onClick = { showMenu = false }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = Primary) })
                                DropdownMenuItem(text = { Text(if (state.isNightMode) "Light Mode" else "Night Mode", color = OnBackground) }, onClick = { showMenu = false; vm.toggleNightMode() }, leadingIcon = { Icon(if (state.isNightMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, null, tint = Primary) })
                                if (isPdf) {
                                    DropdownMenuItem(text = { Text("Go to Page", color = OnBackground) }, onClick = { showMenu = false; showPageJump = true }, leadingIcon = { Icon(Icons.Rounded.FindInPage, null, tint = Primary) })
                                    DropdownMenuItem(text = { Text(if (keepScreenOn) "Auto-Lock ON" else "Keep Screen On", color = OnBackground) },
                                        onClick = { showMenu = false; keepScreenOn = !keepScreenOn },
                                        leadingIcon = { Icon(if (keepScreenOn) Icons.Rounded.LockOpen else Icons.Rounded.Lock, null, tint = Primary) })
                                }
                                HorizontalDivider(color = SurfaceVariant)
                                DropdownMenuItem(text = { Text("File: ${state.fileName}", color = OnSurfaceVariant, fontSize = 11.sp) }, onClick = {}, enabled = false, leadingIcon = { Icon(Icons.Rounded.Info, null, tint = OnSurfaceVariant) })
                                DropdownMenuItem(text = { Text("Size: ${"%.1f".format(state.fileSize / 1048576f)} MB", color = OnSurfaceVariant, fontSize = 11.sp) }, onClick = {}, enabled = false, leadingIcon = { Icon(Icons.Rounded.Storage, null, tint = OnSurfaceVariant) })
                            }
                        }
                    }
                }
                if (state.isEditMode) {
                    Surface(color = Primary.copy(0.1f), modifier = Modifier.fillMaxWidth()) {
                        Text("✏️ Edit Mode — Tap text to edit", color = Primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    }
                }
                AnimatedVisibility(visible = state.searchActive) { SearchBar(state, vm) }
            }
        }

        if (isPdf && state.totalPages > 0) {
            AnimatedVisibility(visible = uiVisible, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
                Surface(color = Surface, shadowElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.navigationBarsPadding()) {
                        if (state.totalPages > 1) Slider(value = state.currentPage.toFloat(), onValueChange = { vm.goToPage(it.toInt()) }, valueRange = 1f..state.totalPages.toFloat(), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = SliderDefaults.colors(thumbColor = Primary, activeTrackColor = Primary, inactiveTrackColor = SurfaceVariant))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton(onClick = { vm.prevPage() }, enabled = state.currentPage > 1, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = SurfaceVariant)) { Icon(Icons.Rounded.ChevronLeft, null, tint = OnBackground) }
                            TextButton(onClick = { showPageJump = true }) { Text("${state.currentPage} / ${state.totalPages}", color = OnBackground, fontWeight = FontWeight.Bold) }
                            FilledTonalIconButton(onClick = { vm.nextPage() }, enabled = state.currentPage < state.totalPages, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = SurfaceVariant)) { Icon(Icons.Rounded.ChevronRight, null, tint = OnBackground) }
                        }
                    }
                }
            }
        }

        if (isPdf && !uiVisible && state.totalPages > 0) {
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp, 24.dp)
            ) {
                Text(
                    "${state.currentPage} / ${state.totalPages}",
                    color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        if (isPdf && state.searchResults.isNotEmpty() && state.currentSearchIndex >= 0) {
            val resultMatch = state.searchResults.getOrNull(state.currentSearchIndex)
            if (resultMatch != null && resultMatch.page == state.currentPage) {
                var visible by remember { mutableStateOf(true) }
                LaunchedEffect(state.currentSearchIndex) { visible = true; delay(2000); visible = false }
                AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 120.dp)
                ) {
                    Surface(
                        color = Color(0xFFFFF176),
                        shape = RoundedCornerShape(12.dp),
                        shadowElevation = 4.dp
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, null, tint = Color(0xFF5D4037), modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("\"${state.searchQuery}\" found on this page", color = Color(0xFF3E2723), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (showPageJump) PageJumpDialog(state.currentPage, state.totalPages, onJump = { vm.goToPage(it); showPageJump = false }, onDismiss = { showPageJump = false })
        SnackbarHost(hostState = snack, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = if (isPdf) 120.dp else 16.dp))
    }
}

@Composable
fun PdfCanvas(state: ViewerUiState, vm: ViewerViewModel, onToggleUi: () -> Unit) {
    val nightMode = state.isNightMode
    val fileUri = state.fileUri
    val bgColor = if (nightMode) android.graphics.Color.parseColor("#1A1A1A") else android.graphics.Color.parseColor("#EDEDED")

    var pdfView by remember { mutableStateOf<com.github.barteksc.pdfviewer.PDFView?>(null) }
    var internalPage by remember { mutableIntStateOf(state.currentPage) }
    var pdfW by remember { mutableStateOf(0f) }
    var pdfH by remember { mutableStateOf(0f) }

    LaunchedEffect(state.currentPage) {
        val target = state.currentPage
        if (target != internalPage) {
            internalPage = target
            pdfView?.jumpTo(target - 1, true)
        }
    }

    Box(Modifier.fillMaxSize().padding(top = 56.dp, bottom = 64.dp)) {
        AndroidView(
            factory = { context ->
                com.github.barteksc.pdfviewer.PDFView(context, null).apply {
                    pdfView = this
                    setBackgroundColor(bgColor)
                    setOnClickListener { onToggleUi() }

                    val file = java.io.File(fileUri)
                    if (file.exists()) {
                        fromFile(file)
                            .enableSwipe(true)
                            .swipeHorizontal(false)
                            .enableDoubletap(true)
                            .defaultPage((state.currentPage - 1).coerceAtLeast(0))
                            .onPageChange { page, _ ->
                                val newPage = page + 1
                                internalPage = newPage
                                vm.updateCurrentPage(newPage)
                            }
                            .enableAnnotationRendering(true)
                            .password(null)
                            .scrollHandle(com.github.barteksc.pdfviewer.scroll.DefaultScrollHandle(context))
                            .enableAntialiasing(true)
                            .spacing(2)
                            .autoSpacing(false)
                            .pageFitPolicy(com.github.barteksc.pdfviewer.util.FitPolicy.WIDTH)
                            .nightMode(nightMode)
                            .pageSnap(false)
                            .pageFling(false)
                            .onRender { _ -> }
                            .load()
                    }
                    post { pdfW = width.toFloat(); pdfH = height.toFloat() }
                }
            },
            update = { view ->
                view.setBackgroundColor(bgColor)
                view.post { pdfW = view.width.toFloat(); pdfH = view.height.toFloat() }
            },
            modifier = Modifier.fillMaxSize()
        )

        if (pdfW > 0f && state.searchResults.isNotEmpty()) {
            val pageMatches = state.searchResults.filter { it.page == state.currentPage }
            val pageData = state.pageTextData[state.currentPage]
            if (pageMatches.isNotEmpty() && pageData != null) {
                val firstBox = pageData.charBoxes.firstOrNull()
                val pagePdfW = firstBox?.pageW ?: 1f
                val pagePdfH = firstBox?.pageH ?: 1f
                val pageRenderH = pdfW * (pagePdfH / pagePdfW)
                val pageOffsetY = (pdfH - pageRenderH) / 2f

                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    pageMatches.forEach { match ->
                        val isActive = state.searchResults.indexOf(match) == state.currentSearchIndex
                        drawHighlight(match, pdfW, pageRenderH, pageOffsetY, isActive)
                    }
                }
            }
        }
    }
}

@Composable
fun SearchBar(state: ViewerUiState, vm: ViewerViewModel) {
    val isIndexing = state.isTextIndexing
    val indexProgress = if (state.totalPages > 0) state.textIndexProgress * 100 / state.totalPages else 0

    Surface(color = Surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = OnSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = { vm.setSearchQuery(it) },
                    modifier = Modifier.weight(1f).background(SurfaceVariant, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(color = OnBackground, fontSize = 14.sp),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.nextSearchResult() }),
                    decorationBox = { inner ->
                        if (state.searchQuery.isEmpty()) Text("Search in document...", color = OnSurfaceVariant, fontSize = 14.sp)
                        inner()
                    }
                )
                if (state.searchResults.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Surface(color = Primary, shape = RoundedCornerShape(12.dp)) {
                        Text("${state.currentSearchIndex+1}/${state.searchResults.size}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                    IconButton(onClick = { vm.prevSearchResult() }, Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowUp, null, tint = OnBackground, modifier = Modifier.size(20.dp)) }
                    IconButton(onClick = { vm.nextSearchResult() }, Modifier.size(32.dp)) { Icon(Icons.Rounded.KeyboardArrowDown, null, tint = OnBackground, modifier = Modifier.size(20.dp)) }
                } else if (isIndexing && state.searchQuery.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    CircularProgressIndicator(color = Primary, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("$indexProgress%", color = OnSurfaceVariant, fontSize = 12.sp)
                } else if (state.searchQuery.isNotEmpty() && !isIndexing) {
                    Spacer(Modifier.width(6.dp))
                    Text("No results", color = Error, fontSize = 12.sp)
                }
                IconButton(onClick = { vm.toggleSearch() }, Modifier.size(36.dp)) { Icon(Icons.Rounded.Close, null, tint = OnSurfaceVariant) }
            }
            if (isIndexing) {
                LinearProgressIndicator(
                    progress = { if (state.totalPages > 0) state.textIndexProgress.toFloat() / state.totalPages else 0f },
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = Primary,
                    trackColor = SurfaceVariant
                )
            }
        }
    }
}
