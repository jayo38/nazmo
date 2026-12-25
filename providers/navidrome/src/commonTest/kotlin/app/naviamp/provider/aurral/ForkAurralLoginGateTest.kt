package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkAurralLoginBlocked
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeRateLimitException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ForkAurralLoginGateTest {
    private val gate = ForkAurralLoginGate()
    private var now = 0L
    private var sent = 0

    private suspend fun login(credentials: String, explicit: Boolean = false, failure: Exception? = null) =
        gate.attempt("https://aurral.test", credentials, explicit, { now }) {
            sent++
            delay(100)
            failure?.let { throw it }
            Unit
        }

    @Test fun aRejectedPasswordIsOnlyRepeatedWhenAsked() = runTest {
        val wrong = NavidromeHttpException(401)
        List(3) { async { runCatching { login("ana:mal", failure = wrong) } } }.awaitAll()
        assertEquals(1, sent)
        assertFailsWith<NavidromeHttpException> { login("ana:mal", explicit = true, failure = wrong) }
        assertEquals(2, sent)
        login("ana:bien")
        assertEquals(3, sent)
    }

    @Test fun theWaitHoldsForAnyUserUntilItEnds() = runTest {
        val limited = NavidromeRateLimitException(840_000, "429", retryAfterGiven = true)
        assertTrue(assertFailsWith<ForkAurralLoginBlocked> { login("ana:x", failure = limited) }.exactWait)
        assertFailsWith<ForkAurralLoginBlocked> { login("luis:y", explicit = true) }
        assertEquals(1, sent)
        now = 840_000
        login("luis:y", explicit = true)
        assertEquals(2, sent)
    }
}
