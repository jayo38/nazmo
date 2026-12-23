package app.naviamp.domain.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ForkReviewAddressTest {
    @Test fun savingDataKeepsTheReviewLineAndUnknownOnes() {
        val line = "u:revisar=https%3A%2F%2Fmusica.example%2Frevisar"
        ForkCloud.merge("nazmo1|s:a=1|$line|zz:algo=2")
        val saved = ForkCloud.encode().split('|')
        assertTrue(line in saved)
        assertTrue("zz:algo=2" in saved)
        assertEquals(1, saved.count { it == line })
        assertEquals("https://musica.example/revisar", ForkReviewAddress.fromCloud(ForkCloud.encode()))
        ForkCloud.merge(null)
        assertFalse(line in ForkCloud.encode())
    }

    @Test fun onlyHttpsOrHomeAddresses() {
        listOf("https://musica.example/revisar", "http://192.168.1.20:8095", "10.0.0.2:80", "http://172.20.0.3",
            "http://casaos.local:9000", "http://casaos").forEach { assertTrue(ForkReviewAddress.isSafe(it), it) }
        listOf("http://musica.example", "musica.example", "http://8.8.8.8", "http://172.32.0.1", "ftp://casaos",
            "http://192.168.1.1@evil.example", "https://a@evil.example", "http://2130706433", "")
            .forEach { assertFalse(ForkReviewAddress.isSafe(it), it) }
    }
}
