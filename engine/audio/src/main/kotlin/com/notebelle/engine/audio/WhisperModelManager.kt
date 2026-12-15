package com.notebelle.engine.audio

import android.content.Context
import com.notebelle.core.model.WhisperModelOption
import com.notebelle.core.model.l10nText
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

data class WhisperDownloadState(
    val downloadingModelId: String? = null,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val currentFileLabel: String = "",
    val error: String? = null,
    val installedSizesById: Map<String, Long> = emptyMap(),
    val orphanedBytes: Long = 0L,
    val orphanedNames: List<String> = emptyList(),
)

/**
 * Gestisce download on-demand (solo su scelta esplicita dell'utente), verifica ed
 * eliminazione dei modelli ASR offline (FastConformer EU, Whisper Tiny/Base, Parakeet TDT v3)
 * in `filesDir/asr_models/<id>/`. Supporta sia download diretto multi-file da HuggingFace
 * sia estrazione streaming di archivi `.tar.bz2` ufficiali da GitHub Releases.
 */
object WhisperModelManager {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _state = MutableStateFlow(WhisperDownloadState())
    val state: StateFlow<WhisperDownloadState> = _state.asStateFlow()

    fun modelDir(context: Context, model: WhisperModelOption): File =
        File(context.applicationContext.filesDir, "asr_models/${model.id}")

    fun isInstalled(context: Context, model: WhisperModelOption): Boolean {
        val dir = modelDir(context, model)
        return model.requiredFiles.all { fn ->
            val minBytes = if (fn.endsWith(".txt")) 100L else 1024L
            File(dir, fn).let { it.isFile && it.length() > minBytes }
        }
    }

    fun installedSizeBytes(context: Context, model: WhisperModelOption): Long {
        if (!isInstalled(context, model)) return 0L
        val dir = modelDir(context, model)
        return model.requiredFiles.sumOf { File(dir, it).length() }
    }

    fun refreshInstalled(context: Context): Map<String, Long> {
        val map = buildMap {
            WhisperModelOption.entries.forEach { m ->
                val sz = installedSizeBytes(context, m)
                if (sz > 0L) put(m.id, sz)
            }
        }
        val knownIds = WhisperModelOption.entries.map { it.id }.toSet()
        val root = File(context.applicationContext.filesDir, "asr_models")
        val orphanNames = mutableListOf<String>()
        var orphanBytes = 0L
        root.listFiles()?.forEach { child ->
            if (child.name !in knownIds) {
                val sz = dirSizeBytes(child)
                if (sz > 0L || child.isDirectory) {
                    orphanNames += child.name
                    orphanBytes += sz
                }
            }
        }
        _state.value = _state.value.copy(
            installedSizesById = map,
            orphanedBytes = orphanBytes,
            orphanedNames = orphanNames,
        )
        return map
    }

    fun deleteOrphanedModels(context: Context) {
        val knownIds = WhisperModelOption.entries.map { it.id }.toSet()
        val root = File(context.applicationContext.filesDir, "asr_models")
        root.listFiles()?.forEach { child ->
            if (child.name !in knownIds) {
                runCatching { child.deleteRecursively() }
            }
        }
        refreshInstalled(context)
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
    }

    fun firstInstalledModel(context: Context, preferred: WhisperModelOption): WhisperModelOption? {
        if (isInstalled(context, preferred)) return preferred
        return WhisperModelOption.entries.firstOrNull { isInstalled(context, it) }
    }

    fun downloadModel(
        context: Context,
        model: WhisperModelOption,
        onComplete: ((Boolean, String?) -> Unit)? = null,
    ) {
        val appCtx = context.applicationContext
        if (_state.value.downloadingModelId == model.id && activeJob?.isActive == true) return
        activeJob?.cancel()
        activeJob = scope.launch {
            val dir = modelDir(appCtx, model).apply { mkdirs() }
            _state.value = _state.value.copy(
                downloadingModelId = model.id,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = model.approxSizeMb * 1024L * 1024L,
                currentFileLabel = l10nText(it = "Connessione…", en = "Connecting…"),
                error = null,
            )
            try {
                val archiveUrl = model.tarBz2Url
                if (!archiveUrl.isNullOrBlank()) {
                    downloadAndExtractTarBz2(
                        archiveUrl = archiveUrl,
                        dir = dir,
                        model = model,
                        isCancelled = { !isActive },
                    )
                } else {
                    downloadDirectFiles(
                        dir = dir,
                        model = model,
                        isCancelled = { !isActive },
                    )
                }

                if (!isInstalled(appCtx, model)) {
                    error(l10nText(it = "File modello incompleti dopo il download", en = "Incomplete model files after download"))
                }
                val installed = refreshInstalled(appCtx)
                _state.value = _state.value.copy(
                    downloadingModelId = null,
                    progress = 1f,
                    currentFileLabel = "",
                    error = null,
                    installedSizesById = installed,
                )
                onComplete?.invoke(true, null)
            } catch (ce: CancellationException) {
                dir.listFiles()?.filter { it.name.endsWith(".part") || it.name.endsWith(".tar.bz2") }?.forEach { it.delete() }
                val installed = refreshInstalled(appCtx)
                _state.value = _state.value.copy(
                    downloadingModelId = null,
                    progress = 0f,
                    currentFileLabel = "",
                    error = null,
                    installedSizesById = installed,
                )
                onComplete?.invoke(false, l10nText(it = "Download annullato", en = "Download cancelled"))
            } catch (t: Throwable) {
                dir.listFiles()?.filter { it.name.endsWith(".part") || it.name.endsWith(".tar.bz2") }?.forEach { it.delete() }
                val installed = refreshInstalled(appCtx)
                val msg = t.message ?: l10nText(it = "Errore di rete durante il download", en = "Network error during download")
                _state.value = _state.value.copy(
                    downloadingModelId = null,
                    progress = 0f,
                    currentFileLabel = "",
                    error = msg,
                    installedSizesById = installed,
                )
                onComplete?.invoke(false, msg)
            }
        }
    }

    private fun downloadDirectFiles(
        dir: File,
        model: WhisperModelOption,
        isCancelled: () -> Boolean,
    ) {
        val files = model.requiredFiles.mapIndexed { i, fn ->
            val label = when {
                fn.contains("tokens") -> l10nText(it = "Vocabolario", en = "Vocabulary")
                fn.contains("encoder") -> l10nText(it = "Encoder audio", en = "Audio encoder")
                fn.contains("decoder") -> l10nText(it = "Decoder testo", en = "Text decoder")
                fn.contains("joiner") -> l10nText(it = "Joiner vocale", en = "Speech joiner")
                else -> l10nText(it = "File ${i + 1}", en = "File ${i + 1}")
            }
            fn to label
        }
        val fileSizes = files.map { (name, _) -> queryContentLength(model.fileUrl(name)) }
        val knownTotal = fileSizes.sum().takeIf { it > 0L } ?: (model.approxSizeMb * 1024L * 1024L)
        var completedBefore = 0L

        files.forEachIndexed { idx, (fileName, label) ->
            if (isCancelled()) throw CancellationException()
            val target = File(dir, fileName)
            val expectedLen = fileSizes[idx]
            if (target.isFile && target.length() > 100L && (expectedLen <= 0L || target.length() == expectedLen)) {
                completedBefore += target.length()
                _state.value = _state.value.copy(
                    downloadedBytes = completedBefore,
                    totalBytes = knownTotal,
                    progress = (completedBefore.toFloat() / knownTotal.toFloat()).coerceIn(0f, 1f),
                )
                return@forEachIndexed
            }
            val part = File(dir, "$fileName.part")
            downloadFile(
                urlString = model.fileUrl(fileName),
                dest = part,
                isCancelled = isCancelled,
                onProgress = { fileRead ->
                    val totalRead = completedBefore + fileRead
                    _state.value = _state.value.copy(
                        currentFileLabel = "$label (${idx + 1}/${files.size})",
                        downloadedBytes = totalRead,
                        totalBytes = maxOf(knownTotal, totalRead),
                        progress = (totalRead.toFloat() / maxOf(knownTotal, totalRead).toFloat()).coerceIn(0f, 0.99f),
                    )
                },
            )
            if (target.exists()) target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            completedBefore += target.length()
        }
    }

    private fun downloadAndExtractTarBz2(
        archiveUrl: String,
        dir: File,
        model: WhisperModelOption,
        isCancelled: () -> Boolean,
    ) {
        val archiveFile = File(dir, "model.tar.bz2.part")
        val expectedLen = queryContentLength(archiveUrl).takeIf { it > 0L } ?: (model.approxSizeMb * 1024L * 1024L)
        try {
            downloadFile(
                urlString = archiveUrl,
                dest = archiveFile,
                isCancelled = isCancelled,
                onProgress = { read ->
                    _state.value = _state.value.copy(
                        currentFileLabel = l10nText(it = "Download archivio compresso", en = "Downloading compressed archive"),
                        downloadedBytes = read,
                        totalBytes = maxOf(expectedLen, read),
                        progress = ((read.toFloat() / maxOf(expectedLen, read).toFloat()) * 0.85f).coerceIn(0f, 0.85f),
                    )
                },
            )
            _state.value = _state.value.copy(
                currentFileLabel = l10nText(it = "Estrazione modello…", en = "Extracting model…"),
                progress = 0.88f,
            )
            val wanted = model.requiredFiles.toSet()
            FileInputStream(archiveFile).use { fis ->
                BufferedInputStream(fis, 64 * 1024).use { bis ->
                    BZip2CompressorInputStream(bis).use { bzIn ->
                        TarArchiveInputStream(bzIn).use { tarIn ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (isCancelled()) throw CancellationException()
                                val entry = tarIn.nextEntry ?: break
                                if (entry.isDirectory) continue
                                val baseName = File(entry.name).name
                                if (baseName !in wanted) continue
                                val tmpOut = File(dir, "$baseName.part")
                                val finalOut = File(dir, baseName)
                                FileOutputStream(tmpOut).use { fos ->
                                    while (true) {
                                        if (isCancelled()) throw CancellationException()
                                        val n = tarIn.read(buf)
                                        if (n < 0) break
                                        fos.write(buf, 0, n)
                                    }
                                }
                                if (finalOut.exists()) finalOut.delete()
                                if (!tmpOut.renameTo(finalOut)) {
                                    tmpOut.copyTo(finalOut, overwrite = true)
                                    tmpOut.delete()
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { archiveFile.delete() }
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
    }

    fun deleteModel(context: Context, model: WhisperModelOption) {
        if (_state.value.downloadingModelId == model.id) {
            cancelDownload()
        }
        runCatching { modelDir(context, model).deleteRecursively() }
        refreshInstalled(context)
    }

    private fun queryContentLength(urlString: String): Long = runCatching {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
        }
        try {
            conn.contentLengthLong.coerceAtLeast(0L)
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(0L)

    private fun downloadFile(
        urlString: String,
        dest: File,
        isCancelled: () -> Boolean,
        onProgress: (Long) -> Unit,
    ) {
        var currentUrl = urlString
        var redirects = 0
        var conn: HttpURLConnection
        while (true) {
            conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
            }
            val code = conn.responseCode
            if (code in 301..308 && redirects < 8) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error(l10nText(it = "Redirect non valido ($code)", en = "Invalid redirect ($code)"))
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
            } else if (code in 200..299) {
                break
            } else {
                conn.disconnect()
                error(l10nText(it = "Download fallito (HTTP $code)", en = "Download failed (HTTP $code)"))
            }
        }
        try {
            BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var readTotal = 0L
                    var lastEmit = 0L
                    while (true) {
                        if (isCancelled()) throw CancellationException()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        readTotal += n
                        if (readTotal - lastEmit >= 128 * 1024L) {
                            lastEmit = readTotal
                            onProgress(readTotal)
                        }
                    }
                    onProgress(readTotal)
                }
            }
        } finally {
            conn.disconnect()
        }
    }
}
