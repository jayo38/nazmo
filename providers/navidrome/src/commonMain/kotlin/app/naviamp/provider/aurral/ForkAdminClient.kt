package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkAccount
import app.naviamp.domain.provider.ForkAccountList
import app.naviamp.domain.provider.ForkAccountRules
import app.naviamp.domain.provider.ForkAdminException
import app.naviamp.domain.provider.ForkAdminService
import app.naviamp.domain.provider.ForkAdminStep
import app.naviamp.domain.provider.ForkWebState
import app.naviamp.domain.provider.ForkAurralLoginBlocked
import app.naviamp.domain.settings.ForkReviewAddress
import app.naviamp.domain.settings.ForkWebDefaults
import app.naviamp.provider.navidrome.NavidromeHttpClient
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeNativeAuthorizationHeader
import app.naviamp.provider.navidrome.createDefaultNavidromeHttpClient
import app.naviamp.provider.navidrome.urlEncode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.add

/**
 * Cuentas en Navidrome y Aurral a la vez, y la propia Nazmo Web. [token] es la sesión nativa de Navidrome.
 * Las contraseñas solo pasan por aquí: ni se guardan ni salen en los mensajes de error.
 */
internal class ForkAdminClient(
    private val http: NavidromeHttpClient,
    private val navidrome: String,
    private val ownName: String,
    private val token: () -> String?,
    private val renew: suspend () -> Unit,
    private val aurral: AurralDiscoveryClient?,
    private val aurralUrl: String?,
    private val comment: suspend () -> String?,
    /** Si esta contraseña es la que se usa ahora en Navidrome; null si no se puede saber. */
    private val isOwnPassword: (String) -> Boolean? = { null },
    private val listenBrainz: () -> NavidromeHttpClient = { createDefaultNavidromeHttpClient(app.naviamp.domain.source.ConnectionTlsSettings()) },
) : ForkAdminService {
    private var matched = false
    private class NavidromeUser(val id: String, val name: String, val admin: Boolean, val raw: JsonObject)
    private class AurralUser(val id: String, val name: String, val admin: Boolean, val listenBrainz: String?)

    override val aurralPage: String? get() = aurralUrl?.trimEnd('/')?.takeUnless { it.endsWith("/aurral") }

    override suspend fun accounts(): ForkAccountList {
        val mine = plain("Navidrome") { navidromeUsers() }
        var problem: String? = null
        val theirs = try {
            if (aurral == null) emptyList() else plain("Aurral") { aurralUsers() }
        } catch (error: ForkAdminException) {
            problem = error.message
            emptyList()
        }
        val names = (mine.map { it.name } + theirs.map { it.name }).distinctBy { it.lowercase() }
        return ForkAccountList(names.map { name ->
            val a = mine.firstOrNull { it.name.equals(name, true) }
            val b = theirs.firstOrNull { it.name.equals(name, true) }
            ForkAccount(name, a != null, b != null, a?.admin == true || b?.admin == true, b?.listenBrainz,
                passwordsDiffer = !matched && a != null && b != null && name.equals(ownName, true) &&
                    aurral?.forkPasswordOf(ownName)?.let(isOwnPassword) == false)
        }.sortedWith(compareByDescending<ForkAccount> { it.admin }.thenBy { it.name.lowercase() }), aurral != null, problem)
    }

    override suspend fun create(name: String, password: String, listenBrainzToken: String): List<ForkAdminStep> {
        check(ForkAccountRules.nameProblem(name) ?: ForkAccountRules.passwordProblem(password))
        val clean = listenBrainzToken.trim()
        if (clean.isNotEmpty() && listenBrainzUser(clean) == null) throw ForkAdminException("Ese token de ListenBrainz no vale. Cópialo entero")
        val (mine, theirs) = both(name)
        if (mine != null || theirs != null) throw ForkAdminException("«$name» ya existe. Búscala en la lista de cuentas")
        return save(name, password, mine, theirs) + firstDay(name, password, clean)
    }

    override suspend fun setPassword(name: String, password: String): List<ForkAdminStep> {
        check(ForkAccountRules.passwordProblem(password))
        val (mine, theirs) = both(name)
        refuseAdmin(name, mine, theirs)
        return save(name, password, mine, theirs)
    }

    override suspend fun delete(name: String): List<ForkAdminStep> {
        val (mine, theirs) = both(name)
        refuseAdmin(name, mine, theirs)
        return listOfNotNull(
            mine?.let { step("Navidrome") { native("DELETE", "/api/user/${segment(it.id)}") } },
            theirs?.let { step("Aurral") { aurral!!.forkAdminCall("DELETE", "/api/users/${segment(it.id)}") } },
        )
    }

    override suspend fun listenBrainzUser(token: String): String? {
        val clean = token.trim()
        if (clean.isEmpty() || clean.any { it.isWhitespace() || it.code !in 33..126 }) return null
        val body = try {
            listenBrainz().get("https://api.listenbrainz.org/1/validate-token", mapOf("Authorization" to "Token $clean"))
        } catch (error: CancellationException) {
            throw error
        } catch (error: NavidromeHttpException) {
            if (error.statusCode in 400..401) return null
            throw ForkAdminException("ListenBrainz no contesta ahora. Prueba dentro de un rato")
        } catch (_: Throwable) {
            throw ForkAdminException("ListenBrainz no contesta ahora. Prueba dentro de un rato")
        }
        val reply = parse(body) as? JsonObject ?: return null
        return if (reply.text("valid") == "true") reply.text("user_name") else null
    }

    override suspend fun matchOwnPassword(navidromePassword: String, aurralPassword: String) {
        val companion = aurral ?: throw ForkAdminException("Conecta antes Aurral")
        check(ForkAccountRules.passwordProblem(aurralPassword))
        val me = plain("Navidrome") { navidromeUsers() }.firstOrNull { it.name.equals(ownName, true) }
            ?: throw ForkAdminException("No encuentro tu cuenta en Navidrome")
        // Primero se comprueba que de verdad entra en Aurral: así no se guarda una errata.
        try {
            companion.forkAs(ownName, aurralPassword)
        } catch (error: CancellationException) {
            throw error
        } catch (error: NavidromeHttpException) {
            throw ForkAdminException(if (error.statusCode in 400..403) "Esa no es tu contraseña de Aurral. No se ha cambiado nada" else explain("Aurral", error))
        } catch (_: Throwable) {
            throw ForkAdminException("Aurral no contesta. No se ha cambiado nada")
        }
        try {
            native("PUT", "/api/user/${segment(me.id)}", withPassword(me.raw, aurralPassword, navidromePassword))
            matched = true
        } catch (error: CancellationException) {
            throw error
        } catch (error: NavidromeHttpException) {
            throw ForkAdminException(if (error.statusCode in 400..422) "La contraseña de Navidrome no es esa. No se ha cambiado nada" else explain("Navidrome", error))
        } catch (error: ForkAdminException) {
            throw error
        } catch (_: Throwable) {
            throw ForkAdminException("Navidrome no contesta. No sé si ha llegado a cambiarla")
        }
    }

    override suspend fun webState(): ForkWebState {
        val reply = parse(web("GET", "/api/estado")) as? JsonObject
        val version = reply?.text("version") ?: throw ForkAdminException(OldWeb)
        return ForkWebState(version, reply.text("ultima"), reply.text("aurral"),
            reply.text("trabajando") == "true", reply.text("error"))
    }

    override suspend fun updateWeb() { web("POST", "/api/actualizar") }
    override suspend fun restartWeb() { web("POST", "/api/reiniciar") }

    // ---------- cuentas ----------
    private suspend fun both(name: String): Pair<NavidromeUser?, AurralUser?> =
        plain("Navidrome") { navidromeUsers() }.firstOrNull { it.name.equals(name, true) } to
            (if (aurral == null) null else plain("Aurral") { aurralUsers() }.firstOrNull { it.name.equals(name, true) })

    private fun refuseAdmin(name: String, mine: NavidromeUser?, theirs: AurralUser?) {
        if (mine == null && theirs == null) throw ForkAdminException("«$name» ya no existe")
        if (mine?.admin == true || theirs?.admin == true || name.equals(ownName, true))
            throw ForkAdminException("Las cuentas de administrador no se tocan desde aquí")
    }

    private suspend fun save(name: String, password: String, mine: NavidromeUser?, theirs: AurralUser?): List<ForkAdminStep> = listOfNotNull(
        step("Navidrome") {
            if (mine == null) native("POST", "/api/user", buildJsonObject {
                put("userName", name); put("name", name); put("email", ""); put("isAdmin", false); put("password", password)
            }.toString())
            else native("PUT", "/api/user/${segment(mine.id)}", withPassword(mine.raw, password))
        },
        if (aurral == null) null else step("Aurral") {
            if (theirs == null) aurral.forkAdminCall("POST", "/api/users", buildJsonObject {
                put("username", name); put("password", password); put("role", "user")
                // Desde hace poco las listas que se renuevan solas tienen su propio permiso; antes iba con el de listas.
                putJsonObject("permissions") { put("accessPlaylists", true); put("accessFlows", true) }
            }.toString())
            else aurral.forkAdminCall("PATCH", "/api/users/${segment(theirs.id)}", buildJsonObject { put("password", password) }.toString())
        },
    )

    /** Con la cuenta recién hecha: ListenBrainz en los dos sitios y su lista semanal. */
    private suspend fun firstDay(name: String, password: String, listenBrainzToken: String): List<ForkAdminStep> = buildList {
        val link = buildJsonObject { put("token", listenBrainzToken) }.toString()
        if (listenBrainzToken.isNotEmpty()) add(step("ListenBrainz en Navidrome") {
            val reply = parse(http.postJson("$navidrome/auth/login", buildJsonObject {
                put("username", name); put("password", password)
            }.toString())) as? JsonObject
            val session = reply?.text("token") ?: error("Sin sesión")
            http.putJson("$navidrome/api/listenbrainz/link", link, mapOf(NavidromeNativeAuthorizationHeader to "Bearer $session"))
        })
        val companion = aurral ?: return@buildList
        var session: (suspend (String, String, String) -> String)? = null
        suspend fun mine() = session ?: companion.forkAs(name, password).also { session = it }
        if (listenBrainzToken.isNotEmpty()) add(step("ListenBrainz en Aurral") { mine()("PUT", "/api/scrobbling/listenbrainz/link", link) })
        add(step("Lista semanal") {
            val reply = parse(mine()("POST", "/api/playlists/flows", buildJsonObject {
                put("name", "Discover Weekly"); put("size", 50); put("deepDive", false)
                putJsonObject("mix") { put("discover", 100) }
                putJsonArray("scheduleDays") { add(5) }
                put("scheduleTime", "00:00")
            }.toString())) as? JsonObject
            val id = (reply?.get("flow") as? JsonObject)?.text("id") ?: error("Sin lista")
            mine()("PUT", "/api/playlists/flows/${segment(id)}/enabled", """{"enabled":true}""")
        })
    }

    private fun withPassword(user: JsonObject, password: String, current: String? = null): String =
        JsonObject(user + buildMap {
            put("password", JsonPrimitive(password))
            if (current != null) put("currentPassword", JsonPrimitive(current))
        }).toString()

    private suspend fun navidromeUsers(): List<NavidromeUser> =
        (parse(native("GET", "/api/user?_start=0&_end=500")) as? JsonArray ?: error("Sin cuentas")).mapNotNull { row ->
            val user = row as? JsonObject ?: return@mapNotNull null
            NavidromeUser(user.text("id") ?: return@mapNotNull null, user.text("userName") ?: return@mapNotNull null,
                user.text("isAdmin") == "true", user)
        }

    private suspend fun aurralUsers(): List<AurralUser> =
        (parse(aurral!!.forkAdminCall("GET", "/api/users")) as? JsonArray ?: error("Sin cuentas")).mapNotNull { row ->
            val user = row as? JsonObject ?: return@mapNotNull null
            AurralUser(user.text("id") ?: return@mapNotNull null, user.text("username") ?: return@mapNotNull null,
                user.text("role") == "admin", (user["listenHistory"] as? JsonObject)?.text("listenbrainz"))
        }

    // ---------- llamadas ----------
    private suspend fun native(method: String, path: String, body: String = "") = withSession(method, navidrome + path, body)

    private suspend fun web(method: String, path: String): String {
        val note = if (ForkWebDefaults.fixedServer) null else try { comment() } catch (error: CancellationException) { throw error } catch (_: Exception) { null }
        val base = ForkWebDefaults.serverUrl.takeIf { it.isNotEmpty() }?.removeSuffix("/navidrome")
            ?: ForkAccountRules.webAddress(aurralUrl, ForkReviewAddress.fromCloud(note), ForkReviewAddress.fromCloud(note, ForkReviewAddress.AurralLine))
            ?: navidrome.takeIf { it.endsWith("/navidrome") }?.removeSuffix("/navidrome")
            ?: throw ForkAdminException("No sé la dirección de Nazmo Web. Entra una vez en ella como administrador")
        if (!ForkWebDefaults.fixedServer && !ForkReviewAddress.isSafe(base)) throw ForkAdminException("Nazmo Web tiene que abrirse con https o desde casa")
        return try {
            withSession(method, "$base/ayudante$path", "")
        } catch (error: NavidromeHttpException) {
            throw ForkAdminException(when (error.statusCode) {
                401 -> "Tu sesión ha caducado. Vuelve a entrar en tu servidor"
                403 -> "Solo para administradores"
                404, 405 -> OldWeb
                else -> sent(error) ?: "Nazmo Web no contesta (${error.statusCode})"
            })
        } catch (error: CancellationException) {
            throw error
        } catch (error: ForkAdminException) {
            throw error
        } catch (_: Throwable) {
            throw ForkAdminException("Nazmo Web no contesta")
        }
    }

    private suspend fun withSession(method: String, url: String, body: String, retried: Boolean = false): String {
        val current = token()?.takeIf { it.isNotBlank() } ?: run {
            quietRenew()
            token()?.takeIf { it.isNotBlank() } ?: throw ForkAdminException("Tu sesión ha caducado. Vuelve a entrar en tu servidor")
        }
        val headers = mapOf(NavidromeNativeAuthorizationHeader to "Bearer $current")
        return try {
            when (method) {
                "POST" -> http.postJson(url, body, headers)
                "PUT" -> http.putJson(url, body, headers)
                "DELETE" -> http.deleteJson(url, headers)
                else -> http.get(url, headers)
            }
        } catch (error: NavidromeHttpException) {
            if (error.statusCode != 401 || retried) throw error
            quietRenew()
            withSession(method, url, body, retried = true)
        }
    }

    private suspend fun quietRenew() {
        try { renew() } catch (failure: Throwable) { if (failure is CancellationException) throw failure }
    }

    private suspend fun step(name: String, work: suspend () -> Unit): ForkAdminStep = try {
        work()
        ForkAdminStep(name, true)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        ForkAdminStep(name, false, explain(name, error))
    }

    private suspend fun <T> plain(name: String, work: suspend () -> T): T = try {
        work()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        throw ForkAdminException(explain(name, error))
    }

    private fun explain(name: String, error: Throwable): String = when {
        error is ForkAdminException -> error.message.orEmpty()
        error is ForkAurralLoginBlocked -> "Aurral pide esperar unos minutos"
        error !is NavidromeHttpException -> "$name no contesta"
        error.statusCode == 401 -> "$name no acepta tu sesión. Vuelve a entrar"
        error.statusCode == 403 -> "Tu cuenta no es administradora en $name"
        error.statusCode == 429 -> "$name pide esperar unos minutos"
        else -> "$name ha dado el error ${error.statusCode}" + sent(error)?.let { ": $it" }.orEmpty()
    }

    private fun sent(error: NavidromeHttpException): String? =
        error.responseBody?.let { (parse(it) as? JsonObject)?.text("error") }?.take(160)

    private fun check(problem: String?) { if (problem != null) throw ForkAdminException(problem) }
    private fun parse(body: String): JsonElement? = runCatching { Json.parseToJsonElement(body) }.getOrNull()
    private fun segment(id: String): String = id.urlEncode().replace("+", "%20")
    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private companion object {
        const val OldWeb = "Nazmo Web es de antes de la v75. Actualízala una vez desde CasaOS y desde entonces se hará desde aquí"
    }
}
