package com.omnidoc.core.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ink_strokes")
data class InkStrokeEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val page: Int,
    val colorArgb: Long,
    val strokeWidth: Float,
    val pointsJson: String
)
