package com.omnidoc.pro.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.omnidoc.pro.data.FileRepository
import com.omnidoc.pro.data.RecentFile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class HomeUiState(
    val searchQuery: String = "",
    val sortBy: SortBy = SortBy.DATE
)

enum class SortBy { DATE, NAME, SIZE, TYPE }

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repo: FileRepository
) : ViewModel() {

    val recentFiles: StateFlow<List<RecentFile>> = repo.getRecentFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) { repo.cleanOldCache() }
    }

    /**
     * Called immediately when user picks a file — URI permission is still active.
     * Copies the file to local cache and returns the local file path.
     * Caller should navigate with this path instead of the content URI.
     */
    fun onFilePicked(uri: Uri, onReady: (String) -> Unit) {
        viewModelScope.launch {
            // Copy to cache while URI permission is still active
            val cachedPath = withContext(Dispatchers.IO) {
                repo.addRecentFile(uri)
            }
            // Navigate with local path if copy succeeded, else fall back to uri string
            val pathToUse = if (cachedPath.isNotEmpty()) cachedPath else uri.toString()
            onReady(pathToUse)
        }
    }

    fun removeFile(uri: String) {
        viewModelScope.launch { repo.removeRecentFile(uri) }
    }

    fun setSearchQuery(q: String) = _uiState.update { it.copy(searchQuery = q) }
}
