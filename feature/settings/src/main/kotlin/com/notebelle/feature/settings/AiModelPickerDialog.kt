package com.notebelle.feature.settings

import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Voce modello unificata usata sia in Impostazioni → AI Studio sia nel selettore rapido dell'editor.
 */
data class AiModelOptionUi(
    val id: String,
    val displayName: String,
    val supportsVision: Boolean,
    val isFree: Boolean = false,
    val contextLength: Int? = null,
    val priceLabel: String? = null,
    val description: String = "",
)

private enum class ModelFilter { ALL, VISION, FREE }

internal fun formatContextBadge(contextLength: Int?): String? {
    if (contextLength == null || contextLength <= 0) return null
    return when {
        contextLength >= 1_000_000 -> "${contextLength / 1_000_000}M ctx"
        contextLength >= 1_000 -> "${contextLength / 1_000}k ctx"
        else -> "$contextLength ctx"
    }
}

/**
 * Selettore modelli ricercabile con elenco dinamico dall'API del provider,
 * filtri rapidi (Tutti / Vision / Gratis), badge contesto/prezzo e inserimento ID personalizzato.
 */
@Composable
fun AiModelPickerDialog(
    providerLabel: String,
    currentModelId: String,
    models: List<AiModelOptionUi>,
    isLiveList: Boolean,
    loading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onSelectModel: (AiModelOptionUi) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ModelFilter.ALL) }

    val hasAnyFree = remember(models) { models.any { it.isFree } }
    val filtered = remember(models, query, filter) {
        val q = query.trim().lowercase()
        models.filter { m ->
            val matchesFilter = when (filter) {
                ModelFilter.ALL -> true
                ModelFilter.VISION -> m.supportsVision
                ModelFilter.FREE -> m.isFree
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) true
            else m.displayName.lowercase().contains(q) ||
                m.id.lowercase().contains(q) ||
                m.description.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 580.dp)
                .fillMaxHeight(0.82f)
                .testTag("ai-model-picker-dialog"),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
            shadowElevation = 16.dp,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = l10n("Modelli · $providerLabel", "Models · $providerLabel"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = when {
                                loading -> l10n(
                                    "Verifica modelli disponibili per questa chiave API…",
                                    "Checking available models for this API key…",
                                )
                                isLiveList -> l10n(
                                    "${models.size} modelli disponibili per la tua chiave",
                                    "${models.size} models available for your key",
                                )
                                else -> l10n(
                                    "Inserisci la chiave API e premi Aggiorna per vedere i modelli disponibili",
                                    "Enter your API key and tap Refresh to see available models",
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(horizontal = 10.dp).size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.testTag("ai-models-refresh")) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = l10n("Aggiorna modelli dall'API", "Refresh models from API"),
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = l10n("Chiudi", "Close"))
                    }
                }

                // Ricerca + filtri
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text(
                                l10n(
                                    "Cerca modello (es. gemini, claude, gpt, free, qwen)…",
                                    "Search model (e.g. gemini, claude, gpt, free, qwen)…",
                                ),
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }, modifier = Modifier.size(28.dp)) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = l10n("Pulisci", "Clear"),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai-model-search"),
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = filter == ModelFilter.ALL,
                            onClick = { filter = ModelFilter.ALL },
                            label = {
                                Text(
                                    l10n("Tutti (${models.size})", "All (${models.size})"),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                        FilterChip(
                            selected = filter == ModelFilter.VISION,
                            onClick = { filter = ModelFilter.VISION },
                            label = { Text("Vision ✓", style = MaterialTheme.typography.labelSmall) },
                        )
                        if (hasAnyFree) {
                            FilterChip(
                                selected = filter == ModelFilter.FREE,
                                onClick = { filter = ModelFilter.FREE },
                                label = { Text(l10n("Gratis", "Free"), style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }

                    errorMessage?.let { err ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Lista modelli
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = when {
                                    loading -> l10n("Verifica dei modelli abilitati in corso…", "Checking enabled models…")
                                    query.isNotBlank() -> l10n("Nessun modello trovato per «$query»", "No models found for \"$query\"")
                                    else -> l10n(
                                        "Nessun modello caricato: inserisci la chiave API e premi il tasto Aggiorna in alto.",
                                        "No models loaded: enter your API key and tap Refresh above.",
                                    )
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val customId = query.trim()
                            if (customId.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        val lower = customId.lowercase()
                                        val likelyVision = lower.contains("vision") || lower.contains("-vl") ||
                                            lower.contains("gemini") || lower.contains("gpt-4o") ||
                                            lower.contains("gpt-4.1") || lower.contains("claude-3") ||
                                            lower.contains("claude-4") || lower.contains("llama-4")
                                        onSelectModel(
                                            AiModelOptionUi(
                                                id = customId,
                                                displayName = customId,
                                                supportsVision = likelyVision,
                                                isFree = customId.endsWith(":free"),
                                            ),
                                        )
                                    },
                                ) {
                                    Text(l10n("Usa ID personalizzato «$customId»", "Use custom ID \"$customId\""))
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            val selected = item.id.equals(currentModelId.trim(), ignoreCase = true)
                            AiModelRowCard(
                                model = item,
                                selected = selected,
                                onClick = { onSelectModel(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiModelRowCard(
    model: AiModelOptionUi,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!model.displayName.equals(model.id, ignoreCase = true)) {
                    Text(
                        text = model.id,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ModelMetaPill(
                        text = if (model.supportsVision) "Vision ✓" else l10n("Solo testo", "Text only"),
                        bg = if (model.supportsVision) VgTheme.colors.infoBg else VgTheme.colors.warningBg,
                        fg = if (model.supportsVision) VgTheme.colors.infoFg else VgTheme.colors.warningFg,
                    )
                    model.priceLabel?.let { price ->
                        ModelMetaPill(
                            text = price,
                            bg = if (model.isFree) VgTheme.colors.successBg else MaterialTheme.colorScheme.surfaceVariant,
                            fg = if (model.isFree) VgTheme.colors.successFg else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    formatContextBadge(model.contextLength)?.let { ctx ->
                        ModelMetaPill(
                            text = ctx,
                            bg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                            fg = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = l10n("Selezionato", "Selected"),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun ModelMetaPill(text: String, bg: Color, fg: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = bg,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
