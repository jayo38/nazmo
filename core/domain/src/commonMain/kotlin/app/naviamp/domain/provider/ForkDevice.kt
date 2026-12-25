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
)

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
