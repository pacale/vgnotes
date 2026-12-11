package com.notebelle.core.data

import com.notebelle.core.data.db.SearchDao
import com.notebelle.core.model.SearchResult
import com.notebelle.core.model.TargetType
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SearchRepository @Inject constructor(
    private val searchDao: SearchDao,
) {

    suspend fun search(query: String, sourceFilter: String? = null): List<SearchResult> {
        val sanitized = query.trim()
            .split(Regex("\\s+"))
            .map { it.replace("\"", "").trim() }
            .filter { it.isNotBlank() }
            .joinToString(" ") { token -> "\"$token\"*" }
        if (sanitized.isBlank()) return emptyList()
        return runCatching {
            val raw = searchDao.search(sanitized, sourceFilter).map {
                SearchResult(
                    targetType = TargetType.valueOf(it.targetType),
                    targetId = it.targetId,
                    documentId = it.docId,
                    title = it.title,
                    snippet = it.snippet,
                    source = it.source,
                )
            }
            if (sourceFilter != null) {
                // Con filtro esplicito, evita eventuali duplicati identici sullo stesso target
                raw.distinctBy { Triple(it.targetType, it.targetId, it.source) }
            } else {
                // Con filtro "Tutto": ogni documento appare 1 sola volta (evita che un PDF appaia
                // duplicato tra TYPED/OCR/HWR), mantenendo distinte le singole trascrizioni audio.
                val seen = HashSet<String>(raw.size)
                raw.filter { r ->
                    val dedupKey = when (r.targetType) {
                        TargetType.DOCUMENT -> "DOC:${r.documentId.ifBlank { r.targetId }}"
                        else -> "${r.targetType.name}:${r.targetId}"
                    }
                    seen.add(dedupKey)
                }
            }
        }.getOrDefault(emptyList())
    }
}
