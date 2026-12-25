package app.naviamp.domain.provider

import app.naviamp.domain.Track

/** Fork: lo que suena ahora con esta misma cuenta en otro aparato. */
data class ForkElsewhere(
    val track: Track,
    val positionSeconds: Double,
    val paused: Boolean,
    /** «iPhone», «Android», «Navegador»…; null si es la app o algo que no se puede distinguir. */
    val kind: String?,
    val isNazmo: Boolean,
    /** Nombre con el que lo conoce Navidrome. */
    val player: String = "",
)

/** Fork: la última cola guardada en el servidor con esta cuenta y qué aparato la guardó. */
data class ForkSavedQueue(val tracks: List<Track>, val currentId: String?, val savedBy: String) {
    /** Navidrome guarda una sola cola por cuenta: solo vale si es la de ese aparato y lleva lo que suena en él. */
    fun isFrom(other: ForkElsewhere): Boolean =
        savedBy.isNotBlank() && (other.player == savedBy || other.player.startsWith("$savedBy ["))

    fun indexFor(other: ForkElsewhere): Int? {
        if (!isFrom(other)) return null
        // Si la canción está repetida, la que el otro aparato tenía marcada.
        val marked = tracks.indexOfFirst { it.id.value == currentId }
        if (marked >= 0 && tracks[marked].id == other.track.id) return marked
        val next = (marked + 1..tracks.lastIndex).firstOrNull { tracks[it].id == other.track.id }
        return next ?: tracks.indexOfFirst { it.id == other.track.id }.takeIf { it >= 0 }
    }
}

/**
 * Fork: nombre propio de este aparato para Navidrome. Sin él, dos navegadores iguales (dos iPhone) cuentan
 * como uno solo y el último borra lo que suena en el otro. Vacío en la app: se queda como estaba.
 */
object ForkDevice {
    private const val Mark = " nz-"
    /** «iPhone-ab12cd». Lo pone cada plataforma al arrancar. */
    var tag: String = ""

    fun clientName(base: String): String = if (tag.isBlank()) base else base + Mark + tag

    fun kindOf(player: String): String? =
        player.substringAfter(Mark, "").substringBefore('-').takeIf(String::isNotBlank)

    /** Sin nombre propio no se distingue de otra app igual: se da por propio, para no ofrecerse a sí mismo. */
    fun isOwn(player: String, base: String): Boolean =
        if (tag.isBlank()) player.startsWith(base) && Mark !in player else player.contains(Mark + tag)
}

/**
 * Fork: de todo lo que dice el servidor, lo que de verdad está usando la persona. Un aparato cerrado a media canción
 * sigue saliendo como que suena hasta que acabaría: manda el último que guardó su cola.
 */
fun forkActive(found: List<ForkElsewhere>, queue: ForkSavedQueue?): ForkElsewhere? =
    found.firstOrNull { !it.paused && queue?.isFrom(it) == true }
        ?: found.firstOrNull { !it.paused }
        ?: found.firstOrNull { queue?.isFrom(it) == true }
        ?: found.firstOrNull()

/** Fork: qué hay que poner al pulsar «Continuar aquí». */
data class ForkContinuation(val tracks: List<Track>, val index: Int, val seconds: Double)

/**
 * [secondsAgo] es lo que hace que el servidor dijo lo de [other]. [fresh] = acaba de contestar: solo entonces se puede
 * dar la canción por acabada y pasar a la siguiente. Con un dato viejo se sigue la misma desde donde se sabe seguro.
 */
fun forkContinuation(other: ForkElsewhere, queue: ForkSavedQueue?, secondsAgo: Double, fresh: Boolean): ForkContinuation {
    val length = other.track.durationSeconds?.toDouble() ?: Double.MAX_VALUE
    val now = other.positionSeconds + if (other.paused || !fresh) 0.0 else secondsAgo
    val index = queue?.indexFor(other)
    val ended = now >= length - 2
    return when {
        queue == null || index == null -> ForkContinuation(listOf(other.track), 0, if (ended) 0.0 else now)
        ended && fresh && !other.paused && index < queue.tracks.lastIndex -> ForkContinuation(queue.tracks, index + 1, 0.0)
        else -> ForkContinuation(queue.tracks, index, if (ended) 0.0 else now)
    }
}
