package com.notebelle.core.model

import kotlinx.serialization.Serializable

enum class AudioQuality(val bitrateBps: Int, val sampleRateHz: Int) {
    VOICE_64(64_000, 32_000),
    STANDARD_96(96_000, 44_100),
    HIGH_128(128_000, 44_100),
    ;

    companion object {
        fun fromStored(value: String?): AudioQuality =
            entries.firstOrNull { it.name == value } ?: STANDARD_96
    }
}

@Serializable
data class AudioMarker(
    val id: String,
    val positionMs: Long,
    val label: String,
    val createdAtMs: Long = 0L,
)

@Serializable
data class AudioTrackMeta(
    val id: String,
    val documentId: String,
    val title: String,
    val fileName: String,
    val durationMs: Long = 0L,
    val createdAtMs: Long = 0L,
    val bitrateBps: Int = AudioQuality.STANDARD_96.bitrateBps,
    val markers: List<AudioMarker> = emptyList(),
)

@Serializable
data class DocumentAudioManifest(
    val version: Int = 1,
    val tracks: List<AudioTrackMeta> = emptyList(),
)

@Serializable
data class AudioTranscriptSegment(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

@Serializable
data class AudioTranscript(
    val trackId: String,
    val language: String = "it",
    val modelId: String = "base",
    val createdAtMs: Long = 0L,
    val segments: List<AudioTranscriptSegment> = emptyList(),
) {
    fun toPlainText(trackTitle: String = ""): String = buildString {
        if (trackTitle.isNotBlank()) {
            appendLine(trackTitle)
            appendLine("=".repeat(trackTitle.length.coerceAtMost(48)))
            appendLine()
        }
        segments.forEach { seg ->
            val sec = (seg.startMs / 1000L).toInt().coerceAtLeast(0)
            val m = sec / 60
            val s = sec % 60
            val stamp = "[%02d:%02d]".format(m, s)
            appendLine("$stamp ${seg.text.trim()}")
        }
    }.trimEnd()
}

enum class TranscriptLanguage(
    val code: String,
    private val labelIt: String,
    private val labelEn: String,
) {
    ITALIAN("it", "Italiano", "Italian"),
    ENGLISH("en", "Inglese", "English"),
    AUTO("", "Auto", "Auto"),
    ;

    val label: String
        get() = l10nText(it = labelIt, en = labelEn)

    companion object {
        fun fromCode(code: String?): TranscriptLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ITALIAN
    }
}

enum class AsrModelArchitecture {
    WHISPER,
    NEMO_TRANSDUCER,
}

enum class WhisperModelOption(
    val id: String,
    private val displayNameIt: String,
    private val displayNameEn: String,
    private val subtitleIt: String,
    private val subtitleEn: String,
    val badge: String,
    val approxSizeMb: Int,
    val architecture: AsrModelArchitecture,
    val repoSlug: String,
    val encoderFileName: String,
    val decoderFileName: String,
    val joinerFileName: String? = null,
    val tokensFileName: String,
    val tarBz2Url: String? = null,
) {
    FASTCONFORMER_EU(
        id = "fastconformer_eu",
        displayNameIt = "FastConformer EU · Ultra-veloce",
        displayNameEn = "FastConformer EU · Ultra-fast",
        subtitleIt = "5–10× più veloce di Whisper · Italiano, Inglese + 8 lingue EU con punteggiatura",
        subtitleEn = "5–10× faster than Whisper · Italian, English + 8 EU languages with punctuation",
        badge = "FastConformer",
        approxSizeMb = 102,
        architecture = AsrModelArchitecture.NEMO_TRANSDUCER,
        repoSlug = "",
        encoderFileName = "encoder.int8.onnx",
        decoderFileName = "decoder.int8.onnx",
        joinerFileName = "joiner.int8.onnx",
        tokensFileName = "tokens.txt",
        tarBz2Url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-fast-conformer-transducer-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8.tar.bz2",
    ),
    PARAKEET_ULTRA(
        id = "parakeet_ultra",
        displayNameIt = "Parakeet TDT Ultra · Top qualità",
        displayNameEn = "Parakeet TDT Ultra · Top quality",
        subtitleIt = "25 lingue EU (IT/EN) · qualità top, punteggiatura nativa, rapido su tablet (639 MB su disco)",
        subtitleEn = "25 EU languages (IT/EN) · top quality, native punctuation, fast on tablet (639 MB on disk)",
        badge = "Parakeet Ultra",
        approxSizeMb = 465,
        architecture = AsrModelArchitecture.NEMO_TRANSDUCER,
        repoSlug = "csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8",
        encoderFileName = "encoder.int8.onnx",
        decoderFileName = "decoder.int8.onnx",
        joinerFileName = "joiner.int8.onnx",
        tokensFileName = "tokens.txt",
        tarBz2Url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-parakeet-tdt-0.6b-ultra-int8.tar.bz2",
    ),
    WHISPER_SMALL(
        id = "whisper_small",
        displayNameIt = "Whisper Small · 99 lingue & Rumore",
        displayNameEn = "Whisper Small · 99 languages & Noise",
        subtitleIt = "Più lento su tablet, ma fortissimo su aule rumorose, termini misti IT/EN e 99 lingue",
        subtitleEn = "Slower on tablet, but excels in noisy classrooms, mixed IT/EN terms, and 99 languages",
        badge = "Whisper Small",
        approxSizeMb = 358,
        architecture = AsrModelArchitecture.WHISPER,
        repoSlug = "csukuangfj/sherpa-onnx-whisper-small",
        encoderFileName = "small-encoder.int8.onnx",
        decoderFileName = "small-decoder.int8.onnx",
        tokensFileName = "small-tokens.txt",
    ),
    ;

    val displayName: String
        get() = l10nText(it = displayNameIt, en = displayNameEn)

    val subtitle: String
        get() = l10nText(it = subtitleIt, en = subtitleEn)

    val requiredFiles: List<String>
        get() = listOfNotNull(tokensFileName, encoderFileName, decoderFileName, joinerFileName)

    fun fileUrl(fileName: String): String =
        "https://huggingface.co/$repoSlug/resolve/main/$fileName"

    companion object {
        fun fromId(id: String?): WhisperModelOption = when {
            id.equals("parakeet_v3", ignoreCase = true) -> PARAKEET_ULTRA
            else -> entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: FASTCONFORMER_EU
        }

        fun labelForStoredId(id: String?): String = when (id?.lowercase()) {
            "fastconformer_eu" -> FASTCONFORMER_EU.badge
            "parakeet_ultra" -> PARAKEET_ULTRA.badge
            "parakeet_v3" -> "Parakeet v3"
            "whisper_small" -> WHISPER_SMALL.badge
            "base" -> "Whisper Base"
            "tiny" -> "Whisper Tiny"
            else -> fromId(id).badge
        }
    }
}
