package com.notebelle.engine.audio

import android.content.Context
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.notebelle.core.model.AsrModelArchitecture
import com.notebelle.core.model.AudioTranscript
import com.notebelle.core.model.AudioTranscriptSegment
import com.notebelle.core.model.TranscriptLanguage
import com.notebelle.core.model.WhisperModelOption
import com.notebelle.core.model.l10nText
import com.notebelle.engine.document.DocumentAudioStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class TranscriptionJobState(
    val isRunning: Boolean = false,
    val documentId: String = "",
    val trackId: String = "",
    val progress: Float = 0f,
    val statusText: String = "",
    val etaMs: Long = -1L,
    val partialSegments: List<AudioTranscriptSegment> = emptyList(),
    val error: String? = null,
)

/**
 * Motore di trascrizione offline post-registrazione basato su `sherpa-onnx`
 * (supporta FastConformer EU, Parakeet TDT v3 e Whisper Tiny/Base).
 * Pipeline anti-OOM 100% streaming: decodifica `.m4a` → file temporaneo PCM 16 kHz,
 * calcola i tagli sulle pause naturali senza caricare l'intero file in RAM e decodifica
 * un segmento per volta (< 4 MB heap anche su lezioni di 3 ore!).
 */
object WhisperOfflineTranscriber {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(TranscriptionJobState())
    val state: StateFlow<TranscriptionJobState> = _state.asStateFlow()

    private val _completed = MutableSharedFlow<Pair<String, AudioTranscript>>(extraBufferCapacity = 4)
    val completed: SharedFlow<Pair<String, AudioTranscript>> = _completed.asSharedFlow()

    fun startTranscription(
        context: Context,
        store: DocumentAudioStore,
        documentId: String,
        trackId: String,
        audioFile: File,
        model: WhisperModelOption,
        language: TranscriptLanguage,
    ) {
        val appCtx = context.applicationContext
        val previousJob = activeJob
        previousJob?.cancel()
        activeJob = scope.launch {
            // Attende il rilascio nativo del recognizer precedente prima di allocarne uno nuovo (evita picco 2x RAM)
            runCatching { previousJob?.join() }
            if (!WhisperModelManager.isInstalled(appCtx, model)) {
                _state.value = TranscriptionJobState(
                    documentId = documentId,
                    trackId = trackId,
                    error = l10nText(it = "Modello ${model.displayName} non scaricato", en = "Model ${model.displayName} not downloaded"),
                )
                return@launch
            }
            if (!audioFile.isFile) {
                _state.value = TranscriptionJobState(
                    documentId = documentId,
                    trackId = trackId,
                    error = l10nText(it = "File audio non trovato", en = "Audio file not found"),
                )
                return@launch
            }
            // Controllo RAM per tablet da 4 GB: evita kill immediato LMKD caricando modelli >500 MB
            val am = appCtx.getSystemService(android.app.ActivityManager::class.java)
            val memInfo = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val isLowRamTablet = am?.isLowRamDevice == true || (memInfo.totalMem in 1L..4_500_000_000L)
            if (model.approxSizeMb >= 400 && memInfo.availMem in 1L..1_100_000_000L) {
                _state.value = TranscriptionJobState(
                    documentId = documentId,
                    trackId = trackId,
                    error = l10nText(
                        it = "RAM libera insufficiente per ${model.displayName}. Seleziona FastConformer EU o Whisper Base nelle Impostazioni.",
                        en = "Insufficient free RAM for ${model.displayName}. Select FastConformer EU or Whisper Base in Settings.",
                    ),
                )
                return@launch
            }

            var recognizer: OfflineRecognizer? = null
            val tempPcmFile = File(appCtx.cacheDir, "asr_pcm_${trackId}_${System.currentTimeMillis()}.pcm")
            try {
                _state.value = TranscriptionJobState(
                    isRunning = true,
                    documentId = documentId,
                    trackId = trackId,
                    progress = 0.03f,
                    statusText = l10nText(it = "Decodifica audio in streaming…", en = "Streaming audio decoding…"),
                )
                val totalSamples = AudioPcmDecoder.streamDecodeTo16kPcmFile(
                    audioFile = audioFile,
                    outPcm16kFile = tempPcmFile,
                    isCancelled = { !isActive },
                )
                if (!isActive) throw CancellationException()
                if (totalSamples <= 0L) {
                    _state.value = TranscriptionJobState(
                        documentId = documentId,
                        trackId = trackId,
                        error = l10nText(it = "Audio vuoto o illeggibile", en = "Empty or unreadable audio"),
                    )
                    return@launch
                }

                _state.value = _state.value.copy(
                    progress = 0.10f,
                    statusText = l10nText(it = "Analisi pause e segmenti…", en = "Analyzing pauses and segments…"),
                )
                val ranges = SpeechChunker.scanChunksFromPcmFile(
                    pcmFile = tempPcmFile,
                    totalSamples = totalSamples,
                    sampleRate = AudioPcmDecoder.TARGET_SAMPLE_RATE,
                )
                if (!isActive) throw CancellationException()

                _state.value = _state.value.copy(
                    progress = 0.14f,
                    statusText = l10nText(it = "Caricamento ${model.displayName}…", en = "Loading ${model.displayName}…"),
                )
                val dir = WhisperModelManager.modelDir(appCtx, model)
                val maxThreads = if (isLowRamTablet) 2 else 6
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, maxThreads)
                val modelCfg = when (model.architecture) {
                    AsrModelArchitecture.WHISPER -> OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = File(dir, model.encoderFileName).absolutePath,
                            decoder = File(dir, model.decoderFileName).absolutePath,
                            language = language.code,
                            task = "transcribe",
                            tailPaddings = -1,
                        ),
                        tokens = File(dir, model.tokensFileName).absolutePath,
                        numThreads = threads,
                        provider = "cpu",
                        debug = false,
                    )
                    AsrModelArchitecture.NEMO_TRANSDUCER -> OfflineModelConfig(
                        transducer = OfflineTransducerModelConfig(
                            encoder = File(dir, model.encoderFileName).absolutePath,
                            decoder = File(dir, model.decoderFileName).absolutePath,
                            joiner = File(dir, model.joinerFileName ?: "joiner.int8.onnx").absolutePath,
                        ),
                        tokens = File(dir, model.tokensFileName).absolutePath,
                        modelType = "nemo_transducer",
                        numThreads = threads,
                        provider = "cpu",
                        debug = false,
                    )
                }
                val recCfg = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = AudioPcmDecoder.TARGET_SAMPLE_RATE, featureDim = 80),
                    modelConfig = modelCfg,
                    decodingMethod = "greedy_search",
                )
                recognizer = OfflineRecognizer(assetManager = null, config = recCfg)

                val segments = mutableListOf<AudioTranscriptSegment>()
                val totalAudioMs = ranges.sumOf { (it.endMs - it.startMs).coerceAtLeast(1L) }.coerceAtLeast(1L)
                var completedAudioMs = 0L
                val loopStartMs = android.os.SystemClock.elapsedRealtime()
                ranges.forEachIndexed { idx, range ->
                    if (!isActive) throw CancellationException()
                    val pct = 0.16f + 0.82f * (idx.toFloat() / ranges.size.coerceAtLeast(1).toFloat())
                    val etaMs = if (completedAudioMs > 0L) {
                        val elapsed = (android.os.SystemClock.elapsedRealtime() - loopStartMs).coerceAtLeast(1L)
                        val remainingAudio = (totalAudioMs - completedAudioMs).coerceAtLeast(0L)
                        ((elapsed.toDouble() / completedAudioMs.toDouble()) * remainingAudio.toDouble()).toLong()
                    } else {
                        -1L
                    }
                    _state.value = _state.value.copy(
                        progress = pct.coerceIn(0.16f, 0.98f),
                        statusText = l10nText(it = "Trascrizione ${idx + 1}/${ranges.size}…", en = "Transcribing ${idx + 1}/${ranges.size}…"),
                        etaMs = etaMs,
                    )
                    val chunkSamples = AudioPcmDecoder.readFloatRange(
                        pcmFile = tempPcmFile,
                        startSample = range.startSample,
                        endSample = range.endSample,
                    )
                    completedAudioMs += (range.endMs - range.startMs).coerceAtLeast(1L)
                    if (chunkSamples.isEmpty()) return@forEachIndexed
                    val stream = recognizer.createStream()
                    try {
                        stream.acceptWaveform(chunkSamples, AudioPcmDecoder.TARGET_SAMPLE_RATE)
                        recognizer.decode(stream)
                        val raw = recognizer.getResult(stream).text.trim()
                        val cleaned = sanitizeAsrText(raw)
                        if (cleaned.isNotEmpty()) {
                            segments += AudioTranscriptSegment(
                                id = UUID.randomUUID().toString(),
                                startMs = range.startMs,
                                endMs = range.endMs,
                                text = cleaned,
                            )
                            _state.value = _state.value.copy(partialSegments = mergeNaturalParagraphs(segments))
                        }
                    } finally {
                        stream.release()
                    }
                }

                val mergedSegments = mergeNaturalParagraphs(segments)
                val transcript = AudioTranscript(
                    trackId = trackId,
                    language = language.code.ifBlank { "auto" },
                    modelId = model.id,
                    createdAtMs = System.currentTimeMillis(),
                    segments = mergedSegments,
                )
                store.saveTranscript(documentId, transcript)
                _state.value = TranscriptionJobState(
                    isRunning = false,
                    documentId = documentId,
                    trackId = trackId,
                    progress = 1f,
                    statusText = "",
                    etaMs = 0L,
                    partialSegments = mergedSegments,
                )
                _completed.tryEmit(documentId to transcript)
            } catch (_: CancellationException) {
                _state.value = TranscriptionJobState()
            } catch (t: Throwable) {
                _state.value = TranscriptionJobState(
                    isRunning = false,
                    documentId = documentId,
                    trackId = trackId,
                    error = t.message ?: l10nText(it = "Errore durante la trascrizione offline", en = "Error during offline transcription"),
                )
            } finally {
                runCatching { recognizer?.release() }
                runCatching { tempPcmFile.delete() }
            }
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        _state.value = TranscriptionJobState()
    }

    private fun sanitizeAsrText(raw: String): String {
        val collapsed = raw
            .replace(Regex("\\[(BLANK_AUDIO|MUSIC|SILENCE|NOISE|APPLAUSE)\\]", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return if (collapsed.any { it.isLetterOrDigit() }) collapsed else ""
    }

    /**
     * Riunisce automaticamente segmenti contigui spezzati a metà frase dal chunker
     * quando la pausa è brevissima (<= 650 ms), il segmento precedente non termina con
     * punteggiatura forte (`. ? ! :`) e il paragrafo risultante resta snello e leggibile.
     */
    internal fun mergeNaturalParagraphs(raw: List<AudioTranscriptSegment>): List<AudioTranscriptSegment> {
        if (raw.size <= 1) return raw
        val out = ArrayList<AudioTranscriptSegment>(raw.size)
        for (seg in raw) {
            val prev = out.lastOrNull()
            if (prev != null) {
                val gapMs = (seg.startMs - prev.endMs).coerceAtLeast(0L)
                val prevEndsSentence = prev.text.trimEnd().lastOrNull()?.let { it in ".?!:" } == true
                val combinedDuration = seg.endMs - prev.startMs
                val combinedLen = prev.text.length + 1 + seg.text.length
                if (!prevEndsSentence && gapMs <= 650L && combinedDuration <= 28_000L && combinedLen <= 280) {
                    out[out.lastIndex] = prev.copy(
                        endMs = seg.endMs,
                        text = "${prev.text.trimEnd()} ${seg.text.trimStart()}",
                    )
                    continue
                }
            }
            out += seg
        }
        return out
    }
}
