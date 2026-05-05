package com.omnidoc.feature.annotation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.core.domain.AnnotationRepository
import com.omnidoc.core.domain.InkStrokeRecord
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class AnnotationViewModel @Inject constructor(
    private val repository: AnnotationRepository
) : ViewModel() {
    fun observePage(documentId: String, page: Int): StateFlow<List<InkStrokeRecord>> =
        repository.observeInkStrokes(documentId, page)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun saveStroke(
        id: String,
        documentId: String,
        page: Int,
        style: AnnotationStyle,
        pointsJson: String
    ) {
        viewModelScope.launch {
            repository.insertInkStroke(
                InkStrokeRecord(
                    id = id,
                    documentId = documentId,
                    page = page,
                    colorArgb = style.colorArgb,
                    strokeWidth = style.strokeWidth,
                    pointsJson = pointsJson
                )
            )
        }
    }
}
