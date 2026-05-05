package com.omnidoc.feature.annotation

import androidx.compose.ui.geometry.Offset

enum class AnnotationTool {
    Highlight, Underline, StrikeThrough, StickyNote, Pen, Voice, Stamp, Text
}

data class AnnotationStyle(
    val colorArgb: Long,
    val strokeWidth: Float = 2f
)

data class InkStroke(
    val id: String,
    val points: List<Offset>,
    val style: AnnotationStyle
)
