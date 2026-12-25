package app.naviamp.provider.aurral

import app.naviamp.domain.provider.ForkAurralLoginBlocked
import app.naviamp.provider.navidrome.NavidromeHttpException
import app.naviamp.provider.navidrome.NavidromeRateLimitException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Portero único de los inicios de sesión de Aurral, compartido por todos los clientes. Aurral bloquea la IP
 * tras 10 fallos en 15 minutos, así que: un intento a la vez, nada de repetir solo una contraseña rechazada
 * y nada de pedir durante un bloqueo, sea cual sea el usuario.
 */
internal class ForkAurralLoginGate {
    private val mutex = Mutex()
    private val blocked = mutableMapOf<String, ForkAurralLoginBlocked>()
    private val rejected = mutableMapOf<String, Int>()

    /** [explicit] es true cuando lo pide la persona con «Conectar»: solo entonces se repite algo rechazado. */
    suspend fun <T> attempt(server: String, credentials: String, explicit: Boolean, nowMillis: () -> Long,
        block: suspend () -> T,
    ): T = mutex.withLock {
        blocked[server]?.let { active ->
            if (nowMillis() < active.retryAtEpochMillis) throw active
            blocked.remove(server)
        }
        val key = "$server\n$credentials"
        if (!explicit) rejected[key]?.let { throw NavidromeHttpException(it) }
        try {
            block().also { rejected.remove(key) }
        } catch (error: NavidromeRateLimitException) {
            val failure = ForkAurralLoginBlocked(error.retryAtEpochMillis, error.retryAfterGiven)
            blocked[server] = failure
            throw failure
        } catch (error: NavidromeHttpException) {
            if (error.statusCode == 400 || error.statusCode == 401) rejected[key] = error.statusCode
            throw error
        }
    }

    companion object {
        val Shared = ForkAurralLoginGate()
    }
}
