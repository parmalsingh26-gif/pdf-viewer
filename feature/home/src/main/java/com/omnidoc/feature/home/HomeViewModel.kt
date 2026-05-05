package com.omnidoc.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.core.domain.DocumentRepository
import com.omnidoc.core.model.DocumentFile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class HomeViewModel @Inject constructor(
    repository: DocumentRepository
) : ViewModel() {
    val uiState: StateFlow<HomeUiState> = repository.observeRecentDocuments()
        .map { HomeUiState(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(emptyList()))
}

data class HomeUiState(val docs: List<DocumentFile>)
