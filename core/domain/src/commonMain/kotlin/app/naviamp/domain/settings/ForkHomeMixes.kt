package app.naviamp.domain.settings

import app.naviamp.domain.Playlist

/**
 * Fork: las 4 playlists semanales que hace el servidor y que van las primeras en "Mixes para ti".
 * Se buscan por nombre exacto, son de solo lectura y no salen en Tu biblioteca.
 */
object ForkHomeMixes {
    /** Nombre exacto → subtítulo, en el orden en que salen. */
    val subtitles: Map<String, String> = linkedMapOf(
        "Recomendado para ti" to "Guardadas de semanas anteriores",
        "Discover Weekly" to "Música nueva según tus gustos",
        "Library Blend" to "Más de los artistas que ya tienes",
        "Listening History" to "Parecido a lo último que escuchas",
    )

    fun isHomeMix(name: String): Boolean = name in subtitles

    /** Sin renombrar, borrar ni editar. `isSmart = false` deja "Añadir a otra lista". */
    fun protect(playlist: Playlist): Playlist =
        if (!isHomeMix(playlist.name)) playlist
        else playlist.copy(canEdit = false, canManage = false, isSmart = false, kindUnresolved = false)

    /** Las que existen y tienen canciones, en el orden de [subtitles]. */
    fun pick(playlists: List<Playlist>): List<Playlist> =
        subtitles.keys.mapNotNull { name ->
            playlists.firstOrNull { it.name == name && it.trackCount > 0 }?.let(::protect)
        }

    /** La limpieza de radios viejas nunca puede llevarse una de estas. */
    fun deletable(ids: List<String>, playlists: List<Playlist>): List<String> {
        val mixes = playlists.filter { isHomeMix(it.name) }.map { it.id }.toSet()
        return ids.filterNot { it in mixes }
    }
}
