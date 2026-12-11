package com.notebelle.feature.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.notebelle.core.data.OrganizationRepository
import com.notebelle.core.designsystem.icons.NoteBelleIcons
import com.notebelle.core.designsystem.icons.VgLineIcons
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.SearchResult
import com.notebelle.core.model.TargetType

@Composable
fun SearchRoute(
    onOpenDocument: (String) -> Unit,
    onOpenDocumentWithSearch: (docId: String, query: String, source: String) -> Unit = { docId, _, _ ->
        onOpenDocument(docId)
    },
    onOpenTranscript: (docId: String, trackId: String, audioMs: Long, query: String) -> Unit = { docId, _, _, _ ->
        onOpenDocument(docId)
    },
    onBack: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onFilterChange = viewModel::onFilterChange,
        onResultClick = { result ->
            if (result.source == OrganizationRepository.SOURCE_TRANSCRIPT) {
                viewModel.resolveTranscriptJump(result, state.query, onOpenTranscript)
            } else {
                when {
                    result.targetType == TargetType.DOCUMENT ->
                        onOpenDocumentWithSearch(result.targetId, state.query.trim(), result.source)
                    result.documentId.isNotBlank() ->
                        onOpenDocumentWithSearch(result.documentId, state.query.trim(), result.source)
                    else -> onBack()
                }
            }
        },
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onFilterChange: (SearchSourceFilter) -> Unit = {},
    onResultClick: (SearchResult) -> Unit,
    onBack: () -> Unit,
) {
    // Nasconde eventuali sezioni interne trasparenti
    val visibleResults = remember(state.results) {
        state.results.filter { it.targetType != TargetType.SECTION }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    title = { Text(stringResource(R.string.search_title), fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.search_back))
                        }
                    },
                )
                HorizontalDivider(color = VgTheme.colors.border)
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 780.dp)
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
            ) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    label = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = {
                        Icon(
                            VgLineIcons.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = null)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedBorderColor = VgTheme.colors.border,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchSourceFilter.entries.forEach { filter ->
                        val filterLabel = when (filter) {
                            SearchSourceFilter.ALL -> l10n("Tutto", "All")
                            SearchSourceFilter.NOTES -> l10n("Note", "Notes")
                            SearchSourceFilter.PDF -> "PDF / OCR"
                            SearchSourceFilter.TRANSCRIPTS -> l10n("Trascrizioni", "Transcripts")
                            SearchSourceFilter.HANDWRITING -> l10n("Scritto a mano", "Handwriting")
                        }
                        SearchFilterChip(
                            label = filterLabel,
                            selected = state.selectedFilter == filter,
                            onClick = { onFilterChange(filter) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (state.searching) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    )
                }
                if (state.query.isNotBlank() && visibleResults.isEmpty() && !state.searching) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, VgTheme.colors.border),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.search_no_results),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                ) {
                    items(
                        visibleResults,
                        key = { "${it.source}:${it.targetType.name}:${it.targetId}" },
                    ) { result ->
                        val badge = sourceBadgeStyle(result)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, VgTheme.colors.border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onResultClick(result) },
                        ) {
                            ListItem(
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                leadingContent = {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = badge.containerColor,
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = badge.icon,
                                                contentDescription = null,
                                                tint = badge.contentColor,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                },
                                headlineContent = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = result.title,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = badge.containerColor,
                                        ) {
                                            Text(
                                                text = badge.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = badge.contentColor,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                },
                                supportingContent = {
                                    val sub = if (result.snippet.isNotBlank()) {
                                        result.snippet
                                    } else {
                                        typeLabel(result.targetType)
                                    }
                                    Text(
                                        text = sub,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                                trailingContent = {
                                    Icon(
                                        NoteBelleIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class SourceBadgeStyle(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color,
)

@Composable
private fun sourceBadgeStyle(result: SearchResult): SourceBadgeStyle = when (result.source) {
    OrganizationRepository.SOURCE_HWR -> SourceBadgeStyle(
        label = l10n("Scritto a mano", "Handwriting"),
        icon = VgLineIcons.EditPen,
        containerColor = VgTheme.colors.purpleBg,
        contentColor = VgTheme.colors.purpleFg,
    )
    OrganizationRepository.SOURCE_OCR -> SourceBadgeStyle(
        label = "PDF / OCR",
        icon = VgLineIcons.FilePdf,
        containerColor = VgTheme.colors.warningBg,
        contentColor = VgTheme.colors.warningFg,
    )
    OrganizationRepository.SOURCE_TRANSCRIPT -> SourceBadgeStyle(
        label = l10n("Trascrizione", "Transcript"),
        icon = Icons.Default.PlayArrow,
        containerColor = VgTheme.colors.successBg,
        contentColor = VgTheme.colors.successFg,
    )
    else -> SourceBadgeStyle(
        label = if (result.targetType == TargetType.NOTEBOOK) l10n("Quaderno", "Notebook") else l10n("Nota", "Note"),
        icon = if (result.targetType == TargetType.NOTEBOOK) VgLineIcons.Folder else VgLineIcons.FileText,
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        contentColor = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SearchFilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else VgTheme.colors.border,
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun typeLabel(type: TargetType): String = when (type) {
    TargetType.NOTEBOOK -> stringResource(R.string.search_type_notebook)
    TargetType.SECTION -> stringResource(R.string.search_type_section)
    TargetType.DOCUMENT -> stringResource(R.string.search_type_document)
    TargetType.OBJECT -> stringResource(R.string.search_type_object)
}
