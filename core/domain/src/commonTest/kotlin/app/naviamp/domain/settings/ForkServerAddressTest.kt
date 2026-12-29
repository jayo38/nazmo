package app.naviamp.domain.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForkServerAddressTest {
    private fun candidates(typed: String, type: String = "navidrome") = ForkServerAddress.parse(typed)!!.candidates(type)

    @Test fun aDomainTriesHttpsWithoutPortFirst() {
        assertEquals(listOf("https://musica.example", "http://musica.example", "http://musica.example:4533"),
            candidates(" Musica.example/ ").take(3))
    }

    @Test fun aHomeAddressTriesTheUsualPortsFirst() {
        assertEquals("http://192.168.1.5:4533", candidates("192.168.1.5").first())
        assertTrue("http://192.168.1.5" in candidates("192.168.1.5"))
        assertEquals("http://nas:8096", candidates("nas", "jellyfin").first())
    }

    @Test fun aTypedPortIsTheOnlyOneTried() =
        assertEquals(listOf("https://nas:4000", "http://nas:4000"), candidates("nas:4000"))

    @Test fun aTypedSchemeIsRespected() {
        assertEquals(listOf("https://musica.example:8443/nd"), candidates("https://musica.example:8443/nd/"))
        assertTrue(candidates("http://nas").all { it.startsWith("http://") })
        assertEquals("http://nas", candidates("http://nas").first())
    }

    @Test fun aPageCopiedFromTheBrowserBecomesItsServer() {
        assertEquals("https://musica.example", candidates("https://musica.example/app/#/login").first())
        assertEquals("https://tv.example", candidates("https://tv.example/web/index.html".substringBefore("/index")).first())
    }

    @Test fun nonsenseIsRejected() =
        listOf("", "  ", "ftp://nas", "mi servidor", "usuario@nas", "nas:hola", "nas:70000")
            .forEach { assertNull(ForkServerAddress.parse(it), it) }

    @Test fun onlyHomeAndTailscaleAreSafeWithoutHttps() {
        listOf("nas", "192.168.0.2", "100.100.1.2", "pc.red.ts.net").forEach { assertTrue(ForkServerAddress.parse(it)!!.isHome, it) }
        listOf("musica.example", "8.8.8.8", "100.200.1.2").forEach { assertFalse(ForkServerAddress.parse(it)!!.isHome, it) }
    }

    @Test fun aurralTravelsInItsOwnCloudLine() {
        val parts = ForkReviewAddress.withAddress(listOf("u:revisar=x"), "https://m.example/aurral", ForkReviewAddress.AurralLine)
        val comment = "nazmo1|" + parts.joinToString("|")
        assertEquals("https://m.example/aurral", ForkReviewAddress.fromCloud(comment, ForkReviewAddress.AurralLine))
        assertTrue("u:revisar=x" in parts)
    }
}
