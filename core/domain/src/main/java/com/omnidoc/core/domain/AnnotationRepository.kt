package com.omnidoc.core.domain

import kotlinx.coroutines.flow.Flow

interface AnnotationRepository {
    fun observeInkStrokes(documentId: String, page: Int): Flow<List<InkStrokeRecord>>
    suspend fun insertInkStroke(stroke: InkStrokeRecord)
}

data class InkStrokeRecord(
    val id: String,
    val documentId: String,
    val page: Int,
    val colorArgb: Long,
    val strokeWidth: Float,
    val pointsJson: String
)
