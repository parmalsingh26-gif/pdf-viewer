package com.omnidoc.core.data

import com.omnidoc.core.domain.DocumentRepository
import com.omnidoc.core.domain.DocumentSession
import com.omnidoc.core.domain.SearchResult
import com.omnidoc.core.domain.TocItem
import com.omnidoc.core.model.DocumentFile
import com.omnidoc.core.model.DocumentFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InMemoryDocumentRepository @Inject constructor() : DocumentRepository {
    private val docs = MutableStateFlow(
        listOf(
            DocumentFile("1", "Quarterly Report", DocumentFormat.PDF, 128, "/sdcard/report.pdf"),
            DocumentFile("2", "Board Deck", DocumentFormat.PPTX, 34, "/sdcard/deck.pptx"),
            DocumentFile("3", "Scanned Contract", DocumentFormat.JPG, 1, "/sdcard/contract.jpg")
        )
    )

    override fun observeRecentDocuments(): Flow<List<DocumentFile>> = docs.asStateFlow()

    override fun observeDocumentSession(documentId: String): Flow<DocumentSession> =
        docs.asStateFlow().map { all ->
            val file = all.firstOrNull { it.id == documentId }
            val totalPages = file?.pageCount ?: 1
            DocumentSession(
                documentId = documentId,
                currentPage = 1,
                totalPages = totalPages,
                tableOfContents = listOf(
                    TocItem("Introduction", 1),
                    TocItem("Overview", 4),
                    TocItem("Details", 10),
                    TocItem("Appendix", (totalPages - 1).coerceAtLeast(1))
                ),
                pagePreviewLabels = (1..totalPages.coerceAtMost(24)).map { "Page $it" }
            )
        }

    override suspend fun getDocumentById(id: String): DocumentFile? = docs.value.firstOrNull { it.id == id }

    override suspend fun search(documentId: String, query: String): List<SearchResult> {
        if (query.isBlank()) return emptyList()
        return listOf(
            SearchResult(1, "Result for \"$query\" in document $documentId"),
            SearchResult(2, "Another match for \"$query\"")
        )
    }
}
