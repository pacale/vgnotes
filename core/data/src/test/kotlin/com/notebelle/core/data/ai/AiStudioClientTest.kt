package com.notebelle.core.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiStudioClientTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun inferVisionSupportDistinguishesMultimodalAndTextOnlyModels() {
        assertTrue(AiProviderType.inferVisionSupport(AiProviderType.GEMINI, "gemini-2.5-flash"))
        assertTrue(AiProviderType.inferVisionSupport(AiProviderType.OPENROUTER, "openai/gpt-4o-mini"))
        assertTrue(AiProviderType.inferVisionSupport(AiProviderType.OPENROUTER, "anthropic/claude-3.5-sonnet"))
        assertFalse(AiProviderType.inferVisionSupport(AiProviderType.OPENROUTER, "deepseek/deepseek-r1:free"))
        assertFalse(AiProviderType.inferVisionSupport(AiProviderType.OPENROUTER, "meta-llama/llama-3.3-70b-instruct:free"))
        assertFalse(AiProviderType.inferVisionSupport(AiProviderType.OPENAI_COMPATIBLE, "llama-3.3-70b-versatile"))
        assertTrue(AiProviderType.inferVisionSupport(AiProviderType.OPENAI_COMPATIBLE, "qwen2.5vl:7b"))
    }

    @Test
    fun parsesGeminiAndOpenAiResponses() {
        val geminiJson = """{"candidates":[{"content":{"parts":[{"text":"Riassunto pronto."}]}}]}"""
        assertEquals("Riassunto pronto.", AiStudioClient.parseGeminiResponse(geminiJson))

        val openAiJson = """{"choices":[{"message":{"role":"assistant","content":"Risposta OpenRouter"}}]}"""
        assertEquals("Risposta OpenRouter", AiStudioClient.parseOpenAiResponse(openAiJson))
    }

    @Test
    fun parsesQuizJsonEvenInsideMarkdownFences() {
        val raw = """
            ```json
            [
              {
                "question": "Cosa condividono i thread dello stesso processo?",
                "options": ["Lo stack", "L'heap e i file descriptor", "I registri CPU", "Il program counter"],
                "correctIndex": 1,
                "explanation": "I thread condividono heap e risorse del processo ma hanno stack e registri propri."
              }
            ]
            ```
        """.trimIndent()
        val qs = AiStudioClient.parseQuizJson(raw)
        assertEquals(1, qs.size)
        assertEquals(1, qs[0].correctIndex)
        assertEquals(4, qs[0].options.size)
        assertTrue(qs[0].explanation.contains("heap"))
    }

    @Test
    fun buildsMultimodalPayloadsWhenImageProvided() {
        val gemini = AiStudioClient.buildGeminiBody("sys", "Spiega", emptyList(), "QUJD", 512)
        assertTrue(gemini.contains("inline_data"))
        assertTrue(gemini.contains("image/jpeg"))
        assertTrue(gemini.contains("QUJD"))

        val openAi = AiStudioClient.buildOpenAiCompatBody("openai/gpt-4o-mini", "sys", "Spiega", emptyList(), "QUJD", 512)
        assertTrue(openAi.contains("image_url"))
        assertTrue(openAi.contains("data:image/jpeg;base64,QUJD"))
    }

    @Test
    fun noteStateStoreRoundTripsPerDocument() {
        val dir = tmp.newFolder("doc-ai-1")
        val state = AiNoteStudioState(
            summary = "Riassunto capitolo 3",
            keyPoints = "• Mutex\n• Semafori",
            quiz = listOf(
                AiQuizQuestion("Q1?", listOf("A", "B", "C", "D"), 2, "Spiegazione", selectedIndex = 2),
            ),
            chatMessages = listOf(
                AiChatMessage("user", "Spiega deadlock", 100L, hasImage = true),
                AiChatMessage("assistant", "Condizioni di Coffman...", 120L),
            ),
        )
        AiNoteStateStore.save(dir, state)
        val loaded = AiNoteStateStore.load(dir)
        assertEquals(state.summary, loaded.summary)
        assertEquals(state.keyPoints, loaded.keyPoints)
        assertEquals(state.quiz, loaded.quiz)
        assertEquals(state.chatMessages, loaded.chatMessages)
    }

    @Test
    fun parsesOpenRouterModelsWithRealVisionModalitiesAndPricing() {
        val raw = """
            {
              "data": [
                {
                  "id": "openai/gpt-4o-mini",
                  "name": "OpenAI: GPT-4o-mini",
                  "context_length": 128000,
                  "architecture": { "input_modalities": ["text", "image"] },
                  "pricing": { "prompt": "0.00000015", "completion": "0.0000006" }
                },
                {
                  "id": "deepseek/deepseek-r1:free",
                  "name": "DeepSeek R1 (free)",
                  "context_length": 64000,
                  "architecture": { "input_modalities": ["text"] },
                  "pricing": { "prompt": "0", "completion": "0" }
                }
              ]
            }
        """.trimIndent()
        val models = AiStudioClient.parseOpenRouterModelsJson(raw)
        assertEquals(2, models.size)
        val ds = models.first { it.id == "deepseek/deepseek-r1:free" }
        assertTrue(ds.isFree)
        assertFalse(ds.supportsVision)
        assertEquals(com.notebelle.core.model.l10nText("Gratis", "Free"), ds.priceLabel)
        assertEquals(64000, ds.contextLength)

        val gpt = models.first { it.id == "openai/gpt-4o-mini" }
        assertFalse(gpt.isFree)
        assertTrue(gpt.supportsVision)
        assertEquals("\$0.15/1M", gpt.priceLabel)
        assertEquals(128000, gpt.contextLength)
    }

    @Test
    fun parsesGeminiModelsFilteringOnlyGenerateContent() {
        val raw = """
            {
              "models": [
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "inputTokenLimit": 1048576,
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Text Embedding 004",
                  "supportedGenerationMethods": ["embedContent"]
                }
              ]
            }
        """.trimIndent()
        val models = AiStudioClient.parseGeminiModelsJson(raw)
        assertEquals(1, models.size)
        assertEquals("gemini-2.5-flash", models[0].id)
        assertTrue(models[0].supportsVision)
        assertTrue(models[0].isFree)
        assertEquals(1048576, models[0].contextLength)
    }

    @Test
    fun parsesOpenAiCompatAndOllamaModels() {
        val groqRaw = """
            {
              "data": [
                { "id": "llama-3.3-70b-versatile", "owned_by": "Meta", "context_window": 131072 },
                { "id": "whisper-large-v3", "owned_by": "OpenAI" },
                { "id": "meta-llama/llama-4-scout-17b-16e-instruct", "owned_by": "Meta", "context_window": 131072 }
              ]
            }
        """.trimIndent()
        val groq = AiStudioClient.parseOpenAiModelsJson(groqRaw)
        assertEquals(2, groq.size) // whisper filtrato
        assertTrue(groq.first { it.id.contains("llama-4") }.supportsVision)
        assertFalse(groq.first { it.id.contains("llama-3.3") }.supportsVision)

        val ollamaRaw = """
            {
              "models": [
                { "name": "qwen2.5vl:7b", "details": { "parameter_size": "7B" } },
                { "name": "qwen2.5:14b", "details": { "parameter_size": "14B" } }
              ]
            }
        """.trimIndent()
        val ollama = AiStudioClient.parseOllamaTagsJson(ollamaRaw)
        assertEquals(2, ollama.size)
        assertTrue(ollama.first { it.id == "qwen2.5vl:7b" }.supportsVision)
        assertFalse(ollama.first { it.id == "qwen2.5:14b" }.supportsVision)
        val expectedLocal = com.notebelle.core.model.l10nText("Locale", "Local")
        assertTrue(ollama.all { it.isFree && it.priceLabel == expectedLocal })
    }

    @Test
    fun mapsChatServiceSessionsAndResponseStyleDefaultsSafely() {
        assertEquals(AiWebServicePref.GEMINI, AiWebServicePref.fromId("gemini"))
        assertEquals(AiWebServicePref.API_CHAT, AiWebServicePref.fromId("unknown"))
        assertEquals(AiWebServicePref.CUSTOM, AiWebServicePref.fromId("custom"))
        assertEquals("https://duck.ai", AiWebServicePref.CUSTOM.resolvedUrl(" https://duck.ai "))
        assertEquals(AiResponseStyle.EXAM_SCHEMA, AiResponseStyle.fromId("exam_schema"))
        assertEquals(AiResponseStyle.BALANCED, AiResponseStyle.fromId("nope"))
        val directive = AiResponseStyle.EXAM_SCHEMA.promptDirective
        assertTrue(
            directive.contains("schema", ignoreCase = true) ||
                directive.contains("outline", ignoreCase = true),
        )

        val legacyState = AiNoteStudioState(
            chatMessages = listOf(AiChatMessage("user", "Spiega mutex")),
            updatedAtMs = 42L,
        )
        val sessions = legacyState.normalizedSessions()
        assertEquals(1, sessions.size)
        assertEquals("Spiega mutex", sessions[0].title)
        assertEquals(1, legacyState.activeSession()?.messages?.size)
    }

    @Test
    fun filtersOpenRouterFreeKeysAndGeminiThinkingAndNonChatModels() {
        assertTrue(AiStudioClient.isOpenRouterKeyFreeOnly("""{"data":{"is_free_tier":true,"limit_remaining":null}}"""))
        assertTrue(AiStudioClient.isOpenRouterKeyFreeOnly("""{"data":{"is_free_tier":false,"limit_remaining":0}}"""))
        assertFalse(AiStudioClient.isOpenRouterKeyFreeOnly("""{"data":{"is_free_tier":false,"limit_remaining":4.25}}"""))

        val thinkingResp = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "Ragionamento interno...", "thought": true},
                    {"text": "Risposta finale visibile."}
                  ]
                }
              }]
            }
        """.trimIndent()
        assertEquals("Risposta finale visibile.", AiStudioClient.parseGeminiResponse(thinkingResp))

        val geminiModelsRaw = """
            {
              "models": [
                {"name":"models/gemini-3.5-flash-lite","displayName":"Gemini 3.5 Flash Lite","supportedGenerationMethods":["generateContent"]},
                {"name":"models/gemini-2.5-flash-preview-tts","displayName":"TTS","supportedGenerationMethods":["generateContent"]},
                {"name":"models/gemini-3-pro-image","displayName":"Image","supportedGenerationMethods":["generateContent"]},
                {"name":"models/lyria-3.5","displayName":"Lyria","supportedGenerationMethods":["generateContent"]},
                {"name":"models/gemini-robotics-er-2-preview","displayName":"Robotics","supportedGenerationMethods":["generateContent"]}
              ]
            }
        """.trimIndent()
        val parsed = AiStudioClient.parseGeminiModelsJson(geminiModelsRaw)
        assertEquals(1, parsed.size)
        assertEquals("gemini-3.5-flash-lite", parsed[0].id)

        // OpenRouter reasoning fallback + SSE stream delta + wrapper quiz object
        val reasoningFallback = """{"choices":[{"message":{"role":"assistant","content":null,"reasoning":"Sintesi pronta."}}]}"""
        assertEquals("Sintesi pronta.", AiStudioClient.parseOpenAiResponse(reasoningFallback))

        val deltaChunk = """{"choices":[{"delta":{"content":"Ciao "}}]}"""
        assertEquals("Ciao ", AiStudioClient.parseOpenAiStreamDelta(deltaChunk))

        val wrappedQuiz = """{"questions":[{"question":"2+2?","options":["3","4","5","6"],"correctIndex":1,"explanation":"2+2=4"}]}"""
        val wq = AiStudioClient.parseQuizJson(wrappedQuiz)
        assertEquals(1, wq.size)
        assertEquals(1, wq[0].correctIndex)
    }
}
