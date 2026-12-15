package com.notebelle.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.data.SearchRepository
import com.notebelle.core.model.SearchResult
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.DocumentStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SearchSourceFilter(
    private val itLabel: String,
    private val enLabel: String,
    val ftsSource: String?,
) {
    ALL("Tutto", "All", null),
    NOTES("Note (testo)", "Notes (text)", OrganizationRepository.SOURCE_TYPED),
    HANDWRITING("Scrittura a mano", "Handwriting", OrganizationRepository.SOURCE_HWR),
    PDF("PDF", "PDF", OrganizationRepository.SOURCE_OCR),
    TRANSCRIPTS("Trascrizioni", "Transcripts", OrganizationRepository.SOURCE_TRANSCRIPT);

    val label: String get() = l10nText(it = itLabel, en = enLabel)
}

data class SearchUiState(
    val query: String = "",
    val selectedFilter: SearchSourceFilter = SearchSourceFilter.ALL,
    val results: List<SearchResult> = emptyList(),
    val searching: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val store: DocumentStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        runSearchDebounced(query, _uiState.value.selectedFilter, debounceMs = 100L)
    }

    fun onFilterChange(filter: SearchSourceFilter) {
        if (_uiState.value.selectedFilter == filter) return
        _uiState.value = _uiState.value.copy(selectedFilter = filter)
        runSearchDebounced(_uiState.value.query, filter, debounceMs = 0L)
    }

    private fun runSearchDebounced(query: String, filter: SearchSourceFilter, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            if (query.isBlank()) {
                _uiState.value = _uiState.value.copy(results = emptyList(), searching = false)
                return@launch
            }
            _uiState.value = _uiState.value.copy(searching = true)
            val results = searchRepository.search(query, filter.ftsSource)
            _uiState.value = _uiState.value.copy(results = results, searching = false)
        }
    }

    /**
     * Risolve `(docId, trackId, startMs)` del primo segmento della trascrizione che contiene la query,
     * così aprendo il risultato l'editor porta subito al punto esatto pronto per l'ascolto.
     */
    fun resolveTranscriptJump(
        result: SearchResult,
        query: String,
        onResolved: (docId: String, trackId: String, startMs: Long, queryText: String) -> Unit,
    ) {
        val docId = result.documentId
        val trackId = OrganizationRepository.parseTranscriptTrackId(result.targetId)
        if (docId.isBlank() || trackId.isNullOrBlank()) return
        viewModelScope.launch {
            val startMs = withContext(Dispatchers.IO) {
                val transcript = store.audio.loadTranscript(docId, trackId)
                if (transcript == null || transcript.segments.isEmpty()) return@withContext 0L
                val trimmed = query.trim()
                val tokens = trimmed.split(Regex("\\s+")).filter { it.length >= 2 }
                val exactMatch = if (trimmed.isNotEmpty()) {
                    transcript.segments.firstOrNull { it.text.contains(trimmed, ignoreCase = true) }
                } else null
                val tokenMatch = exactMatch ?: transcript.segments.firstOrNull { seg ->
                    tokens.any { tok -> seg.text.contains(tok, ignoreCase = true) }
                }
                tokenMatch?.startMs ?: transcript.segments.first().startMs
            }
            onResolved(docId, trackId, startMs, query.trim())
        }
    }
}
