package com.omnidoc.pro.ui.viewer

import android.graphics.RectF
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition

class PdfTextExtractor : PDFTextStripper() {

    data class CharBox(
        val char   : String,
        val x      : Float,   // PDF left edge (points)
        val y      : Float,   // PDF bottom edge (points) ← PDF origin
        val width  : Float,
        val height : Float,
        val pageW  : Float,   // page ki total width (points)
        val pageH  : Float,   // page ki total height (points)
    ) {
        fun toNormRect(): RectF = RectF(
            x / pageW,
            1f - (y + height) / pageH,   // flip Y
            (x + width) / pageW,
            1f - y / pageH               // flip Y
        )
    }

    private val _chars = mutableListOf<CharBox>()
    val chars: List<CharBox> get() = _chars.toList()

    private var _pageWidth  = 1f
    private var _pageHeight = 1f

    fun setPageDimensions(w: Float, h: Float) {
        _pageWidth  = w
        _pageHeight = h
    }

    fun clearChars() { _chars.clear() }

    override fun writeString(text: String, textPositions: List<TextPosition>) {
        textPositions.forEach { tp ->
            if (tp.unicode?.isNotBlank() == true) {
                _chars.add(
                    CharBox(
                        char   = tp.unicode,
                        x      = tp.xDirAdj,
                        y      = tp.yDirAdj,
                        width  = tp.widthDirAdj,
                        height = tp.heightDir,
                        pageW  = _pageWidth,
                        pageH  = _pageHeight,
                    )
                )
            }
        }
    }
}

data class PageTextData(
    val plainText : String,
    val charBoxes : List<PdfTextExtractor.CharBox>,
)
