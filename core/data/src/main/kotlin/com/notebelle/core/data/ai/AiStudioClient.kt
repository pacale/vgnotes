package com.notebelle.core.data.ai

import com.notebelle.core.data.network.LanCleartextPolicy
import com.notebelle.core.model.l10nText
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class AiStudioResult(
    val text: String,
    val visionUsed: Boolean = false,
    val visionSkippedNotice: String? = null,
)

/**
 * Client HTTP nativo per AI Studio (100% opt-in):
 * - Google Gemini REST API (`generativelanguage.googleapis.com`)
 * - OpenRouter (`openrouter.ai/api/v1/chat/completions`)
 * - Endpoint OpenAI-compatibile personalizzato (Groq, Ollama LAN, LM Studio, DeepSeek, ecc.)
 *
 * Supporta immagini (Vision) solo quando il modello configurato dichiara `supportsVision = true`;
 * altrimenti dichiara esplicitamente che Vision non è disponibile e invia solo il contesto testuale.
 */
object AiStudioClient {

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Resolver DNS IPv4-first: evita timeout da 60-120s su reti Wi-Fi con record AAAA IPv6
     * non instradabili (dove altrimenti OkHttp prova 8 indirizzi IPv6 prima di passare a IPv4).
     */
    private val ipv4FirstDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val all = Dns.SYSTEM.lookup(hostname)
            val v4 = all.filterIsInstance<Inet4Address>()
            val v6 = all.filterNot { it is Inet4Address }
            return if (v4.isNotEmpty()) v4 + v6 else all
        }
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .addInterceptor(LanCleartextPolicy.okHttpInterceptor())
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val probeHttp: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(ipv4FirstDns)
            .addInterceptor(LanCleartextPolicy.okHttpInterceptor())
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(2500, TimeUnit.MILLISECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .callTimeout(3200, TimeUnit.MILLISECONDS)
            .build()
    }

    private data class CachedModels(val models: List<AiDiscoveredModel>, val fetchedAtMs: Long)
    private const val MODELS_CACHE_TTL_MS = 60 * 60 * 1000L
    private val modelsCache = java.util.concurrent.ConcurrentHashMap<String, CachedModels>()

    private fun modelsCacheKey(config: AiStudioConfig): String =
        "${config.provider.id}|${config.effectiveBaseUrl}|${config.apiKey.trim().hashCode()}"

    fun getCachedModels(config: AiStudioConfig): List<AiDiscoveredModel>? {
        val entry = modelsCache[modelsCacheKey(config)] ?: return null
        if (System.currentTimeMillis() - entry.fetchedAtMs > MODELS_CACHE_TTL_MS) return null
        return entry.models
    }

    fun clearModelsCache() {
        modelsCache.clear()
    }

    private const val MAX_CONTEXT_CHARS = 90_000

    /**
     * Recupera dinamicamente i modelli realmente disponibili per la chiave API selezionata (con cache in RAM 10 min):
     * - OpenRouter: verifica `/auth/key` e filtra `:free` per account Free Tier / senza crediti
     * - Google Gemini: filtra modelli chat/studio e verifica in parallelo quali rispondono con la chiave
     * - OpenAI-compat (Groq, OpenAI, LM Studio, DeepSeek, Ollama): `GET {base}/models` + fallback Ollama `/api/tags`
     */
    suspend fun fetchModels(
        config: AiStudioConfig,
        forceRefresh: Boolean = false,
    ): Result<List<AiDiscoveredModel>> = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            getCachedModels(config)?.let { return@withContext Result.success(it) }
        }
        runCatching {
            val fetched = when (config.provider) {
                AiProviderType.OPENROUTER -> fetchOpenRouterModels(config)
                AiProviderType.GEMINI -> fetchGeminiModels(config)
                AiProviderType.OPENAI_COMPATIBLE -> fetchOpenAiCompatModels(config)
            }
            if (fetched.isNotEmpty()) {
                modelsCache[modelsCacheKey(config)] = CachedModels(fetched, System.currentTimeMillis())
            }
            fetched
        }
    }

    private fun fetchOpenRouterModels(config: AiStudioConfig): List<AiDiscoveredModel> {
        require(config.apiKey.isNotBlank()) {
            l10nText(
                "Inserisci prima la tua API Key OpenRouter per caricare i modelli disponibili per la tua chiave.",
                "Enter your OpenRouter API key first to load the models available for your key.",
            )
        }
        val base = config.effectiveBaseUrl.trimEnd('/')
        val key = config.apiKey.trim()

        // 1) Verifica validità chiave e piano (Free Tier vs crediti pagati) via /auth/key
        val authReq = Request.Builder()
            .url("$base/auth/key")
            .get()
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://vgnotes.app")
            .header("X-Title", "VGnotes")
            .build()
        val onlyFreeModels: Boolean = http.newCall(authReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(formatHttpError(resp.code, raw, config))
            }
            isOpenRouterKeyFreeOnly(raw)
        }

        // 2) Scarica il catalogo modelli e filtra in base a cosa può usare realmente questa chiave
        val url = "$base/models"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://vgnotes.app")
            .header("X-Title", "VGnotes")
            .build()
        val all = http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(formatHttpError(resp.code, raw, config))
            }
            parseOpenRouterModelsJson(raw)
        }
        return if (onlyFreeModels) all.filter { it.isFree } else all
    }

    internal fun isOpenRouterKeyFreeOnly(authKeyRawJson: String): Boolean {
        val data = runCatching {
            jsonParser.parseToJsonElement(authKeyRawJson).jsonObject["data"]?.jsonObject
        }.getOrNull() ?: return false
        val isFreeTier = data["is_free_tier"]?.jsonPrimitive?.booleanOrNull == true
        val limitRemaining = data["limit_remaining"]?.jsonPrimitive?.doubleOrNull
        if (limitRemaining != null && limitRemaining <= 0.0) return true
        return isFreeTier
    }

    private suspend fun fetchGeminiModels(config: AiStudioConfig): List<AiDiscoveredModel> {
        require(config.apiKey.isNotBlank()) {
            l10nText(
                "Inserisci prima la tua API Key Google Gemini per caricare i modelli disponibili per la tua chiave.",
                "Enter your Google Gemini API key first to load the models available for your key.",
            )
        }
        val key = config.apiKey.trim()
        val url = "${config.effectiveBaseUrl.trimEnd('/')}/models?pageSize=100"
        val req = Request.Builder()
            .url(url)
            .get()
            .header("x-goog-api-key", key)
            .build()
        val candidates = http.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException(formatHttpError(resp.code, raw, config))
            }
            parseGeminiModelsJson(raw)
        }
        if (candidates.isEmpty()) return emptyList()

        // Verifica reale in parallelo quali modelli sono effettivamente abilitati su QUESTA chiave
        // (esclude 404 deprecati per nuove chiavi es. gemini-2.5-flash e 429 quota=0 solo a pagamento).
        // `maxOutputTokens=1` riduce al minimo la latenza del probe (~150-500ms).
        val probeBody = """{"contents":[{"role":"user","parts":[{"text":"hi"}]}],"generationConfig":{"maxOutputTokens":1}}"""
        val verified = coroutineScope {
            candidates.map { model ->
                async(Dispatchers.IO) {
                    val mUrl = "${config.effectiveBaseUrl.trimEnd('/')}/models/${model.id}:generateContent"
                    val mReq = Request.Builder()
                        .url(mUrl)
                        .header("x-goog-api-key", key)
                        .post(probeBody.toRequestBody(JSON_MEDIA))
                        .build()
                    val code = runCatching {
                        probeHttp.newCall(mReq).execute().use { it.code }
                    }.getOrDefault(-1)
                    // 200 OK = pienamente funzionante; 503 = abilitato sul piano ma temporaneamente carico
                    if (code in 200..299 || code == 503) model else null
                }
            }.awaitAll().filterNotNull()
        }
        return verified.ifEmpty { candidates }
    }

    private fun fetchOpenAiCompatModels(config: AiStudioConfig): List<AiDiscoveredModel> {
        val base = config.effectiveBaseUrl.trimEnd('/')
        val modelsUrl = when {
            base.endsWith("/chat/completions") -> base.removeSuffix("/chat/completions") + "/models"
            base.endsWith("/models") -> base
            else -> "$base/models"
        }
        val reqBuilder = Request.Builder().url(modelsUrl).get()
        if (config.apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        val primaryError: Throwable? = try {
            http.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val parsed = parseOpenAiModelsJson(raw)
                    if (parsed.isNotEmpty()) return parsed
                }
                IllegalStateException(formatHttpError(resp.code, raw, config))
            }
        } catch (t: Throwable) {
            t
        }

        // Fallback automatico Ollama: GET {origin}/api/tags
        val ollamaTagsUrl = deriveOllamaTagsUrl(base)
        if (ollamaTagsUrl != null) {
            runCatching {
                val ollamaReq = Request.Builder().url(ollamaTagsUrl).get().build()
                http.newCall(ollamaReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val parsed = parseOllamaTagsJson(resp.body?.string().orEmpty())
                        if (parsed.isNotEmpty()) return parsed
                    }
                }
            }
        }
        throw primaryError ?: IllegalStateException(
            l10nText(
                "Nessun modello restituito dall'endpoint $modelsUrl",
                "No models returned by endpoint $modelsUrl",
            ),
        )
    }

    private fun deriveOllamaTagsUrl(baseUrl: String): String? {
        val trimmed = baseUrl.trim().trimEnd('/')
        val schemeIdx = trimmed.indexOf("://")
        if (schemeIdx < 0) return null
        val pathStart = trimmed.indexOf('/', schemeIdx + 3)
        val origin = if (pathStart > 0) trimmed.substring(0, pathStart) else trimmed
        return if (trimmed.contains("11434") || trimmed.endsWith("/v1")) "$origin/api/tags" else null
    }

    internal fun parseOpenRouterModelsJson(rawJson: String): List<AiDiscoveredModel> {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val data = root["data"]?.jsonArray ?: return emptyList()
        val list = ArrayList<AiDiscoveredModel>(data.size)
        for (el in data) {
            val obj = el as? JsonObject ?: continue
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty()) continue
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { id }
            val ctx = obj["context_length"]?.jsonPrimitive?.intOrNull
            val arch = obj["architecture"] as? JsonObject
            val inputModalities = (arch?.get("input_modalities") as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }
                .orEmpty()
            val modalityStr = arch?.get("modality")?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
            val supportsVision = when {
                inputModalities.isNotEmpty() -> inputModalities.any { it == "image" || it == "video" }
                modalityStr.isNotEmpty() -> modalityStr.substringBefore("->").contains("image")
                else -> AiProviderType.inferVisionSupport(AiProviderType.OPENROUTER, id)
            }
            val pricing = obj["pricing"] as? JsonObject
            val promptPrice = pricing?.get("prompt")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val completionPrice = pricing?.get("completion")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
            val isFree = id.endsWith(":free", ignoreCase = true) ||
                (promptPrice != null && promptPrice <= 0.0 && (completionPrice == null || completionPrice <= 0.0))
            val priceLabel = when {
                isFree -> l10nText("Gratis", "Free")
                promptPrice != null && promptPrice > 0.0 -> {
                    val perMillion = promptPrice * 1_000_000.0
                    if (perMillion < 0.01) "<\$0.01/1M"
                    else String.format(java.util.Locale.US, "\$%.2f/1M", perMillion)
                }
                else -> null
            }
            list += AiDiscoveredModel(
                id = id,
                displayName = name,
                supportsVision = supportsVision,
                isFree = isFree,
                contextLength = ctx,
                priceLabel = priceLabel,
            )
        }
        return list.distinctBy { it.id }.sortedWith(
            compareByDescending<AiDiscoveredModel> { it.isFree }
                .thenByDescending { it.supportsVision }
                .thenBy { it.displayName.lowercase() },
        )
    }

    internal fun parseGeminiModelsJson(rawJson: String): List<AiDiscoveredModel> {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val models = root["models"]?.jsonArray ?: return emptyList()
        val list = ArrayList<AiDiscoveredModel>(models.size)
        for (el in models) {
            val obj = el as? JsonObject ?: continue
            val methods = (obj["supportedGenerationMethods"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                .orEmpty()
            if (methods.isNotEmpty() && methods.none { it.equals("generateContent", ignoreCase = true) }) {
                continue
            }
            val rawName = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val id = rawName.removePrefix("models/")
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            // Esclude modelli non adatti a chat/studio testo+vision (TTS, generazione immagini, musica, robotica, trascrizione, agenti speciali)
            if (lower.contains("embedding") || lower.contains("aqa") || lower.contains("imagen") ||
                lower.contains("veo") || lower.contains("tts") || lower.contains("image") ||
                lower.contains("nano-banana") || lower.contains("lyria") || lower.contains("transcribe") ||
                lower.contains("robotics") || lower.contains("computer-use") || lower.contains("deep-research") ||
                lower.contains("customtools") || lower.contains("antigravity") || lower.contains("omni")
            ) {
                continue
            }
            val displayName = obj["displayName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { id }
            val ctx = obj["inputTokenLimit"]?.jsonPrimitive?.intOrNull
            val desc = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().take(120)
            val supportsVision = AiProviderType.inferVisionSupport(AiProviderType.GEMINI, id)
            val isFlashOrGemma = lower.contains("flash") || lower.contains("gemma")
            list += AiDiscoveredModel(
                id = id,
                displayName = displayName,
                supportsVision = supportsVision,
                isFree = isFlashOrGemma,
                contextLength = ctx,
                priceLabel = if (isFlashOrGemma) "Free tier" else null,
                description = desc,
            )
        }
        return list.distinctBy { it.id }.sortedWith(
            compareByDescending<AiDiscoveredModel> { it.id.contains("3.5") || it.id.contains("3.8") || it.id.contains("flash-latest") }
                .thenByDescending { it.id.contains("3.") || it.id.contains("gemini-3") || it.id.contains("gemini-4") }
                .thenByDescending { it.id.contains("flash") }
                .thenBy { it.id },
        )
    }

    internal fun parseOpenAiModelsJson(rawJson: String): List<AiDiscoveredModel> {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val data = root["data"]?.jsonArray ?: return emptyList()
        val list = ArrayList<AiDiscoveredModel>(data.size)
        for (el in data) {
            val obj = el as? JsonObject ?: continue
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty()) continue
            val lower = id.lowercase()
            if (lower.contains("whisper") || lower.contains("tts") || lower.contains("embedding") ||
                lower.contains("moderation") || lower.contains("dall-e") || lower.contains("guard") ||
                lower.contains("sora") || lower.contains("realtime") || lower.contains("transcribe") ||
                lower.contains("playai") || lower.contains("audio-preview")
            ) {
                continue
            }
            val owner = obj["owned_by"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val ctx = obj["context_window"]?.jsonPrimitive?.intOrNull
                ?: obj["context_length"]?.jsonPrimitive?.intOrNull
            val supportsVision = AiProviderType.inferVisionSupport(AiProviderType.OPENAI_COMPATIBLE, id)
            list += AiDiscoveredModel(
                id = id,
                displayName = id.substringAfterLast('/'),
                supportsVision = supportsVision,
                isFree = false,
                contextLength = ctx,
                description = if (owner.isNotBlank()) "by $owner" else "",
            )
        }
        return list.distinctBy { it.id }.sortedWith(
            compareByDescending<AiDiscoveredModel> { it.supportsVision }
                .thenBy { it.id.lowercase() },
        )
    }

    internal fun parseOllamaTagsJson(rawJson: String): List<AiDiscoveredModel> {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val models = root["models"]?.jsonArray ?: return emptyList()
        val list = ArrayList<AiDiscoveredModel>(models.size)
        for (el in models) {
            val obj = el as? JsonObject ?: continue
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (name.isEmpty()) continue
            val details = obj["details"] as? JsonObject
            val paramSize = details?.get("parameter_size")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val supportsVision = AiProviderType.inferVisionSupport(AiProviderType.OPENAI_COMPATIBLE, name)
            list += AiDiscoveredModel(
                id = name,
                displayName = name,
                supportsVision = supportsVision,
                isFree = true,
                priceLabel = l10nText("Locale", "Local"),
                description = if (paramSize.isNotBlank()) "Ollama · $paramSize" else l10nText("Ollama locale", "Local Ollama"),
            )
        }
        return list.distinctBy { it.id }.sortedBy { it.id.lowercase() }
    }

    suspend fun testConnection(config: AiStudioConfig): Result<String> = withContext(Dispatchers.IO) {
        val resp = complete(
            config = config,
            systemPrompt = l10nText(
                "Rispondi in una sola breve frase di conferma in italiano.",
                "Reply with a single short confirmation sentence in English.",
            ),
            userPrompt = l10nText(
                "Rispondi esattamente: Connessione VGnotes AI Studio riuscita.",
                "Reply exactly: VGnotes AI Studio connection successful.",
            ),
            history = emptyList(),
            imageJpegBytes = null,
            maxOutputTokens = 512,
        )
        resp.map { it.text.trim().ifBlank { l10nText("Connessione riuscita.", "Connection successful.") } }
    }

    suspend fun generateSummary(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
        imageJpegBytes: ByteArray? = null,
    ): Result<AiStudioResult> = withContext(Dispatchers.IO) {
        val sys = l10nText(
            it = """Sei un tutor universitario esperto integrato in VGnotes.
Scrivi un riassunto chiaro, ordinato e strutturato in italiano (o nella lingua del documento se diversa).
Usa titoli brevi e punti elenco leggibili, senza inventare concetti assenti dal materiale fornito.
${config.responseStyle.promptDirective}""",
            en = """You are an expert university tutor built into VGnotes.
Write a clear, well-organized, structured summary in English (or in the document's language if different).
Use short headings and readable bullet points, without inventing concepts absent from the provided material.
${config.responseStyle.promptDirective}""",
        )
        val user = buildContextPrompt(
            title = documentTitle,
            contextText = contextText,
            instruction = l10nText(
                "Produci un riassunto strutturato completo del materiale sopra.",
                "Produce a complete structured summary of the material above.",
            ),
            hasImage = imageJpegBytes != null && config.supportsVision,
        )
        complete(config, sys, user, emptyList(), imageJpegBytes, maxOutputTokens = 4096)
    }

    suspend fun generateKeyPoints(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
        imageJpegBytes: ByteArray? = null,
    ): Result<AiStudioResult> = withContext(Dispatchers.IO) {
        val sys = l10nText(
            it = """Sei un tutor universitario integrato in VGnotes.
Estrai uno schema sintetico pronto da inserire negli appunti: definizioni chiave, concetti essenziali, formule/regole e collegamenti logici.
Usa elenchi puntati compatti (•) e frasi brevi ad alta densità informativa.
${config.responseStyle.promptDirective}""",
            en = """You are a university tutor built into VGnotes.
Extract a concise study outline ready to paste into notes: key definitions, essential concepts, formulas/rules, and logical connections.
Use compact bullet points (•) and short, information-dense sentences.
${config.responseStyle.promptDirective}""",
        )
        val user = buildContextPrompt(
            title = documentTitle,
            contextText = contextText,
            instruction = l10nText(
                "Estrai i punti chiave e lo schema di studio pronti da incollare nella nota.",
                "Extract the key points and study outline ready to paste into the note.",
            ),
            hasImage = imageJpegBytes != null && config.supportsVision,
        )
        complete(config, sys, user, emptyList(), imageJpegBytes, maxOutputTokens = 4096)
    }

    suspend fun generateQuiz(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
        questionCount: Int = 5,
        imageJpegBytes: ByteArray? = null,
    ): Result<Pair<List<AiQuizQuestion>, String?>> = withContext(Dispatchers.IO) {
        val count = questionCount.coerceIn(3, 10)
        val sys = l10nText(
            it = """Sei un docente universitario che prepara quiz di autovalutazione per VGnotes.
Restituisci ESCLUSIVAMENTE un array JSON valido (nessun testo prima o dopo, niente markdown) con esattamente $count oggetti nel formato:
[{"question":"...","options":["A","B","C","D"],"correctIndex":0,"explanation":"..."}]
Regole:
- 4 opzioni plausibili per domanda, 1 sola corretta (`correctIndex` tra 0 e 3).
- `explanation` breve e chiara (1-2 frasi).
- Lingua: stessa lingua del materiale (italiano di default).""",
            en = """You are a university professor preparing self-assessment quizzes for VGnotes.
Return EXCLUSIVELY a valid JSON array (no text before or after, no markdown) with exactly $count objects in this format:
[{"question":"...","options":["A","B","C","D"],"correctIndex":0,"explanation":"..."}]
Rules:
- 4 plausible options per question, only 1 correct (`correctIndex` between 0 and 3).
- Brief, clear `explanation` (1-2 sentences).
- Language: same language as the material (English by default).""",
        )
        val user = buildContextPrompt(
            title = documentTitle,
            contextText = contextText,
            instruction = l10nText(
                "Genera $count domande d'esame a scelta multipla basate sul materiale sopra in puro JSON.",
                "Generate $count multiple-choice exam questions based on the material above in pure JSON.",
            ),
            hasImage = imageJpegBytes != null && config.supportsVision,
        )
        val res = complete(
            config = config,
            systemPrompt = sys,
            userPrompt = user,
            history = emptyList(),
            imageJpegBytes = imageJpegBytes,
            maxOutputTokens = 4096,
            jsonResponse = config.provider == AiProviderType.GEMINI,
        )
        res.mapCatching { out ->
            val questions = parseQuizJson(out.text)
            if (questions.isEmpty()) {
                throw IllegalStateException(
                    l10nText(
                        "Il modello non ha restituito domande nel formato previsto. Riprova o cambia modello.",
                        "The model did not return questions in the expected format. Try again or switch models.",
                    ),
                )
            }
            questions to out.visionSkippedNotice
        }
    }

    suspend fun askChat(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
        history: List<AiChatMessage>,
        userQuestion: String,
        imageJpegBytes: ByteArray? = null,
    ): Result<AiStudioResult> = withContext(Dispatchers.IO) {
        val sys = buildChatSystemPrompt(config, documentTitle, contextText)
        val cleanQuestion = userQuestion.trim().ifBlank {
            l10nText("Spiegami questo contenuto.", "Explain this content to me.")
        }
        complete(config, sys, cleanQuestion, history.takeLast(12), imageJpegBytes, maxOutputTokens = 4096)
    }

    /**
     * Chat con streaming SSE parola-per-parola (Gemini `:streamGenerateContent?alt=sse` e OpenRouter/OpenAI `"stream": true`).
     * Chiama `onDelta(accumulatedText)` ad ogni chunk visibile e restituisce il risultato finale completo.
     */
    suspend fun askChatStream(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
        history: List<AiChatMessage>,
        userQuestion: String,
        imageJpegBytes: ByteArray? = null,
        onDelta: (accumulatedText: String) -> Unit,
    ): Result<AiStudioResult> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.model.isNotBlank()) {
                l10nText(
                    "Nessun modello AI configurato. Apri Impostazioni → AI Studio.",
                    "No AI model configured. Open Settings → AI Studio.",
                )
            }
            if (config.provider.apiKeyRequired) {
                require(config.apiKey.isNotBlank()) {
                    l10nText(
                        "API Key mancante per ${config.provider.label}. Inseriscila in Impostazioni → AI Studio.",
                        "Missing API Key for ${config.provider.label}. Enter it in Settings → AI Studio.",
                    )
                }
            }
            val sys = buildChatSystemPrompt(config, documentTitle, contextText)
            val cleanQuestion = userQuestion.trim().ifBlank {
                l10nText("Spiegami questo contenuto.", "Explain this content to me.")
            }
            val canSendImage = imageJpegBytes != null && imageJpegBytes.isNotEmpty() && config.supportsVision
            val visionNotice = if (imageJpegBytes != null && imageJpegBytes.isNotEmpty() && !config.supportsVision) {
                l10nText(
                    "Il modello «${config.model}» è configurato come solo testo (Vision non disponibile): l'immagine non è stata inviata.",
                    "Model \"${config.model}\" is configured as text-only (Vision unavailable): the image was not sent.",
                )
            } else null
            val imageBase64 = if (canSendImage) Base64.getEncoder().encodeToString(imageJpegBytes) else null

            val request = when (config.provider) {
                AiProviderType.GEMINI -> buildGeminiRequest(
                    config = config,
                    systemPrompt = sys,
                    userPrompt = cleanQuestion,
                    history = history.takeLast(12),
                    imageBase64 = imageBase64,
                    maxOutputTokens = 4096,
                    stream = true,
                )
                AiProviderType.OPENROUTER,
                AiProviderType.OPENAI_COMPATIBLE,
                -> buildOpenAiCompatRequest(
                    config = config,
                    systemPrompt = sys,
                    userPrompt = cleanQuestion,
                    history = history.takeLast(12),
                    imageBase64 = imageBase64,
                    maxOutputTokens = 4096,
                    stream = true,
                )
            }

            val accumulated = StringBuilder()
            val fallbackReasoning = StringBuilder()
            val call = http.newCall(request)
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val rawBody = response.body?.string().orEmpty()
                        throw IllegalStateException(formatHttpError(response.code, rawBody, config))
                    }
                    val contentType = response.header("Content-Type").orEmpty().lowercase()
                    val body = response.body ?: throw IllegalStateException(
                        l10nText("Risposta vuota dal server.", "Empty response from server."),
                    )
                    if (!contentType.contains("event-stream")) {
                        // Alcuni endpoint OpenAI-compat ignorano stream=true e restituiscono JSON classico
                        val raw = body.string()
                        val text = when (config.provider) {
                            AiProviderType.GEMINI -> parseGeminiResponse(raw)
                            else -> parseOpenAiResponse(raw)
                        }
                        if (text.isBlank()) {
                            throw IllegalStateException(
                                l10nText(
                                    "Il modello «${config.model}» ha restituito una risposta vuota.",
                                    "Model \"${config.model}\" returned an empty response.",
                                ),
                            )
                        }
                        onDelta(text.trim())
                        return@runCatching AiStudioResult(text.trim(), imageBase64 != null, visionNotice)
                    }
                    val source = body.source()
                    while (!source.exhausted()) {
                        if (coroutineContext[kotlinx.coroutines.Job]?.isActive == false) {
                            call.cancel()
                            break
                        }
                        val line = source.readUtf8Line() ?: break
                        val trimmed = line.trim()
                        if (!trimmed.startsWith("data:")) continue
                        val payload = trimmed.removePrefix("data:").trim()
                        if (payload.isEmpty() || payload == "[DONE]") continue
                        val delta = when (config.provider) {
                            AiProviderType.GEMINI -> parseGeminiResponse(payload)
                            else -> parseOpenAiStreamDelta(payload, fallbackReasoning)
                        }
                        if (delta.isNotEmpty()) {
                            accumulated.append(delta)
                            onDelta(accumulated.toString())
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                call.cancel()
                throw ce
            }

            val finalText = accumulated.toString().trim().ifBlank { fallbackReasoning.toString().trim() }
            if (finalText.isBlank()) {
                throw IllegalStateException(
                    l10nText(
                        "Il modello «${config.model}» ha restituito una risposta vuota. Prova un altro modello.",
                        "Model \"${config.model}\" returned an empty response. Try another model.",
                    ),
                )
            }
            AiStudioResult(
                text = finalText,
                visionUsed = imageBase64 != null,
                visionSkippedNotice = visionNotice,
            )
        }
    }

    private fun buildChatSystemPrompt(
        config: AiStudioConfig,
        documentTitle: String,
        contextText: String,
    ): String = buildString {
        append(
            l10nText(
                "Sei l'assistente di studio AI integrato in VGnotes. Rispondi in modo chiaro, preciso e didattico basandoti sul materiale della nota.\n",
                "You are the AI study assistant built into VGnotes. Answer clearly, accurately, and didactically based on the note's material.\n",
            ),
        )
        append(config.responseStyle.promptDirective).append('\n')
        if (documentTitle.isNotBlank()) append(l10nText("Titolo nota: ", "Note title: ")).append(documentTitle).append('\n')
        val trimmedCtx = contextText.trim().take(MAX_CONTEXT_CHARS)
        if (trimmedCtx.isNotEmpty()) {
            append(l10nText("--- CONTESTO NOTA ---\n", "--- NOTE CONTEXT ---\n"))
            append(trimmedCtx)
            append(l10nText("\n--- FINE CONTESTO ---", "\n--- END CONTEXT ---"))
        }
    }

    private fun buildContextPrompt(
        title: String,
        contextText: String,
        instruction: String,
        hasImage: Boolean,
    ): String = buildString {
        if (title.isNotBlank()) append(l10nText("Titolo documento: ", "Document title: ")).append(title).append("\n\n")
        val trimmed = contextText.trim().take(MAX_CONTEXT_CHARS)
        if (trimmed.isNotEmpty()) {
            append(l10nText("Materiale:\n", "Material:\n")).append(trimmed).append("\n\n")
        } else if (hasImage) {
            append(
                l10nText(
                    "Analizza attentamente l'immagine allegata (appunti/pagina/grafico).\n\n",
                    "Carefully analyze the attached image (notes/page/chart).\n\n",
                ),
            )
        }
        append(instruction)
    }

    private fun complete(
        config: AiStudioConfig,
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatMessage>,
        imageJpegBytes: ByteArray?,
        maxOutputTokens: Int,
        jsonResponse: Boolean = false,
    ): Result<AiStudioResult> = runCatching {
        require(config.model.isNotBlank()) {
            l10nText(
                "Nessun modello AI configurato. Apri Impostazioni → AI Studio.",
                "No AI model configured. Open Settings → AI Studio.",
            )
        }
        if (config.provider.apiKeyRequired) {
            require(config.apiKey.isNotBlank()) {
                l10nText(
                    "API Key mancante per ${config.provider.label}. Inseriscila in Impostazioni → AI Studio.",
                    "Missing API Key for ${config.provider.label}. Enter it in Settings → AI Studio.",
                )
            }
        }

        val canSendImage = imageJpegBytes != null && imageJpegBytes.isNotEmpty() && config.supportsVision
        val visionNotice = if (imageJpegBytes != null && imageJpegBytes.isNotEmpty() && !config.supportsVision) {
            l10nText(
                "Il modello «${config.model}» è configurato come solo testo (Vision non disponibile): l'immagine non è stata inviata.",
                "Model \"${config.model}\" is configured as text-only (Vision unavailable): the image was not sent.",
            )
        } else null
        val imageBase64 = if (canSendImage) Base64.getEncoder().encodeToString(imageJpegBytes) else null

        if (userPrompt.isBlank() && imageBase64 == null) {
            throw IllegalArgumentException(
                l10nText("Nessun contenuto da inviare all'AI.", "No content to send to the AI."),
            )
        }

        val request = when (config.provider) {
            AiProviderType.GEMINI -> buildGeminiRequest(
                config, systemPrompt, userPrompt, history, imageBase64, maxOutputTokens,
                jsonResponse = jsonResponse, stream = false,
            )
            AiProviderType.OPENROUTER,
            AiProviderType.OPENAI_COMPATIBLE,
            -> buildOpenAiCompatRequest(
                config, systemPrompt, userPrompt, history, imageBase64, maxOutputTokens, stream = false,
            )
        }

        http.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(formatHttpError(response.code, rawBody, config))
            }
            val text = when (config.provider) {
                AiProviderType.GEMINI -> parseGeminiResponse(rawBody)
                AiProviderType.OPENROUTER,
                AiProviderType.OPENAI_COMPATIBLE,
                -> parseOpenAiResponse(rawBody)
            }
            if (text.isBlank()) {
                val finishReason = runCatching {
                    val root = jsonParser.parseToJsonElement(rawBody).jsonObject
                    root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                        ?: root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject?.get("finishReason")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
                if (finishReason == "length" || finishReason == "MAX_TOKENS") {
                    throw IllegalStateException(
                        l10nText(
                            "Il modello «${config.model}» ha esaurito i token nel ragionamento prima di rispondere. Prova un modello più veloce.",
                            "Model \"${config.model}\" ran out of tokens while reasoning before answering. Try a faster model.",
                        ),
                    )
                }
                throw IllegalStateException(
                    l10nText(
                        "Il modello «${config.model}» ha restituito una risposta vuota. Prova un altro modello dal selettore in alto.",
                        "Model \"${config.model}\" returned an empty response. Try another model from the selector above.",
                    ),
                )
            }
            AiStudioResult(
                text = text.trim(),
                visionUsed = imageBase64 != null,
                visionSkippedNotice = visionNotice,
            )
        }
    }

    internal fun buildGeminiBody(
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatMessage>,
        imageBase64: String?,
        maxOutputTokens: Int,
        jsonResponse: Boolean = false,
    ): String {
        val body = buildJsonObject {
            if (systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    buildJsonObject {
                        put("parts", buildJsonArray { add(buildJsonObject { put("text", systemPrompt) }) })
                    },
                )
            }
            put(
                "contents",
                buildJsonArray {
                    for (msg in history) {
                        val role = if (msg.role == "assistant") "model" else "user"
                        add(
                            buildJsonObject {
                                put("role", role)
                                put("parts", buildJsonArray { add(buildJsonObject { put("text", msg.content) }) })
                            },
                        )
                    }
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", userPrompt) })
                                    if (!imageBase64.isNullOrEmpty()) {
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", "image/jpeg")
                                                        put("data", imageBase64)
                                                    },
                                                )
                                            },
                                        )
                                    }
                                },
                            )
                        },
                    )
                },
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", 0.35)
                    put("maxOutputTokens", maxOutputTokens)
                    if (jsonResponse) {
                        put("responseMimeType", "application/json")
                    }
                },
            )
        }
        return body.toString()
    }

    internal fun buildOpenAiCompatBody(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatMessage>,
        imageBase64: String?,
        maxOutputTokens: Int,
        stream: Boolean = false,
    ): String {
        val body = buildJsonObject {
            put("model", model)
            put("temperature", 0.35)
            put("max_tokens", maxOutputTokens)
            if (stream) put("stream", true)
            put(
                "messages",
                buildJsonArray {
                    if (systemPrompt.isNotBlank()) {
                        add(
                            buildJsonObject {
                                put("role", "system")
                                put("content", systemPrompt)
                            },
                        )
                    }
                    for (msg in history) {
                        add(
                            buildJsonObject {
                                put("role", if (msg.role == "assistant") "assistant" else "user")
                                put("content", msg.content)
                            },
                        )
                    }
                    add(
                        buildJsonObject {
                            put("role", "user")
                            if (!imageBase64.isNullOrEmpty()) {
                                put(
                                    "content",
                                    buildJsonArray {
                                        add(
                                            buildJsonObject {
                                                put("type", "text")
                                                put("text", userPrompt)
                                            },
                                        )
                                        add(
                                            buildJsonObject {
                                                put("type", "image_url")
                                                put(
                                                    "image_url",
                                                    buildJsonObject {
                                                        put("url", "data:image/jpeg;base64,$imageBase64")
                                                    },
                                                )
                                            },
                                        )
                                    },
                                )
                            } else {
                                put("content", userPrompt)
                            }
                        },
                    )
                },
            )
        }
        return body.toString()
    }

    private fun buildGeminiRequest(
        config: AiStudioConfig,
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatMessage>,
        imageBase64: String?,
        maxOutputTokens: Int,
        jsonResponse: Boolean = false,
        stream: Boolean = false,
    ): Request {
        val modelName = config.model.trim().removePrefix("models/")
        val url = if (stream) {
            "${config.effectiveBaseUrl}/models/$modelName:streamGenerateContent?alt=sse"
        } else {
            "${config.effectiveBaseUrl}/models/$modelName:generateContent"
        }
        val jsonBody = buildGeminiBody(systemPrompt, userPrompt, history, imageBase64, maxOutputTokens, jsonResponse)
        return Request.Builder()
            .url(url)
            .header("x-goog-api-key", config.apiKey.trim())
            .post(jsonBody.toRequestBody(JSON_MEDIA))
            .build()
    }

    private fun buildOpenAiCompatRequest(
        config: AiStudioConfig,
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatMessage>,
        imageBase64: String?,
        maxOutputTokens: Int,
        stream: Boolean = false,
    ): Request {
        val base = config.effectiveBaseUrl.trimEnd('/')
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val jsonBody = buildOpenAiCompatBody(config.model.trim(), systemPrompt, userPrompt, history, imageBase64, maxOutputTokens, stream)
        val builder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(JSON_MEDIA))
        if (config.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${config.apiKey.trim()}")
        }
        if (config.provider == AiProviderType.OPENROUTER) {
            builder.header("HTTP-Referer", "https://vgnotes.app")
            builder.header("X-Title", "VGnotes")
        }
        return builder.build()
    }

    internal fun parseGeminiResponse(rawJson: String): String {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return ""
        val first = candidates.firstOrNull()?.jsonObject ?: return ""
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return ""
        val visibleParts = parts.filter { part ->
            part.jsonObject["thought"]?.jsonPrimitive?.booleanOrNull != true
        }
        val effective = visibleParts.ifEmpty { parts }
        return effective.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.joinToString("")
    }

    internal fun parseOpenAiResponse(rawJson: String): String {
        val root = jsonParser.parseToJsonElement(rawJson).jsonObject
        val choices = root["choices"]?.jsonArray ?: return ""
        val msg = choices.firstOrNull()?.jsonObject?.get("message")?.jsonObject ?: return ""
        val content = msg["content"]
        val primary = when (content) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.mapNotNull { el ->
                (el as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("")
            else -> ""
        }.trim()
        if (primary.isNotEmpty()) return primary
        // Fallback per modelli reasoning OpenRouter (es. muse-ember / deepseek-r1) che mettono il testo in `reasoning` / `reasoning_content`
        val reasoning = (msg["reasoning"] as? JsonPrimitive)?.contentOrNull
            ?: (msg["reasoning_content"] as? JsonPrimitive)?.contentOrNull
        return reasoning?.trim().orEmpty()
    }

    internal fun parseOpenAiStreamDelta(rawChunkJson: String, reasoningBuf: StringBuilder? = null): String {
        val root = runCatching { jsonParser.parseToJsonElement(rawChunkJson).jsonObject }.getOrNull() ?: return ""
        val delta = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject ?: return ""
        val content = (delta["content"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (content.isNotEmpty()) return content
        if (reasoningBuf != null) {
            val r = (delta["reasoning"] as? JsonPrimitive)?.contentOrNull
                ?: (delta["reasoning_content"] as? JsonPrimitive)?.contentOrNull
            if (!r.isNullOrEmpty()) reasoningBuf.append(r)
        }
        return ""
    }

    internal fun parseQuizJson(rawText: String): List<AiQuizQuestion> {
        val trimmed = rawText.trim()
        // Supporta sia array JSON diretto `[...]` sia oggetto wrapper `{"questions": [...]}`
        val arr: JsonArray = run {
            val startIdx = trimmed.indexOf('[')
            val endIdx = trimmed.lastIndexOf(']')
            if (startIdx >= 0 && endIdx > startIdx) {
                val slice = trimmed.substring(startIdx, endIdx + 1)
                runCatching { jsonParser.parseToJsonElement(slice).jsonArray }.getOrNull()
            } else null
        } ?: run {
            val objStart = trimmed.indexOf('{')
            val objEnd = trimmed.lastIndexOf('}')
            if (objStart >= 0 && objEnd > objStart) {
                runCatching {
                    val obj = jsonParser.parseToJsonElement(trimmed.substring(objStart, objEnd + 1)).jsonObject
                    (obj["questions"] ?: obj["quiz"] ?: obj["items"])?.jsonArray
                }.getOrNull()
            } else null
        } ?: return emptyList()
        val out = mutableListOf<AiQuizQuestion>()
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val q = obj["question"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val opts = obj["options"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
                ?.filter { it.isNotEmpty() }.orEmpty()
            val correct = obj["correctIndex"]?.jsonPrimitive?.intOrNull ?: 0
            val expl = obj["explanation"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (q.isNotEmpty() && opts.size >= 2) {
                out += AiQuizQuestion(
                    question = q,
                    options = opts,
                    correctIndex = correct.coerceIn(0, opts.lastIndex),
                    explanation = expl,
                )
            }
        }
        return out
    }

    private fun formatHttpError(code: Int, rawBody: String, config: AiStudioConfig): String {
        val lower = rawBody.lowercase()
        if (lower.contains("image") && (lower.contains("not support") || lower.contains("unsupported") || lower.contains("multimodal") || lower.contains("vision"))) {
            return l10nText(
                "Il modello «${config.model}» non supporta le immagini (Vision). Disattiva l'opzione immagine o scegli un modello Vision in Impostazioni → AI Studio.",
                "Model \"${config.model}\" does not support images (Vision). Disable the image option or choose a Vision model in Settings → AI Studio.",
            )
        }
        val detail = runCatching {
            val root = jsonParser.parseToJsonElement(rawBody).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: root["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.take(180)
        return when (code) {
            401, 403 -> l10nText(
                "API key non valida o non autorizzata ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Controllala in Impostazioni → AI Studio."}",
                "Invalid or unauthorized API key ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Check it in Settings → AI Studio."}",
            )
            402 -> l10nText(
                "Crediti esauriti su ${config.provider.label} ($code): scegli un modello gratuito (:free) oppure ricarica il credito.",
                "Out of credits on ${config.provider.label} ($code): choose a free model (:free) or top up your balance.",
            )
            404 -> l10nText(
                "Modello «${config.model}» non disponibile ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Carica i modelli disponibili per la tua chiave."}",
                "Model \"${config.model}\" unavailable ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Load the models available for your key."}",
            )
            429 -> l10nText(
                "Quota/limite raggiunto per «${config.model}» ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Prova un altro modello o attendi."}",
                "Quota/rate limit reached for \"${config.model}\" ($code)${if (!detail.isNullOrBlank()) ": $detail" else ". Try another model or wait."}",
            )
            else -> l10nText(
                "Errore ${config.provider.label} (HTTP $code)${if (!detail.isNullOrBlank()) ": $detail" else ""}",
                "${config.provider.label} error (HTTP $code)${if (!detail.isNullOrBlank()) ": $detail" else ""}",
            )
        }
    }
}
