package com.omnidoc.pro.ui.viewer

import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.omnidoc.pro.engine.*
import com.omnidoc.pro.ui.theme.*

@Composable
fun DocxViewer(content: DocxContent, query: String, night: Boolean, editMode: Boolean, editedList: MutableList<DocParagraph>?, vm: ViewerViewModel) {
    val bg = if (night) Color(0xFF111111) else Color(0xFFF0F0F0)
    val cardBg = if (night) Color(0xFF1C1C2E) else Color.White
    val fg = if (night) Color(0xFFE0E0E0) else Color(0xFF212121)
    val borderColor = if (night) Color(0xFF2A2A45) else Color(0xFFDDDDDD)
    val items = editedList ?: content.paragraphs
    var editIdx by remember { mutableIntStateOf(-1) }
    var editText by remember { mutableStateOf("") }
    var addIdx by remember { mutableIntStateOf(-1) }
    var addText by remember { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize().background(bg).padding(top = 56.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        item {
            // Paper-like card container
            Surface(color = cardBg, shape = RoundedCornerShape(8.dp), shadowElevation = if (night) 0.dp else 2.dp,
                border = BorderStroke(0.5.dp, borderColor), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
                    if (content.title.isNotBlank()) {
                        Text(content.title, color = if (night) Color(0xFF90CAF9) else Color(0xFF1565C0), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 28.sp)
                        HorizontalDivider(color = if (night) Primary.copy(0.3f) else Color(0xFFBBDEFB), modifier = Modifier.padding(vertical = 12.dp))
                    }
                }
            }
        }
        item {
            Surface(color = cardBg, shape = RoundedCornerShape(8.dp), shadowElevation = if (night) 0.dp else 2.dp,
                border = BorderStroke(0.5.dp, borderColor), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    items.forEachIndexed { i, para ->
                        if (para.text.isBlank() && !editMode) { Spacer(Modifier.height(8.dp)); return@forEachIndexed }
                        val match = query.isNotBlank() && para.text.contains(query, true)
                        val color = when (para.style) {
                            DocParagraphStyle.HEADING1 -> if (night) Color(0xFF90CAF9) else Color(0xFF1565C0)
                            DocParagraphStyle.HEADING2 -> if (night) Color(0xFFCE93D8) else Color(0xFF6A1B9A)
                            DocParagraphStyle.HEADING3 -> if (night) Color(0xFFA5D6A7) else Color(0xFF2E7D32)
                            DocParagraphStyle.CODE -> if (night) Color(0xFFFFCC80) else Color(0xFFE65100)
                            else -> fg
                        }
                        val fs = when (para.style) { DocParagraphStyle.HEADING1->22.sp; DocParagraphStyle.HEADING2->18.sp; DocParagraphStyle.HEADING3->16.sp; DocParagraphStyle.CODE->13.sp; else->14.sp }
                        val fw = if (para.isBold || para.style in listOf(DocParagraphStyle.HEADING1, DocParagraphStyle.HEADING2)) FontWeight.Bold else FontWeight.Normal

                        if (editMode && editIdx == i) {
                            OutlinedTextField(value = editText, onValueChange = { editText = it }, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, unfocusedBorderColor = borderColor, focusedTextColor = fg, unfocusedTextColor = fg),
                                trailingIcon = { Row {
                                    IconButton(onClick = { vm.editDocxParagraph(i, editText); editIdx = -1 }) { Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CAF50)) }
                                    IconButton(onClick = { editIdx = -1 }) { Icon(Icons.Rounded.Close, null, tint = Error) }
                                }})
                        } else {
                            Box(Modifier.fillMaxWidth().background(if (match) Primary.copy(0.12f) else Color.Transparent, RoundedCornerShape(4.dp))
                                .then(if (editMode) Modifier.clickable { editIdx = i; editText = para.text } else Modifier).padding(vertical = 3.dp, horizontal = 2.dp)) {
                                Row(verticalAlignment = Alignment.Top) {
                                    if (para.isListItem) { Text("•  ", color = color, fontSize = fs, modifier = Modifier.padding(top = 1.dp)) }
                                    Text(para.text, fontSize = fs, fontWeight = fw, color = color, lineHeight = (fs.value * 1.6).sp,
                                        fontFamily = if (para.style == DocParagraphStyle.CODE) FontFamily.Monospace else FontFamily.Default,
                                        modifier = Modifier.weight(1f))
                                    if (editMode) {
                                        IconButton(onClick = { addIdx = i; addText = "" }, Modifier.size(24.dp)) { Icon(Icons.Rounded.Add, null, tint = Primary, modifier = Modifier.size(16.dp)) }
                                        IconButton(onClick = { vm.deleteDocxParagraph(i) }, Modifier.size(24.dp)) { Icon(Icons.Rounded.Delete, null, tint = Error, modifier = Modifier.size(16.dp)) }
                                    }
                                }
                            }
                        }
                        if (editMode && addIdx == i) {
                            OutlinedTextField(value = addText, onValueChange = { addText = it }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), placeholder = { Text("New paragraph...") },
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, focusedTextColor = fg, unfocusedTextColor = fg),
                                trailingIcon = { Row {
                                    IconButton(onClick = { vm.addDocxParagraph(i, addText); addIdx = -1 }) { Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CAF50)) }
                                    IconButton(onClick = { addIdx = -1 }) { Icon(Icons.Rounded.Close, null, tint = Error) }
                                }})
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }
}

@Composable
fun XlsxViewer(content: XlsxContent, sheet: Int, onSheet: (Int)->Unit, query: String, editMode: Boolean, editedData: MutableList<MutableList<MutableList<CellData>>>?, vm: ViewerViewModel) {
    val sheetData = content.sheets.getOrNull(sheet)
    val rows = editedData?.getOrNull(sheet) ?: sheetData?.rows
    var editCell by remember { mutableStateOf<Triple<Int,Int,String>?>(null) }
    val night = vm.state.collectAsStateWithLifecycle().value.isNightMode
    val bgColor = if (night) Background else LightBackground
    val cellBg = if (night) Color(0xFF1E1E35) else Color.White
    val cellBgAlt = if (night) Color(0xFF252545) else Color(0xFFF8F9FA)
    val headerBg = if (night) XlsHeaderGreen.copy(0.85f) else XlsHeaderGreen
    val borderColor = if (night) XlsGridBorderDark else XlsGridBorder
    val textColor = if (night) Color(0xFFE0E0E0) else Color(0xFF1A1A1A)
    val headerTextColor = Color.White
    val colHeaderBg = if (night) XlsColHeaderDark else XlsColHeader
    val rowNumBg = if (night) Color(0xFF222240) else Color(0xFFF0F0F0)
    val rowNumColor = if (night) Color(0xFF8888AA) else Color(0xFF666666)
    val colW = 110.dp; val rowNumW = 40.dp
    val maxCols = sheetData?.maxColumns ?: rows?.maxOfOrNull { it.size } ?: 0
    fun colLetter(i: Int): String { if (i < 26) return ('A' + i).toString(); return "${('A' + i/26 - 1)}${('A' + i%26)}" }

    Column(Modifier.fillMaxSize().padding(top = 56.dp).background(bgColor)) {
        // Green toolbar
        Surface(color = headerBg, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.TableChart, null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(sheetData?.name ?: "Sheet", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (editMode) { Surface(color = Color.White.copy(0.2f), shape = RoundedCornerShape(4.dp)) { Text(" EDIT ", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) } }
            }
        }
        // Sheet tabs
        if (content.sheets.size > 1) {
            Surface(color = if (night) Surface else Color(0xFFE0E0E0), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 2.dp)) {
                    content.sheets.forEachIndexed { i, s ->
                        val sel = i == sheet
                        Surface(color = if (sel) (if (night) CardSurface else Color.White) else Color.Transparent, shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp),
                            modifier = Modifier.padding(start = 4.dp).clickable { onSheet(i) }) {
                            Text(s.name, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, color = if (sel) (if (night) Color.White else XlsHeaderGreen) else (if (night) OnSurfaceVariant else Color(0xFF555555)),
                                maxLines = 1, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
                        }
                    }
                }
            }
        }
        // Formula bar
        Surface(color = if (night) XlsFormulaBarDark else XlsFormulaBar, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("fx", color = if (night) OnSurfaceVariant else Color(0xFF888888), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).background(if (night) SurfaceVariant else Color.White, RoundedCornerShape(4.dp)).border(0.5.dp, borderColor, RoundedCornerShape(4.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    val ec = editCell; if (ec != null) Text("${colLetter(ec.second)}${ec.first+1}: ${ec.third}", color = textColor, fontSize = 12.sp, maxLines = 1)
                    else Text("Select a cell", color = if (night) OnSurfaceVariant else Color(0xFFAAAAAA), fontSize = 12.sp)
                }
            }
        }
        if (rows != null && rows.isNotEmpty()) {
            val hScroll = rememberScrollState()
            val vScroll = rememberLazyListState()
            // Column headers row
            Row(Modifier.fillMaxWidth().background(colHeaderBg)) {
                Box(Modifier.width(rowNumW).background(colHeaderBg).border(0.5.dp, borderColor).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                    Text("▾", color = rowNumColor, fontSize = 10.sp)
                }
                Row(Modifier.horizontalScroll(hScroll)) {
                    for (c in 0 until maxCols) {
                        Box(Modifier.width(colW).background(colHeaderBg).border(0.5.dp, borderColor).padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                            Text(colLetter(c), color = rowNumColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            // Data rows
            LazyColumn(state = vScroll, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(rows) { ri, row ->
                    val isHeader = ri == 0
                    val rowBg = when { isHeader -> if (night) Color(0xFF1A3328) else Color(0xFFE8F5E9); ri % 2 == 0 -> cellBg; else -> cellBgAlt }
                    Row(Modifier.fillMaxWidth().background(rowBg)) {
                        Box(Modifier.width(rowNumW).background(rowNumBg).border(0.5.dp, borderColor).padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text("${ri+1}", color = rowNumColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                        Row(Modifier.horizontalScroll(hScroll)) {
                            for (ci in 0 until maxCols) {
                                val cell = row.getOrNull(ci)
                                val v = cell?.value ?: ""
                                val match = query.isNotBlank() && v.contains(query, true)
                                if (editMode && editCell?.first == ri && editCell?.second == ci) {
                                    BasicTextField(value = editCell!!.third, onValueChange = { editCell = Triple(ri, ci, it) },
                                        modifier = Modifier.width(colW).border(2.dp, XlsHeaderGreen).background(Color.White).padding(8.dp),
                                        textStyle = androidx.compose.ui.text.TextStyle(color = Color.Black, fontSize = 12.sp), singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(onDone = { vm.editXlsxCell(sheet, ri, ci, editCell!!.third); editCell = null }))
                                } else {
                                    Box(Modifier.width(colW).border(0.5.dp, borderColor).background(if (match) Color(0xFF217346).copy(0.12f) else Color.Transparent)
                                        .then(if (editMode) Modifier.clickable { editCell = Triple(ri, ci, v) } else Modifier).padding(horizontal = 8.dp, vertical = 8.dp)) {
                                        Text(v, fontSize = 12.sp, color = if (isHeader) (if (night) Color(0xFF81C784) else XlsHeaderGreen) else textColor,
                                            fontWeight = if (isHeader || cell?.isBold == true) FontWeight.Bold else FontWeight.Normal, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.TableChart, null, tint = if (night) OnSurfaceVariant else Color(0xFFBBBBBB), modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(8.dp)); Text("Empty spreadsheet", color = if (night) OnSurfaceVariant else Color(0xFF999999), fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
fun PptxViewer(content: PptxContent, idx: Int, onNext: ()->Unit, onPrev: ()->Unit, editMode: Boolean, editedSlides: MutableList<SlideData>?, vm: ViewerViewModel) {
    val slides = editedSlides ?: content.slides
    val slide = slides.getOrNull(idx)
    var editTitle by remember { mutableStateOf(false) }
    var titleText by remember { mutableStateOf("") }
    var editBulletIdx by remember { mutableIntStateOf(-1) }
    var bulletText by remember { mutableStateOf("") }

    Box(Modifier.fillMaxSize().background(Color(0xFF1A1A2E))) {
        if (slide != null) {
            Column(Modifier.fillMaxSize().padding(top = 64.dp, bottom = 80.dp).padding(horizontal = 24.dp), verticalArrangement = Arrangement.Center) {
                Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF16213E)), elevation = CardDefaults.cardElevation(8.dp),
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                        if (editMode && editTitle) {
                            OutlinedTextField(value = titleText, onValueChange = { titleText = it }, modifier = Modifier.fillMaxWidth(),
                                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                                trailingIcon = { IconButton(onClick = { vm.editSlideTitle(idx, titleText); editTitle = false }) { Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CAF50)) } })
                        } else {
                            Text(slide.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.then(if (editMode) Modifier.clickable { editTitle = true; titleText = slide.title } else Modifier))
                        }
                        Spacer(Modifier.height(16.dp)); HorizontalDivider(color = Primary.copy(0.5f)); Spacer(Modifier.height(16.dp))
                        slide.bullets.forEachIndexed { bi, bullet ->
                            if (editMode && editBulletIdx == bi) {
                                OutlinedTextField(value = bulletText, onValueChange = { bulletText = it }, modifier = Modifier.fillMaxWidth(),
                                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, focusedTextColor = Color(0xFFCCCCDD), unfocusedTextColor = Color(0xFFCCCCDD)),
                                    trailingIcon = { IconButton(onClick = { vm.editSlideBullet(idx, bi, bulletText); editBulletIdx = -1 }) { Icon(Icons.Rounded.Check, null, tint = Color(0xFF4CAF50)) } })
                            } else {
                                Row(Modifier.padding(vertical = 3.dp).then(if (editMode) Modifier.clickable { editBulletIdx = bi; bulletText = bullet } else Modifier)) {
                                    Text("▸ ", color = Primary, fontSize = 14.sp)
                                    Text(bullet, color = Color(0xFFCCCCDD), fontSize = 14.sp, lineHeight = 20.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
        Surface(color = Color.Black.copy(0.8f), modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
            Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onPrev, enabled = idx > 0, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = SurfaceVariant)) { Icon(Icons.Rounded.ChevronLeft, null) }
                Text("${idx+1} / ${slides.size}", color = Color.White, fontWeight = FontWeight.Bold)
                FilledTonalIconButton(onClick = onNext, enabled = idx < slides.size-1, colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = SurfaceVariant)) { Icon(Icons.Rounded.ChevronRight, null) }
            }
        }
    }
}

@Composable
fun TextViewer(text: String, query: String, night: Boolean) {
    val bg = if (night) Color(0xFF111111) else Color(0xFFFAFAFA)
    val fg = if (night) Color(0xFFEEEEEE) else Color(0xFF212121)
    Column(Modifier.fillMaxSize().padding(top = 56.dp).background(bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (query.isNotBlank()) { val c = text.lowercase().split(query.lowercase()).size - 1
            if (c > 0) Surface(color = Primary.copy(0.15f), shape = RoundedCornerShape(6.dp), modifier = Modifier.padding(bottom = 12.dp)) { Text("$c results", color = Primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(8.dp)) } }
        Text(text, color = fg, fontSize = 14.sp, lineHeight = 22.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable fun ImageViewer(uri: String) { Box(Modifier.fillMaxSize().background(Color.Black).padding(top = 56.dp), contentAlignment = Alignment.Center) { AsyncImage(model = Uri.parse(uri), null, modifier = Modifier.fillMaxSize()) } }

@Composable
fun LoadingView(progress: Float, name: String) {
    Box(Modifier.fillMaxSize().background(Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            CircularProgressIndicator(color = Primary, strokeWidth = 3.dp, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(20.dp)); Text("Opening...", color = OnBackground, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (name.isNotEmpty()) { Spacer(Modifier.height(4.dp)); Text(name, color = OnSurfaceVariant, fontSize = 12.sp, maxLines = 1) }
            if (progress in 0.01f..0.99f) { Spacer(Modifier.height(16.dp)); LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(0.7f), color = Primary) }
        }
    }
}

@Composable
fun ErrorView(error: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = Error, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp)); Text("Cannot Open File", color = OnBackground, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp)); Text(error, color = OnSurfaceVariant, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Primary)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null); Spacer(Modifier.width(8.dp)); Text("Go Back") }
        }
    }
}

@Composable
fun PageJumpDialog(current: Int, total: Int, onJump: (Int)->Unit, onDismiss: ()->Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = Surface,
        title = { Text("Go to Page", color = OnBackground, fontWeight = FontWeight.Bold) },
        text = { OutlinedTextField(value = text, onValueChange = { if (it.all(Char::isDigit) && it.length <= 6) text = it }, label = { Text("Page (1–$total)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, unfocusedBorderColor = SurfaceVariant, focusedTextColor = OnBackground, unfocusedTextColor = OnBackground)) },
        confirmButton = { TextButton(onClick = { onJump((text.toIntOrNull() ?: current).coerceIn(1, total)) }) { Text("Go", color = Primary, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = OnSurfaceVariant) } })
}
