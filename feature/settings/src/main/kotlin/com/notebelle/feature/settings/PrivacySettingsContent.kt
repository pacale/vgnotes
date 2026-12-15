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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.AppLockTimeout

data class PrivacyUiState(
    val appLockEnabled: Boolean = false,
    val appLockTimeout: AppLockTimeout = AppLockTimeout.IMMEDIATE,
    val flagSecureOnLocked: Boolean = true,
    val deviceAuthAvailable: Boolean = true,
    val deviceAuthUnavailableReason: String = "",
)

@Composable
internal fun PrivacySettingsSection(
    state: PrivacyUiState,
    onToggleAppLock: (Boolean) -> Unit,
    onAppLockTimeoutChange: (AppLockTimeout) -> Unit,
    onFlagSecureChange: (Boolean) -> Unit,
) {
    // Card 1: Blocco apertura app
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = l10n("Blocco apertura app", "App launch lock"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = l10n(
                    "Proteggi l'accesso a VGnotes usando l'impronta digitale, il volto o il PIN/sequenza di sistema del tablet.",
                    "Protect access to VGnotes using your tablet's fingerprint, face unlock, or system PIN/pattern.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!state.deviceAuthAvailable) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = state.deviceAuthUnavailableReason.ifBlank {
                                l10n(
                                    it = "Imposta un PIN o un'impronta nelle impostazioni di sistema per attivare il blocco.",
                                    en = "Set up a PIN or fingerprint in system settings to enable app lock.",
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = l10n("Richiedi biometria o PIN all'avvio", "Require biometrics or PIN on launch"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = l10n(
                            "Quando attivo, VGnotes chiede lo sblocco all'apertura e al rientro dopo il timeout.",
                            "When enabled, VGnotes requires authentication on open and after the timeout.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.appLockEnabled,
                    onCheckedChange = onToggleAppLock,
                    enabled = state.deviceAuthAvailable || state.appLockEnabled,
                    modifier = Modifier.testTag("settings-privacy-app-lock"),
                )
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = VgTheme.colors.border)
            Spacer(Modifier.height(12.dp))

            Text(
                text = l10n("Ri-blocco automatico dopo uscita dall'app", "Auto-relock after leaving the app"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppLockTimeout.entries.forEach { option ->
                    val selected = state.appLockTimeout == option
                    val enabled = state.appLockEnabled
                    Surface(
                        onClick = { if (enabled) onAppLockTimeoutChange(option) },
                        enabled = enabled,
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected && enabled) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            VgTheme.colors.tonal
                        },
                        border = BorderStroke(
                            if (selected && enabled) 1.5.dp else 1.dp,
                            if (selected && enabled) MaterialTheme.colorScheme.primary else VgTheme.colors.border,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings-privacy-timeout-${option.name}"),
                    ) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected && enabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else if (enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }

    // Card 2: Protezione schermo e singole note/quaderni
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, VgTheme.colors.border),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = l10n("Note e quaderni bloccati", "Locked notes & notebooks"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = l10n(
                    "Puoi bloccare anche singole note o interi quaderni dal menu ⋮ nella Home. Le note protette mostrano una copertina oscurata con lucchetto, sono escluse dalla ricerca globale e si ribloccano automaticamente uscendo.",
                    "You can also lock individual notes or entire notebooks from the ⋮ menu in Home. Locked notes show a blurred cover with a padlock, are excluded from global search, and relock automatically on exit.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = VgTheme.colors.border)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = l10n("Oscura Recenti e blocca screenshot", "Hide in Recents & block screenshots"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = l10n(
                            "Attiva FLAG_SECURE quando apri una nota bloccata o quando il blocco app è attivo, nascondendo il contenuto nelle app recenti.",
                            "Enables FLAG_SECURE when opening a locked note or when app lock is active, hiding content in Recent apps.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = state.flagSecureOnLocked,
                    onCheckedChange = onFlagSecureChange,
                    modifier = Modifier.testTag("settings-privacy-flag-secure"),
                )
            }
        }
    }
}
