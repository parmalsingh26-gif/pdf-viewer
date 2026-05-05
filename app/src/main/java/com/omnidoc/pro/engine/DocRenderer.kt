package com.omnidoc.pro.engine

import android.util.Log
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

// ─── Data Models ─────────────────────────────────────────────────────────────

data class DocxContent(val title: String, val paragraphs: List<DocParagraph>)

data class DocParagraph(
    val text: String,
    val style: DocParagraphStyle = DocParagraphStyle.BODY,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val textSize: Float = 14f,
    val alignment: TextAlign = TextAlign.LEFT,
    val isListItem: Boolean = false,
    val listLevel: Int = 0
)

enum class DocParagraphStyle { HEADING1, HEADING2, HEADING3, BODY, CODE }
enum class TextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

data class XlsxContent(val sheets: List<SheetData>, val activeSheetIndex: Int = 0)
data class SheetData(val name: String, val rows: List<List<CellData>>, val maxColumns: Int)
data class CellData(val value: String, val isBold: Boolean = false, val isHeader: Boolean = false)

data class PptxContent(val title: String, val slides: List<SlideData>)
data class SlideData(val slideNumber: Int, val title: String, val bullets: List<String>, val notes: String = "")

// ═══════════════════════════════════════════════════════════════════════════════
//  100% NATIVE DOCUMENT RENDERER
//
//  Uses ONLY Android built-in APIs:
//  • java.util.zip.ZipFile — reads DOCX/XLSX/PPTX (all are ZIP archives)
//  • android.util.Xml + XmlPullParser — parses Office XML inside the ZIP
//
//  NO Apache POI → NO class-not-found crashes → NO OOM from heavy libraries
//  Works on ALL Android versions (API 26+), ALL devices, forever.
// ═══════════════════════════════════════════════════════════════════════════════

object DocRenderer {

    private const val TAG = "DocRenderer"

    // ══════════════════════════════════════════════════════════════════════════
    //  DOCX — word/document.xml
    // ══════════════════════════════════════════════════════════════════════════

    fun renderDocx(file: File): DocxContent {
        return try {
            val zip = ZipFile(file)
            val result = try {
                val paragraphs = mutableListOf<DocParagraph>()

                // Parse main document body
                val docEntry = zip.getEntry("word/document.xml")
                if (docEntry != null) {
                    zip.getInputStream(docEntry).use { stream ->
                        parseDocxXml(stream, paragraphs)
                    }
                }

                // Parse headers/footers if present (for completeness)
                for (i in 1..3) {
                    val headerEntry = zip.getEntry("word/header$i.xml")
                    if (headerEntry != null) {
                        zip.getInputStream(headerEntry).use { stream ->
                            parseDocxXml(stream, paragraphs)
                        }
                    }
                }

                if (paragraphs.isEmpty()) {
                    paragraphs.add(DocParagraph("(Document appears to be empty)"))
                }

                DocxContent(file.nameWithoutExtension, paragraphs)
            } finally {
                try { zip.close() } catch (_: Exception) {}
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "DOCX error", e)
            DocxContent("Error", listOf(DocParagraph("Cannot open file: ${e.message}")))
        }
    }

    private fun parseDocxXml(stream: InputStream, paragraphs: MutableList<DocParagraph>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inParagraph = false
        var inRun = false
        var inText = false
        var inTable = false
        var inTableCell = false
        var paragraphText = StringBuilder()
        var cellTexts = mutableListOf<String>()
        var currentCellText = StringBuilder()
        var isBold = false
        var isItalic = false
        var styleName = ""
        var alignment = TextAlign.LEFT
        var isListItem = false

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfterLast(':') ?: ""

            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (tag) {
                    "p" -> {
                        inParagraph = true
                        paragraphText = StringBuilder()
                        isBold = false; isItalic = false
                        styleName = ""; alignment = TextAlign.LEFT; isListItem = false
                    }
                    "r" -> inRun = true
                    "t" -> inText = true
                    "b" -> if (inRun || inParagraph) isBold = true
                    "i" -> if (inRun || inParagraph) isItalic = true
                    "pStyle" -> {
                        val v = parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val") ?: ""
                        styleName = v.uppercase()
                    }
                    "jc" -> {
                        val v = (parser.getAttributeValue(null, "w:val")
                            ?: parser.getAttributeValue(null, "val") ?: "").lowercase()
                        alignment = when (v) {
                            "center" -> TextAlign.CENTER
                            "right", "end" -> TextAlign.RIGHT
                            "both", "justify" -> TextAlign.JUSTIFY
                            else -> TextAlign.LEFT
                        }
                    }
                    "numPr", "numId" -> isListItem = true
                    "tbl" -> { inTable = true; cellTexts = mutableListOf() }
                    "tc" -> { inTableCell = true; currentCellText = StringBuilder() }
                    "tab" -> if (inRun) paragraphText.append("\t")
                    "br" -> if (inRun) paragraphText.append("\n")
                }
                XmlPullParser.TEXT -> {
                    if (inText && inRun) {
                        val txt = parser.text ?: ""
                        if (inTableCell) currentCellText.append(txt)
                        else paragraphText.append(txt)
                    }
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inText = false
                    "r" -> inRun = false
                    "p" -> {
                        if (inTableCell) {
                            // Don't emit paragraph, accumulate in cell
                        } else if (inParagraph) {
                            val text = paragraphText.toString()
                            val style = when {
                                styleName.contains("HEADING1") || styleName.contains("TITLE") -> DocParagraphStyle.HEADING1
                                styleName.contains("HEADING2") || styleName.contains("SUBTITLE") -> DocParagraphStyle.HEADING2
                                styleName.contains("HEADING3") -> DocParagraphStyle.HEADING3
                                styleName.contains("CODE") || styleName.contains("LISTING") -> DocParagraphStyle.CODE
                                else -> DocParagraphStyle.BODY
                            }
                            val fontSize = when (style) {
                                DocParagraphStyle.HEADING1 -> 24f
                                DocParagraphStyle.HEADING2 -> 20f
                                DocParagraphStyle.HEADING3 -> 17f
                                DocParagraphStyle.CODE -> 13f
                                else -> 14f
                            }
                            paragraphs.add(DocParagraph(
                                text = text, style = style,
                                isBold = isBold || style in listOf(DocParagraphStyle.HEADING1, DocParagraphStyle.HEADING2),
                                isItalic = isItalic, textSize = fontSize,
                                alignment = alignment, isListItem = isListItem
                            ))
                        }
                        inParagraph = false
                    }
                    "tc" -> {
                        cellTexts.add(currentCellText.toString().trim())
                        inTableCell = false
                    }
                    "tr" -> {
                        if (cellTexts.isNotEmpty()) {
                            val rowText = cellTexts.joinToString("  │  ")
                            paragraphs.add(DocParagraph(rowText, isBold = paragraphs.none { it.text.contains("│") }))
                        }
                        cellTexts = mutableListOf()
                    }
                    "tbl" -> {
                        inTable = false
                        paragraphs.add(DocParagraph(""))
                    }
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  XLSX — xl/worksheets/sheet*.xml + xl/sharedStrings.xml
    // ══════════════════════════════════════════════════════════════════════════

    fun renderXlsx(file: File): XlsxContent {
        return try {
            val zip = ZipFile(file)
            val result = try {
                // 1. Read shared strings
                val sharedStrings = mutableListOf<String>()
                val ssEntry = zip.getEntry("xl/sharedStrings.xml")
                if (ssEntry != null) {
                    zip.getInputStream(ssEntry).use { parseSharedStrings(it, sharedStrings) }
                }

                // 2. Read workbook.xml to get sheet names
                val sheetNames = mutableListOf<String>()
                val wbEntry = zip.getEntry("xl/workbook.xml")
                if (wbEntry != null) {
                    zip.getInputStream(wbEntry).use { parseWorkbookSheetNames(it, sheetNames) }
                }

                // 3. Read each sheet
                val sheets = mutableListOf<SheetData>()
                for (i in 1..20) {
                    val sheetEntry = zip.getEntry("xl/worksheets/sheet$i.xml") ?: break
                    val rows = mutableListOf<List<CellData>>()
                    var maxCols = 0
                    zip.getInputStream(sheetEntry).use { stream ->
                        parseSheetXml(stream, sharedStrings, rows)
                    }
                    for (row in rows) maxCols = maxOf(maxCols, row.size)
                    val name = sheetNames.getOrNull(i - 1) ?: "Sheet $i"
                    sheets.add(SheetData(name, rows, maxCols))
                }

                if (sheets.isEmpty()) {
                    sheets.add(SheetData("Sheet 1", listOf(listOf(CellData("Empty spreadsheet"))), 1))
                }

                XlsxContent(sheets, 0)
            } finally {
                try { zip.close() } catch (_: Exception) {}
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "XLSX error", e)
            XlsxContent(listOf(SheetData("Error", listOf(listOf(CellData("Cannot open: ${e.message}"))), 1)))
        }
    }

    private fun parseSharedStrings(stream: InputStream, strings: MutableList<String>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inSi = false
        var inT = false
        var current = StringBuilder()

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfterLast(':') ?: ""
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (tag) {
                    "si" -> { inSi = true; current = StringBuilder() }
                    "t" -> inT = true
                }
                XmlPullParser.TEXT -> {
                    if (inSi && inT) current.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inT = false
                    "si" -> { strings.add(current.toString()); inSi = false }
                }
            }
            // Safety limit: max 100K shared strings
            if (strings.size > 100_000) break
        }
    }

    private fun parseWorkbookSheetNames(stream: InputStream, names: MutableList<String>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType == XmlPullParser.START_TAG) {
                val tag = parser.name?.substringAfterLast(':') ?: ""
                if (tag == "sheet") {
                    val name = parser.getAttributeValue(null, "name") ?: "Sheet ${names.size + 1}"
                    names.add(name)
                }
            }
        }
    }

    private fun parseSheetXml(stream: InputStream, sharedStrings: List<String>, rows: MutableList<List<CellData>>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inRow = false
        var inCell = false
        var inValue = false
        var cellType = "" // "s" = shared string, "n" = number, "" = inline
        var cellValue = StringBuilder()
        var currentRow = mutableListOf<CellData>()
        var rowNum = 0

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfterLast(':') ?: ""
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        inRow = true
                        currentRow = mutableListOf()
                        rowNum++
                    }
                    "c" -> {
                        inCell = true
                        cellType = parser.getAttributeValue(null, "t") ?: ""
                        cellValue = StringBuilder()
                    }
                    "v", "t" -> if (inCell) inValue = true
                    "is" -> {} // inline string container
                }
                XmlPullParser.TEXT -> {
                    if (inValue && inCell) cellValue.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "v", "t" -> inValue = false
                    "c" -> {
                        val raw = cellValue.toString().trim()
                        val display = when (cellType) {
                            "s" -> {
                                // Shared string index
                                val idx = raw.toIntOrNull()
                                if (idx != null && idx < sharedStrings.size) sharedStrings[idx] else raw
                            }
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> {
                                // Number — format nicely
                                val d = raw.toDoubleOrNull()
                                if (d != null && d == d.toLong().toDouble()) d.toLong().toString()
                                else raw
                            }
                        }
                        currentRow.add(CellData(display, isHeader = rowNum == 1))
                        inCell = false
                    }
                    "row" -> {
                        if (currentRow.any { it.value.isNotEmpty() }) {
                            rows.add(currentRow.toList())
                        }
                        inRow = false
                    }
                }
            }
            // Safety: max 2000 rows
            if (rows.size > 2000) break
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  PPTX — ppt/slides/slide*.xml
    // ══════════════════════════════════════════════════════════════════════════

    fun renderPptx(file: File): PptxContent {
        return try {
            val zip = ZipFile(file)
            val result = try {
                val slides = mutableListOf<SlideData>()

                for (i in 1..200) {
                    val slideEntry = zip.getEntry("ppt/slides/slide$i.xml") ?: break
                    val texts = mutableListOf<String>()
                    zip.getInputStream(slideEntry).use { stream ->
                        parsePptxSlide(stream, texts)
                    }

                    // Read notes if available
                    var notes = ""
                    val notesEntry = zip.getEntry("ppt/notesSlides/notesSlide$i.xml")
                    if (notesEntry != null) {
                        val noteTexts = mutableListOf<String>()
                        zip.getInputStream(notesEntry).use { parsePptxSlide(it, noteTexts) }
                        notes = noteTexts.drop(1).joinToString(" ").take(500) // skip slide number
                    }

                    val title = texts.firstOrNull()?.take(100) ?: "Slide $i"
                    val bullets = if (texts.size > 1) texts.drop(1).distinct().take(30) else emptyList()
                    slides.add(SlideData(i, title, bullets, notes))
                }

                if (slides.isEmpty()) {
                    slides.add(SlideData(1, "Empty Presentation", listOf("No slides found")))
                }

                PptxContent(file.nameWithoutExtension, slides)
            } finally {
                try { zip.close() } catch (_: Exception) {}
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "PPTX error", e)
            PptxContent("Error", listOf(SlideData(1, "Error", listOf("Cannot open: ${e.message}"))))
        }
    }

    private fun parsePptxSlide(stream: InputStream, texts: MutableList<String>) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(stream, "UTF-8")

        var inParagraph = false
        var inText = false
        var paragraphText = StringBuilder()

        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfterLast(':') ?: ""
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (tag) {
                    "p" -> { inParagraph = true; paragraphText = StringBuilder() }
                    "t" -> inText = true
                    "br" -> if (inParagraph) paragraphText.append(" ")
                }
                XmlPullParser.TEXT -> {
                    if (inText && inParagraph) paragraphText.append(parser.text ?: "")
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "t" -> inText = false
                    "p" -> {
                        val txt = paragraphText.toString().trim()
                        if (txt.isNotEmpty()) texts.add(txt)
                        inParagraph = false
                    }
                }
            }
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  LEGACY FORMATS — Best-effort text extraction
    // ══════════════════════════════════════════════════════════════════════════

    fun renderDoc(file: File): DocxContent {
        return try {
            // DOC is a binary OLE2 format. Extract printable ASCII text.
            val maxRead = (5L * 1024 * 1024).coerceAtMost(file.length()).toInt()
            val bytes = ByteArray(maxRead)
            file.inputStream().use { it.read(bytes, 0, maxRead) }
            val sb = StringBuilder()
            for (b in bytes) {
                val c = b.toInt().and(0xFF)
                if (c in 32..126 || c == 10 || c == 13 || c == 9) sb.append(c.toChar())
                else if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ')
            }
            val text = sb.toString()
                .replace(Regex("[ \t]{4,}"), "\n")
                .replace(Regex("\n{3,}"), "\n\n")
            val paras = text.lines().filter { it.isNotBlank() }.take(3000).map { DocParagraph(it.trim()) }
            DocxContent(file.nameWithoutExtension, if (paras.isEmpty()) listOf(DocParagraph("Document is empty or contains only images.")) else paras)
        } catch (e: Exception) {
            DocxContent("Error", listOf(DocParagraph("Cannot read .doc: ${e.message}")))
        }
    }

    fun renderXls(file: File): XlsxContent {
        return XlsxContent(listOf(SheetData("Info",
            listOf(listOf(CellData("Legacy .xls format. Please convert to .xlsx for best results."))), 1)))
    }

    fun renderPpt(file: File): PptxContent {
        return PptxContent(file.nameWithoutExtension,
            listOf(SlideData(1, "Legacy PPT", listOf("Legacy .ppt format. Please convert to .pptx for best results."))))
    }

    // ══════════════════════════════════════════════════════════════════════════
    //  SAVE FUNCTIONS — Write edits back to Office files
    // ══════════════════════════════════════════════════════════════════════════

    /** Save edited DOCX: copies all ZIP entries, replaces word/document.xml */
    fun saveDocx(sourceFile: File, paragraphs: List<DocParagraph>, outputFile: File): Boolean {
        return try {
            val zip = ZipFile(sourceFile)
            val zos = java.util.zip.ZipOutputStream(outputFile.outputStream().buffered())
            try {
                // Copy all entries EXCEPT word/document.xml
                for (entry in zip.entries()) {
                    if (entry.name == "word/document.xml") continue
                    val newEntry = java.util.zip.ZipEntry(entry.name)
                    zos.putNextEntry(newEntry)
                    zip.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
                // Write new document.xml
                val docXml = buildDocxXml(paragraphs)
                val docEntry = java.util.zip.ZipEntry("word/document.xml")
                zos.putNextEntry(docEntry)
                zos.write(docXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            } finally {
                zos.close()
                zip.close()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Save DOCX error", e)
            false
        }
    }

    private fun buildDocxXml(paragraphs: List<DocParagraph>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """)
        sb.append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("<w:body>")
        for (p in paragraphs) {
            sb.append("<w:p>")
            // Paragraph properties
            sb.append("<w:pPr>")
            when (p.style) {
                DocParagraphStyle.HEADING1 -> sb.append("""<w:pStyle w:val="Heading1"/>""")
                DocParagraphStyle.HEADING2 -> sb.append("""<w:pStyle w:val="Heading2"/>""")
                DocParagraphStyle.HEADING3 -> sb.append("""<w:pStyle w:val="Heading3"/>""")
                else -> {}
            }
            when (p.alignment) {
                TextAlign.CENTER -> sb.append("""<w:jc w:val="center"/>""")
                TextAlign.RIGHT -> sb.append("""<w:jc w:val="right"/>""")
                TextAlign.JUSTIFY -> sb.append("""<w:jc w:val="both"/>""")
                else -> {}
            }
            sb.append("</w:pPr>")
            // Run
            sb.append("<w:r>")
            if (p.isBold || p.isItalic) {
                sb.append("<w:rPr>")
                if (p.isBold) sb.append("<w:b/>")
                if (p.isItalic) sb.append("<w:i/>")
                sb.append("</w:rPr>")
            }
            sb.append("<w:t xml:space=\"preserve\">")
            sb.append(escapeXml(p.text))
            sb.append("</w:t></w:r></w:p>")
        }
        sb.append("</w:body></w:document>")
        return sb.toString()
    }

    /** Save edited XLSX: copies all ZIP entries, replaces sheet XML */
    fun saveXlsx(sourceFile: File, sheets: List<SheetData>, outputFile: File): Boolean {
        return try {
            val zip = ZipFile(sourceFile)
            val zos = java.util.zip.ZipOutputStream(outputFile.outputStream().buffered())
            try {
                val sheetPaths = (1..sheets.size).map { "xl/worksheets/sheet$it.xml" }.toSet()
                for (entry in zip.entries()) {
                    if (entry.name in sheetPaths || entry.name == "xl/sharedStrings.xml") continue
                    val newEntry = java.util.zip.ZipEntry(entry.name)
                    zos.putNextEntry(newEntry)
                    zip.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
                // Collect all unique strings
                val allStrings = mutableListOf<String>()
                val stringIndex = mutableMapOf<String, Int>()
                for (sheet in sheets) {
                    for (row in sheet.rows) {
                        for (cell in row) {
                            if (cell.value.isNotEmpty() && cell.value.toDoubleOrNull() == null) {
                                if (cell.value !in stringIndex) {
                                    stringIndex[cell.value] = allStrings.size
                                    allStrings.add(cell.value)
                                }
                            }
                        }
                    }
                }
                // Write sharedStrings.xml
                val ssXml = buildSharedStringsXml(allStrings)
                zos.putNextEntry(java.util.zip.ZipEntry("xl/sharedStrings.xml"))
                zos.write(ssXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                // Write each sheet
                for ((i, sheet) in sheets.withIndex()) {
                    val sheetXml = buildSheetXml(sheet, stringIndex)
                    zos.putNextEntry(java.util.zip.ZipEntry("xl/worksheets/sheet${i + 1}.xml"))
                    zos.write(sheetXml.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            } finally {
                zos.close(); zip.close()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Save XLSX error", e)
            false
        }
    }

    private fun buildSharedStringsXml(strings: List<String>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">""")
        for (s in strings) { sb.append("<si><t>").append(escapeXml(s)).append("</t></si>") }
        sb.append("</sst>")
        return sb.toString()
    }

    private fun buildSheetXml(sheet: SheetData, stringIndex: Map<String, Int>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<sheetData>")
        for ((ri, row) in sheet.rows.withIndex()) {
            sb.append("""<row r="${ri + 1}">""")
            for ((ci, cell) in row.withIndex()) {
                val colLetter = ('A' + ci.coerceAtMost(25))
                val ref = "$colLetter${ri + 1}"
                val num = cell.value.toDoubleOrNull()
                if (num != null) {
                    sb.append("""<c r="$ref"><v>$num</v></c>""")
                } else {
                    val idx = stringIndex[cell.value]
                    if (idx != null) sb.append("""<c r="$ref" t="s"><v>$idx</v></c>""")
                    else sb.append("""<c r="$ref" t="inlineStr"><is><t>${escapeXml(cell.value)}</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    /** Save edited PPTX */
    fun savePptx(sourceFile: File, slides: List<SlideData>, outputFile: File): Boolean {
        return try {
            val zip = ZipFile(sourceFile)
            val zos = java.util.zip.ZipOutputStream(outputFile.outputStream().buffered())
            try {
                val slidePaths = (1..slides.size).map { "ppt/slides/slide$it.xml" }.toSet()
                for (entry in zip.entries()) {
                    if (entry.name in slidePaths) continue
                    val newEntry = java.util.zip.ZipEntry(entry.name)
                    zos.putNextEntry(newEntry)
                    zip.getInputStream(entry).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
                for ((i, slide) in slides.withIndex()) {
                    val slideXml = buildSlideXml(slide)
                    zos.putNextEntry(java.util.zip.ZipEntry("ppt/slides/slide${i + 1}.xml"))
                    zos.write(slideXml.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            } finally {
                zos.close(); zip.close()
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Save PPTX error", e)
            false
        }
    }

    private fun buildSlideXml(slide: SlideData): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """)
        sb.append("""xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" """)
        sb.append("""xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("<p:cSld><p:spTree>")
        sb.append("""<p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""")
        sb.append("<p:grpSpPr/>")
        // Title shape
        sb.append("""<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr>""")
        sb.append("<p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/>")
        sb.append("<a:p><a:r><a:t>${escapeXml(slide.title)}</a:t></a:r></a:p>")
        sb.append("</p:txBody></p:sp>")
        // Content shape
        sb.append("""<p:sp><p:nvSpPr><p:cNvPr id="3" name="Content"/><p:cNvSpPr><a:spLocks noGrp="1"/></p:cNvSpPr><p:nvPr><p:ph idx="1"/></p:nvPr></p:nvSpPr>""")
        sb.append("<p:spPr/><p:txBody><a:bodyPr/><a:lstStyle/>")
        for (bullet in slide.bullets) {
            sb.append("<a:p><a:r><a:t>${escapeXml(bullet)}</a:t></a:r></a:p>")
        }
        if (slide.bullets.isEmpty()) sb.append("<a:p><a:endParaRPr/></a:p>")
        sb.append("</p:txBody></p:sp>")
        sb.append("</p:spTree></p:cSld></p:sld>")
        return sb.toString()
    }

    private fun escapeXml(text: String): String {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&apos;")
    }
}

