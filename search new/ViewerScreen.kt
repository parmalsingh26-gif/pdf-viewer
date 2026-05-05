package com.example.omnidocpro

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.barteksc.pdfviewer.PDFView
import com.github.barteksc.pdfviewer.util.FitPolicy

// ─── Highlight Colours ───────────────────────────────────────────
private val ColorActiveMatch   = Color(0xFFFFD600)   // bright yellow  — active match
private val ColorSamePageMatch = Color(0xFFFF7A00)   // orange         — other matches on same page
private val ColorActiveAlpha   = 0.90f
private val ColorSamePageAlpha = 0.50f

// ─────────────────────────────────────────────────────────────────
// ViewerScreen
// ─────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    viewModel : ViewerViewModel,
    uriString : String
) {
    val context = LocalContext.current
    val state   by viewModel.state.collectAsStateWithLifecycle()

    // Track PDFView's actual rendered dimensions for overlay maths
    var pdfW by remember { mutableStateOf(0f) }
    var pdfH by remember { mutableStateOf(0f) }

    // UI toggles
    var showSearch    by remember { mutableStateOf(false) }
    var showBookmarks by remember { mutableStateOf(false) }
    var showAddBmDialog by remember { mutableStateOf(false) }
    var bmLabelInput  by remember { mutableStateOf("") }

    LaunchedEffect(uriString) { viewModel.onIntent(ViewerIntent.LoadFile(uriString, context)) }

    // ── Night mode colour filter helper ──────────────────────────
    fun nightColorFilter(): ColorFilter? = when (state.nightMode) {
        NightMode.OFF   -> null
        NightMode.SEPIA -> ColorFilter.colorMatrix(ColorMatrix().apply {
            set(floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f,     0f,     0f,     1f, 0f
            ))
        })
        NightMode.DARK  -> ColorFilter.colorMatrix(ColorMatrix().apply { setScale(-1f, -1f, -1f, 1f); postConcat(ColorMatrix().apply { setSaturation(0.8f) }) })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("OmniDoc Pro", maxLines = 1) },
                actions = {
                    // Search toggle
                    IconButton(onClick = { showSearch = !showSearch; if (!showSearch) viewModel.onIntent(ViewerIntent.ClearSearch) }) {
                        Icon(if (showSearch) Icons.Filled.SearchOff else Icons.Filled.Search, "Search")
                    }
                    // Bookmarks
                    IconButton(onClick = { showBookmarks = !showBookmarks }) {
                        Icon(if (showBookmarks) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Bookmarks")
                    }
                    // Add bookmark for current page
                    IconButton(onClick = { bmLabelInput = "Page ${state.currentPage}"; showAddBmDialog = true }) {
                        Icon(Icons.Filled.BookmarkAdd, "Add bookmark")
                    }
                    // Night mode cycle
                    IconButton(onClick = {
                        viewModel.onIntent(ViewerIntent.SetNightMode(when (state.nightMode) {
                            NightMode.OFF   -> NightMode.SEPIA
                            NightMode.SEPIA -> NightMode.DARK
                            NightMode.DARK  -> NightMode.OFF
                        }))
                    }) {
                        Icon(when (state.nightMode) {
                            NightMode.OFF   -> Icons.Outlined.LightMode
                            NightMode.SEPIA -> Icons.Filled.Palette
                            NightMode.DARK  -> Icons.Filled.DarkMode
                        }, "Night mode")
                    }
                    // Thumbnail strip
                    IconButton(onClick = { viewModel.onIntent(ViewerIntent.ToggleThumbs) }) {
                        Icon(Icons.Outlined.ViewModule, "Thumbnails")
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {

            // ── Search bar ────────────────────────────────────────
            AnimatedVisibility(visible = showSearch, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SearchBar(
                    state   = state,
                    onSearch = { viewModel.onIntent(ViewerIntent.Search(it)) },
                    onNext   = { viewModel.onIntent(ViewerIntent.NextMatch) },
                    onPrev   = { viewModel.onIntent(ViewerIntent.PrevMatch) },
                    onClear  = { viewModel.onIntent(ViewerIntent.ClearSearch) }
                )
            }

            // ── Bookmark sheet ────────────────────────────────────
            AnimatedVisibility(visible = showBookmarks && state.bookmarks.isNotEmpty()) {
                BookmarkStrip(
                    bookmarks = state.bookmarks,
                    onJump    = { viewModel.onIntent(ViewerIntent.JumpToBookmark(it)) },
                    onRemove  = { viewModel.onIntent(ViewerIntent.RemoveBookmark(it)) }
                )
            }

            // ── Main PDF area ─────────────────────────────────────
            Box(Modifier.weight(1f)) {
                when {
                    state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    state.error != null -> Text(
                        "⚠️ ${state.error}", color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp)
                    )
                    state.file != null -> {

                        // PDFView
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory  = { ctx -> PDFView(ctx, null).apply { setBackgroundColor(android.graphics.Color.DKGRAY) } },
                            update   = { pdfView ->
                                pdfView.post { pdfW = pdfView.width.toFloat(); pdfH = pdfView.height.toFloat() }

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
                                    .onPageChange { page, _ -> viewModel.onIntent(ViewerIntent.PageChanged(page)) }
                                    .onError { }
                                    .load()

                                // Apply night mode colour filter to the underlying View
                                val nightPaint = when (state.nightMode) {
                                    NightMode.OFF   -> null
                                    NightMode.SEPIA -> Paint().apply {
                                        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                                            set(floatArrayOf(0.393f,0.769f,0.189f,0f,0f, 0.349f,0.686f,0.168f,0f,0f, 0.272f,0.534f,0.131f,0f,0f, 0f,0f,0f,1f,0f))
                                        })
                                    }
                                    NightMode.DARK  -> Paint().apply {
                                        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply {
                                            set(floatArrayOf(-1f,0f,0f,0f,255f, 0f,-1f,0f,0f,255f, 0f,0f,-1f,0f,255f, 0f,0f,0f,1f,0f))
                                        })
                                    }
                                }
                                pdfView.setLayerType(android.view.View.LAYER_TYPE_HARDWARE, nightPaint)
                            }
                        )

                        // ── Highlight Overlay ─────────────────────────────
                        // Drawn in Compose Canvas on top of PDFView.
                        //
                        // THREE colour tiers:
                        //   1. Active match   → bright yellow, 90% opacity
                        //   2. Same-page other matches → orange, 50% opacity
                        //   3. Matches on other pages → shown as a blue badge count only
                        //
                        if (pdfW > 0f && pdfH > 0f && state.searchResults.isNotEmpty()) {
                            val currentPage0    = state.currentPage - 1
                            val activeMatchIdx  = state.currentMatchIndex
                            val pageMatches     = state.currentPageMatches

                            if (pageMatches.isNotEmpty()) {
                                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                                    pageMatches.forEach { match ->
                                        val globalIdx  = state.searchResults.indexOf(match)
                                        val isActive   = globalIdx == activeMatchIdx
                                        drawHighlight(match, pdfW, pdfH, isActive)
                                    }
                                }
                            }
                        }

                        // ── Bottom bar: page counter + match info ─────────
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Other-page match count badge
                            if (state.searchResults.isNotEmpty() && state.otherPageMatchCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                ) {
                                    Text(
                                        "+${state.otherPageMatchCount} on other pages",
                                        fontSize = 11.sp,
                                        color    = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            } else { Spacer(Modifier.width(1.dp)) }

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

                        // ── Bookmark dot on current page indicator ────────
                        val isPageBookmarked = state.bookmarks.any { it.page == state.currentPage - 1 }
                        if (isPageBookmarked) {
                            Icon(
                                Icons.Filled.Bookmark,
                                contentDescription = "Page bookmarked",
                                tint     = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).size(24.dp)
                            )
                        }
                    }
                }
            }

            // ── Thumbnail strip (Feature 5) ───────────────────────
            AnimatedVisibility(visible = state.showThumbs && state.totalPages > 0) {
                ThumbnailStrip(
                    totalPages   = state.totalPages,
                    currentPage  = state.currentPage,
                    onPageSelect = { viewModel.onIntent(ViewerIntent.PageChanged(it)) }
                )
            }
        }
    }

    // ── Add Bookmark Dialog ───────────────────────────────────────
    if (showAddBmDialog) {
        AlertDialog(
            onDismissRequest = { showAddBmDialog = false },
            title   = { Text("Add bookmark") },
            text    = {
                OutlinedTextField(
                    value = bmLabelInput, onValueChange = { bmLabelInput = it },
                    label = { Text("Label") }, singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = { viewModel.onIntent(ViewerIntent.AddBookmark(bmLabelInput)); showAddBmDialog = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddBmDialog = false }) { Text("Cancel") } }
        )
    }
}

// ─────────────────────────────────────────────────────────────────
// DrawScope extension — draws one highlight rectangle
// ─────────────────────────────────────────────────────────────────

private fun DrawScope.drawHighlight(match: SearchMatch, pdfW: Float, pdfH: Float, isActive: Boolean) {
    val color = if (isActive) ColorActiveMatch.copy(alpha = ColorActiveAlpha)
                else          ColorSamePageMatch.copy(alpha = ColorSamePageAlpha)

    val left   = match.bounds.left   * pdfW
    val top    = match.bounds.top    * pdfH
    val right  = match.bounds.right  * pdfW
    val bottom = match.bounds.bottom * pdfH

    // Fill
    drawRect(color = color, topLeft = Offset(left, top), size = Size(right - left, bottom - top))

    // Active match: draw a thin border for extra visibility
    if (isActive) {
        drawRect(
            color   = Color(0xFFCC9900),
            topLeft = Offset(left, top),
            size    = Size(right - left, bottom - top),
            style   = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
        )
    }
}

// ─────────────────────────────────────────────────────────────────
// Search Bar
// ─────────────────────────────────────────────────────────────────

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

            // Match counter — e.g. "3 / 12"
            Text(
                text = when {
                    state.isSearching                         -> "…"
                    total == 0 && state.searchQuery.isNotEmpty() -> "0"
                    total == 0                               -> ""
                    else                                     -> "$current / $total"
                },
                style    = MaterialTheme.typography.bodySmall,
                color    = if (total == 0 && state.searchQuery.isNotEmpty()) MaterialTheme.colorScheme.error
                           else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(min = 40.dp),
                fontWeight = FontWeight.Medium
            )

            IconButton(onClick = onPrev, enabled = total > 1) { Icon(Icons.Default.ArrowUpward,   "Previous") }
            IconButton(onClick = onNext, enabled = total > 1) { Icon(Icons.Default.ArrowDownward, "Next") }
        }
    }
}

// ─────────────────────────────────────────────────────────────────
// Bookmark Strip (Feature 2)
// ─────────────────────────────────────────────────────────────────

@Composable
private fun BookmarkStrip(
    bookmarks : List<Bookmark>,
    onJump    : (Bookmark) -> Unit,
    onRemove  : (String)   -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        LazyRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(bookmarks, key = { it.id }) { bm ->
                AssistChip(
                    onClick = { onJump(bm) },
                    label   = { Text(bm.label, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Bookmark, null, Modifier.size(16.dp)) },
                    trailingIcon = {
                        Icon(Icons.Filled.Close, "Remove", Modifier
                            .size(16.dp)
                            .clickable { onRemove(bm.id) })
                    }
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────
// Thumbnail Strip (Feature 5)
// ─────────────────────────────────────────────────────────────────

@Composable
private fun ThumbnailStrip(
    totalPages  : Int,
    currentPage : Int,
    onPageSelect: (Int) -> Unit,           // 0-indexed page
) {
    Surface(
        color         = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 4.dp
    ) {
        LazyRow(
            Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(totalPages) { idx ->
                val isSelected = idx + 1 == currentPage
                Box(
                    Modifier
                        .width(48.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                        .border(
                            width = if (isSelected) 2.dp else 0.5.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable { onPageSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text  = "${idx + 1}",
                        fontSize = 11.sp,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}
