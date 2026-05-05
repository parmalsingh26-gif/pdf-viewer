package com.omnidoc.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidoc.core.domain.InkStrokeRecord
import com.omnidoc.core.domain.TocItem
import com.omnidoc.feature.annotation.AnnotationOverlay
import com.omnidoc.feature.annotation.AnnotationStyle
import com.omnidoc.feature.annotation.AnnotationViewModel
import com.omnidoc.feature.annotation.InkStroke
import com.omnidoc.feature.search.SearchOverlay
import com.omnidoc.feature.search.SearchViewModel

@Composable
fun ReaderScreen(
    docId: String,
    onBack: () -> Unit,
    readerViewModel: ReaderViewModel = hiltViewModel(),
    searchViewModel: SearchViewModel = hiltViewModel(),
    annotationViewModel: AnnotationViewModel = hiltViewModel()
) {
    LaunchedEffect(docId) {
        readerViewModel.bindDocument(docId)
    }

    var isUiVisible by remember { mutableStateOf(true) }
    var activeOverlay by remember { mutableStateOf<String?>(null) } // "search", "toc", "draw"
    
    val zoom = remember { mutableFloatStateOf(1f) }
    val panX = remember { mutableFloatStateOf(0f) }
    val panY = remember { mutableFloatStateOf(0f) }

    val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()
    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()
    
    val pageStrokesFlow = remember(docId, readerState.currentPage) {
        annotationViewModel.observePage(docId, readerState.currentPage)
    }
    val persistedStrokes by pageStrokesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val strokes = persistedStrokes.map { it.toInkStroke() }

    val context = androidx.compose.ui.platform.LocalContext.current
    val decodedUri = remember(docId) {
        java.net.URLDecoder.decode(docId, java.nio.charset.StandardCharsets.UTF_8.toString())
    }

    val pdfEngine = remember(decodedUri) {
        try {
            com.omnidoc.core.data.local.PdfRendererEngine(context, android.net.Uri.parse(decodedUri))
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
    
    DisposableEffect(pdfEngine) {
        onDispose { pdfEngine?.close() }
    }

    LaunchedEffect(pdfEngine) {
        if (pdfEngine != null) {
            readerViewModel.setTotalPages(pdfEngine.pageCount)
        }
    }

    var pageBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    
    LaunchedEffect(pdfEngine, readerState.currentPage) {
        if (pdfEngine != null) {
            // Render on IO dispatcher
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // PDF pages are 0-indexed in PdfRenderer
                val bitmap = pdfEngine.renderPage(readerState.currentPage - 1, 1200, 1600)
                pageBitmap = bitmap?.asImageBitmap()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212)) // Deep dark premium background
    ) {
        // Document Canvas Area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        zoom.floatValue = (zoom.floatValue * zoomChange).coerceIn(1f, 5f)
                        if (zoom.floatValue > 1f) {
                            panX.floatValue += pan.x
                            panY.floatValue += pan.y
                        } else {
                            panX.floatValue = 0f
                            panY.floatValue = 0f
                        }
                        isUiVisible = false // Auto-hide UI on interact
                    }
                }
                .clickable { isUiVisible = !isUiVisible },
            contentAlignment = Alignment.Center
        ) {
            // Document Page Representation
            Card(
                modifier = Modifier
                    .fillMaxWidth(0.9f)
                    .fillMaxHeight(0.8f)
                    .graphicsLayer(
                        scaleX = zoom.floatValue,
                        scaleY = zoom.floatValue,
                        translationX = panX.floatValue,
                        translationY = panY.floatValue
                    ),
                shape = RoundedCornerShape(8.dp),
                elevation = CardDefaults.cardElevation(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (pageBitmap != null) {
                        androidx.compose.foundation.Image(
                            bitmap = pageBitmap!!,
                            contentDescription = "PDF Page",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit
                        )
                    } else {
                        Text(
                            if (pdfEngine == null) "Invalid PDF File" else "Loading Page ${readerState.currentPage}...",
                            color = Color.LightGray,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                    
                    if (activeOverlay == "draw") {
                        AnnotationOverlay(
                            strokes = strokes,
                            style = AnnotationStyle(colorArgb = 0xFFE53935L, strokeWidth = 5f),
                            onStrokeCommitted = { stroke ->
                                annotationViewModel.saveStroke(
                                    id = stroke.id,
                                    documentId = docId,
                                    page = readerState.currentPage,
                                    style = stroke.style,
                                    pointsJson = stroke.points.encodeAsJson()
                                )
                            }
                        )
                    } else {
                        // View-only mode for annotations
                        AnnotationOverlay(
                            strokes = strokes,
                            style = AnnotationStyle(colorArgb = 0xFFE53935L, strokeWidth = 5f),
                            onStrokeCommitted = {}
                        )
                    }
                }
            }
        }

        // Top Glassmorphic App Bar
        AnimatedVisibility(
            visible = isUiVisible,
            enter = slideInVertically(initialOffsetY = { -it }),
            exit = slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Document",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    // Page Navigation
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { readerViewModel.jumpToPage(readerState.currentPage - 1) }) {
                            Text("<", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        }
                        Surface(
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = "${readerState.currentPage} / ${readerState.totalPages}",
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        TextButton(onClick = { readerViewModel.jumpToPage(readerState.currentPage + 1) }) {
                            Text(">", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }

        // Search Overlay Panel
        if (activeOverlay == "search") {
            Box(modifier = Modifier.align(Alignment.TopCenter).padding(top = 80.dp)) {
                SearchOverlay(
                    state = searchState,
                    onQueryChanged = { searchViewModel.onQueryChanged(docId, it) },
                    onPrevious = { searchViewModel.previousResult()?.let { readerViewModel.jumpToPage(it.page) } },
                    onNext = { searchViewModel.nextResult()?.let { readerViewModel.jumpToPage(it.page) } },
                    onClose = { activeOverlay = null }
                )
            }
        }

        // Bottom Floating Action Bar
        AnimatedVisibility(
            visible = isUiVisible,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFF1E1E1E).copy(alpha = 0.9f),
                shadowElevation = 12.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    IconItem(
                        icon = Icons.Default.Search,
                        label = "Search",
                        isActive = activeOverlay == "search",
                        onClick = { activeOverlay = if (activeOverlay == "search") null else "search" }
                    )
                    IconItem(
                        icon = Icons.Default.Create,
                        label = "Draw",
                        isActive = activeOverlay == "draw",
                        onClick = { activeOverlay = if (activeOverlay == "draw") null else "draw" }
                    )
                    IconItem(
                        icon = Icons.Default.Menu,
                        label = "Outline",
                        isActive = activeOverlay == "toc",
                        onClick = { activeOverlay = if (activeOverlay == "toc") null else "toc" }
                    )
                }
            }
        }
        
        // TOC Drawer Overlay
        if (activeOverlay == "toc") {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(250.dp)
                    .background(Color(0xFF1E1E1E).copy(alpha = 0.95f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Table of Contents", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(16.dp))
                    LazyColumn {
                        items(readerState.tableOfContents) { item ->
                            Text(
                                text = item.title,
                                color = Color.LightGray,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        readerViewModel.jumpToToc(item)
                                        activeOverlay = null
                                    }
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun IconItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, isActive: Boolean, onClick: () -> Unit) {
    val tintColor = if (isActive) MaterialTheme.colorScheme.primary else Color.Gray
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable { onClick() }
    ) {
        Icon(icon, contentDescription = label, tint = tintColor, modifier = Modifier.size(28.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, color = tintColor, style = MaterialTheme.typography.labelSmall)
    }
}

private fun InkStrokeRecord.toInkStroke(): InkStroke =
    InkStroke(
        id = id,
        points = pointsJson.decodePointsJson(),
        style = AnnotationStyle(colorArgb = colorArgb, strokeWidth = strokeWidth)
    )

private fun List<androidx.compose.ui.geometry.Offset>.encodeAsJson(): String =
    joinToString(separator = ";") { "${it.x},${it.y}" }

private fun String.decodePointsJson(): List<androidx.compose.ui.geometry.Offset> =
    split(";")
        .mapNotNull { token ->
            val parts = token.split(",")
            if (parts.size != 2) return@mapNotNull null
            val x = parts[0].toFloatOrNull() ?: return@mapNotNull null
            val y = parts[1].toFloatOrNull() ?: return@mapNotNull null
            androidx.compose.ui.geometry.Offset(x, y)
        }
