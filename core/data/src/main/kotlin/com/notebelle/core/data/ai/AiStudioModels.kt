package com.notebelle.core.data.ai

import com.notebelle.core.model.l10nText
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

enum class AiProviderType(
    val id: String,
    private val labelIt: String,
    private val labelEn: String = labelIt,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val apiKeyRequired: Boolean,
) {
    GEMINI(
        id = "GEMINI",
        labelIt = "Google Gemini (AI Studio)",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        apiKeyRequired = true,
    ),
    OPENROUTER(
        id = "OPENROUTER",
        labelIt = "OpenRouter",
        defaultModel = "google/gemini-2.5-flash",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        apiKeyRequired = true,
    ),
    OPENAI_COMPATIBLE(
        id = "OPENAI_COMPATIBLE",
        labelIt = "OpenAI-compatibile (Groq / Ollama)",
        labelEn = "OpenAI-compatible (Groq / Ollama)",
        defaultModel = "llama-3.3-70b-versatile",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        apiKeyRequired = false,
    );

    val label: String
        get() = l10nText(labelIt, labelEn)

    val presets: List<AiModelPreset>
        get() = when (this) {
            GEMINI -> listOf(
                AiModelPreset("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite", supportsVision = true, hint = l10nText("Veloce · Free tier", "Fast · Free tier")),
                AiModelPreset("gemini-flash-latest", "Gemini Flash (Latest)", supportsVision = true, hint = l10nText("Sempre aggiornato", "Always up to date")),
                AiModelPreset("gemini-3.8-flash", "Gemini 3.8 Flash", supportsVision = true, hint = l10nText("Avanzato", "Advanced")),
            )
            OPENROUTER -> listOf(
                AiModelPreset("google/gemini-2.5-flash", "Gemini 2.5 Flash", supportsVision = true, hint = l10nText("Multimodale veloce", "Fast multimodal")),
                AiModelPreset("openai/gpt-4o-mini", "GPT-4o mini", supportsVision = true, hint = l10nText("Economico · Vision", "Affordable · Vision")),
                AiModelPreset("anthropic/claude-3.5-sonnet", "Claude 3.5 Sonnet", supportsVision = true, hint = l10nText("Ottimo per studio/sintesi", "Great for study/summaries")),
                AiModelPreset("deepseek/deepseek-chat-v3-0324:free", "DeepSeek V3 (Free)", supportsVision = false, hint = l10nText("Gratuito · Solo testo", "Free · Text only")),
                AiModelPreset("deepseek/deepseek-r1:free", "DeepSeek R1 (Free)", supportsVision = false, hint = l10nText("Ragionamento · Solo testo", "Reasoning · Text only")),
                AiModelPreset("meta-llama/llama-3.3-70b-instruct:free", "Llama 3.3 70B (Free)", supportsVision = false, hint = l10nText("Gratuito · Solo testo", "Free · Text only")),
            )
            OPENAI_COMPATIBLE -> listOf(
                AiModelPreset("llama-3.3-70b-versatile", "Groq · Llama 3.3 70B", supportsVision = false, hint = l10nText("Ultraveloce · Solo testo", "Ultra-fast · Text only")),
                AiModelPreset("meta-llama/llama-4-scout-17b-16e-instruct", "Groq · Llama 4 Scout", supportsVision = true, hint = l10nText("Vision + veloce", "Vision + fast")),
                AiModelPreset("qwen2.5:14b", "Ollama · Qwen 2.5 14B", supportsVision = false, hint = l10nText("Locale LAN · Solo testo", "Local LAN · Text only")),
                AiModelPreset("qwen2.5vl:7b", "Ollama · Qwen 2.5 VL", supportsVision = true, hint = l10nText("Locale LAN · Vision", "Local LAN · Vision")),
            )
        }

    companion object {
        fun fromId(raw: String?): AiProviderType =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: GEMINI

        /**
         * Stima se un modello supporta immagini (Vision) in base ai preset noti o al nome del modello.
         * L'utente può comunque verificare/modificare il flag esplicitamente nelle Impostazioni AI.
         */
        fun inferVisionSupport(provider: AiProviderType, modelId: String): Boolean {
            val clean = modelId.trim()
            provider.presets.firstOrNull { it.id.equals(clean, ignoreCase = true) }?.let { return it.supportsVision }
            val lower = clean.lowercase()
            if (lower.isEmpty()) return provider == GEMINI
            if (lower.contains("deepseek-r1") || lower.contains("deepseek-chat") || lower.contains("deepseek-v3")) return false
            if (lower.contains("vision") || lower.contains("-vl") || lower.contains("vl:") ||
                lower.contains("gemini") || lower.contains("gpt-4o") || lower.contains("gpt-4.1") ||
                lower.contains("gpt-5") || lower.contains("o3") || lower.contains("o4-mini") ||
                lower.contains("claude-3") || lower.contains("claude-4") ||
                lower.contains("pixtral") || lower.contains("llava") || lower.contains("llama-4") ||
                lower.contains("gemma-3") || lower.contains("gemma3") ||
                lower.contains("gemma-4") || lower.contains("gemma4") ||
                lower.contains("mistral-small-3.1")
            ) return true
            return false
        }
    }

    fun presetDiscoveredModels(): List<AiDiscoveredModel> = presets.map { p ->
        val free = p.id.endsWith(":free") ||
            p.hint.contains("Grat", ignoreCase = true) ||
            p.hint.startsWith("Free", ignoreCase = true)
        AiDiscoveredModel(
            id = p.id,
            displayName = p.label,
            supportsVision = p.supportsVision,
            isFree = free,
            priceLabel = if (free) l10nText("Gratis", "Free") else null,
            description = p.hint,
        )
    }
}

data class AiModelPreset(
    val id: String,
    val label: String,
    val supportsVision: Boolean,
    val hint: String,
)

/**
 * Modello scoperto dinamicamente dall'API del provider (o dai preset curati offline).
 */
data class AiDiscoveredModel(
    val id: String,
    val displayName: String,
    val supportsVision: Boolean,
    val isFree: Boolean = false,
    val contextLength: Int? = null,
    val priceLabel: String? = null,
    val description: String = "",
)

enum class AiResponseStyle(
    val id: String,
    private val labelIt: String,
    private val labelEn: String,
    private val promptDirectiveIt: String,
    private val promptDirectiveEn: String,
) {
    CONCISE(
        id = "CONCISE",
        labelIt = "Conciso",
        labelEn = "Concise",
        promptDirectiveIt = "Stile richiesto: breve, diretto ed essenziale, senza preamboli o ripetizioni.",
        promptDirectiveEn = "Requested style: brief, direct, and essential, without preambles or repetition.",
    ),
    BALANCED(
        id = "BALANCED",
        labelIt = "Bilanciato",
        labelEn = "Balanced",
        promptDirectiveIt = "Stile richiesto: chiaro, ordinato ed equilibrato.",
        promptDirectiveEn = "Requested style: clear, well-organized, and balanced.",
    ),
    DETAILED(
        id = "DETAILED",
        labelIt = "Dettagliato",
        labelEn = "Detailed",
        promptDirectiveIt = "Stile richiesto: approfondito e didattico, con esempi concreti e spiegazione dei passaggi.",
        promptDirectiveEn = "Requested style: thorough and educational, with concrete examples and step-by-step explanations.",
    ),
    EXAM_SCHEMA(
        id = "EXAM_SCHEMA",
        labelIt = "Schema d'esame",
        labelEn = "Study outline",
        promptDirectiveIt = "Stile richiesto: schema universitario pronto da studiare, con definizioni rigorose, parole chiave in grassetto ed elenchi strutturati.",
        promptDirectiveEn = "Requested style: university study outline ready for exam prep, with rigorous definitions, bold keywords, and structured lists.",
    );

    val label: String
        get() = l10nText(labelIt, labelEn)

    val promptDirective: String
        get() = l10nText(promptDirectiveIt, promptDirectiveEn)

    companion object {
        fun fromId(raw: String?): AiResponseStyle =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

enum class AiWebServicePref(
    val id: String,
    private val labelIt: String,
    private val labelEn: String = labelIt,
    val url: String,
    val packageName: String,
) {
    API_CHAT("API_CHAT", "Chat integrata (API)", "Built-in Chat (API)", "", ""),
    CHATGPT("CHATGPT", "ChatGPT", "ChatGPT", "https://chatgpt.com", "com.openai.chatgpt"),
    GEMINI("GEMINI", "Gemini", "Gemini", "https://gemini.google.com/app", "com.google.android.apps.bard"),
    CLAUDE("CLAUDE", "Claude", "Claude", "https://claude.ai", "com.anthropic.claude"),
    PERPLEXITY("PERPLEXITY", "Perplexity", "Perplexity", "https://www.perplexity.ai", "ai.perplexity.app.android"),
    CUSTOM("CUSTOM", "Sito AI personalizzato", "Custom AI site", "", "");

    val label: String
        get() = l10nText(labelIt, labelEn)

    val isEmbeddedWeb: Boolean
        get() = this != API_CHAT

    fun resolvedUrl(customUrl: String): String =
        if (this == CUSTOM) customUrl.trim() else url

    companion object {
        fun fromId(raw: String?): AiWebServicePref =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: API_CHAT
    }
}

data class AiStudioConfig(
    val provider: AiProviderType = AiProviderType.GEMINI,
    val model: String = AiProviderType.GEMINI.defaultModel,
    val apiKey: String = "",
    val customBaseUrl: String = "",
    val supportsVision: Boolean = true,
    val consentAccepted: Boolean = false,
    val responseStyle: AiResponseStyle = AiResponseStyle.BALANCED,
    val webService: AiWebServicePref = AiWebServicePref.API_CHAT,
    val customWebUrl: String = "",
) {
    val isConfigured: Boolean
        get() = model.isNotBlank() && (!provider.apiKeyRequired || apiKey.isNotBlank()) &&
            (provider != AiProviderType.OPENAI_COMPATIBLE || customBaseUrl.isNotBlank())

    val effectiveBaseUrl: String
        get() = when (provider) {
            AiProviderType.GEMINI -> provider.defaultBaseUrl
            AiProviderType.OPENROUTER -> provider.defaultBaseUrl
            AiProviderType.OPENAI_COMPATIBLE -> customBaseUrl.trim().ifBlank { provider.defaultBaseUrl }.trimEnd('/')
        }
}

@Serializable
data class AiQuizQuestion(
    val question: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String = "",
    val selectedIndex: Int = -1,
)

@Serializable
data class AiChatMessage(
    val role: String, // "user" | "assistant"
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val hasImage: Boolean = false,
)

@Serializable
data class AiChatSession(
    val id: String,
    val title: String = "Nuova chat",
    val messages: List<AiChatMessage> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class AiNoteStudioState(
    val summary: String = "",
    val keyPoints: String = "",
    val quiz: List<AiQuizQuestion> = emptyList(),
    val chatMessages: List<AiChatMessage> = emptyList(),
    val chatSessions: List<AiChatSession> = emptyList(),
    val activeChatSessionId: String = "",
    val updatedAtMs: Long = 0L,
) {
    fun normalizedSessions(): List<AiChatSession> {
        if (chatSessions.isNotEmpty()) return chatSessions
        if (chatMessages.isNotEmpty()) {
            val title = chatMessages.firstOrNull { it.role == "user" }?.content
                ?.lineSequence()?.firstOrNull()?.trim()?.take(36).orEmpty()
                .ifBlank { l10nText("Chat precedente", "Previous chat") }
            return listOf(
                AiChatSession(
                    id = "legacy",
                    title = title,
                    messages = chatMessages,
                    updatedAtMs = updatedAtMs,
                ),
            )
        }
        return emptyList()
    }

    fun activeSession(): AiChatSession? {
        val list = normalizedSessions()
        return list.firstOrNull { it.id == activeChatSessionId } ?: list.firstOrNull()
    }
}

/**
 * Salva e ricarica per ogni singola nota l'ultimo riassunto, i punti chiave, il quiz
 * (incluso lo stato delle risposte date) e la cronologia chat in `<docDir>/ai_studio_state.json`.
 */
object AiNoteStateStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private const val FILE_NAME = "ai_studio_state.json"

    fun load(docDir: File): AiNoteStudioState {
        val file = File(docDir, FILE_NAME)
        if (!file.exists()) return AiNoteStudioState()
        return runCatching {
            json.decodeFromString(AiNoteStudioState.serializer(), file.readText(Charsets.UTF_8))
        }.getOrDefault(AiNoteStudioState())
    }

    fun save(docDir: File, state: AiNoteStudioState) {
        runCatching {
            if (!docDir.exists()) docDir.mkdirs()
            val target = File(docDir, FILE_NAME)
            val tmp = File(docDir, "$FILE_NAME.tmp")
            val payload = json.encodeToString(
                AiNoteStudioState.serializer(),
                state.copy(updatedAtMs = System.currentTimeMillis()),
            )
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun clear(docDir: File) {
        runCatching { File(docDir, FILE_NAME).delete() }
    }
}
