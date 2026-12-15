package com.notebelle.feature.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.model.ArcMenuAction
import com.notebelle.core.model.ArcMenuConfigCodec
import com.notebelle.core.model.StylusButtonAction

// Pannello "Penna avanzate" condiviso tra Impostazioni globali e sub-toolbar
// dell'editor (sheet). Controlli: curva pressione, fallback velocità, scelta
// libera funzione pulsanti penna e associazione tasti multi-brand (Learn KeyCode).
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PenAdvancedSettingsPanel(
    pressureGamma: Float,
    onPressureGammaChange: (Float) -> Unit,
    velocityFallback: Boolean,
    onVelocityFallbackChange: (Boolean) -> Unit,
    stylusPrimaryAction: String,
    onStylusPrimaryActionChange: (String) -> Unit,
    stylusSecondaryAction: String,
    onStylusSecondaryActionChange: (String) -> Unit,
    stylusPrimaryKeyCode: Int = 0,
    onStylusPrimaryKeyCodeChange: (Int) -> Unit = {},
    stylusSecondaryKeyCode: Int = 0,
    onStylusSecondaryKeyCodeChange: (Int) -> Unit = {},
    stylusHasPressure: Boolean,
    stylusHasTilt: Boolean,
    stylusHasButtons: Boolean,
    stabilizerStrength: Float = 0f,
    onStabilizerStrengthChange: (Float) -> Unit = {},
    arcMenuActions: List<ArcMenuAction> = ArcMenuConfigCodec.defaults(),
    onArcMenuActionsChange: (List<ArcMenuAction>) -> Unit = {},
    fingerDrawingEnabled: Boolean = false,
    onFingerDrawingEnabledChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var capturingSlot by remember { mutableStateOf<Int?>(null) }

    // Cattura live del KeyEvent fisico premuto sulla penna (Bluetooth/USI/OEM)
    // mentre l'utente ha attivato "Rileva tasto 1" o "Rileva tasto 2".
    DisposableEffect(capturingSlot) {
        val slot = capturingSlot
        val activity = if (slot != null) context.findActivity() else null
        if (slot == null || activity == null) {
            onDispose { }
        } else {
            val decor = activity.window.decorView
            val listener = View.OnUnhandledKeyEventListener { _, event ->
                if (event.action == KeyEvent.ACTION_DOWN && !isReservedSystemKey(event.keyCode)) {
                    if (slot == 1) {
                        onStylusPrimaryKeyCodeChange(event.keyCode)
                    } else {
                        onStylusSecondaryKeyCodeChange(event.keyCode)
                    }
                    capturingSlot = null
                    true
                } else {
                    false
                }
            }
            decor.addOnUnhandledKeyEventListener(listener)
            onDispose {
                decor.removeOnUnhandledKeyEventListener(listener)
            }
        }
    }

    val primarySelected = StylusButtonAction.fromStored(stylusPrimaryAction)
    val secondarySelected = StylusButtonAction.fromStored(stylusSecondaryAction)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(
                R.string.settings_stylus_caps,
                if (stylusHasPressure) l10n(it = "sì", en = "yes") else "no",
                if (stylusHasTilt) l10n(it = "sì", en = "yes") else "no",
                if (stylusHasButtons) l10n(it = "sì", en = "yes") else "no",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            var draftGamma by remember(pressureGamma) { mutableStateOf(pressureGamma) }
            Text(text = stringResource(R.string.settings_pressure_gamma))
            Text(
                text = stringResource(R.string.settings_pressure_gamma_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = draftGamma,
                onValueChange = { draftGamma = it },
                onValueChangeFinished = {
                    val snapped = kotlin.math.round(draftGamma * 10f) / 10f
                    draftGamma = snapped
                    onPressureGammaChange(snapped)
                },
                valueRange = 0.5f..2.0f,
            )
            Text(
                text = String.format(java.util.Locale.US, "%.1f", draftGamma),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            var draftStab by remember(stabilizerStrength) { mutableStateOf(stabilizerStrength) }
            Text(text = stringResource(R.string.settings_stabilizer_title))
            Text(
                text = stringResource(R.string.settings_stabilizer_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Slider(
                value = draftStab,
                onValueChange = { draftStab = it },
                onValueChangeFinished = {
                    val snapped = kotlin.math.round(draftStab * 20f) / 20f
                    draftStab = snapped
                    onStabilizerStrengthChange(snapped)
                },
                valueRange = 0f..1f,
                modifier = Modifier.testTag("stabilizer-slider"),
            )
            Text(
                text = "${(draftStab * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stringResource(R.string.settings_velocity_fallback))
                Text(
                    text = stringResource(R.string.settings_velocity_fallback_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = velocityFallback, onCheckedChange = onVelocityFallbackChange)
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = l10n(it = "Disegno con il dito", en = "Finger drawing"))
                Text(
                    text = l10n(
                        it = "Consenti di scrivere e disegnare anche con 1 dito (2 dita restano per scorrere e zoomare). Disattivato di default.",
                        en = "Allow writing and drawing with 1 finger (2 fingers remain for panning and zooming). Disabled by default.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = fingerDrawingEnabled,
                onCheckedChange = onFingerDrawingEnabledChange,
                modifier = Modifier.testTag("settings-finger-drawing"),
            )
        }

        // Scelta libera funzione pulsante primario (tasto 1).
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_stylus_primary),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StylusButtonAction.entries.forEach { action ->
                    FilterChip(
                        selected = primarySelected == action,
                        onClick = { onStylusPrimaryActionChange(action.storedValue) },
                        label = { Text(stringResource(stylusActionLabel(action))) },
                        modifier = Modifier.testTag("stylus-primary-${action.name}"),
                    )
                }
            }
        }

        // Scelta libera funzione pulsante secondario (tasto 2).
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.settings_stylus_secondary),
                style = MaterialTheme.typography.labelLarge,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StylusButtonAction.entries.forEach { action ->
                    FilterChip(
                        selected = secondarySelected == action,
                        onClick = { onStylusSecondaryActionChange(action.storedValue) },
                        label = { Text(stringResource(stylusActionLabel(action))) },
                        modifier = Modifier.testTag("stylus-secondary-${action.name}"),
                    )
                }
            }
        }

        // Associazione tasti multi-brand (Xiaomi/Redmi HyperOS, Samsung S Pen, Lenovo, Wacom, BT).
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = stringResource(R.string.settings_stylus_learn_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(R.string.settings_stylus_hyperos_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                OutlinedButton(
                    onClick = { capturingSlot = if (capturingSlot == 1) null else 1 },
                    modifier = Modifier.testTag("stylus-learn-primary"),
                ) {
                    val label = if (capturingSlot == 1) {
                        stringResource(R.string.settings_stylus_learn_waiting)
                    } else {
                        "${stringResource(R.string.settings_stylus_learn_primary)} (${formatKeyCode(stylusPrimaryKeyCode, stringResource(R.string.settings_stylus_learn_auto))})"
                    }
                    Text(label)
                }
                OutlinedButton(
                    onClick = { capturingSlot = if (capturingSlot == 2) null else 2 },
                    modifier = Modifier.testTag("stylus-learn-secondary"),
                ) {
                    val label = if (capturingSlot == 2) {
                        stringResource(R.string.settings_stylus_learn_waiting)
                    } else {
                        "${stringResource(R.string.settings_stylus_learn_secondary)} (${formatKeyCode(stylusSecondaryKeyCode, stringResource(R.string.settings_stylus_learn_auto))})"
                    }
                    Text(label)
                }
                if (stylusPrimaryKeyCode != 0 || stylusSecondaryKeyCode != 0) {
                    TextButton(
                        onClick = {
                            capturingSlot = null
                            onStylusPrimaryKeyCodeChange(0)
                            onStylusSecondaryKeyCodeChange(0)
                        },
                        modifier = Modifier.testTag("stylus-learn-reset"),
                    ) {
                        Text(stringResource(R.string.settings_stylus_learn_reset))
                    }
                }
            }
        }
        // Personalizzazione spicchi dell'Arc Menu radiale: visibile SOLO se Arc Menu
        // è effettivamente selezionato su almeno uno dei tasti dello stilo.
        val arcMenuAssigned = primarySelected == StylusButtonAction.ARC_MENU ||
            secondarySelected == StylusButtonAction.ARC_MENU
        if (arcMenuAssigned) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.settings_arc_menu_title),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = stringResource(R.string.settings_arc_menu_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ArcMenuAction.entries.forEach { action ->
                        val selected = action in arcMenuActions
                        FilterChip(
                            selected = selected,
                            onClick = { onArcMenuActionsChange(ArcMenuConfigCodec.toggle(arcMenuActions, action)) },
                            label = { Text(stringResource(arcMenuActionLabel(action))) },
                            modifier = Modifier.testTag("arc-config-${action.name}"),
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
    }
}

private fun stylusActionLabel(action: StylusButtonAction): Int = when (action) {
    StylusButtonAction.NONE -> R.string.settings_stylus_action_none
    StylusButtonAction.ERASER_HOLD -> R.string.settings_stylus_action_eraser_hold
    StylusButtonAction.TOGGLE_ERASER -> R.string.settings_stylus_action_toggle_eraser
    StylusButtonAction.LASSO -> R.string.settings_stylus_action_lasso
    StylusButtonAction.UNDO -> R.string.settings_stylus_action_undo
    StylusButtonAction.REDO -> R.string.settings_stylus_action_redo
    StylusButtonAction.NEXT_TOOL -> R.string.settings_stylus_action_next_tool
    StylusButtonAction.ARC_MENU -> R.string.settings_stylus_action_arc_menu
}

private fun arcMenuActionLabel(action: ArcMenuAction): Int = when (action) {
    ArcMenuAction.PEN -> R.string.tool_pen
    ArcMenuAction.PENCIL -> R.string.tool_pencil
    ArcMenuAction.HIGHLIGHTER -> R.string.tool_highlighter
    ArcMenuAction.ERASER -> R.string.tool_eraser
    ArcMenuAction.SELECT -> R.string.tool_select
    ArcMenuAction.TEXT -> R.string.tool_text
    ArcMenuAction.UNDO -> R.string.tool_undo
    ArcMenuAction.REDO -> R.string.tool_redo
    ArcMenuAction.BOOKMARKS -> R.string.arc_action_bookmarks
    ArcMenuAction.RULER -> R.string.tool_ruler
    ArcMenuAction.PEN_BOX -> R.string.tool_pen_box
    ArcMenuAction.FOCUS_MODE -> R.string.arc_action_focus
}

private fun formatKeyCode(keyCode: Int, autoLabel: String): String {
    if (keyCode == 0) return autoLabel
    val name = KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    return "$name (#$keyCode)"
}

private fun isReservedSystemKey(keyCode: Int): Boolean = when (keyCode) {
    KeyEvent.KEYCODE_BACK,
    KeyEvent.KEYCODE_HOME,
    KeyEvent.KEYCODE_POWER,
    KeyEvent.KEYCODE_APP_SWITCH,
    KeyEvent.KEYCODE_VOLUME_UP,
    KeyEvent.KEYCODE_VOLUME_DOWN,
    KeyEvent.KEYCODE_VOLUME_MUTE,
    -> true
    else -> false
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
