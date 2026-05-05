package com.example.omnidocpro

import android.graphics.RectF
import android.net.Uri

// ─────────────────────────────────────────────────────────────────
// Search Match — ek match ka poora data
// ─────────────────────────────────────────────────────────────────

/**
 * Ek single search match ka description.
 *
 * @param page          0-indexed page number
 * @param lineIndex     Page ke andar konsi line pe hai (0-indexed)
 * @param charOffset    Us line mein character position (0-indexed)
 * @param queryLength   Kitne characters match hue
 * @param bounds        Normalised [0..1] bounding box (line-height based approximation)
 *                      Left/Right = horizontal fraction of page width
 *                      Top/Bottom = vertical fraction of page height
 */
data class SearchMatch(
    val page       : Int,
    val lineIndex  : Int,
    val charOffset : Int,
    val queryLength: Int,
    val bounds     : RectF,
)

// ─────────────────────────────────────────────────────────────────
// Bookmark
// ─────────────────────────────────────────────────────────────────

data class Bookmark(
    val id        : String = java.util.UUID.randomUUID().toString(),
    val page      : Int,           // 0-indexed
    val label     : String,
    val createdAt : Long = System.currentTimeMillis(),
)

// ─────────────────────────────────────────────────────────────────
// Night Mode enum
// ─────────────────────────────────────────────────────────────────

enum class NightMode { OFF, SEPIA, DARK }

// ─────────────────────────────────────────────────────────────────
// MVI State
// ─────────────────────────────────────────────────────────────────

data class ViewerState(
    // File
    val file         : java.io.File? = null,
    val sourceUri    : String        = "",
    val currentPage  : Int           = 1,          // 1-indexed for display
    val totalPages   : Int           = 0,
    val isLoading    : Boolean       = false,
    val error        : String?       = null,

    // Text extracted per page (0-indexed key)
    val pdfTextPages : Map<Int, String> = emptyMap(),

    // Search
    val searchQuery       : String           = "",
    val searchResults     : List<SearchMatch> = emptyList(),
    val currentMatchIndex : Int              = -1,
    val isSearching       : Boolean          = false,

    // Features
    val bookmarks  : List<Bookmark> = emptyList(),
    val nightMode  : NightMode      = NightMode.OFF,
    val zoomLevel  : Float          = 1f,              // remembered zoom
    val showThumbs : Boolean        = false,           // thumbnail strip toggle
) {
    // Convenience: current match or null
    val currentMatch: SearchMatch?
        get() = searchResults.getOrNull(currentMatchIndex)

    // Matches on the currently visible page
    val currentPageMatches: List<SearchMatch>
        get() = searchResults.filter { it.page == currentPage - 1 }

    // How many matches are on pages OTHER than current
    val otherPageMatchCount: Int
        get() = searchResults.count { it.page != currentPage - 1 }
}

// ─────────────────────────────────────────────────────────────────
// MVI Intents
// ─────────────────────────────────────────────────────────────────

sealed class ViewerIntent {
    data class LoadFile(val uriString: String, val context: android.content.Context) : ViewerIntent()
    data class Search(val query: String)                      : ViewerIntent()
    object NextMatch                                          : ViewerIntent()
    object PrevMatch                                          : ViewerIntent()
    object ClearSearch                                        : ViewerIntent()
    data class PageChanged(val page: Int)                     : ViewerIntent()
    data class AddBookmark(val label: String)                 : ViewerIntent()
    data class RemoveBookmark(val id: String)                 : ViewerIntent()
    data class JumpToBookmark(val bookmark: Bookmark)         : ViewerIntent()
    data class SetNightMode(val mode: NightMode)              : ViewerIntent()
    data class ZoomChanged(val zoom: Float)                   : ViewerIntent()
    object ToggleThumbs                                       : ViewerIntent()
}
