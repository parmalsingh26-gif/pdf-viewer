package com.omnidoc.core.model

enum class DocumentFormat {
    PDF, DOCX, XLSX, PPTX, TXT, EPUB, MOBI, ODF, JPG, PNG
}

data class DocumentFile(
    val id: String,
    val title: String,
    val format: DocumentFormat,
    val pageCount: Int,
    val path: String
)
