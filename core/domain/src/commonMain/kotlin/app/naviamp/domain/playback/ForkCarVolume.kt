package app.naviamp.domain.playback

import kotlin.concurrent.Volatile

/**
 * Fork (Nazmo 77): volumen propio mientras el móvil está conectado al coche. Ahí las teclas del móvil no
 * mueven el volumen del coche, así que bajan y suben el de la app. Fuera del coche siempre es 1.
 */
object ForkCarVolume {
    const val MaxLevel = 20

    @Volatile var factor: Float = 1f
        private set
    @Volatile internal var refresh: () -> Unit = {}

    fun set(level: Int) {
        val part = level.coerceIn(0, MaxLevel) / MaxLevel.toFloat()
        factor = part * part
        refresh()
    }

    fun release() = set(MaxLevel)
}
