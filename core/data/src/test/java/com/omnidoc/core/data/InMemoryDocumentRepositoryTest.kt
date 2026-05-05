package com.omnidoc.core.data

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class InMemoryDocumentRepositoryTest {
    @Test
    fun searchReturnsMatchesForNonBlankQuery() = runTest {
        val repository = InMemoryDocumentRepository()
        val results = repository.search("1", "report")
        assertTrue(results.isNotEmpty())
    }
}
