package com.notebelle.core.data.update

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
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
 * Controllo aggiornamenti privacy-first tramite GitHub Releases API pubblica.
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
                    403, 429 -> UpdateCheckResult.Error("Limite richieste GitHub raggiunto. Riprova più tardi.")
                    else -> UpdateCheckResult.Error("Impossibile verificare aggiornamenti (HTTP ${response.code}).")
                }
            }
        } catch (_: IOException) {
            UpdateCheckResult.Error("Connessione assente o non raggiungibile.")
        } catch (t: Throwable) {
            UpdateCheckResult.Error(t.message?.take(120) ?: "Errore controllo aggiornamenti.")
        }
    }

    internal fun parseAndEvaluate(
        rawJson: String,
        currentVersion: String,
        includePrereleases: Boolean = true,
    ): UpdateCheckResult {
        val releases = runCatching { json.decodeFromString<List<GitHubReleaseDto>>(rawJson) }
            .getOrElse { return UpdateCheckResult.Error("Risposta release non valida.") }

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
            url.startsWith("https://objects.githubusercontent.com/")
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
        // Nessuna prerelease > con prerelease (es. 1.0.0 > 1.0.0-beta.1)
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
                aNum != null -> -1 // SemVer: numerico ha precedenza minore di alfanumerico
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
