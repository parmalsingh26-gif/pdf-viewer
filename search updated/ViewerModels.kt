package com.example.omnidocpro

import android.graphics.RectF
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition

/**
 * ─────────────────────────────────────────────────────────────────────────────
 * PdfTextExtractor
 *
 * PDFBox ka TextPosition use karta hai — har character ki EXACT x, y, width,
 * height milti hai PDF coordinate space mein.
 *
 * Kyun zaroori hai:
 *   - getText() sirf plain text deta hai, positions nahi
 *   - Agar positions nahi hain toh highlight galat jagah jaata hai
 *   - PDF coordinate origin BOTTOM-LEFT hota hai, Android ka TOP-LEFT
 *     isliye y-flip karna padta hai: screenY = pageHeight - pdfY
 * ─────────────────────────────────────────────────────────────────────────────
 */
class PdfTextExtractor : PDFTextStripper() {

    // Ek page ke saare characters aur unki positions
    data class CharBox(
        val char   : String,
        val x      : Float,   // PDF left edge (points)
        val y      : Float,   // PDF bottom edge (points) ← PDF origin
        val width  : Float,
        val height : Float,
        val pageW  : Float,   // page ki total width (points)
        val pageH  : Float,   // page ki total height (points)
    ) {
        /**
         * Android/Canvas ke liye normalised RectF [0..1].
         * Y-axis flip hota hai: PDF bottom-left → Android top-left
         */
        fun toNormRect(): RectF = RectF(
            x / pageW,
            1f - (y + height) / pageH,   // flip Y
            (x + width) / pageW,
            1f - y / pageH               // flip Y
        )
    }

    // Current page ka data
    private val _chars = mutableListOf<CharBox>()
    val chars: List<CharBox> get() = _chars.toList()

    private var _pageWidth  = 1f
    private var _pageHeight = 1f

    fun setPageDimensions(w: Float, h: Float) {
        _pageWidth  = w
        _pageHeight = h
    }

    fun clearChars() { _chars.clear() }

    /**
     * PDFBox yahan har character ke liye callback karta hai.
     * TextPosition mein exact x, y, width, height hota hai PDF space mein.
     */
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

// ─────────────────────────────────────────────────────────────────────────────
// PageTextData — ek page ka extracted data
// ─────────────────────────────────────────────────────────────────────────────

data class PageTextData(
    val plainText : String,                          // searching ke liye
    val charBoxes : List<PdfTextExtractor.CharBox>,  // highlighting ke liye
)

// ─────────────────────────────────────────────────────────────────────────────
// SearchMatch — ek match ka poora description
// ─────────────────────────────────────────────────────────────────────────────

/**
 * @param page       0-indexed page number
 * @param bounds     Normalised [0..1] RectF in Android coordinate space
 *                   (Y=0 at top, Y=1 at bottom)
 *                   This is the UNION of all character boxes for the match.
 * @param snippet    Surrounding text for display (optional)
 */
data class SearchMatch(
    val page    : Int,
    val bounds  : RectF,
    val snippet : String = "",
)

// ─────────────────────────────────────────────────────────────────────────────
// Bookmark
// ─────────────────────────────────────────────────────────────────────────────

data class Bookmark(
    val id        : String = java.util.UUID.randomUUID().toString(),
    val page      : Int,
    val label     : String,
    val createdAt : Long = System.currentTimeMillis(),
)

// ─────────────────────────────────────────────────────────────────────────────
// NightMode
// ─────────────────────────────────────────────────────────────────────────────

enum class NightMode { OFF, SEPIA, DARK }

// ─────────────────────────────────────────────────────────────────────────────
// ViewerState
// ─────────────────────────────────────────────────────────────────────────────

data class ViewerState(
    val file              : java.io.File? = null,
    val sourceUri         : String        = "",
    val currentPage       : Int           = 1,      // 1-indexed
    val totalPages        : Int           = 0,
    val isLoading         : Boolean       = false,
    val error             : String?       = null,
    val extractionProgress: Float         = 0f,     // 0..1 extraction progress

    // Text data per page (0-indexed key)
    val pageTextData      : Map<Int, PageTextData> = emptyMap(),

    // Search
    val searchQuery       : String            = "",
    val searchResults     : List<SearchMatch>  = emptyList(),
    val currentMatchIndex : Int               = -1,
    val isSearching       : Boolean           = false,

    // Features
    val bookmarks  : List<Bookmark> = emptyList(),
    val nightMode  : NightMode      = NightMode.OFF,
    val zoomLevel  : Float          = 1f,
    val showThumbs : Boolean        = false,
) {
    val currentMatch: SearchMatch?
        get() = searchResults.getOrNull(currentMatchIndex)

    val currentPageMatches: List<SearchMatch>
        get() = searchResults.filter { it.page == currentPage - 1 }

    val otherPageMatchCount: Int
        get() = searchResults.count { it.page != currentPage - 1 }

    val isCurrentPageBookmarked: Boolean
        get() = bookmarks.any { it.page == currentPage - 1 }

    val isExtractionComplete: Boolean
        get() = totalPages > 0 && pageTextData.size >= totalPages
}

// ─────────────────────────────────────────────────────────────────────────────
// ViewerIntent
// ─────────────────────────────────────────────────────────────────────────────

sealed class ViewerIntent {
    data class LoadFile      (val uriString: String, val context: android.content.Context) : ViewerIntent()
    data class Search        (val query: String)        : ViewerIntent()
    object NextMatch                                    : ViewerIntent()
    object PrevMatch                                    : ViewerIntent()
    object ClearSearch                                  : ViewerIntent()
    data class PageChanged   (val page: Int)            : ViewerIntent()
    data class AddBookmark   (val label: String)        : ViewerIntent()
    data class RemoveBookmark(val id: String)           : ViewerIntent()
    data class JumpToBookmark(val bookmark: Bookmark)  : ViewerIntent()
    data class SetNightMode  (val mode: NightMode)     : ViewerIntent()
    data class ZoomChanged   (val zoom: Float)          : ViewerIntent()
    object ToggleThumbs                                 : ViewerIntent()
}
