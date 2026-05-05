package com.omnidoc.core.data

import com.omnidoc.core.data.local.InkStrokeDao
import com.omnidoc.core.data.local.InkStrokeEntity
import com.omnidoc.core.domain.AnnotationRepository
import com.omnidoc.core.domain.InkStrokeRecord
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RoomAnnotationRepository @Inject constructor(
    private val dao: InkStrokeDao
) : AnnotationRepository {
    override fun observeInkStrokes(documentId: String, page: Int): Flow<List<InkStrokeRecord>> =
        dao.observeByPage(documentId, page).map { entities ->
            entities.map { it.toRecord() }
        }

    override suspend fun insertInkStroke(stroke: InkStrokeRecord) {
        dao.insert(stroke.toEntity())
    }
}

private fun InkStrokeEntity.toRecord() = InkStrokeRecord(
    id = id,
    documentId = documentId,
    page = page,
    colorArgb = colorArgb,
    strokeWidth = strokeWidth,
    pointsJson = pointsJson
)

private fun InkStrokeRecord.toEntity() = InkStrokeEntity(
    id = id,
    documentId = documentId,
    page = page,
    colorArgb = colorArgb,
    strokeWidth = strokeWidth,
    pointsJson = pointsJson
)
