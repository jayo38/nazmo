package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkReviewAuto
import app.naviamp.domain.provider.ForkReviewException
import app.naviamp.domain.provider.ForkReviewList
import app.naviamp.domain.provider.ForkReviewService
import app.naviamp.domain.provider.ForkReviewSong
import app.naviamp.provider.navidrome.NavidromeHttpClient
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeNativeAuthorizationHeader
import app.naviamp.provider.navidrome.urlEncode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** API «Para revisar». [token] es el nativo de Navidrome y [renew] lo renueva si ha caducado. */
internal class ForkReviewClient(
    private val http: NavidromeHttpClient,
    private val token: () -> String?,
    private val renew: suspend () -> Unit,
) : ForkReviewService {
    override suspend fun list(baseUrl: String): ForkReviewList {
        val body = call(baseUrl, "/api/canciones", post = false)
        val root = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
        val items = root?.get("canciones") as? JsonArray ?: throw ForkReviewException(0, Unreachable)
        val songs = items.mapNotNull { element ->
            val song = element as? JsonObject ?: return@mapNotNull null
            val id = song.text("id") ?: return@mapNotNull null
            val state = song.text("estado")
            ForkReviewSong(
                id = id,
                navidromeId = song.text("navidromeId"),
                title = song.text("titulo") ?: "Sin título",
                artistName = song.text("artista").orEmpty(),
                soundsLike = song.text("suenaA"),
                damaged = song.text("motivo") == "danado",
                searching = state == "buscando",
                notFound = state == "no_encontrada",
            )
        }
        return ForkReviewList(root.text("pendientes")?.toIntOrNull() ?: songs.size, songs)
    }

    override suspend fun keep(baseUrl: String, id: String) {
        call(baseUrl, "/api/canciones/${segment(id)}/guardar", post = true)
    }

    override suspend fun searchAgain(baseUrl: String, id: String) {
        call(baseUrl, "/api/canciones/${segment(id)}/rebuscar", post = true)
    }

    override suspend fun automatic(baseUrl: String): ForkReviewAuto =
        auto(call(baseUrl, "/api/automatico", post = false))

    override suspend fun setAutomatic(baseUrl: String, active: Boolean): ForkReviewAuto =
        auto(call(baseUrl, "/api/automatico/" + if (active) "encender" else "apagar", post = true))

    private fun auto(body: String): ForkReviewAuto {
        val root = runCatching { Json.parseToJsonElement(body) as JsonObject }.getOrNull()
        val active = root?.text("activo")?.toBooleanStrictOrNull() ?: throw ForkReviewException(0, Unreachable)
        return ForkReviewAuto(active, root.text("cambiosHoy")?.toIntOrNull() ?: 0, root.text("maximoDiario")?.toIntOrNull() ?: 0)
    }

    /** En una ruta el espacio es %20, no «+». */
    private fun segment(id: String): String = id.urlEncode().replace("+", "%20")

    private suspend fun call(baseUrl: String, path: String, post: Boolean, retried: Boolean = false): String {
        val current = token()?.takeIf { it.isNotBlank() }
            ?: run { tryRenew(); token()?.takeIf { it.isNotBlank() } ?: throw ForkReviewException(401, SignIn) }
        val url = base(baseUrl) + path
        val headers = mapOf(NavidromeNativeAuthorizationHeader to "Bearer $current")
        return try {
            if (post) http.postJsonResponse(url, "", headers).body else http.getResponse(url, headers).body
        } catch (error: NavidromeHttpException) {
            if (error.statusCode == 401 && !retried) {
                tryRenew()
                return call(baseUrl, path, post, retried = true)
            }
            // Con la sesión recién renovada, si sigue diciendo que no es cosa del revisor.
            throw ForkReviewException(error.statusCode,
                if (error.statusCode == 401) "El revisor no acepta tu sesión: ${message(error)}" else message(error))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            throw ForkReviewException(0, Unreachable)
        }
    }

    private suspend fun tryRenew() {
        try { renew() } catch (failure: Throwable) { if (failure is CancellationException) throw failure }
    }

    private fun message(error: NavidromeHttpException): String {
        val sent = error.responseBody?.let { body ->
            runCatching { (Json.parseToJsonElement(body) as JsonObject).text("error") }.getOrNull()
        }
        return sent ?: if (error.statusCode == 401) SignIn else Unreachable
    }

    private fun base(value: String): String {
        val clean = value.trim().trimEnd('/').removeSuffix("/api/canciones").trimEnd('/')
        return if ("://" in clean) clean else "http://$clean"
    }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private companion object {
        const val SignIn = "Edita tu servidor en Ajustes y vuelve a escribir la contraseña"
        const val Unreachable = "El revisor no responde. Prueba más tarde"
    }
}
