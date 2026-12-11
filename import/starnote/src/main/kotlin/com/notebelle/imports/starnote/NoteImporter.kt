package com.notebelle.imports.starnote

import android.net.Uri

data class ImportReport(
    val format: String,
    val objectCount: Int,
    val fidelityNotes: List<String>,
)

data class ImportTarget(
    val notebookId: String,
    val sectionId: String?,
)

data class ImportResult(
    val documentIds: List<String>,
    val warnings: List<String>,
)

interface NoteImporter {
    suspend fun analyze(file: Uri): ImportReport
    suspend fun import(file: Uri, target: ImportTarget): ImportResult
}
