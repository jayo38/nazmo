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
data class ForkSavedQueue(val tracks: List<Track>, val currentId: String?, val savedBy: String, val positionSeconds: Double = 0.0) {
    val isOwn: Boolean get() = ForkDevice.tag.isNotBlank() && savedBy.endsWith(ForkDevice.tag)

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
    private val SavedId = Regex("[a-z0-9]{8}")
    /** «iPhone-ab12cd». Lo pone cada plataforma al arrancar. */
    var tag: String = ""

    /** Pone el nombre de este aparato: [kind] y un número al azar que se guarda para que sea siempre el mismo. */
    fun start(kind: String, saved: String?, save: (String) -> Unit) {
        val id = saved?.trim()?.takeIf(SavedId::matches) ?: (1..8).map { "abcdefghijklmnopqrstuvwxyz0123456789".random() }.joinToString("").also(save)
        tag = "$kind-$id"
    }

    fun clientName(base: String): String = if (tag.isBlank()) base else base + Mark + tag

    fun kindOf(player: String): String? =
        player.substringAfter(Mark, "").substringBefore('-').takeIf(String::isNotBlank)

    /** Sin nombre propio no se distingue de otra app igual: se da por propio, para no ofrecerse a sí mismo. */
    fun isOwn(player: String, base: String): Boolean =
        if (tag.isBlank()) player.startsWith(base) && Mark !in player else player.contains(Mark + tag)
}
