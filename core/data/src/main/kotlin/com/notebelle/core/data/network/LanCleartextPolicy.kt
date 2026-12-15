package com.notebelle.core.data.network

import com.notebelle.core.model.l10nText
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale
import okhttp3.Interceptor

/**
 * Policy di sicurezza di rete per VGnotes:
 * - HTTPS è sempre consentito verso qualsiasi host.
 * - HTTP in chiaro (`http://`) è consentito SOLO verso indirizzi locali / rete privata
 *   (localhost, RFC1918 LAN 10.x / 172.16-31.x / 192.168.x, link-local, Tailscale CGNAT 100.64/10, IPv6 ULA)
 *   per supportare server self-hosted locali (Ollama, LM Studio, NAS WebDAV) senza esporre
 *   credenziali o note in chiaro su Internet pubblico.
 */
object LanCleartextPolicy {

    val CLEARTEXT_PUBLIC_BLOCKED_MSG: String
        get() = l10nText(
            it = "Per sicurezza, HTTP non cifrato è consentito solo sulla rete locale (LAN/localhost). Usa https:// per server su internet.",
            en = "For security, unencrypted HTTP is only allowed on the local network (LAN/localhost). Use https:// for internet servers.",
        )

    fun isCleartextHttpUrl(url: String): Boolean =
        url.trim().lowercase(Locale.US).startsWith("http://")

    fun isPrivateOrLoopbackAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress) {
            return true
        }
        val bytes = addr.address
        if (addr is Inet4Address && bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // 10.0.0.0/8
            if (b0 == 10) return true
            // 172.16.0.0/12
            if (b0 == 172 && b1 in 16..31) return true
            // 192.168.0.0/16
            if (b0 == 192 && b1 == 168) return true
            // 127.0.0.0/8
            if (b0 == 127) return true
            // 169.254.0.0/16 link-local
            if (b0 == 169 && b1 == 254) return true
            // 100.64.0.0/10 CGNAT / Tailscale VPN
            if (b0 == 100 && b1 in 64..127) return true
        } else if (addr is Inet6Address && bytes.size == 16) {
            // fc00::/7 Unique Local Address (ULA)
            if ((bytes[0].toInt() and 0xFE) == 0xFC) return true
        }
        return false
    }

    /**
     * Valida che l'URL usi HTTPS oppure punti esclusivamente ad indirizzi privati/LAN.
     * Lancia [IOException] se l'URL è HTTP verso un indirizzo pubblico o uno schema non valido.
     */
    fun requireHttpsOrPrivateLan(url: String) {
        val uri = runCatching { URI(url.trim()) }.getOrNull()
            ?: throw IOException(l10nText("URL non valido: $url", "Invalid URL: $url"))
        val scheme = uri.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme == "https") return
        if (scheme != "http") {
            throw IOException(
                l10nText(
                    "Schema URL non supportato ($scheme): usa https://",
                    "Unsupported URL scheme ($scheme): use https://",
                ),
            )
        }
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty()) {
            throw IOException(l10nText("Host mancante nell'URL.", "Missing host in URL."))
        }
        val resolved = runCatching { InetAddress.getAllByName(host).toList() }.getOrNull()
        if (resolved.isNullOrEmpty()) {
            // Host non risolvibile: consenti solo se palesemente locale (es. localhost / .local)
            val lower = host.lowercase(Locale.US).trimEnd('.')
            if (lower == "localhost" || lower.endsWith(".local") || lower.endsWith(".lan")) return
            throw IOException(CLEARTEXT_PUBLIC_BLOCKED_MSG)
        }
        if (!resolved.all { isPrivateOrLoopbackAddress(it) }) {
            throw IOException(CLEARTEXT_PUBLIC_BLOCKED_MSG)
        }
    }

    fun okHttpInterceptor(): Interceptor = Interceptor { chain ->
        val req = chain.request()
        requireHttpsOrPrivateLan(req.url.toString())
        chain.proceed(req)
    }
}
