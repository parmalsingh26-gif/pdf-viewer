package com.example.omnidocpro

import android.graphics.RectF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.barteksc.pdfviewer.PDFView
import com.github.barteksc.pdfviewer.util.FitPolicy
import kotlinx.coroutines.delay

// ─────────────────────────────────────────────────────────────────────────────
// Colour constants for highlight overlay
// ─────────────────────────────────────────────────────────────────────────────
private val HighlightColor        = Color(0x66FFD700)   // active match  — gold, 40% opacity
private val HighlightOtherColor   = Color(0x44FF8C00)   // other matches — orange, 27% opacity

// ─────────────────────────────────────────────────────────────────────────────
// ViewerScreen
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    viewModel: ViewerViewModel,
    uriString: String
) {
    val context = LocalContext.current
    val state   by viewModel.state.collectAsStateWithLifecycle()

    // Load file once
    LaunchedEffect(uriString) {
        viewModel.onIntent(ViewerIntent.LoadFile(uriString, context))
    }

    // Track the PDFView width/height for coordinate mapping
    var pdfViewWidth  by remember { mutableStateOf(0f) }
    var pdfViewHeight by remember { mutableStateOf(0f) }

    // Search bar visibility
    var showSearch by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("OmniDoc Pro") },
                actions = {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) viewModel.onIntent(ViewerIntent.ClearSearch)
                    }) {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {

            // ── Search Bar ──────────────────────────────────────────────────
            AnimatedVisibility(
                visible = showSearch,
                enter = fadeIn(),
                exit  = fadeOut()
            ) {
                SearchBar(
                    state      = state,
                    onSearch   = { viewModel.onIntent(ViewerIntent.Search(it)) },
                    onNext     = { viewModel.onIntent(ViewerIntent.NextMatch) },
                    onPrev     = { viewModel.onIntent(ViewerIntent.PrevMatch) },
                    onClear    = { viewModel.onIntent(ViewerIntent.ClearSearch) }
                )
            }

            // ── PDF Viewer + Highlight Overlay ──────────────────────────────
            Box(modifier = Modifier.fillMaxSize()) {

                when {
                    state.isLoading -> {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                    state.error != null -> {
                        Text(
                            text = "⚠️ ${state.error}",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(16.dp)
                        )
                    }
                    state.file != null -> {

                        // ── PDFView (AndroidView) ───────────────────────────
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                PDFView(ctx, null).apply {
                                    setBackgroundColor(android.graphics.Color.DKGRAY)
                                }
                            },
                            update = { pdfView ->
                                // Capture rendered size for overlay maths
                                pdfView.post {
                                    pdfViewWidth  = pdfView.width.toFloat()
                                    pdfViewHeight = pdfView.height.toFloat()
                                }

                                // ── OPTIMIZED PDFView Configuration ──────────
                                pdfView.fromFile(state.file!!)
                                    // ── Scrolling ──────────────────────────
                                    .enableSwipe(true)
                                    .swipeHorizontal(false)
                                    .pageSnap(true)          // snaps to page boundary on lift
                                    .pageFling(true)         // momentum fling between pages
                                    .autoSpacing(true)       // equal dynamic spacing between pages
                                    .spacing(0)              // let autoSpacing handle it

                                    // ── Rendering quality ───────────────────
                                    .enableAnnotationRendering(true)
                                    .enableAntialiasing(true)
                                    .bestQuality(true)       // uses higher DPI bitmap rendering
                                    .pageFitPolicy(FitPolicy.WIDTH)

                                    // ── Performance ─────────────────────────
                                    // nightMode(false) — leave off; let system handle dark mode
                                    .defaultPage((state.currentPage - 1).coerceAtLeast(0))

                                    // ── Callbacks ───────────────────────────
                                    .onPageChange { page, _ ->
                                        viewModel.onIntent(ViewerIntent.PageChanged(page))
                                    }
                                    .onError { /* handle render errors */ }

                                    .load()
                            }
                        )

                        // ── Highlight Overlay ───────────────────────────────
                        // Drawn on top of PDFView using Compose Canvas.
                        // We convert normalised [0..1] bounds → screen px using
                        // the captured pdfViewWidth / pdfViewHeight.
                        val currentMatch = state.currentMatchIndex
                        val matches      = state.searchResults

                        if (matches.isNotEmpty() && pdfViewWidth > 0f && pdfViewHeight > 0f) {
                            val currentPage0 = state.currentPage - 1   // 0-indexed

                            // Collect matches on the currently visible page
                            val pageMatches = matches.filter { it.page == currentPage0 }

                            if (pageMatches.isNotEmpty()) {
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    pageMatches.forEachIndexed { _, match ->
                                        val isActive = matches.indexOf(match) == currentMatch
                                        val color    = if (isActive) HighlightColor else HighlightOtherColor

                                        val left   = match.bounds.left   * pdfViewWidth
                                        val top    = match.bounds.top    * pdfViewHeight
                                        val right  = match.bounds.right  * pdfViewWidth
                                        val bottom = match.bounds.bottom * pdfViewHeight

                                        drawRect(
                                            color   = color,
                                            topLeft = Offset(left, top),
                                            size    = Size(right - left, bottom - top)
                                        )
                                    }
                                }
                            }
                        }

                        // ── Page counter chip ───────────────────────────────
                        if (state.totalPages > 0) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(12.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                                tonalElevation = 4.dp
                            ) {
                                Text(
                                    text = "${state.currentPage} / ${state.totalPages}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Search Bar Composable
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SearchBar(
    state   : ViewerState,
    onSearch: (String) -> Unit,
    onNext  : () -> Unit,
    onPrev  : () -> Unit,
    onClear : () -> Unit
) {
    var queryText by remember { mutableStateOf(state.searchQuery) }

    Surface(
        modifier      = Modifier.fillMaxWidth(),
        tonalElevation = 6.dp,
        color          = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier     = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Text field
            OutlinedTextField(
                value         = queryText,
                onValueChange = { queryText = it },
                modifier      = Modifier.weight(1f),
                placeholder   = { Text("Search in document…") },
                singleLine    = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(queryText) }),
                trailingIcon  = {
                    if (queryText.isNotEmpty()) {
                        IconButton(onClick = { queryText = ""; onClear() }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                }
            )

            Spacer(Modifier.width(4.dp))

            // Match counter
            val total   = state.searchResults.size
            val current = if (total > 0) state.currentMatchIndex + 1 else 0
            Text(
                text  = if (state.isSearching) "…" else if (total == 0 && state.searchQuery.isNotEmpty()) "0" else "$current/$total",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            // Prev
            IconButton(
                onClick  = onPrev,
                enabled  = state.searchResults.size > 1
            ) {
                Icon(Icons.Default.ArrowUpward, contentDescription = "Previous match")
            }

            // Next
            IconButton(
                onClick  = onNext,
                enabled  = state.searchResults.size > 1
            ) {
                Icon(Icons.Default.ArrowDownward, contentDescription = "Next match")
            }
        }
    }
}
