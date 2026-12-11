package com.notebelle.core.model

data class VersionInfo(
    val id: String,
    val documentId: String,
    val label: String? = null,
    val isManual: Boolean = false,
    val sizeBytes: Long = 0L,
    val seq: Long = 0L,
    val objectCount: Int = 0,
    val createdAt: Long = 0L,
)

data class SearchResult(
    val targetType: TargetType,
    val targetId: String,
    val documentId: String,
    val title: String,
    val snippet: String,
    val source: String,
)
