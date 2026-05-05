package com.omnidoc.feature.search

import com.omnidoc.core.domain.DocumentRepository
import javax.inject.Inject

class SearchController @Inject constructor(
    private val repository: DocumentRepository
) {
    suspend fun search(documentId: String, query: String) =
        repository.search(documentId, query)
}
