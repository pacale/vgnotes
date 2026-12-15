package com.notebelle.engine.audio

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.notebelle.core.model.AudioTranscript
import com.notebelle.core.model.l10nText
import java.io.File

enum class AudioShareMode {
    AUDIO_ONLY,
    TRANSCRIPT_ONLY,
    AUDIO_AND_TRANSCRIPT,
}

data class AudioShareEntry(
    val title: String,
    val audioFile: File,
    val transcript: AudioTranscript? = null,
)

/**
 * Condivisione universale delle note audio (`.m4a` e trascrizione `.txt`) tramite
 * FileProvider (`cacheDir/exports/`), con nomi file leggibili invece degli UUID interni.
 * Supporta condivisione singola e multipla (`ACTION_SEND_MULTIPLE`) compatibile con
 * WhatsApp, Telegram, Mail, Drive e PC senza richiedere VGnotes al destinatario.
 */
object AudioShareHelper {

    fun shareSingle(
        context: Context,
        entry: AudioShareEntry,
        mode: AudioShareMode = AudioShareMode.AUDIO_ONLY,
    ): Boolean = runCatching {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val baseName = sanitizeFileName(entry.title).ifBlank { l10nText(it = "Registrazione_VGnotes", en = "Recording_VGnotes") }
        val authority = "${context.packageName}.fileprovider"

        val uris = ArrayList<Uri>()
        var mimeType = "audio/mp4"

        if (mode == AudioShareMode.AUDIO_ONLY || mode == AudioShareMode.AUDIO_AND_TRANSCRIPT) {
            if (entry.audioFile.isFile) {
                val outAudio = File(exportDir, "$baseName.m4a")
                entry.audioFile.copyTo(outAudio, overwrite = true)
                uris += FileProvider.getUriForFile(context, authority, outAudio)
            }
        }
        if ((mode == AudioShareMode.TRANSCRIPT_ONLY || mode == AudioShareMode.AUDIO_AND_TRANSCRIPT) &&
            entry.transcript != null && entry.transcript.segments.isNotEmpty()
        ) {
            val outTxt = File(exportDir, "$baseName.txt")
            outTxt.writeText(entry.transcript.toPlainText(entry.title), Charsets.UTF_8)
            uris += FileProvider.getUriForFile(context, authority, outTxt)
            mimeType = if (mode == AudioShareMode.TRANSCRIPT_ONLY) "text/plain" else "*/*"
        }
        if (uris.isEmpty()) return false

        val intent = buildShareIntent(uris, mimeType, entry.title)
        val chooser = Intent.createChooser(intent, l10nText(it = "Condividi ${entry.title}", en = "Share ${entry.title}")).apply {
            if (!hasActivityContext(context)) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    fun shareMultiple(
        context: Context,
        entries: List<AudioShareEntry>,
        includeTranscripts: Boolean = true,
    ): Boolean = runCatching {
        if (entries.isEmpty()) return false
        if (entries.size == 1) {
            val single = entries.first()
            val mode = if (includeTranscripts && single.transcript != null && single.transcript.segments.isNotEmpty()) {
                AudioShareMode.AUDIO_AND_TRANSCRIPT
            } else {
                AudioShareMode.AUDIO_ONLY
            }
            return shareSingle(context, single, mode)
        }
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val authority = "${context.packageName}.fileprovider"
        val usedNames = mutableSetOf<String>()
        val uris = ArrayList<Uri>()
        var hasText = false

        entries.forEachIndexed { idx, entry ->
            var base = sanitizeFileName(entry.title).ifBlank { l10nText(it = "Registrazione_${idx + 1}", en = "Recording_${idx + 1}") }
            if (!usedNames.add(base)) {
                var n = 2
                while (!usedNames.add("${base}_$n")) n++
                base = "${base}_$n"
            }
            if (entry.audioFile.isFile) {
                val outAudio = File(exportDir, "$base.m4a")
                entry.audioFile.copyTo(outAudio, overwrite = true)
                uris += FileProvider.getUriForFile(context, authority, outAudio)
            }
            if (includeTranscripts && entry.transcript != null && entry.transcript.segments.isNotEmpty()) {
                val outTxt = File(exportDir, "$base.txt")
                outTxt.writeText(entry.transcript.toPlainText(entry.title), Charsets.UTF_8)
                uris += FileProvider.getUriForFile(context, authority, outTxt)
                hasText = true
            }
        }
        if (uris.isEmpty()) return false

        val mime = if (hasText) "*/*" else "audio/mp4"
        val subject = l10nText(it = "${entries.size} registrazioni audio VGnotes", en = "${entries.size} VGnotes audio recordings")
        val intent = buildShareIntent(uris, mime, subject)
        val chooser = Intent.createChooser(intent, l10nText(it = "Condividi ${entries.size} registrazioni", en = "Share ${entries.size} recordings")).apply {
            if (!hasActivityContext(context)) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    private fun hasActivityContext(context: Context): Boolean {
        var cur: Context? = context
        while (cur is android.content.ContextWrapper) {
            if (cur is android.app.Activity) return true
            cur = cur.baseContext
        }
        return false
    }

    private fun buildShareIntent(uris: ArrayList<Uri>, mimeType: String, subject: String): Intent {
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                putExtra(Intent.EXTRA_SUBJECT, subject)
                clipData = ClipData.newRawUri(subject, uris.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = mimeType
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                putExtra(Intent.EXTRA_SUBJECT, subject)
                val clip = ClipData.newRawUri(subject, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
            }
        }
        return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    internal fun sanitizeFileName(raw: String): String = raw
        .trim()
        .replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_")
        .trim('_')
        .take(64)
}
