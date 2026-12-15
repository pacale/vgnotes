package com.notebelle.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notebelle.core.designsystem.locale.l10n
import com.notebelle.core.designsystem.theme.VgTheme
import com.notebelle.core.model.l10nText

data class AiModelPresetUi(
    val id: String,
    val label: String,
    val supportsVision: Boolean,
    val hint: String,
)

data class AiProviderUi(
    val id: String,
    val label: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val apiKeyRequired: Boolean,
    val presets: List<AiModelPresetUi>,
)

data class AiStudioSettingsUiState(
    val providerId: String = "GEMINI",
    val model: String = "gemini-3.5-flash-lite",
    val customBaseUrl: String = "",
    val hasSavedApiKey: Boolean = false,
    val savedKeysByProvider: Map<String, Boolean> = emptyMap(),
    val savedModelsByProvider: Map<String, String> = emptyMap(),
    val supportsVision: Boolean = true,
    val consentAccepted: Boolean = false,
    val testing: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val providers: List<AiProviderUi> = defaultAiProvidersUi(),
    val discoveredModels: List<AiModelOptionUi> = emptyList(),
    val discoveredForProviderId: String = "",
    val loadingModels: Boolean = false,
    val modelsError: String? = null,
    val webServiceId: String = "API_CHAT",
    val customWebUrl: String = "",
    val responseStyleId: String = "BALANCED",
)

private data class EndpointQuickPreset(
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val vision: Boolean,
)

private val openAiEndpointPresets = listOf(
    EndpointQuickPreset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", false),
    EndpointQuickPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", true),
    EndpointQuickPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", false),
    EndpointQuickPreset("Ollama LAN", "http://192.168.1.10:11434/v1", "qwen2.5:14b", false),
    EndpointQuickPreset("LM Studio", "http://192.168.1.10:1234/v1", "local-model", false),
)

fun defaultAiProvidersUi(): List<AiProviderUi> = listOf(
    AiProviderUi(
        id = "GEMINI",
        label = "Google Gemini",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        apiKeyRequired = true,
        presets = listOf(
            AiModelPresetUi("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", true, l10nText("Free tier · Veloce", "Free tier · Fast")),
            AiModelPresetUi("gemini-flash-latest", "Gemini Flash (Latest)", true, l10nText("Sempre aggiornato", "Always up to date")),
            AiModelPresetUi("gemini-3.8-flash", "Gemini 3.8 Flash", true, l10nText("Avanzato", "Advanced")),
        ),
    ),
    AiProviderUi(
        id = "OPENROUTER",
        label = "OpenRouter",
        defaultModel = "deepseek/deepseek-chat-v3-0324:free",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        apiKeyRequired = true,
        presets = listOf(
            AiModelPresetUi("deepseek/deepseek-chat-v3-0324:free", "DeepSeek V3 (Free)", false, l10nText("Gratis · Solo testo", "Free · Text only")),
            AiModelPresetUi("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (Free)", false, l10nText("Gratis · Solo testo", "Free · Text only")),
        ),
    ),
    AiProviderUi(
        id = "OPENAI_COMPATIBLE",
        label = "OpenAI-compat",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        apiKeyRequired = false,
        presets = listOf(
            AiModelPresetUi("llama-3.3-70b-versatile", "Groq · Llama 3.3 70B", false, l10nText("Solo testo", "Text only")),
            AiModelPresetUi("meta-llama/llama-4-scout-17b-16e-instruct", "Groq · Llama 4 Scout", true, "Vision"),
        ),
    ),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiStudioSettingsContent(
    state: AiStudioSettingsUiState,
    onSaveAndTest: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit,
    onSaveOnly: (providerId: String, model: String, customBaseUrl: String, newApiKey: String?, supportsVision: Boolean) -> Unit,
    onClearApiKey: (providerId: String) -> Unit,
    onResetConsent: () -> Unit,
    onFetchModels: (providerId: String, customBaseUrl: String, draftApiKey: String?) -> Unit = { _, _, _ -> },
    onWebServiceChange: (String) -> Unit = {},
    onCustomWebUrlChange: (String) -> Unit = {},
    onResponseStyleChange: (String) -> Unit = {},
    onClearWebAiCookies: () -> Unit = {},
) {
    var providerId by remember(state.providerId) { mutableStateOf(state.providerId) }
    var model by remember(state.model) { mutableStateOf(state.model) }
    var customBaseUrl by remember(state.customBaseUrl) { mutableStateOf(state.customBaseUrl) }
    var apiKeyDraft by remember { mutableStateOf("") }
    var supportsVision by remember(state.supportsVision) { mutableStateOf(state.supportsVision) }
    var showModelPicker by remember { mutableStateOf(false) }
    var confirmClearKey by remember { mutableStateOf(false) }
    var confirmClearWebCookies by remember { mutableStateOf(false) }

    val activeProvider = state.providers.firstOrNull { it.id == providerId } ?: state.providers.first()
    val hasSavedKeyForProvider = state.savedKeysByProvider[providerId]
        ?: (providerId == state.providerId && state.hasSavedApiKey)
    val hasLiveForProvider = state.discoveredForProviderId == providerId && state.discoveredModels.isNotEmpty()
    val effectiveModels = remember(hasLiveForProvider, state.discoveredModels) {
        if (hasLiveForProvider) state.discoveredModels else emptyList()
    }
    val selectedModelOption = remember(effectiveModels, model) {
        effectiveModels.firstOrNull { it.id.equals(model.trim(), ignoreCase = true) }
    }

    // Caricamento silenzioso in background solo per provider senza probe per-modello
    // (su Gemini evitiamo di consumare quota free-tier ad ogni apertura Impostazioni:
    //  i modelli vengono caricati cliccando «Verifica connessione» o aprendo il selettore).
    LaunchedEffect(providerId, hasSavedKeyForProvider) {
        if (hasSavedKeyForProvider && !hasLiveForProvider && !state.loadingModels && providerId != "GEMINI") {
            onFetchModels(providerId, customBaseUrl, apiKeyDraft.trim().takeIf { it.isNotEmpty() })
        }
    }

    // Se la lista live dei modelli disponibili non contiene il modello corrente, passa al primo disponibile e auto-salva
    LaunchedEffect(hasLiveForProvider, state.discoveredModels) {
        if (hasLiveForProvider && state.discoveredModels.isNotEmpty()) {
            val match = state.discoveredModels.firstOrNull { it.id.equals(model.trim(), ignoreCase = true) }
            if (match != null) {
                supportsVision = match.supportsVision
            } else {
                val best = state.discoveredModels.first()
                model = best.id
                supportsVision = best.supportsVision
                onSaveOnly(providerId, best.id, customBaseUrl.trim(), null, best.supportsVision)
            }
        }
    }

    val isVerifiedOk = state.statusMessage?.startsWith("OK") == true && state.errorMessage == null && providerId == state.providerId
    val isReady = hasSavedKeyForProvider || !activeProvider.apiKeyRequired

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // ============================================================
        // CARD 1: CHAT & STILE (stesso identico stile SettingsCard)
        // ============================================================
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, VgTheme.colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            var customUrlDraft by remember(state.customWebUrl) { mutableStateOf(state.customWebUrl) }
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    l10n("Chat & Stile", "Chat & Style"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        l10n("Chat predefinita (Split Screen)", "Default chat (Split Screen)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "API_CHAT" to l10n("Chat integrata (API)", "Built-in Chat (API)"),
                            "CHATGPT" to "ChatGPT",
                            "GEMINI" to "Gemini",
                            "CLAUDE" to "Claude",
                            "PERPLEXITY" to "Perplexity",
                            "CUSTOM" to l10n("URL personalizzato", "Custom URL"),
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = state.webServiceId.equals(id, ignoreCase = true),
                                onClick = { onWebServiceChange(id) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ai-web-service-${id.lowercase()}"),
                            )
                        }
                    }
                }

                if (state.webServiceId.equals("CUSTOM", ignoreCase = true)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "Duck.ai" to "https://duck.ai",
                            "Mistral Le Chat" to "https://chat.mistral.ai",
                            "DeepSeek" to "https://chat.deepseek.com",
                        ).forEach { (label, url) ->
                            FilterChip(
                                selected = customUrlDraft.trim().equals(url, ignoreCase = true),
                                onClick = {
                                    customUrlDraft = url
                                    onCustomWebUrlChange(url)
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = customUrlDraft,
                            onValueChange = { customUrlDraft = it },
                            label = { Text(l10n("URL Chat Web", "Web Chat URL")) },
                            placeholder = { Text("https://duck.ai") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = { onCustomWebUrlChange(customUrlDraft.trim()) }) {
                            Text(l10n("Applica", "Apply"))
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        l10n("Stile delle risposte AI", "AI response style"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf(
                            "CONCISE" to l10n("Conciso", "Concise"),
                            "BALANCED" to l10n("Bilanciato", "Balanced"),
                            "DETAILED" to l10n("Dettagliato", "Detailed"),
                            "EXAM_SCHEMA" to l10n("Schema d'esame", "Study outline"),
                        ).forEach { (id, label) ->
                            FilterChip(
                                selected = state.responseStyleId.equals(id, ignoreCase = true),
                                onClick = { onResponseStyleChange(id) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("ai-style-${id.lowercase()}"),
                            )
                        }
                    }
                }
            }
        }

        // ============================================================
        // CARD 2: CONNESSIONE API (stesso identico stile SettingsCard)
        // ============================================================
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, VgTheme.colors.border),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header card con badge stato connessione
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        l10n("Connessione API", "API connection"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val (badgeBg, badgeFg, badgeText) = when {
                        isVerifiedOk -> Triple(VgTheme.colors.successBg, VgTheme.colors.successFg, l10n("Connesso", "Connected"))
                        isReady -> Triple(VgTheme.colors.infoBg, VgTheme.colors.infoFg, l10n("Configurato", "Configured"))
                        else -> Triple(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant, l10n("Non configurato", "Not configured"))
                    }
                    Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(badgeFg))
                            Text(badgeText, style = MaterialTheme.typography.labelSmall, color = badgeFg, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Selettore Provider (auto-salva quando passi a un provider già configurato)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.providers.forEach { p ->
                        val hasKey = state.savedKeysByProvider[p.id] == true
                        FilterChip(
                            selected = providerId == p.id,
                            onClick = {
                                providerId = p.id
                                apiKeyDraft = ""
                                val nextModel = state.savedModelsByProvider[p.id]?.takeIf { it.isNotBlank() } ?: p.defaultModel
                                model = nextModel
                                val nextBase = if (p.id == "OPENAI_COMPATIBLE" && customBaseUrl.isBlank()) p.defaultBaseUrl else customBaseUrl
                                customBaseUrl = nextBase
                                val nextVision = p.presets.firstOrNull { it.id == nextModel }?.supportsVision ?: (p.id == "GEMINI")
                                supportsVision = nextVision
                                if (hasKey || !p.apiKeyRequired) {
                                    onSaveOnly(p.id, nextModel, nextBase.trim(), null, nextVision)
                                }
                            },
                            label = { Text(if (hasKey) "${p.label} ✓" else p.label) },
                            modifier = Modifier.testTag("ai-provider-${p.id.lowercase()}"),
                        )
                    }
                }

                // Preset endpoint OpenAI-compat
                if (providerId == "OPENAI_COMPATIBLE") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        openAiEndpointPresets.forEach { ep ->
                            FilterChip(
                                selected = customBaseUrl.trim().equals(ep.baseUrl, ignoreCase = true),
                                onClick = {
                                    customBaseUrl = ep.baseUrl
                                    model = ep.defaultModel
                                    supportsVision = ep.vision
                                    onSaveOnly(providerId, ep.defaultModel, ep.baseUrl, null, ep.vision)
                                },
                                label = { Text(ep.label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customBaseUrl,
                        onValueChange = { customBaseUrl = it },
                        label = { Text(l10n("URL Endpoint", "Endpoint URL")) },
                        placeholder = { Text("https://api.groq.com/openai/v1") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("ai-baseurl-input"),
                    )
                    if (customBaseUrl.trim().lowercase().startsWith("http://")) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VgTheme.colors.warningBg,
                            border = BorderStroke(1.dp, VgTheme.colors.warningFg.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = l10n(
                                    "Connessione HTTP non cifrata: consentita solo su rete locale (LAN/localhost). Usa https:// per server su Internet.",
                                    "Unencrypted HTTP connection: allowed only on local network (LAN/localhost). Use https:// for internet servers.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = VgTheme.colors.warningFg,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }

                // API Key cifrata con Android Keystore
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = { apiKeyDraft = it },
                    label = {
                        Text(
                            when {
                                hasSavedKeyForProvider -> l10n(
                                    "API Key ${activeProvider.label} (cifrata e salvata)",
                                    "${activeProvider.label} API Key (encrypted and saved)",
                                )
                                !activeProvider.apiKeyRequired -> l10n(
                                    "API Key (opzionale per Ollama locale)",
                                    "API Key (optional for local Ollama)",
                                )
                                else -> "API Key (${activeProvider.label})"
                            },
                        )
                    },
                    placeholder = {
                        Text(
                            if (hasSavedKeyForProvider) {
                                l10n("Lascia vuoto per mantenere quella salvata", "Leave blank to keep saved key")
                            } else {
                                l10n("Incolla la tua API Key…", "Paste your API Key…")
                            },
                        )
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("ai-apikey-input"),
                )

                // Selettore Modello unico (niente campo ID duplicato!)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            l10n("Modello attivo", "Active model"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TextButton(
                            onClick = {
                                onFetchModels(providerId, customBaseUrl, apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                                showModelPicker = true
                            },
                        ) {
                            if (state.loadingModels) {
                                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.size(6.dp))
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.size(4.dp))
                            }
                            Text(
                                if (hasLiveForProvider) {
                                    l10n("${state.discoveredModels.size} modelli disponibili", "${state.discoveredModels.size} models available")
                                } else {
                                    l10n("Cerca modelli disponibili", "Browse available models")
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (!hasLiveForProvider && !state.loadingModels &&
                                    (hasSavedKeyForProvider || apiKeyDraft.isNotBlank() || providerId == "OPENAI_COMPATIBLE")
                                ) {
                                    onFetchModels(providerId, customBaseUrl, apiKeyDraft.trim().takeIf { it.isNotEmpty() })
                                }
                                showModelPicker = true
                            }
                            .testTag("ai-model-selector-card"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = selectedModelOption?.displayName ?: model.ifBlank { activeProvider.defaultModel },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = model.ifBlank { activeProvider.defaultModel },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (supportsVision) VgTheme.colors.infoBg else VgTheme.colors.warningBg,
                            ) {
                                Text(
                                    text = if (supportsVision) "Vision ✓" else l10n("Solo testo", "Text only"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (supportsVision) VgTheme.colors.infoFg else VgTheme.colors.warningFg,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = l10n("Scegli modello", "Choose model"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Riga compatta Vision
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (supportsVision) {
                                l10n("Supporto immagini (Vision) attivo", "Image support (Vision) enabled")
                            } else {
                                l10n("Modello solo testo (Vision disattiva)", "Text-only model (Vision disabled)")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Switch(
                            checked = supportsVision,
                            onCheckedChange = { next ->
                                supportsVision = next
                                if (hasSavedKeyForProvider || !activeProvider.apiKeyRequired) {
                                    onSaveOnly(providerId, model.trim(), customBaseUrl.trim(), null, next)
                                }
                            },
                        )
                    }
                }

                // Esito verifica / errore
                state.statusMessage?.let { msg ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VgTheme.colors.successBg,
                        border = BorderStroke(1.dp, VgTheme.colors.successFg.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = VgTheme.colors.successFg,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
                state.errorMessage?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                // Un solo tasto primario «Verifica connessione» (auto-salva chiave/modello e testa in ~0,5 s)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            val keyToSave = apiKeyDraft.trim().takeIf { it.isNotEmpty() }
                            onSaveAndTest(providerId, model.trim(), customBaseUrl.trim(), keyToSave, supportsVision)
                            apiKeyDraft = ""
                        },
                        enabled = !state.testing && model.isNotBlank() &&
                            (hasSavedKeyForProvider || apiKeyDraft.isNotBlank() || !activeProvider.apiKeyRequired),
                        modifier = Modifier.testTag("ai-save-test-btn"),
                    ) {
                        if (state.testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                        }
                        Text(l10n("Verifica connessione", "Verify connection"))
                    }
                    Spacer(Modifier.weight(1f))
                    if (hasSavedKeyForProvider) {
                        TextButton(onClick = { confirmClearKey = true }) {
                            Text(l10n("Rimuovi chiave", "Remove key"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = l10n(
                            "100% opt-in · chiavi cifrate con Android Keystore (mai nei backup).",
                            "100% opt-in · keys encrypted with Android Keystore (never included in backups).",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { confirmClearWebCookies = true }) {
                        Text(l10n("Cancella cookie Web AI", "Clear Web AI cookies"), style = MaterialTheme.typography.labelSmall)
                    }
                    if (state.consentAccepted) {
                        TextButton(onClick = onResetConsent) {
                            Text(l10n("Revoca consenso", "Revoke consent"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))
    }

    if (confirmClearKey) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClearKey = false },
            title = {
                Text(
                    l10n(
                        "Rimuovi API Key ${activeProvider.label}?",
                        "Remove ${activeProvider.label} API Key?",
                    ),
                )
            },
            text = {
                Text(
                    l10n(
                        "La chiave cifrata salvata per ${activeProvider.label} verrà eliminata dal dispositivo.",
                        "The saved encrypted key for ${activeProvider.label} will be removed from this device.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearKey = false
                        onClearApiKey(providerId)
                    },
                ) {
                    Text(l10n("Rimuovi", "Remove"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearKey = false }) { Text(l10n("Annulla", "Cancel")) }
            },
        )
    }

    if (confirmClearWebCookies) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClearWebCookies = false },
            title = {
                Text(
                    l10n(
                        "Cancella cookie e sessioni Web AI?",
                        "Clear Web AI cookies and sessions?",
                    ),
                )
            },
            text = {
                Text(
                    l10n(
                        "Verranno disconnessi tutti gli account web (ChatGPT, Gemini, Claude, Perplexity) aperti nel pannello laterale.",
                        "All web accounts (ChatGPT, Gemini, Claude, Perplexity) signed in through the side panel will be signed out.",
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearWebCookies = false
                        onClearWebAiCookies()
                    },
                ) {
                    Text(l10n("Cancella", "Clear"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearWebCookies = false }) { Text(l10n("Annulla", "Cancel")) }
            },
        )
    }

    if (showModelPicker) {
        AiModelPickerDialog(
            providerLabel = activeProvider.label,
            currentModelId = model,
            models = effectiveModels,
            isLiveList = hasLiveForProvider,
            loading = state.loadingModels,
            errorMessage = state.modelsError,
            onRefresh = {
                onFetchModels(providerId, customBaseUrl, apiKeyDraft.trim().takeIf { it.isNotEmpty() })
            },
            onSelectModel = { picked ->
                model = picked.id
                supportsVision = picked.supportsVision
                showModelPicker = false
                val keyToSave = apiKeyDraft.trim().takeIf { it.isNotEmpty() }
                onSaveOnly(providerId, picked.id, customBaseUrl.trim(), keyToSave, picked.supportsVision)
                if (keyToSave != null) apiKeyDraft = ""
            },
            onDismiss = { showModelPicker = false },
        )
    }
}
