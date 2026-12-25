package app.naviamp.domain.playback

import app.naviamp.domain.TrackId

/** Fork: segundo por el que tiene que arrancar la próxima canción que se ponga. Así se carga una vez, no dos. */
object ForkStartAt {
    private var pending: Pair<TrackId, Double>? = null

    fun set(track: TrackId, seconds: Double) { pending = track to seconds }

    /** Se usa una sola vez y solo para esa canción. */
    fun take(track: TrackId?): Double? = pending.also { pending = null }?.takeIf { it.first == track }?.second
}
