package app.naviamp.domain

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * «No me gusta» de Nazmo: se guarda en Navidrome como 1 estrella, así vale en la app y en la web.
 * Nazmo 79: ya no se puede marcar; las que estaban marcadas solo tienen la puntuación baja en [ForkTaste].
 */
object ForkDislike {
    const val Rating = 1

    /** Lo cambiado en esta sesión: manda sobre las listas que ya estaban cargadas. */
    val changes = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    /** Los pone Core: buscar una canción por id y marcarla o desmarcarla. */
    var resolve: (String) -> Track? = { null }
    var toggle: (String) -> Unit = {}

    fun set(id: TrackId, disliked: Boolean) {
        changes.value = changes.value + (id.value to disliked)
    }

    fun isDisliked(track: Track): Boolean = changes.value[track.id.value] ?: (track.userRating == Rating)

    fun isDisliked(id: String): Boolean = changes.value[id] ?: (resolve(id)?.userRating == Rating)

    /** Quita las que no gustan, salvo [keep] (la que se ha pulsado). */
    fun skip(tracks: List<Track>, keep: Track? = null): List<Track> =
        if (app.naviamp.domain.sonicautoplay.ForkTaste.enabled) tracks else tracks.filter { it === keep || !isDisliked(it) }
}
