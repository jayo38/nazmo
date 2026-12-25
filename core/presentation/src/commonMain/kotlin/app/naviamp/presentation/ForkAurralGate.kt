package app.naviamp.presentation

import app.naviamp.domain.provider.ForkAurralBlock
import app.naviamp.domain.provider.ForkAurralWait
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.domain.source.AurralCompanion
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Freno propio antes de probar una clave de Aurral. Aurral cierra la entrada 15 minutos tras 10 fallos,
 * así que una clave recién rechazada no se vuelve a enviar y, si pide esperar, se espera.
 */
internal class ForkAurralGate(private val timeSource: TimeSource = TimeSource.Monotonic) {
    private var rejected: AurralCompanion? = null
    private var rejectedUntil: TimeMark? = null
    private var waitingUrl: String? = null
    private var waitUntil: TimeMark? = null

    /** Lanza [ForkAurralWait] si Aurral ha pedido esperar. [repeated]: viene de un botón que se puede pulsar muchas veces. */
    suspend fun check(companion: AurralCompanion, repeated: Boolean = true, verify: suspend () -> ProviderDiscoveryStatus): ProviderDiscoveryStatus {
        waitUntil?.takeIf { waitingUrl == companion.baseUrl && it.hasNotPassedNow() }
            ?.let { throw ForkAurralWait(-it.elapsedNow().inWholeSeconds) }
        if (repeated && rejected == companion && rejectedUntil?.hasNotPassedNow() == true) return ProviderDiscoveryStatus.SignInRequired
        val status = try {
            withTimeoutOrNull(20.seconds) { verify() } ?: ProviderDiscoveryStatus.Unavailable
        } catch (wait: ForkAurralWait) {
            waitingUrl = companion.baseUrl
            waitUntil = timeSource.markNow() + wait.seconds.coerceAtLeast(1).seconds
            ForkAurralBlock.start(companion.baseUrl, wait.seconds)
            throw wait
        }
        val refused = status == ProviderDiscoveryStatus.SignInRequired
        rejected = companion.takeIf { refused }
        rejectedUntil = if (refused) timeSource.markNow() + 2.minutes else null
        return status
    }
}
