package app.naviamp.presentation

import app.naviamp.domain.provider.ForkAurralWait
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.domain.source.AurralCompanion
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.test.runTest

class ForkAurralGateTest {
    private val time = TestTimeSource()
    private val gate = ForkAurralGate(time)
    private val wrong = AurralCompanion(true, "https://aurral.example", "u", "mal")
    private var calls = 0

    @Test fun aRejectedPasswordIsSentOnceUntilItChangesOrTwoMinutesPass() = runTest {
        suspend fun attempt(c: AurralCompanion) = gate.check(c) { calls++; ProviderDiscoveryStatus.SignInRequired }
        repeat(18) { assertEquals(ProviderDiscoveryStatus.SignInRequired, attempt(wrong)) }
        assertEquals(1, calls)
        attempt(wrong.copy(password = "otra"))
        assertEquals(2, calls)
        time += 3.minutes
        attempt(wrong.copy(password = "otra"))
        assertEquals(3, calls)
    }

    @Test fun nothingIsSentWhileAurralAsksToWait() = runTest {
        suspend fun attempt(c: AurralCompanion) = gate.check(c) { calls++; throw ForkAurralWait(840) }
        assertFailsWith<ForkAurralWait> { attempt(wrong) }
        time += 60.seconds
        val wait = assertFailsWith<ForkAurralWait> { attempt(wrong.copy(password = "otra")) }
        assertEquals(1, calls)
        assertEquals(780, wait.seconds)
        time += 781.seconds
        assertEquals(ProviderDiscoveryStatus.Ready, gate.check(wrong) { ProviderDiscoveryStatus.Ready })
    }
}
