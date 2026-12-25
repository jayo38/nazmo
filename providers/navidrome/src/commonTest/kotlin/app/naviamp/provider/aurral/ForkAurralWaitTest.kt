package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkAurralWait
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.provider.navidrome.NavidromeConnection
import app.naviamp.provider.navidrome.NavidromeHttpClient
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeRateLimitException
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ForkAurralWaitTest {
    private var logins = 0
    private var now = 1_000_000L

    private fun client(failure: () -> Exception) = AurralDiscoveryClient(
        NavidromeConnection(baseUrl = "https://aurral.example", username = "u", password = "p", token = "", salt = ""),
        object : NavidromeHttpClient {
            override suspend fun get(url: String): String = get(url, emptyMap())
            override suspend fun get(url: String, headers: Map<String, String>) = """{"api":{"version":2}}"""
            override suspend fun postJson(url: String, body: String, headers: Map<String, String>): String {
                logins++
                throw failure()
            }
        },
        nowMillis = { now },
    )

    @Test fun tooManyAttemptsSayHowLongToWait() = runTest {
        val wait = assertFailsWith<ForkAurralWait> {
            client { NavidromeRateLimitException(now + 841_000, "x") }.verifySignIn()
        }
        assertTrue("15 minutos" in wait.message.orEmpty(), wait.message)
    }

    @Test fun aRejectedPasswordIsNotRetriedUntilLater() = runTest {
        val client = client { NavidromeHttpException(401) }
        repeat(5) { assertEquals(ProviderDiscoveryStatus.SignInRequired, client.load().status) }
        assertEquals(1, logins)
        now += 11 * 60_000L
        client.load()
        assertEquals(2, logins)
    }
}
