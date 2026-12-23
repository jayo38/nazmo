package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkReviewException
import app.naviamp.provider.navidrome.NavidromeHttpClient
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeHttpResponse
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ForkReviewSessionTest {
    private var token: String? = null
    private var renewals = 0
    private val accepted = "Bearer new"

    private val http = object : NavidromeHttpClient {
        override suspend fun get(url: String): String = error("unused")
        override suspend fun getResponse(url: String, headers: Map<String, String>): NavidromeHttpResponse {
            if (headers.values.single() != accepted) throw NavidromeHttpException(401)
            return NavidromeHttpResponse("""{"pendientes":0,"canciones":[]}""", emptyMap())
        }
    }

    private fun client(renewTo: String?) = ForkReviewClient(http, { token }, {
        renewals++
        token = renewTo
    })

    @Test fun missingSessionIsRenewedBeforeAsking() = runBlocking {
        assertEquals(0, client("new").list("http://casaos").pending)
        assertEquals(1, renewals)
    }

    @Test fun expiredSessionIsRenewedAndRetried() = runBlocking {
        token = "old"
        assertEquals(0, client("new").list("http://casaos").pending)
        assertEquals(1, renewals)
    }

    @Test fun aReviewerThatRejectsAFreshSessionSaysSo() = runBlocking {
        token = "old"
        val error = assertFailsWith<ForkReviewException> { client("other").list("http://casaos") }
        assertTrue(error.message.orEmpty().startsWith("El revisor no acepta tu sesión"))
    }
}
