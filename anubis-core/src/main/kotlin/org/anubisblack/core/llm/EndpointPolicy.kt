package org.anubisblack.core.llm

import java.net.URI
import java.net.URISyntaxException

/**
 * Política de endpoints del operador. El manifiesto permite tráfico http (hace falta para Ollama en
 * la LAN), así que el control vive aquí: `http://` solo hacia loopback / red privada / `.local`.
 * Cualquier host público exige `https://`, de modo que la API key nunca viaje en claro por internet.
 * Ante la duda (IP en octal/decimal, nombres raros) se rechaza: falla cerrado.
 */
object EndpointPolicy {

    sealed interface Verdict {
        data class Ok(val url: String) : Verdict
        data class Rejected(val reason: String) : Verdict
    }

    fun validate(raw: String): Verdict {
        val text = raw.trim()
        if (text.isEmpty()) return Verdict.Rejected("endpoint vacío")
        val uri = try { URI(text) } catch (_: URISyntaxException) {
            return Verdict.Rejected("URL mal formada")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return Verdict.Rejected("el esquema debe ser http:// o https://")
        val host = uri.host?.lowercase()
        if (host.isNullOrEmpty()) return Verdict.Rejected("falta el host (revisa la URL)")
        if (uri.userInfo != null) return Verdict.Rejected("no se permiten credenciales dentro de la URL")
        if (scheme == "http" && !isLocalOrPrivateHost(host)) {
            return Verdict.Rejected("http:// solo se permite en red local o loopback; usa https:// para hosts públicos")
        }
        return Verdict.Ok(text.trimEnd('/'))
    }

    internal fun isLocalOrPrivateHost(rawHost: String): Boolean {
        val host = rawHost.removePrefix("[").removeSuffix("]").lowercase()
        if (host == "localhost") return true
        val localSuffixes = listOf(".localhost", ".local", ".lan", ".internal", ".home.arpa")
        if (localSuffixes.any { host.endsWith(it) }) return true

        parseIpv4(host)?.let { o ->
            val a = o[0]
            val b = o[1]
            return a == 10 ||                       // 10.0.0.0/8 (incluye 10.0.2.2 del emulador)
                a == 127 ||                         // loopback
                (a == 172 && b in 16..31) ||        // 172.16.0.0/12
                (a == 192 && b == 168) ||           // 192.168.0.0/16
                (a == 169 && b == 254) ||           // link-local
                (a == 100 && b in 64..127)          // CGNAT / Tailscale
        }
        if (host.contains(':')) {                    // literal IPv6
            return host == "::1" || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")
        }
        return false
    }

    private fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for ((i, p) in parts.withIndex()) {
            if (p.isEmpty() || p.length > 3 || !p.all { it in '0'..'9' }) return null
            val n = p.toInt()
            if (n > 255) return null
            out[i] = n
        }
        return out
    }
}
