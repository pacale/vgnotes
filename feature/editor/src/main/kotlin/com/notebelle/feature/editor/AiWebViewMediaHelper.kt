package com.notebelle.feature.editor

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.widget.Toast
import com.notebelle.core.data.network.LanCleartextPolicy
import com.notebelle.core.model.l10nText
import java.io.File
import java.util.Locale

internal data class ResolvedMimeFilter(
    val primaryType: String,
    val extraMimeTypes: List<String>,
    val acceptsImages: Boolean,
)

/**
 * Helper puro per la gestione di upload media/file e download dentro la WebView AI
 * (Gemini, ChatGPT, Claude, Perplexity, URL custom).
 */
internal object AiWebFileChooserHelper {

    private val FALLBACK_EXTENSION_MIME: Map<String, String> = mapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "bmp" to "image/bmp",
        "svg" to "image/svg+xml",
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "json" to "application/json",
        "xml" to "application/xml",
        "html" to "text/html",
        "htm" to "text/html",
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "ogg" to "audio/ogg",
        "aac" to "audio/aac",
        "flac" to "audio/flac",
        "mp4" to "video/mp4",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "zip" to "application/zip",
    )

    fun resolveMimeTypes(
        acceptTypes: Array<String>?,
        extensionToMime: (String) -> String? = { ext ->
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        },
    ): ResolvedMimeFilter {
        if (acceptTypes == null || acceptTypes.isEmpty()) {
            return ResolvedMimeFilter(primaryType = "*/*", extraMimeTypes = emptyList(), acceptsImages = true)
        }
        val resolved = LinkedHashSet<String>()
        var wildcard = false
        for (rawEntry in acceptTypes) {
            for (token in rawEntry.split(',')) {
                val trimmed = token.trim().lowercase(Locale.US)
                if (trimmed.isEmpty() || trimmed == "*" || trimmed == "*/*") {
                    wildcard = true
                    continue
                }
                if (trimmed.startsWith(".")) {
                    val ext = trimmed.removePrefix(".")
                    val mapped = FALLBACK_EXTENSION_MIME[ext]
                        ?: runCatching { extensionToMime(ext) }.getOrNull()?.takeIf { it.contains('/') }
                    if (mapped != null) {
                        resolved += mapped
                    } else {
                        // Estensione sconosciuta (es. .py, .kt, .tex): apriamo tutti i file
                        // così il picker Android non blocca la selezione.
                        wildcard = true
                    }
                } else if (trimmed.contains('/')) {
                    resolved += trimmed
                } else {
                    wildcard = true
                }
            }
        }
        if (wildcard || resolved.isEmpty()) {
            return ResolvedMimeFilter(primaryType = "*/*", extraMimeTypes = emptyList(), acceptsImages = true)
        }
        val list = resolved.toList()
        val acceptsImages = list.any { it.startsWith("image/") }
        return if (list.size == 1) {
            ResolvedMimeFilter(primaryType = list.first(), extraMimeTypes = emptyList(), acceptsImages = acceptsImages)
        } else {
            ResolvedMimeFilter(primaryType = "*/*", extraMimeTypes = list, acceptsImages = acceptsImages)
        }
    }

    fun extractResultUris(
        data: Intent?,
        cameraUri: Uri?,
        cameraFile: File?,
    ): Array<Uri>? {
        val clip = data?.clipData
        if (clip != null && clip.itemCount > 0) {
            val uris = ArrayList<Uri>(clip.itemCount)
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { uris += it }
            }
            if (uris.isNotEmpty()) return uris.toTypedArray()
        }
        data?.data?.let { return arrayOf(it) }
        if (cameraUri != null && cameraFile != null && cameraFile.exists() && cameraFile.length() > 0L) {
            return arrayOf(cameraUri)
        }
        return null
    }

    fun downloadFromWebView(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    ) {
        val trimmed = url.trim()
        val lower = trimmed.lowercase(Locale.US)
        when {
            lower.startsWith("data:") -> saveDataUrlToDownloads(context, trimmed, mimeType)
            lower.startsWith("https://") ||
                (lower.startsWith("http://") && runCatching { LanCleartextPolicy.requireHttpsOrPrivateLan(trimmed); true }.getOrDefault(false)) -> {
                enqueueHttpDownload(context, trimmed, userAgent, contentDisposition, mimeType)
            }
            else -> {
                Toast.makeText(
                    context,
                    l10nText(
                        "Per scaricare questo file usa \"Apri app ↗\" o il browser.",
                        "To download this file, use \"Open app ↗\" or your browser.",
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private fun enqueueHttpDownload(
        context: Context,
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimeType: String?,
    ) {
        runCatching {
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
                .ifBlank { "ai_download_${System.currentTimeMillis()}" }
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                if (!mimeType.isNullOrBlank()) setMimeType(mimeType)
                val cookies = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
                if (!cookies.isNullOrBlank()) addRequestHeader("Cookie", cookies)
                if (!userAgent.isNullOrBlank()) addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
            }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                ?: error("DownloadManager unavailable")
            dm.enqueue(req)
            Toast.makeText(
                context,
                l10nText("Download avviato: $fileName", "Download started: $fileName"),
                Toast.LENGTH_SHORT,
            ).show()
        }.onFailure {
            Toast.makeText(
                context,
                l10nText("Impossibile avviare il download", "Could not start download"),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    private fun saveDataUrlToDownloads(
        context: Context,
        dataUrl: String,
        fallbackMimeType: String?,
    ) {
        runCatching {
            val commaIdx = dataUrl.indexOf(',')
            require(commaIdx > 5) { "Invalid data URL" }
            val header = dataUrl.substring(5, commaIdx)
            val payload = dataUrl.substring(commaIdx + 1)
            val isBase64 = header.contains(";base64", ignoreCase = true)
            val mime = header.substringBefore(';').ifBlank { fallbackMimeType.orEmpty().ifBlank { "application/octet-stream" } }
            val bytes = if (isBase64) {
                Base64.decode(payload, Base64.DEFAULT)
            } else {
                Uri.decode(payload).toByteArray(Charsets.UTF_8)
            }
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?: FALLBACK_EXTENSION_MIME.entries.firstOrNull { it.value == mime }?.key
                ?: "bin"
            val fileName = "vgnotes_ai_${System.currentTimeMillis()}.$ext"
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Failed to create download entry")
            try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("Failed to open download output stream")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (t: Throwable) {
                resolver.delete(uri, null, null)
                throw t
            }
            Toast.makeText(
                context,
                l10nText("File salvato in Download: $fileName", "Saved to Downloads: $fileName"),
                Toast.LENGTH_SHORT,
            ).show()
        }.onFailure {
            Toast.makeText(
                context,
                l10nText("Impossibile salvare il file", "Could not save file"),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}
