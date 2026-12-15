package com.notebelle.recognition.ocr

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.notebelle.core.model.BrushType
import com.notebelle.core.model.ObjectPayload
import com.notebelle.core.model.Scene
import com.notebelle.core.model.SceneObject
import com.notebelle.core.model.l10nText
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

data class HwrLanguageOption(
    val tag: String,
    val label: String,
    val approxSizeLabel: String,
)

data class HwrModelsState(
    val installedTags: Set<String> = emptySet(),
    val downloadingTag: String? = null,
    val error: String? = null,
)

data class HwrLineBox(
    val text: String,
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
)

data class HwrRecognitionResult(
    val fullText: String,
    val lines: List<HwrLineBox>,
)

/**
 * Fase 7C: Riconoscimento scrittura a mano on-device (ML Kit Digital Ink Recognition).
 * - 100% offline dopo il download del pacchetto lingua (~20 MB ciascuno, IT / EN).
 * - Gira esclusivamente su `Dispatchers.Default`, raggruppando i tratti per riga spaziale.
 * - Non scarica mai modelli implicitamente durante la scrittura o l'indicizzazione.
 */
object HandwritingRecognizer {

    val SUPPORTED_LANGUAGES: List<HwrLanguageOption>
        get() = listOf(
            HwrLanguageOption(tag = "it-IT", label = l10nText(it = "Italiano", en = "Italian"), approxSizeLabel = "~20 MB"),
            HwrLanguageOption(tag = "en-US", label = l10nText(it = "Inglese", en = "English"), approxSizeLabel = "~20 MB"),
        )

    private val _state = MutableStateFlow(HwrModelsState())
    val state: StateFlow<HwrModelsState> = _state.asStateFlow()

    @Volatile
    private var activeDownloadJob: Job? = null
    private val cancelledTags = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun cancelDownload(langTag: String) {
        cancelledTags += langTag
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _state.update {
            if (it.downloadingTag == langTag) it.copy(downloadingTag = null, error = null) else it
        }
        // Se ML Kit aveva già quasi finito il download in background, elimina il modello non voluto
        modelFor(langTag)?.let { model ->
            runCatching { RemoteModelManager.getInstance().deleteDownloadedModel(model) }
        }
    }

    private fun modelFor(langTag: String): DigitalInkRecognitionModel? {
        val identifier = runCatching {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(langTag)
        }.getOrNull() ?: return null
        return DigitalInkRecognitionModel.builder(identifier).build()
    }

    suspend fun isModelDownloaded(langTag: String): Boolean = withContext(Dispatchers.Default) {
        val model = modelFor(langTag) ?: return@withContext false
        runCatching {
            val manager = RemoteModelManager.getInstance()
            kotlinx.coroutines.withTimeout(15_000L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    manager.isModelDownloaded(model)
                        .addOnSuccessListener { downloaded -> if (cont.isActive) cont.resume(downloaded) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(false) }
                        .addOnCanceledListener { if (cont.isActive) cont.resume(false) }
                }
            }
        }.getOrDefault(false)
    }

    suspend fun refreshInstalled(): Set<String> {
        val installed = linkedSetOf<String>()
        for (opt in SUPPORTED_LANGUAGES) {
            if (isModelDownloaded(opt.tag)) installed += opt.tag
        }
        _state.update { it.copy(installedTags = installed) }
        return installed
    }

    suspend fun downloadLanguage(langTag: String): Boolean {
        val model = modelFor(langTag) ?: run {
            _state.update { it.copy(error = l10nText(it = "Lingua non supportata: $langTag", en = "Unsupported language: $langTag")) }
            return false
        }
        cancelledTags.remove(langTag)
        activeDownloadJob = coroutineContext[Job]
        _state.update { it.copy(downloadingTag = langTag, error = null) }
        val ok = try {
            val manager = RemoteModelManager.getInstance()
            val conditions = DownloadConditions.Builder().build()
            kotlinx.coroutines.withTimeout(120_000L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    manager.download(model, conditions)
                        .addOnSuccessListener {
                            if (langTag in cancelledTags) {
                                runCatching { manager.deleteDownloadedModel(model) }
                                if (cont.isActive) cont.resume(false)
                            } else if (cont.isActive) {
                                cont.resume(true)
                            }
                        }
                        .addOnFailureListener { err ->
                            if (cont.isActive) {
                                if (langTag in cancelledTags) cont.resume(false) else cont.resumeWithException(err)
                            }
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume(false)
                        }
                }
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            _state.update {
                it.copy(
                    downloadingTag = null,
                    error = l10nText(
                        it = "Download scaduto: verifica la connessione di rete e riprova",
                        en = "Download timed out: check your network connection and try again",
                    ),
                )
            }
            false
        } catch (_: CancellationException) {
            _state.update {
                if (it.downloadingTag == langTag) it.copy(downloadingTag = null, error = null) else it
            }
            false
        } catch (err: Throwable) {
            _state.update {
                it.copy(
                    downloadingTag = null,
                    error = err.message ?: l10nText(
                        it = "Impossibile scaricare il pacchetto lingua",
                        en = "Unable to download language pack",
                    ),
                )
            }
            false
        } finally {
            if (activeDownloadJob == coroutineContext[Job]) {
                activeDownloadJob = null
            }
        }
        if (ok && langTag !in cancelledTags) {
            _state.update {
                it.copy(
                    installedTags = it.installedTags + langTag,
                    downloadingTag = null,
                    error = null,
                )
            }
        }
        return ok && langTag !in cancelledTags
    }

    suspend fun deleteLanguage(langTag: String) {
        val model = modelFor(langTag) ?: return
        runCatching {
            val manager = RemoteModelManager.getInstance()
            kotlinx.coroutines.withTimeout(15_000L) {
                suspendCancellableCoroutine<Unit> { cont ->
                    manager.deleteDownloadedModel(model)
                        .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(Unit) }
                        .addOnCanceledListener { if (cont.isActive) cont.resume(Unit) }
                }
            }
        }
        _state.update { it.copy(installedTags = it.installedTags - langTag, error = null) }
    }

    /**
     * Riconosce il testo scritto a mano da una [Scene] usando il modello già scaricato per [langTag]
     * (o un qualsiasi altro modello installato come fallback). Non avvia mai download di rete.
     */
    suspend fun recognizeScene(scene: Scene, preferredLangTag: String = "it-IT"): String =
        recognizeSceneWithBounds(scene, preferredLangTag).fullText

    /**
     * Come [recognizeScene], ma restituisce anche i bounding box mondo di ogni riga riconosciuta
     * così la Ricerca Globale può saltare direttamente al punto esatto scritto a mano.
     */
    suspend fun recognizeSceneWithBounds(
        scene: Scene,
        preferredLangTag: String = "it-IT",
    ): HwrRecognitionResult = withContext(Dispatchers.Default) {
        val chosenTag = resolveDownloadedTag(preferredLangTag) ?: return@withContext HwrRecognitionResult("", emptyList())
        val strokeObjects = scene.objects.filter { obj ->
            val payload = obj.payload as? ObjectPayload.StrokePayload ?: return@filter false
            val brushType = payload.stroke.brush.type
            brushType != BrushType.HIGHLIGHTER &&
                brushType != BrushType.ERASER &&
                payload.stroke.points.size >= 2
        }
        if (strokeObjects.isEmpty()) return@withContext HwrRecognitionResult("", emptyList())
        recognizeStrokeObjects(strokeObjects, chosenTag)
    }

    fun saveLineBoxes(docDir: File, lines: List<HwrLineBox>) {
        runCatching {
            val target = File(docDir, HWR_BOXES_FILE)
            if (lines.isEmpty()) {
                if (target.exists()) target.delete()
                return
            }
            docDir.mkdirs()
            val arr = JSONArray()
            lines.forEach { box ->
                arr.put(
                    JSONObject().apply {
                        put("text", box.text)
                        put("minX", box.minX.toDouble())
                        put("minY", box.minY.toDouble())
                        put("maxX", box.maxX.toDouble())
                        put("maxY", box.maxY.toDouble())
                    },
                )
            }
            val tmp = File(docDir, "$HWR_BOXES_FILE.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun loadLineBoxes(docDir: File): List<HwrLineBox> = runCatching {
        val file = File(docDir, HWR_BOXES_FILE)
        if (!file.exists()) return emptyList()
        val arr = JSONArray(file.readText())
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val text = o.optString("text", "").trim()
                if (text.isEmpty()) continue
                add(
                    HwrLineBox(
                        text = text,
                        minX = o.optDouble("minX", 0.0).toFloat(),
                        minY = o.optDouble("minY", 0.0).toFloat(),
                        maxX = o.optDouble("maxX", 0.0).toFloat(),
                        maxY = o.optDouble("maxY", 0.0).toFloat(),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())

    fun findMatchingBox(lines: List<HwrLineBox>, query: String): HwrLineBox? =
        findAllMatchingBoxes(lines, query).firstOrNull()

    /**
     * Restituisce TUTTE le righe HWR che contengono [query] (o tutti i suoi token),
     * ordinate dall'alto verso il basso (pagina 1 -> ultima pagina) e da sinistra a destra.
     */
    fun findAllMatchingBoxes(lines: List<HwrLineBox>, query: String): List<HwrLineBox> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || lines.isEmpty()) return emptyList()
        val exact = lines.filter { it.text.contains(trimmed, ignoreCase = true) }
        val matched = if (exact.isNotEmpty()) {
            exact
        } else {
            val tokens = trimmed.split(Regex("\\s+")).filter { it.length >= 2 }
            if (tokens.isEmpty()) emptyList()
            else lines.filter { box -> tokens.any { tok -> box.text.contains(tok, ignoreCase = true) } }
        }
        return matched.sortedWith(compareBy<HwrLineBox> { it.minY }.thenBy { it.minX })
    }

    private const val HWR_BOXES_FILE = "hwr_boxes.json"

    private suspend fun resolveDownloadedTag(preferredLangTag: String): String? {
        if (isModelDownloaded(preferredLangTag)) return preferredLangTag
        for (opt in SUPPORTED_LANGUAGES) {
            if (opt.tag != preferredLangTag && isModelDownloaded(opt.tag)) return opt.tag
        }
        return null
    }

    internal data class ProjectedStroke(
        val xs: FloatArray,
        val ys: FloatArray,
        val ts: LongArray,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
    ) {
        val height: Float get() = (maxY - minY).coerceAtLeast(1f)
    }

    private suspend fun recognizeStrokeObjects(
        objects: List<SceneObject>,
        langTag: String,
    ): HwrRecognitionResult {
        val model = modelFor(langTag) ?: return HwrRecognitionResult("", emptyList())
        val projected = ArrayList<ProjectedStroke>(objects.size)
        for (obj in objects) {
            val stroke = (obj.payload as? ObjectPayload.StrokePayload)?.stroke ?: continue
            val pts = stroke.points
            if (pts.size < 2) continue
            val t = obj.transform
            // Decima tratti lunghissimi (>160 punti) per velocità senza perdere forma
            val step = max(1, pts.size / 160)
            val count = (pts.size + step - 1) / step
            val xs = FloatArray(count)
            val ys = FloatArray(count)
            val ts = LongArray(count)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var outIdx = 0
            var i = 0
            while (i < pts.size && outIdx < count) {
                val p = pts[i]
                val wx = t.applyX(p.x, p.y)
                val wy = t.applyY(p.x, p.y)
                xs[outIdx] = wx
                ys[outIdx] = wy
                ts[outIdx] = p.tMs
                if (wx < minX) minX = wx
                if (wy < minY) minY = wy
                if (wx > maxX) maxX = wx
                if (wy > maxY) maxY = wy
                outIdx++
                i += step
            }
            if (outIdx < 2) continue
            // Ignora disegni giganti / riquadri decorativi che non sono scrittura
            val w = maxX - minX
            val h = maxY - minY
            if (w > 650f && h > 220f) continue
            projected += ProjectedStroke(
                xs = if (outIdx == count) xs else xs.copyOf(outIdx),
                ys = if (outIdx == count) ys else ys.copyOf(outIdx),
                ts = if (outIdx == count) ts else ts.copyOf(outIdx),
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
            )
        }
        if (projected.isEmpty()) return HwrRecognitionResult("", emptyList())

        val lines = clusterIntoLines(projected)
        if (lines.isEmpty()) return HwrRecognitionResult("", emptyList())

        val recognizer = runCatching {
            DigitalInkRecognition.getClient(
                DigitalInkRecognizerOptions.builder(model).build(),
            )
        }.getOrNull() ?: return HwrRecognitionResult("", emptyList())
        return try {
            val out = StringBuilder()
            val boxes = ArrayList<HwrLineBox>(lines.size)
            for (line in lines) {
                yield()
                val text = recognizeLine(recognizer, line).trim()
                if (text.isNotEmpty()) {
                    if (out.isNotEmpty()) out.append('\n')
                    out.append(text)
                    var lMinX = Float.POSITIVE_INFINITY
                    var lMinY = Float.POSITIVE_INFINITY
                    var lMaxX = Float.NEGATIVE_INFINITY
                    var lMaxY = Float.NEGATIVE_INFINITY
                    line.forEach { s ->
                        if (s.minX < lMinX) lMinX = s.minX
                        if (s.minY < lMinY) lMinY = s.minY
                        if (s.maxX > lMaxX) lMaxX = s.maxX
                        if (s.maxY > lMaxY) lMaxY = s.maxY
                    }
                    boxes += HwrLineBox(text, lMinX, lMinY, lMaxX, lMaxY)
                }
            }
            HwrRecognitionResult(out.toString(), boxes)
        } finally {
            runCatching { recognizer.close() }
        }
    }

    /**
     * Raggruppa i tratti in righe spaziali (dall'alto al basso) e colonne (da sinistra a destra)
     * così ML Kit Digital Ink riconosce correttamente appunti multi-pagina e multi-riga
     * senza fondere righe vicine o spezzare le parole.
     */
    internal fun clusterIntoLines(strokes: List<ProjectedStroke>): List<List<ProjectedStroke>> {
        val sortedByY = strokes.sortedBy { (it.minY + it.maxY) * 0.5f }
        val rawLines = mutableListOf<MutableList<ProjectedStroke>>()
        val lineBounds = mutableListOf<FloatArray>() // [minY, maxY, sumHeight, count]

        for (s in sortedByY) {
            val sCenterY = (s.minY + s.maxY) * 0.5f
            var matchedIdx = -1
            var bestScore = Float.POSITIVE_INFINITY
            for (idx in rawLines.indices) {
                val lb = lineBounds[idx]
                val lMinY = lb[0]
                val lMaxY = lb[1]
                val avgH = (lb[2] / lb[3]).coerceIn(10f, 65f)
                val overlap = min(s.maxY, lMaxY) - max(s.minY, lMinY)
                val gap = max(s.minY - lMaxY, lMinY - s.maxY)
                val minH = min(s.height, avgH)
                val sameBand =
                    overlap >= minH * 0.28f ||
                        (sCenterY in (lMinY - 4f)..(lMaxY + 4f)) ||
                        // Puntini sulle 'i' / accenti / trattini piccoli subito sopra/sotto la riga
                        (s.height <= 13f && gap <= 14f)
                if (sameBand) {
                    val lineCenterY = (lMinY + lMaxY) * 0.5f
                    val dist = kotlin.math.abs(sCenterY - lineCenterY)
                    if (dist < bestScore) {
                        bestScore = dist
                        matchedIdx = idx
                    }
                }
            }
            if (matchedIdx >= 0) {
                rawLines[matchedIdx].add(s)
                val lb = lineBounds[matchedIdx]
                lb[0] = min(lb[0], s.minY)
                lb[1] = max(lb[1], s.maxY)
                lb[2] += s.height
                lb[3] += 1f
            } else {
                rawLines += mutableListOf(s)
                lineBounds += floatArrayOf(s.minY, s.maxY, s.height, 1f)
            }
        }

        // Ordina le righe dall'alto al basso, poi i tratti da sinistra a destra separando colonne/blocchi
        val orderedLines = rawLines.indices.sortedBy { lineBounds[it][0] }.map { rawLines[it] }
        val result = mutableListOf<List<ProjectedStroke>>()
        for (line in orderedLines) {
            val byX = line.sortedBy { it.minX }
            var currentBlock = mutableListOf<ProjectedStroke>()
            var blockMaxX = Float.NEGATIVE_INFINITY
            for (s in byX) {
                val hGap = s.minX - blockMaxX
                val shouldSplit = currentBlock.isNotEmpty() && (
                    hGap > 200f ||
                        (currentBlock.size >= 80 && hGap > 14f) ||
                        currentBlock.size >= 140
                    )
                if (shouldSplit) {
                    result += currentBlock
                    currentBlock = mutableListOf()
                    blockMaxX = Float.NEGATIVE_INFINITY
                }
                currentBlock += s
                if (s.maxX > blockMaxX) blockMaxX = s.maxX
            }
            if (currentBlock.isNotEmpty()) result += currentBlock
        }
        return result
    }

    private suspend fun recognizeLine(
        recognizer: DigitalInkRecognizer,
        line: List<ProjectedStroke>,
    ): String {
        // CRITICO per note multi-pagina: normalizza sempre le coordinate vicino all'origine (10, 10)
        // così ML Kit riconosce pagina 2, 5, 20 (y = 2000..50000) con la stessa precisione di pagina 1!
        var originX = Float.POSITIVE_INFINITY
        var originY = Float.POSITIVE_INFINITY
        for (s in line) {
            if (s.minX < originX) originX = s.minX
            if (s.minY < originY) originY = s.minY
        }
        if (!originX.isFinite()) originX = 0f
        if (!originY.isFinite()) originY = 0f

        val inkBuilder = Ink.builder()
        // Timestamp sintetici monotoni in ordine di lettura per evitare errori con tratti riordinati/spostati
        var tCursor = 0L
        for (s in line) {
            val strokeBuilder = Ink.Stroke.builder()
            val baseT = s.ts.firstOrNull() ?: 0L
            var lastDt = 0L
            for (i in s.xs.indices) {
                val rawDt = (s.ts[i] - baseT).coerceIn(0L, 4_000L)
                val dt = if (rawDt >= lastDt) rawDt else lastDt + 8L
                lastDt = dt
                val nx = (s.xs[i] - originX) + 10f
                val ny = (s.ys[i] - originY) + 10f
                strokeBuilder.addPoint(Ink.Point.create(nx, ny, tCursor + dt))
            }
            inkBuilder.addStroke(strokeBuilder.build())
            tCursor += lastDt + 120L
        }
        val ink = inkBuilder.build()
        return runCatching {
            kotlinx.coroutines.withTimeout(20_000L) {
                suspendCancellableCoroutine<String> { cont ->
                    recognizer.recognize(ink)
                        .addOnSuccessListener { result ->
                            val best = result.candidates.firstOrNull()?.text.orEmpty()
                            if (cont.isActive) cont.resume(best)
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume("")
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume("")
                        }
                }
            }
        }.getOrDefault("")
    }
}
