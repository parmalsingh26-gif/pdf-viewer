package com.omnidoc.core.domain

import com.omnidoc.core.model.DocumentFile
import kotlinx.coroutines.flow.Flow

interface DocumentRepository {
    fun observeRecentDocuments(): Flow<List<DocumentFile>>
    fun observeDocumentSession(documentId: String): Flow<DocumentSession>
    suspend fun getDocumentById(id: String): DocumentFile?
    suspend fun search(documentId: String, query: String): List<SearchResult>
}

data class DocumentSession(
    val documentId: String,
    val currentPage: Int,
    val totalPages: Int,
    val tableOfContents: List<TocItem>,
    val pagePreviewLabels: List<String>
)

data class TocItem(
    val title: String,
    val page: Int
)

data class SearchResult(
    val page: Int,
    val snippet: String
)
