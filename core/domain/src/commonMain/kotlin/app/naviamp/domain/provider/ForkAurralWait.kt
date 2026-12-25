package app.naviamp.domain.provider

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Aurral ha cerrado la entrada un rato por demasiados intentos fallidos. No es que esté apagado ni que la clave esté mal. */
class ForkAurralWait(val seconds: Long) : Exception(forkAurralWaitText(seconds))

fun forkAurralWaitText(seconds: Long): String = when {
    seconds <= 0 -> "Ya puedes volver a probar. Revisa antes el usuario y la contraseña de Aurral."
    else -> "Podrás volver a probar en " + when {
        seconds < 60 -> if (seconds == 1L) "1 segundo" else "$seconds segundos"
        else -> ((seconds + 59) / 60).let { if (it == 1L) "1 minuto" else "$it minutos" }
    } + ". Mientras tanto, revisa el usuario y la contraseña de Aurral."
}

/** Bloqueo de Aurral en marcha, para que la pantalla de entrada enseñe la cuenta atrás. Es por IP: cambiar la clave no lo quita. */
object ForkAurralBlock {
    class Block(val url: String, val until: TimeMark) {
        val secondsLeft: Long get() = (-until.elapsedNow().inWholeMilliseconds).let { if (it <= 0) 0 else (it + 999) / 1_000 }
    }

    private val mutable = MutableStateFlow<Block?>(null)
    val current: StateFlow<Block?> = mutable

    fun start(url: String, seconds: Long, timeSource: TimeSource = TimeSource.Monotonic) {
        mutable.value = Block(url, timeSource.markNow() + seconds.coerceAtLeast(1).seconds)
    }
}
