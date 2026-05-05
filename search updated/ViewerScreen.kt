package com.example.omnidocpro

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.barteksc.pdfviewer.PDFView
import com.github.barteksc.pdfviewer.util.FitPolicy

// ── Highlight colours ────────────────────────────────────────────────────────
//   Same as what Google/Adobe use:
//   Active  = bright yellow with dark amber border
//   Others  = orange, semi-transparent
private val COLOR_ACTIVE      = Color(0xFFFFD600)   // bright yellow
private val COLOR_ACTIVE_FILL = 0.85f               // alpha
private val COLOR_OTHER       = Color(0xFFFF8C00)   // orange
private val COLOR_OTHER_FILL  = 0.45f               // alpha

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    viewModel : ViewerViewModel,
    uriString : String,
) {
    val context = LocalContext.current
    val state   by viewModel.state.collectAsStateWithLifecycle()

    // Actual PDFView rendered size — used to map normalised bounds → pixels
    var pdfW by remember { mutableStateOf(0f) }
    var pdfH by remember { mutableStateOf(0f) }

    // Also need the PDFView's per-page rendered size at current zoom.
    // PDFView renders each page scaled; we need to know WHERE on screen
    // the current page starts (offsetY) and its rendered height.
    // We store these so the canvas overlay is positioned correctly.
    var pageOffsetY     by remember { mutableStateOf(0f) }
    var pageRenderH     by remember { mutableStateOf(0f) }

    // UI state
    var showSearch      by remember { mutableStateOf(false) }
    var showBookmarks   by remember { mutableStateOf(false) }
    var showAddBmDialog by remember { mutableStateOf(false) }
    var bmLabel         by remember { mutableStateOf("") }

    // The PDFView instance — we need a reference to query scroll/page position
    var pdfViewRef by remember { mutableStateOf<PDFView?>(null) }

    LaunchedEffect(uriString) { viewModel.onIntent(ViewerIntent.LoadFile(uriString, context)) }

    // Night mode paint for PDFView hardware layer
    fun nightPaint(): AndroidPaint? = when (state.nightMode) {
        NightMode.OFF  -> null
        NightMode.SEPIA -> AndroidPaint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                set(floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f,     0f,     0f,     1f, 0f
                ))
            })
        }
        NightMode.DARK -> AndroidPaint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                set(floatArrayOf(
                    -1f,  0f,  0f, 0f, 255f,
                     0f, -1f,  0f, 0f, 255f,
                     0f,  0f, -1f, 0f, 255f,
                     0f,  0f,  0f, 1f, 0f
                ))
            })
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("OmniDoc Pro", maxLines = 1) },
                actions = {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) viewModel.onIntent(ViewerIntent.ClearSearch)
                    }) { Icon(if (showSearch) Icons.Filled.SearchOff else Icons.Filled.Search, "Search") }

                    IconButton(onClick = { showBookmarks = !showBookmarks }) {
                        Icon(if (showBookmarks) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Bookmarks")
                    }
                    IconButton(onClick = { bmLabel = "Page ${state.currentPage}"; showAddBmDialog = true }) {
                        Icon(Icons.Filled.BookmarkAdd, "Add bookmark")
                    }
                    IconButton(onClick = {
                        viewModel.onIntent(ViewerIntent.SetNightMode(
                            when (state.nightMode) {
                                NightMode.OFF   -> NightMode.SEPIA
                                NightMode.SEPIA -> NightMode.DARK
                                NightMode.DARK  -> NightMode.OFF
                            }
                        ))
                    }) {
                        Icon(when (state.nightMode) {
                            NightMode.OFF   -> Icons.Outlined.LightMode
                            NightMode.SEPIA -> Icons.Filled.Palette
                            NightMode.DARK  -> Icons.Filled.DarkMode
                        }, "Night mode")
                    }
                    IconButton(onClick = { viewModel.onIntent(ViewerIntent.ToggleThumbs) }) {
                        Icon(Icons.Outlined.ViewModule, "Thumbnails")
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {

            // ── Extraction progress bar ──────────────────────────────────
            // Dikhta hai jab tak saare pages ka text extract nahi hota
            if (!state.isExtractionComplete && state.file != null) {
                LinearProgressIndicator(
                    progress = { state.extractionProgress },
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Indexing for search…", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${(state.extractionProgress * 100).toInt()}%", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ── Search bar ───────────────────────────────────────────────
            AnimatedVisibility(visible = showSearch, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SearchBar(
                    state    = state,
                    onSearch = { viewModel.onIntent(ViewerIntent.Search(it)) },
                    onNext   = { viewModel.onIntent(ViewerIntent.NextMatch) },
                    onPrev   = { viewModel.onIntent(ViewerIntent.PrevMatch) },
                    onClear  = { viewModel.onIntent(ViewerIntent.ClearSearch) },
                )
            }

            // ── Bookmark strip ───────────────────────────────────────────
            AnimatedVisibility(visible = showBookmarks && state.bookmarks.isNotEmpty()) {
                BookmarkStrip(
                    bookmarks = state.bookmarks,
                    onJump    = { viewModel.onIntent(ViewerIntent.JumpToBookmark(it)) },
                    onRemove  = { viewModel.onIntent(ViewerIntent.RemoveBookmark(it)) },
                )
            }

            // ── PDF + highlight overlay ──────────────────────────────────
            Box(Modifier.weight(1f)) {

                when {
                    state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

                    state.error != null -> Text(
                        "⚠️ ${state.error}",
                        color    = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp)
                    )

                    state.file != null -> {

                        // ── PDFView ──────────────────────────────────────
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory  = { ctx -> PDFView(ctx, null).apply { setBackgroundColor(android.graphics.Color.DKGRAY) } },
                            update   = { pdfView ->
                                pdfViewRef = pdfView
                                pdfView.post {
                                    pdfW = pdfView.width.toFloat()
                                    pdfH = pdfView.height.toFloat()
                                }

                                pdfView.fromFile(state.file!!)
                                    .enableSwipe(true)
                                    .swipeHorizontal(false)
                                    .pageSnap(true)
                                    .pageFling(true)
                                    .autoSpacing(true)
                                    .spacing(0)
                                    .enableAnnotationRendering(true)
                                    .enableAntialiasing(true)
                                    .bestQuality(true)
                                    .pageFitPolicy(FitPolicy.WIDTH)
                                    .defaultPage((state.currentPage - 1).coerceAtLeast(0))
                                    .onPageChange { page, _ ->
                                        viewModel.onIntent(ViewerIntent.PageChanged(page))
                                    }
                                    .onRender { _, pageWidth, pageHeight ->
                                        // pageWidth/pageHeight = rendered size of page at current zoom
                                        pageRenderH = pageHeight.toFloat()
                                        // For single-page visible layout, page starts at top of view
                                        // (autoSpacing centres it; for simplicity we assume full-width FitPolicy.WIDTH)
                                        pageOffsetY = (pdfH - pageHeight) / 2f
                                    }
                                    .onError { }
                                    .load()

                                pdfView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, nightPaint())
                            }
                        )

                        // ── HIGHLIGHT OVERLAY ────────────────────────────
                        //
                        // How coordinate mapping works:
                        //
                        //   SearchMatch.bounds is a normalised RectF where:
                        //     left=0, right=1  → full page width
                        //     top=0,  bottom=1 → full page height (top of page)
                        //
                        //   PDFView renders the current page at a certain height (pageRenderH)
                        //   and centres it vertically if there is space (pageOffsetY).
                        //
                        //   To get screen pixel coordinates:
                        //     screenX = bounds.left * pdfW
                        //     screenY = pageOffsetY + bounds.top * pageRenderH
                        //     width   = (bounds.right - bounds.left) * pdfW
                        //     height  = (bounds.bottom - bounds.top) * pageRenderH
                        //
                        //   This is EXACT because:
                        //     - PDFBox TextPosition gives coords in PDF points
                        //     - We normalise by page PDF width/height
                        //     - PDFView renders with FitPolicy.WIDTH → page fills full width
                        //     - So normalised X × rendered width = correct screen X
                        //
                        val currentPage0   = state.currentPage - 1
                        val activeIdx      = state.currentMatchIndex
                        val pageMatches    = state.currentPageMatches

                        if (pageMatches.isNotEmpty() && pdfW > 0f && pageRenderH > 0f) {
                            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                                pageMatches.forEach { match ->
                                    val isActive = state.searchResults.indexOf(match) == activeIdx
                                    drawHighlight(match.bounds, pdfW, pageRenderH, pageOffsetY, isActive)
                                }
                            }
                        }

                        // ── Bottom status bar ────────────────────────────
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Other-page match count
                            if (state.searchResults.isNotEmpty() && state.otherPageMatchCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                ) {
                                    Text(
                                        "+${state.otherPageMatchCount} on other pages",
                                        fontSize = 11.sp, fontWeight = FontWeight.Medium,
                                        color    = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            } else Spacer(Modifier.size(1.dp))

                            // Page counter
                            if (state.totalPages > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
                                ) {
                                    Text(
                                        "${state.currentPage} / ${state.totalPages}",
                                        style    = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        // ── Bookmark indicator ───────────────────────────
                        if (state.isCurrentPageBookmarked) {
                            Icon(
                                Icons.Filled.Bookmark,
                                contentDescription = null,
                                tint     = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(24.dp)
                            )
                        }
                    }
                }
            }

            // ── Thumbnail strip ──────────────────────────────────────────
            AnimatedVisibility(visible = state.showThumbs && state.totalPages > 0) {
                ThumbnailStrip(
                    totalPages   = state.totalPages,
                    currentPage  = state.currentPage,
                    onPageSelect = { viewModel.onIntent(ViewerIntent.PageChanged(it)) }
                )
            }
        }
    }

    // ── Add bookmark dialog ──────────────────────────────────────────────────
    if (showAddBmDialog) {
        AlertDialog(
            onDismissRequest = { showAddBmDialog = false },
            title   = { Text("Add bookmark") },
            text    = {
                OutlinedTextField(
                    value = bmLabel, onValueChange = { bmLabel = it },
                    label = { Text("Label") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onIntent(ViewerIntent.AddBookmark(bmLabel)); showAddBmDialog = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddBmDialog = false }) { Text("Cancel") } }
        )
    }
}

// ────────────────────────────────────────────────────────────────────────────
// DrawScope — highlight one match rectangle
//
// bounds     : normalised [0..1] RectF from SearchMatch
// pdfW       : PDFView rendered width in pixels
// pageRenderH: PDFView rendered height of CURRENT PAGE in pixels
// pageOffsetY: vertical offset where page starts (for centred single-page view)
// isActive   : true = yellow + border, false = orange
// ────────────────────────────────────────────────────────────────────────────
private fun DrawScope.drawHighlight(
    bounds      : android.graphics.RectF,
    pdfW        : Float,
    pageRenderH : Float,
    pageOffsetY : Float,
    isActive    : Boolean,
) {
    val left   = bounds.left   * pdfW
    val top    = pageOffsetY + bounds.top    * pageRenderH
    val right  = bounds.right  * pdfW
    val bottom = pageOffsetY + bounds.bottom * pageRenderH

    val width  = (right  - left).coerceAtLeast(4f)
    val height = (bottom - top ).coerceAtLeast(4f)

    val fillColor   = if (isActive) COLOR_ACTIVE.copy(alpha = COLOR_ACTIVE_FILL)
                      else          COLOR_OTHER.copy(alpha  = COLOR_OTHER_FILL)

    // Fill
    drawRect(color = fillColor, topLeft = Offset(left, top), size = Size(width, height))

    // Border on active match only
    if (isActive) {
        drawRect(
            color   = Color(0xFFB8860B),   // dark golden rod border
            topLeft = Offset(left, top),
            size    = Size(width, height),
            style   = Stroke(width = 2f)
        )
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Search Bar
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun SearchBar(
    state   : ViewerState,
    onSearch: (String) -> Unit,
    onNext  : () -> Unit,
    onPrev  : () -> Unit,
    onClear : () -> Unit,
) {
    var text by remember { mutableStateOf(state.searchQuery) }
    val total   = state.searchResults.size
    val current = if (total > 0) state.currentMatchIndex + 1 else 0

    Surface(tonalElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value         = text,
                    onValueChange = { text = it },
                    modifier      = Modifier.weight(1f),
                    placeholder   = { Text("Search in PDF…") },
                    singleLine    = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch  = { onSearch(text) }),
                    trailingIcon  = {
                        if (text.isNotEmpty()) {
                            IconButton(onClick = { text = ""; onClear() }) { Icon(Icons.Default.Clear, "Clear") }
                        }
                    }
                )
                Spacer(Modifier.width(4.dp))

                // Match counter
                val counterText = when {
                    state.isSearching                             -> "…"
                    total == 0 && state.searchQuery.isNotEmpty() -> "0"
                    total == 0                                   -> ""
                    else                                         -> "$current / $total"
                }
                Text(
                    text       = counterText,
                    style      = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color      = when {
                        state.isSearching -> MaterialTheme.colorScheme.onSurfaceVariant
                        total == 0 && state.searchQuery.isNotEmpty() -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.widthIn(min = 44.dp)
                )
                IconButton(onClick = onPrev, enabled = total > 1) { Icon(Icons.Default.KeyboardArrowUp,   "Prev") }
                IconButton(onClick = onNext, enabled = total > 1) { Icon(Icons.Default.KeyboardArrowDown, "Next") }
            }

            // Extraction not complete warning
            if (!state.isExtractionComplete && state.searchQuery.isNotEmpty()) {
                Text(
                    "⚠ Still indexing — results may be incomplete",
                    fontSize = 11.sp,
                    color    = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Bookmark Strip
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun BookmarkStrip(
    bookmarks : List<Bookmark>,
    onJump    : (Bookmark) -> Unit,
    onRemove  : (String) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        LazyRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(bookmarks, key = { it.id }) { bm ->
                AssistChip(
                    onClick      = { onJump(bm) },
                    label        = { Text(bm.label, maxLines = 1) },
                    leadingIcon  = { Icon(Icons.Filled.Bookmark, null, Modifier.size(16.dp)) },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, "Remove",
                            Modifier.size(16.dp).clickable { onRemove(bm.id) })
                    }
                )
            }
        }
    }
}

// ────────────────────────────────────────────────────────────────────────────
// Thumbnail Strip
// ────────────────────────────────────────────────────────────────────────────

@Composable
private fun ThumbnailStrip(
    totalPages  : Int,
    currentPage : Int,
    onPageSelect: (Int) -> Unit,   // 0-indexed
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 4.dp) {
        LazyRow(
            Modifier.fillMaxWidth().height(72.dp).padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(totalPages) { idx ->
                val selected = idx + 1 == currentPage
                Box(
                    Modifier
                        .width(48.dp).fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(
                            width  = if (selected) 2.dp else 0.5.dp,
                            color  = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape  = RoundedCornerShape(6.dp)
                        )
                        .clickable { onPageSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "${idx + 1}", fontSize = 11.sp,
                        color      = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
