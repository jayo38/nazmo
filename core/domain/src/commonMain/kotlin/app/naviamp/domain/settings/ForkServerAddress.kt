package app.naviamp.domain.settings

import app.naviamp.domain.provider.ProviderIdAurral
import app.naviamp.domain.provider.ProviderIdJellyfin
import app.naviamp.domain.provider.ProviderIdNavidrome
import app.naviamp.domain.provider.ProviderIdSubsonic

/** Lo que contestó la búsqueda del servidor. [serverUrl] es la dirección completa y [providerId], su tipo. */
data class ForkFoundServer(val serverUrl: String, val providerId: String)

/**
 * La dirección tal como la escribe una persona («musica.example», «192.168.1.5», «nas:4533»): de aquí salen
 * las direcciones completas que se prueban, por orden de preferencia.
 */
class ForkServerAddress private constructor(
    /** «http» o «https» si se escribió; entonces se respeta. */
    val scheme: String?,
    val host: String,
    val port: Int?,
    private val path: String,
) {
    /** En la red de casa o en Tailscale (que ya va cifrado), http no es un problema. */
    val isHome: Boolean get() = ForkReviewAddress.isSafe("http://$host") || host.endsWith(".ts.net") || isTailscale(host)

    fun url(scheme: String, port: Int?): String = "$scheme://$host${port?.let { ":$it" }.orEmpty()}$path"

    /** La misma máquina en otro puerto, sin la ruta. */
    fun sibling(scheme: String, port: Int): String = "$scheme://$host:$port"

    fun candidates(providerId: String): List<String> {
        val all = if (port != null) {
            if (port == 80) listOf(url("http", port)) else listOf(url("https", port), url("http", port))
        } else {
            val usual = usualPorts(providerId)
            val plain = listOf(url("https", null), url("http", null))
            val http = usual.map { url("http", it) }
            val https = usual.take(1).map { url("https", it) }
            if (isHome) http.take(2) + plain + http.drop(2) + https else plain + http + https
        }
        return if (scheme == null) all else (listOf(url(scheme, port)) + all.filter { it.startsWith("$scheme://") }).distinct()
    }

    companion object {
        const val NazmoWebPort = 9180
        const val AurralPort = 3001

        private fun usualPorts(providerId: String): List<Int> = when (providerId) {
            ProviderIdJellyfin -> listOf(8096)
            ProviderIdSubsonic -> listOf(4040, 4533)
            ProviderIdAurral -> listOf(AurralPort)
            // Es el tipo que viene puesto: se busca cualquiera.
            ProviderIdNavidrome -> listOf(4533, NazmoWebPort, 4040, 8096)
            else -> emptyList()
        }

        fun parse(typed: String): ForkServerAddress? {
            val text = typed.trim()
            if (text.isEmpty() || text.any { it.isWhitespace() || it == '\\' }) return null
            val scheme = if ("://" in text) text.substringBefore("://").lowercase() else null
            if (scheme != null && scheme != "http" && scheme != "https") return null
            val rest = text.substringAfter("://").substringBefore('?').substringBefore('#')
            val authority = rest.substringBefore('/')
            if (authority.isEmpty() || '@' in authority) return null
            val portText = if (authority.startsWith("[")) authority.substringAfter(']', "").removePrefix(":")
                else authority.substringAfter(':', "")
            val host = (if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')).lowercase()
            val port = if (portText.isEmpty()) null else portText.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (host.isEmpty()) return null
            var path = rest.drop(authority.length).trimEnd('/')
            // Copiada del navegador: lo que sigue a /app (Navidrome) o /web (Jellyfin) es una página, no el servidor.
            listOf("/app", "/web").forEach { page -> if (path.endsWith(page)) path = path.removeSuffix(page) }
            return ForkServerAddress(scheme, host, port, path)
        }

        private fun isTailscale(host: String): Boolean {
            val numbers = host.split('.').map { it.toIntOrNull() ?: return false }
            return numbers.size == 4 && numbers.all { it in 0..255 } && numbers[0] == 100 && numbers[1] in 64..127
        }
    }
}
