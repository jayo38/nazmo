package app.naviamp.provider.aurral

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ForkServerSearchTest {
    private val asked = mutableListOf<String>()
    private val navidrome = """{"subsonic-response":{"status":"failed","type":"navidrome"}}"""
    private val web = "window.NAZMO_SERVIDOR = true;\nwindow.AURRAL = \"true\";"

    private fun search(vararg answers: Pair<String, String>) = ForkServerSearch(HttpClient(MockEngine { request ->
        val url = request.url.toString().substringBefore('?')
        asked += request.url.toString()
        answers.firstOrNull { it.first == url }?.let { respond(it.second) } ?: respond("<html></html>", HttpStatusCode.OK)
    }))

    @Test fun findsNavidromeWithoutPortOrScheme() = runTest {
        val found = search("http://192.168.1.5:4533/rest/ping.view" to navidrome).find("192.168.1.5", "navidrome")
        assertEquals("http://192.168.1.5:4533", found?.serverUrl)
        assertEquals("navidrome", found?.providerId)
        assertTrue(asked.none { "u=" in it || "p=" in it }, "La búsqueda no lleva usuario ni contraseña")
    }

    @Test fun prefersHttpsWhenBothAnswer() = runTest {
        val found = search("https://m.example/rest/ping.view" to navidrome, "http://m.example/rest/ping.view" to navidrome)
            .find("m.example", "navidrome")
        assertEquals("https://m.example", found?.serverUrl)
    }

    @Test fun recognisesOtherServersByThemselves() = runTest {
        assertEquals("subsonic", search("https://m.example/rest/ping.view" to """{"subsonic-response":{"type":"gonic"}}""")
            .find("m.example", "navidrome")?.providerId)
        assertEquals("jellyfin", search("https://m.example/System/Info/Public" to """{"ServerName":"casa"}""")
            .find("m.example", "navidrome")?.providerId)
    }

    @Test fun theNazmoWebAddressLeadsToItsMusicAndItsAurral() = runTest {
        val search = search("https://m.example/settings.js" to web)
        assertEquals("https://m.example/navidrome", search.find("m.example", "navidrome")?.serverUrl)
        assertEquals("https://m.example/aurral", search.aurralBeside("https://m.example/navidrome"))
    }

    @Test fun findsAurralOnTheSameMachine() = runTest {
        val search = search("http://nas:3001/api/health/bootstrap" to """{"api":{"version":2}}""")
        assertEquals("http://nas:3001", search.aurralBeside("http://nas:4533"))
        assertTrue(asked.all { "//nas" in it })
    }

    @Test fun anUnknownPageIsNotAServer() = runTest { assertNull(search().find("m.example", "navidrome")) }
}
