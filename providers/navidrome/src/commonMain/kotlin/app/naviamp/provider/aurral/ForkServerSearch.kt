package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ProviderIdAurral
import app.naviamp.domain.provider.ProviderIdJellyfin
import app.naviamp.domain.provider.ProviderIdNavidrome
import app.naviamp.domain.provider.ProviderIdSubsonic
import app.naviamp.domain.settings.ForkFoundServer
import app.naviamp.domain.settings.ForkServerAddress
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** Busca el servidor probando direcciones. Nunca lleva usuario ni contraseña: solo mira quién contesta. */
internal class ForkServerSearch(private val client: HttpClient) {
    /** Null si ninguna dirección contesta como un servidor de música. */
    suspend fun find(typed: String, providerId: String): ForkFoundServer? {
        val address = ForkServerAddress.parse(typed) ?: return null
        return first(address.candidates(providerId)) { identify(it, providerId) }
    }

    /** La dirección de Aurral en esa misma máquina: la que da Nazmo Web o la de su puerto habitual. */
    suspend fun aurralBeside(serverUrl: String): String? {
        if (serverUrl.endsWith("/navidrome")) aurralOfNazmoWeb(serverUrl.removeSuffix("/navidrome"))?.let { return it }
        val address = ForkServerAddress.parse(serverUrl) ?: return null
        val schemes = if (address.scheme == "http") listOf("http", "https") else listOf("https")
        return first(schemes.flatMap { scheme ->
            listOf(address.sibling(scheme, ForkServerAddress.NazmoWebPort), address.sibling(scheme, ForkServerAddress.AurralPort))
        }) { base -> aurralOfNazmoWeb(base) ?: base.takeIf { isAurral(it) } }
    }

    private suspend fun identify(base: String, wanted: String): ForkFoundServer? {
        val any = wanted == ProviderIdNavidrome
        if (wanted != ProviderIdJellyfin) {
            val ping = text("$base/rest/ping.view?v=1.16.1&c=Nazmo&f=json")
            if (ping != null && "subsonic-response" in ping) return ForkFoundServer(base, when {
                !any -> wanted
                NavidromeType.containsMatchIn(ping) -> ProviderIdNavidrome
                else -> ProviderIdSubsonic
            })
        }
        if (any && text("$base/settings.js")?.contains(NazmoWebMark) == true)
            return ForkFoundServer("$base/navidrome", ProviderIdNavidrome)
        if ((any || wanted == ProviderIdJellyfin) && text("$base/System/Info/Public")?.contains("\"ServerName\"") == true)
            return ForkFoundServer(base, ProviderIdJellyfin)
        // Aurral contesta por su cuenta aunque no hable Subsonic.
        if (wanted == ProviderIdAurral && isAurral(base)) return ForkFoundServer(base, wanted)
        return null
    }

    private suspend fun aurralOfNazmoWeb(base: String): String? =
        "$base/aurral".takeIf { text("$base/settings.js")?.let { NazmoWebMark in it && AurralOn.containsMatchIn(it) } == true }

    private suspend fun isAurral(base: String): Boolean =
        text("$base/api/health/bootstrap")?.let { AurralApi.containsMatchIn(it) } == true

    private suspend fun text(url: String): String? = try {
        client.get(url).bodyAsText().take(200_000)
    } catch (cancelled: CancellationException) {
        // El tiempo agotado de la propia petición también llega así: solo se propaga si cancelan la búsqueda.
        kotlinx.coroutines.currentCoroutineContext().let { if (it[kotlinx.coroutines.Job]?.isActive == false) throw cancelled }
        null
    } catch (_: Exception) {
        null
    }

    /** Prueba varias a la vez, pero gana la primera por orden. De cinco en cinco: es el tope por máquina de Android. */
    private suspend fun <T : Any> first(addresses: List<String>, check: suspend (String) -> T?): T? {
        addresses.distinct().chunked(5).forEach { group ->
            val found = coroutineScope {
                val attempts = group.map { address -> async { withTimeoutOrNull(WaitMillis) { check(address) } } }
                var winner: T? = null
                for (attempt in attempts) {
                    winner = attempt.await()
                    if (winner != null) break
                }
                coroutineContext.cancelChildren()
                winner
            }
            if (found != null) return found
        }
        return null
    }

    private companion object {
        const val WaitMillis = 5_000L
        const val NazmoWebMark = "NAZMO_SERVIDOR = true"
        val AurralOn = Regex("""window\.AURRAL\s*=\s*"true"""")
        val NavidromeType = Regex(""""type"\s*:\s*"navidrome"""", RegexOption.IGNORE_CASE)
        val AurralApi = Regex(""""api"\s*:\s*\{[^}]*"version"\s*:\s*\d""")
    }
}
