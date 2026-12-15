package com.notebelle.sync

import com.notebelle.core.data.network.LanCleartextPolicy
import com.notebelle.core.model.RemoteBackupFile
import com.notebelle.core.model.l10nText
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink

data class WebDavConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
) {
    val isConfigured: Boolean
        get() = baseUrl.trim().isNotEmpty()
}

/**
 * Client WebDAV nativo (RFC 4918) basato su OkHttp:
 * supporta Nextcloud, Synology NAS, Infomaniak kDrive, Koofr, ownCloud e qualsiasi server WebDAV standard.
 * Streaming upload/download a chunk da 64 KB (zero OOM anche su archivi con audio).
 */
class WebDavClient(
    private val http: OkHttpClient = defaultClient(),
) {

    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) {
            l10nText(it = "Inserisci l'URL del server WebDAV", en = "Enter the WebDAV server URL")
        }
        val lower = trimmed.lowercase(Locale.US)
        require(lower.startsWith("https://") || lower.startsWith("http://")) {
            l10nText(
                it = "L'URL deve iniziare con https:// (o http:// in rete locale)",
                en = "URL must start with https:// (or http:// on a local network)",
            )
        }
        val normalized = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        LanCleartextPolicy.requireHttpsOrPrivateLan(normalized)
        return normalized
    }

    private fun Request.Builder.withAuth(config: WebDavConfig): Request.Builder {
        if (config.username.isNotBlank() || config.password.isNotBlank()) {
            header("Authorization", Credentials.basic(config.username, config.password, StandardCharsets.UTF_8))
        }
        return this
    }

    suspend fun testConnection(config: WebDavConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val url = normalizeBaseUrl(config.baseUrl)
            val propBody = PROPFIND_MINIMAL_XML.toRequestBody(XML_MEDIA_TYPE)
            val req = Request.Builder()
                .url(url)
                .method("PROPFIND", propBody)
                .header("Depth", "0")
                .withAuth(config)
                .build()
            http.newCall(req).execute().use { resp ->
                when (resp.code) {
                    in 200..299 -> l10nText(
                        it = "Connessione WebDAV riuscita (${resp.code})",
                        en = "WebDAV connection successful (${resp.code})",
                    )
                    401 -> error(
                        l10nText(
                            it = "Autenticazione fallita (401): controlla utente e password/app-password",
                            en = "Authentication failed (401): check username and password/app password",
                        ),
                    )
                    403 -> error(
                        l10nText(
                            it = "Accesso negato (403): verifica i permessi sulla cartella",
                            en = "Access denied (403): check folder permissions",
                        ),
                    )
                    404 -> error(
                        l10nText(
                            it = "Cartella non trovata (404): verifica il percorso dell'URL",
                            en = "Folder not found (404): check the URL path",
                        ),
                    )
                    405 -> {
                        // Alcuni server rispondono 405 su Depth:0 ma accettano OPTIONS
                        val optReq = Request.Builder().url(url).method("OPTIONS", null).withAuth(config).build()
                        http.newCall(optReq).execute().use { optResp ->
                            if (optResp.isSuccessful) {
                                l10nText(it = "Connessione WebDAV riuscita", en = "WebDAV connection successful")
                            } else {
                                error(
                                    l10nText(
                                        it = "Risposta server non valida (HTTP ${optResp.code})",
                                        en = "Invalid server response (HTTP ${optResp.code})",
                                    ),
                                )
                            }
                        }
                    }
                    else -> error(
                        l10nText(
                            it = "Errore server WebDAV (HTTP ${resp.code})",
                            en = "WebDAV server error (HTTP ${resp.code})",
                        ),
                    )
                }
            }
        }
    }

    suspend fun listBackups(config: WebDavConfig): Result<List<RemoteBackupFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val url = normalizeBaseUrl(config.baseUrl)
            val req = Request.Builder()
                .url(url)
                .method("PROPFIND", PROPFIND_LIST_XML.toRequestBody(XML_MEDIA_TYPE))
                .header("Depth", "1")
                .withAuth(config)
                .build()
            http.newCall(req).execute().use { resp ->
                when (resp.code) {
                    207, 200 -> {
                        val xml = resp.body?.string().orEmpty()
                        parsePropfindXml(xml, url)
                    }
                    401 -> error(l10nText(it = "Credenziali WebDAV non valide (401)", en = "Invalid WebDAV credentials (401)"))
                    403 -> error(l10nText(it = "Accesso negato alla cartella WebDAV (403)", en = "Access denied to WebDAV folder (403)"))
                    404 -> error(l10nText(it = "Cartella remota non trovata (404)", en = "Remote folder not found (404)"))
                    else -> error(
                        l10nText(
                            it = "Impossibile elencare i backup (HTTP ${resp.code})",
                            en = "Unable to list backups (HTTP ${resp.code})",
                        ),
                    )
                }
            }
        }
    }

    suspend fun uploadFile(
        config: WebDavConfig,
        fileName: String,
        localFile: File,
        onProgress: (Float) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(config.baseUrl)
            val safeName = fileName.replace("/", "_")
            val targetUrl = baseUrl + safeName
            val totalBytes = localFile.length().coerceAtLeast(1L)

            val streamingBody = object : RequestBody() {
                override fun contentType() = OCTET_STREAM
                override fun contentLength() = localFile.length()
                override fun writeTo(sink: BufferedSink) {
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
                    var uploaded = 0L
                    FileInputStream(localFile).use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            sink.write(buf, 0, read)
                            uploaded += read
                            onProgress((uploaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
            }

            val req = Request.Builder()
                .url(targetUrl)
                .put(streamingBody)
                .withAuth(config)
                .build()
            http.newCall(req).execute().use { resp ->
                when (resp.code) {
                    in 200..299 -> targetUrl
                    401 -> error(l10nText(it = "Credenziali WebDAV non valide (401)", en = "Invalid WebDAV credentials (401)"))
                    403 -> error(l10nText(it = "Permesso di scrittura negato (403)", en = "Write permission denied (403)"))
                    409, 404 -> error(
                        l10nText(
                            it = "Cartella di destinazione inesistente (${resp.code})",
                            en = "Destination folder does not exist (${resp.code})",
                        ),
                    )
                    507 -> error(l10nText(it = "Spazio esaurito sul server WebDAV (507)", en = "Insufficient storage on WebDAV server (507)"))
                    else -> error(l10nText(it = "Upload fallito (HTTP ${resp.code})", en = "Upload failed (HTTP ${resp.code})"))
                }
            }
        }
    }

    suspend fun downloadFile(
        config: WebDavConfig,
        remoteFile: RemoteBackupFile,
        targetFile: File,
        onProgress: (Float) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(config.baseUrl)
            requireSameOrigin(remoteFile.fullUrl, baseUrl)
            targetFile.parentFile?.mkdirs()
            val req = Request.Builder()
                .url(remoteFile.fullUrl)
                .get()
                .withAuth(config)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error(l10nText(it = "Download fallito (HTTP ${resp.code})", en = "Download failed (HTTP ${resp.code})"))
                }
                val body = resp.body ?: error(l10nText(it = "Risposta vuota dal server", en = "Empty response from server"))
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: remoteFile.sizeBytes.coerceAtLeast(1L)
                val buf = ByteArray(STREAM_BUFFER_BYTES)
                var downloaded = 0L
                val tmp = File(targetFile.parentFile, "${targetFile.name}.part")
                try {
                    body.byteStream().use { input ->
                        FileOutputStream(tmp).use { out ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                downloaded += read
                                onProgress((downloaded.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                    if (targetFile.exists()) targetFile.delete()
                    if (!tmp.renameTo(targetFile)) {
                        tmp.copyTo(targetFile, overwrite = true)
                        tmp.delete()
                    }
                    targetFile
                } catch (t: Throwable) {
                    tmp.delete()
                    throw t
                }
            }
        }
    }

    suspend fun deleteFile(config: WebDavConfig, fullUrl: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeBaseUrl(config.baseUrl)
            requireSameOrigin(fullUrl, baseUrl)
            val req = Request.Builder()
                .url(fullUrl)
                .delete()
                .withAuth(config)
                .build()
            http.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299 && resp.code != 404) {
                    error(
                        l10nText(
                            it = "Eliminazione remota fallita (HTTP ${resp.code})",
                            en = "Remote deletion failed (HTTP ${resp.code})",
                        ),
                    )
                }
            }
        }
    }

    /**
     * Parser XML namespace-agnostico per risposte `207 Multi-Status` di Nextcloud, Synology,
     * Apache mod_dav, SabreDAV e server WebDAV standard. Filtra esclusivamente file `.vgbackup`.
     */
    internal fun parsePropfindXml(xml: String, baseUrl: String): List<RemoteBackupFile> {
        val baseUri = runCatching { URI(baseUrl) }.getOrNull() ?: return emptyList()
        val results = mutableListOf<RemoteBackupFile>()
        val responseMatches = RESPONSE_BLOCK_REGEX.findAll(xml)
        for (match in responseMatches) {
            val block = match.value
            val hrefRaw = extractTagValue(block, "href")?.trim() ?: continue
            if (hrefRaw.endsWith("/")) continue
            val resolvedUri = runCatching { baseUri.resolve(hrefRaw) }.getOrNull() ?: continue
            if (!isSameOrigin(resolvedUri, baseUri)) continue
            val decodedPath = runCatching {
                URLDecoder.decode(resolvedUri.rawPath.orEmpty(), StandardCharsets.UTF_8.name())
            }.getOrDefault(resolvedUri.path.orEmpty())
            val fileName = decodedPath.substringAfterLast('/').trim()
            if (!fileName.endsWith(".vgbackup", ignoreCase = true)) continue
            val sizeBytes = extractTagValue(block, "getcontentlength")?.trim()?.toLongOrNull() ?: 0L
            val lastModRaw = extractTagValue(block, "getlastmodified")?.trim().orEmpty()
            val lastModMs = parseHttpDate(lastModRaw)
            results += RemoteBackupFile(
                fileName = fileName,
                fullUrl = resolvedUri.toASCIIString(),
                sizeBytes = sizeBytes,
                lastModifiedMs = lastModMs,
            )
        }
        return results
            .distinctBy { it.fileName }
            .sortedWith(compareByDescending<RemoteBackupFile> { it.lastModifiedMs }.thenByDescending { it.fileName })
    }

    private fun effectivePort(uri: URI): Int {
        if (uri.port > 0) return uri.port
        return when (uri.scheme?.lowercase(Locale.US)) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }

    private fun isSameOrigin(target: URI, base: URI): Boolean {
        val targetScheme = target.scheme?.lowercase(Locale.US) ?: return false
        val baseScheme = base.scheme?.lowercase(Locale.US) ?: return false
        val targetHost = target.host?.lowercase(Locale.US) ?: return false
        val baseHost = base.host?.lowercase(Locale.US) ?: return false
        return targetScheme == baseScheme &&
            targetHost == baseHost &&
            effectivePort(target) == effectivePort(base)
    }

    private fun requireSameOrigin(targetUrl: String, baseUrl: String) {
        val targetUri = runCatching { URI(targetUrl) }.getOrNull()
            ?: error(l10nText(it = "URL remoto non valido", en = "Invalid remote URL"))
        val baseUri = runCatching { URI(baseUrl) }.getOrNull()
            ?: error(l10nText(it = "URL base WebDAV non valido", en = "Invalid WebDAV base URL"))
        require(isSameOrigin(targetUri, baseUri)) {
            l10nText(
                it = "URL remoto bloccato: dominio o protocollo diverso dal server WebDAV configurato",
                en = "Remote URL blocked: domain or protocol differs from the configured WebDAV server",
            )
        }
    }

    private fun extractTagValue(block: String, localTag: String): String? {
        val regex = Regex(
            "<(?:[A-Za-z0-9_.-]+:)?$localTag(?:\\s[^>]*)?>(.*?)</(?:[A-Za-z0-9_.-]+:)?$localTag>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )
        return regex.find(block)?.groupValues?.getOrNull(1)
            ?.replace("&amp;", "&")
            ?.replace("&lt;", "<")
            ?.replace("&gt;", ">")
            ?.trim()
    }

    private fun parseHttpDate(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = listOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(raw)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    companion object {
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()

        private val RESPONSE_BLOCK_REGEX = Regex(
            "<(?:[A-Za-z0-9_.-]+:)?response(?:\\s[^>]*)?>.*?</(?:[A-Za-z0-9_.-]+:)?response>",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        )

        private const val PROPFIND_MINIMAL_XML =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""

        private const val PROPFIND_LIST_XML =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getcontentlength/><d:getlastmodified/><d:resourcetype/></d:prop></d:propfind>"""

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .addInterceptor(LanCleartextPolicy.okHttpInterceptor())
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                LanCleartextPolicy.requireHttpsOrPrivateLan(req.url.toString())
                chain.proceed(req)
            }
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
