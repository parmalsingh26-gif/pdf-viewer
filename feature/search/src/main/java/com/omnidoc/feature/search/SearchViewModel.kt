package com.omnidoc.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.core.domain.DocumentRepository
import com.omnidoc.core.domain.SearchResult
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: DocumentRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    fun onQueryChanged(documentId: String, query: String) {
        _uiState.update { it.copy(query = query, isSearching = true) }
        viewModelScope.launch {
            val results = repository.search(documentId, query)
            _uiState.update { current ->
                current.copy(
                    results = results,
                    selectedIndex = results.indices.firstOrNull() ?: -1,
                    isSearching = false
                )
            }
        }
    }

    fun nextResult(): SearchResult? {
        var selected: SearchResult? = null
        _uiState.update { state ->
            if (state.results.isEmpty()) return@update state.also { selected = null }
            val next = (state.selectedIndex + 1) % state.results.size
            selected = state.results[next]
            state.copy(selectedIndex = next)
        }
        return selected
    }

    fun previousResult(): SearchResult? {
        var selected: SearchResult? = null
        _uiState.update { state ->
            if (state.results.isEmpty()) return@update state.also { selected = null }
            val prev = if (state.selectedIndex <= 0) state.results.lastIndex else state.selectedIndex - 1
            selected = state.results[prev]
            state.copy(selectedIndex = prev)
        }
        return selected
    }
}

data class SearchUiState(
    val query: String = "",
    val results: List<SearchResult> = emptyList(),
    val selectedIndex: Int = -1,
    val isSearching: Boolean = false
) {
    val selectedResult: SearchResult?
        get() = results.getOrNull(selectedIndex)
}
