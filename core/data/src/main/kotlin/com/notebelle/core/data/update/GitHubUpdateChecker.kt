package com.notebelle.core.data.update

import android.content.Context
import com.notebelle.core.model.l10nText
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class AppReleaseInfo(
    val tagName: String,
    val displayName: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long?,
    val isPrerelease: Boolean,
    val publishedAt: String,
)

sealed interface UpdateCheckResult {
    data class UpToDate(val latestTag: String?) : UpdateCheckResult
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

/**
 * Controllo e download aggiornamenti 100% in-app tramite GitHub Releases API pubblica.
 * Non invia alcun identificatore personale, telemetria o dato del dispositivo.
 */
object GitHubUpdateChecker {
    const val REPO_OWNER = "pacale"
    const val REPO_NAME = "vgnotes"
    const val RELEASES_PAGE_URL = "https://github.com/$REPO_OWNER/$REPO_NAME/releases"
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=8"
    const val AUTO_CHECK_INTERVAL_MS: Long = 24L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(10, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    @Serializable
    internal data class GitHubAssetDto(
        val name: String = "",
        @SerialName("browser_download_url") val browserDownloadUrl: String = "",
        val size: Long = 0L,
    )

    @Serializable
    internal data class GitHubReleaseDto(
        @SerialName("tag_name") val tagName: String = "",
        val name: String? = null,
        val body: String? = null,
        @SerialName("html_url") val htmlUrl: String = "",
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        @SerialName("published_at") val publishedAt: String? = null,
        val assets: List<GitHubAssetDto> = emptyList(),
    )

    suspend fun checkForUpdate(
        currentVersion: String,
        includePrereleases: Boolean = true,
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(RELEASES_API_URL)
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "VGnotes/${currentVersion.ifBlank { "1.0" }}")
            .get()
            .build()

        try {
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    200 -> {
                        val raw = response.body?.string().orEmpty()
                        parseAndEvaluate(raw, currentVersion, includePrereleases)
                    }
                    404 -> UpdateCheckResult.UpToDate(latestTag = null)
                    403, 429 -> UpdateCheckResult.Error(
                        l10nText(
                            it = "Limite richieste raggiunto. Riprova più tardi.",
                            en = "Rate limit reached. Please try again later.",
                        ),
                    )
                    else -> UpdateCheckResult.Error(
                        l10nText(
                            it = "Impossibile verificare aggiornamenti (HTTP ${response.code}).",
                            en = "Unable to check for updates (HTTP ${response.code}).",
                        ),
                    )
                }
            }
        } catch (_: IOException) {
            UpdateCheckResult.Error(
                l10nText(
                    it = "Connessione assente o non raggiungibile.",
                    en = "No internet connection or server unreachable.",
                ),
            )
        } catch (t: Throwable) {
            UpdateCheckResult.Error(
                t.message?.take(120) ?: l10nText(
                    it = "Errore controllo aggiornamenti.",
                    en = "Error checking for updates.",
                ),
            )
        }
    }

    /**
     * Scarica l'APK firmato direttamente nella cache interna (`cacheDir/updates/`) con
     * progresso in tempo reale, verifica host HTTPS fidato e magic header ZIP/APK (`PK\x03\x04`).
     */
    suspend fun downloadApk(
        context: Context,
        apkUrl: String,
        tagName: String,
        currentVersion: String,
        onProgress: (Float) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!isTrustedDownloadUrl(apkUrl)) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    l10nText(it = "URL download non valido.", en = "Invalid download URL."),
                ),
            )
        }

        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeTag = tagName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
        val finalFile = File(updatesDir, "VGnotes-$safeTag.apk")
        val tmpFile = File(updatesDir, "VGnotes-$safeTag.apk.tmp")

        // Pulizia APK vecchi rimasti in cache
        updatesDir.listFiles()?.forEach { f ->
            if (f.name != finalFile.name) runCatching { f.delete() }
        }

        val request = Request.Builder()
            .url(apkUrl)
            .header("User-Agent", "VGnotes/${currentVersion.ifBlank { "1.0" }}")
            .get()
            .build()

        try {
            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IOException(
                            l10nText(
                                it = "Download fallito (HTTP ${response.code}).",
                                en = "Download failed (HTTP ${response.code}).",
                            ),
                        ),
                    )
                }
                val finalUrl = response.request.url
                val hostOk = finalUrl.isHttps && (
                    finalUrl.host.equals("github.com", ignoreCase = true) ||
                        finalUrl.host.endsWith(".githubusercontent.com", ignoreCase = true)
                    )
                if (!hostOk) {
                    return@withContext Result.failure(
                        SecurityException(
                            l10nText(
                                it = "Host redirect non autorizzato.",
                                en = "Unauthorized redirect host.",
                            ),
                        ),
                    )
                }

                val body = response.body ?: return@withContext Result.failure(
                    IOException(l10nText(it = "Risposta vuota.", en = "Empty response.")),
                )
                val total = body.contentLength()
                var downloaded = 0L
                var lastReportedAt = 0L
                val buffer = ByteArray(32 * 1024)

                FileOutputStream(tmpFile).use { out ->
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            out.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L && (downloaded - lastReportedAt >= 65536L || downloaded >= total)) {
                                lastReportedAt = downloaded
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            } else if (total <= 0L && lastReportedAt == 0L) {
                                lastReportedAt = 1L
                                onProgress(-1f)
                            }
                        }
                    }
                    out.flush()
                }

                if (downloaded < 1024L * 1024L || !hasApkMagicHeader(tmpFile)) {
                    runCatching { tmpFile.delete() }
                    return@withContext Result.failure(
                        IOException(
                            l10nText(
                                it = "File APK scaricato non valido o incompleto.",
                                en = "Downloaded APK file is invalid or incomplete.",
                            ),
                        ),
                    )
                }

                if (finalFile.exists()) finalFile.delete()
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }
                onProgress(1f)
                Result.success(finalFile)
            }
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            if (t is kotlinx.coroutines.CancellationException) throw t
            Result.failure(t)
        }
    }

    private fun hasApkMagicHeader(file: File): Boolean {
        return runCatching {
            file.inputStream().use { inp ->
                val h = ByteArray(4)
                inp.read(h) == 4 &&
                    h[0] == 0x50.toByte() &&
                    h[1] == 0x4B.toByte() &&
                    h[2] == 0x03.toByte() &&
                    h[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    internal fun parseAndEvaluate(
        rawJson: String,
        currentVersion: String,
        includePrereleases: Boolean = true,
    ): UpdateCheckResult {
        val releases = runCatching { json.decodeFromString<List<GitHubReleaseDto>>(rawJson) }
            .getOrElse {
                return UpdateCheckResult.Error(
                    l10nText(it = "Risposta release non valida.", en = "Invalid release response."),
                )
            }

        val candidates = releases
            .filter { !it.draft && it.tagName.isNotBlank() && (includePrereleases || !it.prerelease) }
        if (candidates.isEmpty()) return UpdateCheckResult.UpToDate(latestTag = null)

        val best = candidates.maxWithOrNull { a, b -> compareVersions(a.tagName, b.tagName) }
            ?: return UpdateCheckResult.UpToDate(latestTag = null)

        if (compareVersions(best.tagName, currentVersion) <= 0) {
            return UpdateCheckResult.UpToDate(latestTag = best.tagName)
        }

        val apks = best.assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && isTrustedDownloadUrl(it.browserDownloadUrl)
        }
        val preferredApk = apks.firstOrNull { it.name.contains("arm64", ignoreCase = true) }
            ?: apks.firstOrNull()

        val safeHtmlUrl = best.htmlUrl
            .takeIf { it.startsWith("https://github.com/$REPO_OWNER/$REPO_NAME/") }
            ?: RELEASES_PAGE_URL

        return UpdateCheckResult.UpdateAvailable(
            AppReleaseInfo(
                tagName = best.tagName.trim(),
                displayName = best.name?.takeIf { it.isNotBlank() } ?: best.tagName.trim(),
                releaseNotes = best.body?.trim().orEmpty(),
                htmlUrl = safeHtmlUrl,
                apkDownloadUrl = preferredApk?.browserDownloadUrl,
                apkSizeBytes = preferredApk?.size?.takeIf { it > 0L },
                isPrerelease = best.prerelease,
                publishedAt = best.publishedAt.orEmpty(),
            ),
        )
    }

    internal fun isTrustedDownloadUrl(url: String): Boolean {
        return url.startsWith("https://github.com/$REPO_OWNER/$REPO_NAME/releases/download/") ||
            url.startsWith("https://objects.githubusercontent.com/") ||
            url.startsWith("https://release-assets.githubusercontent.com/")
    }

    /**
     * Confronto SemVer 2.0.0 tollerante a prefisso 'v'/'V' e suffissi prerelease
     * (es. 1.0.0-beta.1 < 1.0.0-beta.2 < 1.0.0-beta.10 < 1.0.0-rc.1 < 1.0.0 < 1.0.1).
     */
    fun compareVersions(v1: String, v2: String): Int {
        val a = parseVersion(v1)
        val b = parseVersion(v2)
        val maxCore = maxOf(a.core.size, b.core.size)
        for (i in 0 until maxCore) {
            val ai = a.core.getOrElse(i) { 0 }
            val bi = b.core.getOrElse(i) { 0 }
            if (ai != bi) return ai.compareTo(bi)
        }
        val aPre = a.prerelease
        val bPre = b.prerelease
        if (aPre.isEmpty() && bPre.isEmpty()) return 0
        if (aPre.isEmpty()) return 1
        if (bPre.isEmpty()) return -1

        val minPre = minOf(aPre.size, bPre.size)
        for (i in 0 until minPre) {
            val ap = aPre[i]
            val bp = bPre[i]
            val aNum = ap.toIntOrNull()
            val bNum = bp.toIntOrNull()
            val cmp = when {
                aNum != null && bNum != null -> aNum.compareTo(bNum)
                aNum != null -> -1
                bNum != null -> 1
                else -> ap.compareTo(bp, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return aPre.size.compareTo(bPre.size)
    }

    private data class ParsedVersion(val core: List<Int>, val prerelease: List<String>)

    private fun parseVersion(raw: String): ParsedVersion {
        val clean = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('+')
        val dashIdx = clean.indexOf('-')
        val corePart = if (dashIdx >= 0) clean.substring(0, dashIdx) else clean
        val prePart = if (dashIdx >= 0) clean.substring(dashIdx + 1) else ""
        val core = corePart.split('.').map { token ->
            token.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
        }
        val pre = if (prePart.isBlank()) {
            emptyList()
        } else {
            prePart.split('.', '-').filter { it.isNotBlank() }
        }
        return ParsedVersion(core = core, prerelease = pre)
    }
}
