package com.omnidoc.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.core.domain.DocumentRepository
import com.omnidoc.core.domain.TocItem
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

@HiltViewModel
class ReaderViewModel @Inject constructor(
    private val repository: DocumentRepository
) : ViewModel() {
    private val activeDocumentId = MutableStateFlow<String?>(null)

    private val _uiState = MutableStateFlow(ReaderUiState(documentId = ""))
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    init {
        activeDocumentId
            .filterNotNull()
            .flatMapLatest { repository.observeDocumentSession(it) }
            .onEach { session ->
                _uiState.update {
                    it.copy(
                        documentId = session.documentId,
                        totalPages = session.totalPages,
                        currentPage = it.currentPage.coerceIn(1, session.totalPages),
                        tableOfContents = session.tableOfContents,
                        pagePreviewLabels = session.pagePreviewLabels
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    fun bindDocument(documentId: String) {
        if (activeDocumentId.value == documentId) return
        activeDocumentId.value = documentId
        _uiState.update { it.copy(documentId = documentId, currentPage = 1) }
    }

    fun jumpToPage(page: Int) {
        _uiState.update { state ->
            state.copy(currentPage = page.coerceIn(1, state.totalPages))
        }
    }

    fun setTotalPages(pages: Int) {
        _uiState.update { state ->
            state.copy(totalPages = pages.coerceAtLeast(1))
        }
    }

    fun jumpToToc(item: TocItem) {
        jumpToPage(item.page)
    }
}

data class ReaderUiState(
    val documentId: String,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val tableOfContents: List<TocItem> = emptyList(),
    val pagePreviewLabels: List<String> = emptyList()
)
