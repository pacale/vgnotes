package com.notebelle.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme

data class HwrUiState(
    val autoIndexEnabled: Boolean = true,
    val selectedLanguageTag: String = "it-IT",
    val installedLanguageTags: Set<String> = emptySet(),
    val downloadingLanguageTag: String? = null,
    val downloadError: String? = null,
    val reindexing: Boolean = false,
    val reindexProgress: Float = 0f,
    val reindexStatus: String = "",
)

private data class HwrLangSpec(
    val tag: String,
    val labelIt: String,
    val labelEn: String,
    val sizeHint: String,
)

private val HWR_LANGUAGES = listOf(
    HwrLangSpec("it-IT", "Italiano", "Italian", "~20 MB"),
    HwrLangSpec("en-US", "Inglese", "English", "~20 MB"),
)

@Composable
internal fun HwrSettingsContent(
    state: HwrUiState,
    onAutoIndexChange: (Boolean) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onDownloadLanguage: (String) -> Unit,
    onCancelDownloadLanguage: (String) -> Unit = {},
    onDeleteLanguage: (String) -> Unit,
    onReindexAllNotes: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = l10n("Indicizza scrittura a mano in background", "Index handwriting in the background"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = l10n(
                        "Riconosce i tratti offline solo dopo 5 secondi di pausa o all'uscita dalla nota — zero lag mentre scrivi.",
                        "Recognizes strokes offline only after a 5-second pause or when leaving a note — zero lag while writing.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = state.autoIndexEnabled,
                onCheckedChange = onAutoIndexChange,
            )
        }

        Text(
            text = l10n("Pacchetti lingua offline (ML Kit Digital Ink)", "Offline language packs (ML Kit Digital Ink)"),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
        )

        HWR_LANGUAGES.forEach { lang ->
            val langLabel = l10n(it = lang.labelIt, en = lang.labelEn)
            val installed = lang.tag in state.installedLanguageTags
            val downloading = state.downloadingLanguageTag == lang.tag
            val selected = state.selectedLanguageTag == lang.tag
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (selected && installed) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                } else {
                    VgTheme.colors.tonal
                },
                border = BorderStroke(
                    1.dp,
                    if (selected && installed) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = { onSelectLanguage(lang.tag) },
                    )
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "$langLabel (${lang.sizeHint})",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = when {
                                downloading -> l10n("Download in corso…", "Downloading…")
                                installed -> l10n("Installato offline", "Installed offline")
                                else -> l10n("Non scaricato", "Not downloaded")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (downloading) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            LinearProgressIndicator(modifier = Modifier.width(56.dp))
                            androidx.compose.material3.TextButton(
                                onClick = { onCancelDownloadLanguage(lang.tag) },
                            ) {
                                Text(l10n("Annulla", "Cancel"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    } else if (installed) {
                        val confirmDeletePack = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                        IconButton(onClick = { confirmDeletePack.value = true }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = l10n(
                                    it = "Elimina pacchetto $langLabel",
                                    en = "Delete $langLabel pack",
                                ),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (confirmDeletePack.value) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { confirmDeletePack.value = false },
                                title = {
                                    Text(
                                        l10n(
                                            it = "Elimina pacchetto $langLabel?",
                                            en = "Delete $langLabel pack?",
                                        ),
                                    )
                                },
                                text = {
                                    Text(
                                        l10n(
                                            it = "Il modello offline di riconoscimento scrittura (${lang.sizeHint}) verrà rimosso. Potrai riscaricarlo in qualsiasi momento.",
                                            en = "The offline handwriting recognition model (${lang.sizeHint}) will be removed. You can download it again at any time.",
                                        ),
                                    )
                                },
                                confirmButton = {
                                    androidx.compose.material3.TextButton(
                                        onClick = {
                                            confirmDeletePack.value = false
                                            onDeleteLanguage(lang.tag)
                                        },
                                    ) {
                                        Text(l10n(it = "Elimina", en = "Delete"), color = MaterialTheme.colorScheme.error)
                                    }
                                },
                                dismissButton = {
                                    androidx.compose.material3.TextButton(onClick = { confirmDeletePack.value = false }) {
                                        Text(l10n(it = "Annulla", en = "Cancel"))
                                    }
                                },
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { onDownloadLanguage(lang.tag) },
                            enabled = state.downloadingLanguageTag == null,
                        ) {
                            Text(l10n("Scarica", "Download"))
                        }
                    }
                }
            }
        }

        if (!state.downloadError.isNullOrBlank()) {
            Text(
                text = state.downloadError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(2.dp))

        if (state.reindexing) {
            LinearProgressIndicator(
                progress = { state.reindexProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (state.reindexStatus.isNotBlank()) {
            Text(
                text = state.reindexStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        OutlinedButton(
            onClick = onReindexAllNotes,
            enabled = !state.reindexing,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                if (state.reindexing) l10n("Indicizzazione in corso…", "Indexing…")
                else l10n("Indicizza tutte le note esistenti (testo, audio, scrittura a mano)", "Re-index all existing notes (text, audio, handwriting)"),
            )
        }
    }
}
