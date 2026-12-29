package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkAccountRules
import app.naviamp.domain.provider.ForkAdminException
import app.naviamp.provider.navidrome.NavidromeConnection
import app.naviamp.provider.navidrome.NavidromeHttpClient
import app.naviamp.provider.navidrome.NavidromeHttpException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForkAdminClientTest {
    private val calls = mutableListOf<String>()
    private val bodies = mutableMapOf<String, String>()
    private var failing: Pair<String, Int>? = null

    private val http = object : NavidromeHttpClient {
        fun reply(method: String, url: String, body: String, headers: Map<String, String>): String {
            val call = "$method ${url.substringBefore('?').removePrefix("http://")}"
            calls += call
            bodies[call] = body
            failing?.let { (match, code) -> if (match == call) throw NavidromeHttpException(code) }
            return when {
                url.startsWith("http://nd/api/user?") -> """[{"id":"1","userName":"admin","isAdmin":true,"email":"a"},{"id":"2","userName":"Andrea","isAdmin":false}]"""
                url == "http://nd/auth/login" -> """{"token":"nuevo"}"""
                url == "http://au/api/users" && method == "GET" ->
                    """[{"id":1,"username":"admin","role":"admin"},{"id":2,"username":"andrea","role":"user","listenHistory":{"listenbrainz":"andreaLB"}},{"id":3,"username":"suelto","role":"user"}]"""
                url == "http://au/api/auth/login" -> if ("mala-clave" in body) throw NavidromeHttpException(401) else """{"token":"t","expiresAt":9999999999999}"""
                url == "http://au/api/playlists/flows" -> """{"success":true,"flow":{"id":"lista"}}"""
                url.startsWith("https://api.listenbrainz.org") ->
                    if (headers["Authorization"] == "Token bueno") """{"valid":true,"user_name":"marcosLB"}""" else """{"valid":false}"""
                url == "https://web/ayudante/api/estado" -> """{"version":"2.60","ultima":"2.61","aurral":null,"trabajando":false,"error":null}"""
                else -> "{}"
            }
        }
        override suspend fun get(url: String) = reply("GET", url, "", emptyMap())
        override suspend fun get(url: String, headers: Map<String, String>) = reply("GET", url, "", headers)
        override suspend fun postJson(url: String, body: String, headers: Map<String, String>) = reply("POST", url, body, headers)
        override suspend fun putJson(url: String, body: String, headers: Map<String, String>) = reply("PUT", url, body, headers)
        override suspend fun patchJson(url: String, body: String, headers: Map<String, String>) = reply("PATCH", url, body, headers)
        override suspend fun deleteJson(url: String, headers: Map<String, String>) = reply("DELETE", url, "", headers)
    }

    private fun client(aurral: Boolean = true, comment: String? = null, own: String? = null) = ForkAdminClient(http, "http://nd", "admin", { "sesion" }, {},
        if (aurral) AurralDiscoveryClient(NavidromeConnection(providerId = "aurral", baseUrl = "http://au", username = "admin",
            password = "clave-aurral", token = "", salt = ""), http) else null,
        "http://au", { comment }, { value -> own?.let { it == value } }, { http })

    private fun writes() = calls.filter { !it.startsWith("GET") && "auth/login" !in it }

    @Test fun accountsOfBothPlacesAreJoined() = runBlocking {
        val list = client().accounts().accounts
        assertEquals(listOf("admin", "Andrea", "suelto"), list.map { it.name })
        assertTrue(list[1].inNavidrome && list[1].inAurral && !list[1].admin)
        assertEquals("andreaLB", list[1].listenBrainz)
        assertTrue(!list[2].inNavidrome)
    }

    @Test fun aNewAccountIsMadeEverywhereWithItsWeeklyList() = runBlocking {
        val steps = client().create("Marcos", "clave-larga", "bueno")
        assertTrue(steps.all { it.ok }, steps.toString())
        assertEquals(listOf("Navidrome", "Aurral", "ListenBrainz en Navidrome", "ListenBrainz en Aurral", "Lista semanal"), steps.map { it.name })
        assertEquals(listOf("POST nd/api/user", "POST au/api/users", "PUT nd/api/listenbrainz/link", "PUT au/api/scrobbling/listenbrainz/link",
            "POST au/api/playlists/flows", "PUT au/api/playlists/flows/lista/enabled"), writes())
        assertTrue("\"isAdmin\":false" in bodies.getValue("POST nd/api/user"))
        assertTrue("\"role\":\"user\"" in bodies.getValue("POST au/api/users"))
    }

    @Test fun nothingIsTouchedWhenTheDataIsWrong() = runBlocking {
        assertFailsWith<ForkAdminException> { client().create("Marcos", "corta", "") }
        assertFailsWith<ForkAdminException> { client().create("con espacio", "clave-larga", "") }
        assertFailsWith<ForkAdminException> { client().create("Marcos", "clave-larga", "malo") }
        assertFailsWith<ForkAdminException> { client().create("ANDREA", "clave-larga", "") }
        assertEquals(emptyList(), writes())
    }

    @Test fun administratorsAreNeverTouched() = runBlocking {
        assertFailsWith<ForkAdminException> { client().delete("admin") }
        assertFailsWith<ForkAdminException> { client().setPassword("Admin", "clave-larga") }
        assertEquals(emptyList(), writes())
    }

    @Test fun changingThePasswordCreatesTheMissingHalf() = runBlocking {
        assertTrue(client().setPassword("suelto", "clave-larga").all { it.ok })
        assertEquals(listOf("POST nd/api/user", "PATCH au/api/users/3"), writes())
    }

    @Test fun aHalfFailureSaysWhichHalf() = runBlocking {
        failing = "DELETE au/api/users/2" to 500
        val steps = client().delete("Andrea")
        assertEquals(listOf("Navidrome" to true, "Aurral" to false), steps.map { it.name to it.ok })
    }

    @Test fun ownPasswordIsCheckedInAurralBeforeChangingNavidrome() = runBlocking {
        assertFailsWith<ForkAdminException> { client().matchOwnPassword("vieja", "mala-clave") }
        assertEquals(emptyList(), writes())
        client().matchOwnPassword("vieja", "clave-buena")
        assertEquals(listOf("PUT nd/api/user/1"), writes())
        val body = bodies.getValue("PUT nd/api/user/1")
        assertTrue("\"currentPassword\":\"vieja\"" in body && "\"isAdmin\":true" in body && "\"password\":\"clave-buena\"" in body)
    }

    @Test fun theOwnAccountWarnsOnlyWhileThePasswordsDiffer() = runBlocking {
        suspend fun ForkAdminClient.warned() = accounts().accounts.filter { it.passwordsDiffer }.map { it.name }
        assertEquals(emptyList(), client().warned())
        assertEquals(emptyList(), client(own = "clave-aurral").warned())
        val different = client(own = "vieja")
        assertEquals(listOf("admin"), different.warned())
        different.matchOwnPassword("vieja", "clave-buena")
        assertEquals(emptyList(), different.warned())
    }

    @Test fun withoutAurralOnlyNavidromeIsUsed() = runBlocking {
        assertTrue(client(aurral = false).create("Marcos", "clave-larga", "").all { it.ok })
        assertEquals(listOf("POST nd/api/user"), writes())
    }

    @Test fun theWebIsFoundThroughTheSavedReviewer() = runBlocking {
        assertTrue(client(comment = "nazmo1|u:revisar=https%3A%2F%2Fweb%2Frevisar").webState().outdated)
        assertFailsWith<ForkAdminException> { client().webState() }
        assertEquals("https://web", ForkAccountRules.webAddress(null, "https://otra", "https://web/aurral/"))
        assertNull(ForkAccountRules.webAddress("https://otra"))
    }
}
