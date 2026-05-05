package com.omnidoc.pro.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omnidoc.pro.data.RecentFile
import com.omnidoc.pro.ui.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenFile: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val recentFiles by viewModel.recentFiles.collectAsStateWithLifecycle()

    val allMimes = arrayOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "text/plain",
        "image/*"
    )
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            // Copy file FIRST (while URI permission is still active), then navigate with local path
            viewModel.onFilePicked(it) { localPath ->
                onOpenFile(localPath)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
    ) {
        // Gradient blobs background
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Primary.copy(alpha = 0.15f), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.05f),
                    radius = size.width * 0.5f
                ),
                radius = size.width * 0.5f,
                center = Offset(size.width * 0.85f, size.height * 0.05f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF03DAC6).copy(alpha = 0.08f), Color.Transparent),
                    center = Offset(size.width * 0.1f, size.height * 0.7f),
                    radius = size.width * 0.4f
                ),
                radius = size.width * 0.4f,
                center = Offset(size.width * 0.1f, size.height * 0.7f)
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 100.dp)
        ) {
            // ── Header ───────────────────────────────────────────────────
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                        .statusBarsPadding(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "OmniDoc Pro",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = OnBackground
                        )
                        Text(
                            text = "Your smart document hub",
                            fontSize = 13.sp,
                            color = OnSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(SurfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AccountCircle,
                            contentDescription = "Profile",
                            tint = Primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }

            // ── Quick Action Buttons ─────────────────────────────────────
            item {
                Text(
                    "Quick Open",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        QuickActionCard("PDF", Icons.Rounded.PictureAsPdf, PdfRed) {
                            picker.launch(arrayOf("application/pdf"))
                        }
                    }
                    item {
                        QuickActionCard("Word", Icons.Rounded.Description, DocBlue) {
                            picker.launch(arrayOf(
                                "application/msword",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            ))
                        }
                    }
                    item {
                        QuickActionCard("Excel", Icons.Rounded.TableChart, XlsGreen) {
                            picker.launch(arrayOf(
                                "application/vnd.ms-excel",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                            ))
                        }
                    }
                    item {
                        QuickActionCard("PPT", Icons.Rounded.Slideshow, PptOrange) {
                            picker.launch(arrayOf(
                                "application/vnd.ms-powerpoint",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                            ))
                        }
                    }
                    item {
                        QuickActionCard("Text", Icons.Rounded.TextSnippet, TxtGray) {
                            picker.launch(arrayOf("text/plain", "text/*"))
                        }
                    }
                }
            }

            // ── Recent Files Header ───────────────────────────────────────
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent Files",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = OnBackground
                    )
                    if (recentFiles.isNotEmpty()) {
                        Text(
                            "${recentFiles.size} files",
                            fontSize = 12.sp,
                            color = OnSurfaceVariant
                        )
                    }
                }
            }

            // ── Recent Files List ─────────────────────────────────────────
            if (recentFiles.isEmpty()) {
                item { EmptyState(onBrowse = { picker.launch(allMimes) }) }
            } else {
                items(recentFiles, key = { it.uri }) { file ->
                    FileCard(
                        file = file,
                        // Use local cached path — no URI permissions needed
                        onClick = { onOpenFile(file.cachedPath.ifEmpty { file.uri }) },
                        onDelete = { viewModel.removeFile(file.uri) }
                    )
                }
            }
        }

        // ── FAB ─────────────────────────────────────────────────────────
        FloatingActionButton(
            onClick = { picker.launch(allMimes) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
                .navigationBarsPadding(),
            containerColor = Primary,
            contentColor = OnPrimary,
            shape = RoundedCornerShape(16.dp),
            elevation = FloatingActionButtonDefaults.elevation(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(22.dp))
                Text("Open File", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ── Quick Action Card ─────────────────────────────────────────────────────────
@Composable
fun QuickActionCard(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "scale"
    )
    Card(
        onClick = onClick,
        modifier = Modifier
            .width(90.dp)
            .height(90.dp)
            .scale(scale),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, color.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(color.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(label, fontSize = 12.sp, color = OnSurface, fontWeight = FontWeight.Medium)
        }
    }
}

// ── File Card ─────────────────────────────────────────────────────────────────
@Composable
fun FileCard(file: RecentFile, onClick: () -> Unit, onDelete: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    val color = mimeToColor(file.mimeType)
    val icon = mimeToIcon(file.mimeType)
    val ext = mimeToExt(file.mimeType)

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, SurfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Icon Box
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(color.copy(alpha = 0.3f), color.copy(alpha = 0.1f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = ext, tint = color, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = color.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            ext,
                            fontSize = 10.sp,
                            color = color,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        formatSize(file.size),
                        fontSize = 11.sp,
                        color = OnSurfaceVariant
                    )
                }
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = OnSurfaceVariant)
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Open", color = OnBackground) },
                        leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Primary) },
                        onClick = { showMenu = false; onClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Remove", color = Error) },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = Error) },
                        onClick = { showMenu = false; onDelete() }
                    )
                }
            }
        }
    }
}

// ── Empty State ───────────────────────────────────────────────────────────────
@Composable
fun EmptyState(onBrowse: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(SurfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(60.dp)
            )
        }
        Spacer(Modifier.height(24.dp))
        Text("No Files Yet", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = OnBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            "Tap the button below to browse and open PDF, Word, Excel, PowerPoint, or text files.",
            fontSize = 14.sp,
            color = OnSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onBrowse,
            colors = ButtonDefaults.buttonColors(containerColor = Primary),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.FileOpen, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Browse Files", fontWeight = FontWeight.SemiBold)
        }
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────
fun mimeToColor(mime: String): Color = when {
    mime.contains("pdf") -> PdfRed
    mime.contains("word") || mime.contains("msword") -> DocBlue
    mime.contains("excel") || mime.contains("spreadsheet") -> XlsGreen
    mime.contains("powerpoint") || mime.contains("presentation") -> PptOrange
    mime.contains("text") -> TxtGray
    mime.contains("image") -> ImgPurple
    else -> Primary
}

fun mimeToIcon(mime: String): ImageVector = when {
    mime.contains("pdf") -> Icons.Rounded.PictureAsPdf
    mime.contains("word") || mime.contains("msword") -> Icons.Rounded.Description
    mime.contains("excel") || mime.contains("spreadsheet") -> Icons.Rounded.TableChart
    mime.contains("powerpoint") || mime.contains("presentation") -> Icons.Rounded.Slideshow
    mime.contains("text") -> Icons.Rounded.TextSnippet
    mime.contains("image") -> Icons.Rounded.Image
    else -> Icons.Rounded.InsertDriveFile
}

fun mimeToExt(mime: String): String = when {
    mime.contains("pdf") -> "PDF"
    mime.contains("msword") -> "DOC"
    mime.contains("wordprocessing") -> "DOCX"
    mime.contains("ms-excel") -> "XLS"
    mime.contains("spreadsheet") -> "XLSX"
    mime.contains("ms-powerpoint") -> "PPT"
    mime.contains("presentation") -> "PPTX"
    mime.contains("text") -> "TXT"
    mime.contains("jpeg") || mime.contains("jpg") -> "JPG"
    mime.contains("png") -> "PNG"
    else -> "FILE"
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    bytes < 1024 * 1024 * 1024 -> "${"%.1f".format(bytes / (1024.0 * 1024.0))} MB"
    else -> "${"%.2f".format(bytes / (1024.0 * 1024.0 * 1024.0))} GB"
}
