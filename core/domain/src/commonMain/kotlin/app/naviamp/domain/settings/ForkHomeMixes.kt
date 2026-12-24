package app.naviamp.domain.settings

import app.naviamp.domain.Playlist

/**
 * Fork: las 4 playlists semanales que hace el servidor y que van las primeras en "Mixes para ti".
 * Cada usuario ve solo las suyas (ver [visibleFor]). Son de solo lectura y no salen en Tu biblioteca
 * salvo que se guarden desde su menú.
 */
object ForkHomeMixes {
    /** Nombre exacto → subtítulo, en el orden en que salen. */
    val subtitles: Map<String, String> = linkedMapOf(
        "Recomendado para ti" to "Guardadas de semanas anteriores",
        "Discover Weekly" to "Música nueva según tus gustos",
        "Library Blend" to "Más de los artistas que ya tienes",
        "Listening History" to "Parecido a lo último que escuchas",
    )

    /** Nombre ya limpio (sin usuario delante), como lo entrega [visibleFor]. */
    fun isHomeMix(name: String): Boolean = name in subtitles

    /** Una semanal de cualquiera, con o sin «usuario - » delante. */
    fun isWeekly(name: String): Boolean =
        isHomeMix(name) || subtitles.keys.any { name.endsWith(" - $it", ignoreCase = true) }

    /**
     * De lo que da el servidor, lo que ve [username], con el nombre a enseñar. Suyas: «usuario - Nombre»
     * (Aurral, si otra persona ya tiene una así) o el nombre exacto siendo el dueño; si están las dos,
     * manda la primera. Las semanales de otros no salen, tampoco para el administrador. Del resto, solo
     * sus playlists (v51). En el servidor no se cambia nada.
     */
    fun <T> visibleFor(
        items: List<T>,
        username: String?,
        name: (T) -> String,
        owner: (T) -> String?,
        trackCount: (T) -> Int,
    ): List<Pair<T, String>> {
        if (username.isNullOrBlank()) return items.map { it to name(it) }
        val prefix = "$username - "
        fun owned(item: T) = owner(item).let { it.isNullOrBlank() || it.equals(username, ignoreCase = true) }
        fun prefixed(item: T): String? = name(item).takeIf { it.startsWith(prefix, ignoreCase = true) }
            ?.substring(prefix.length)?.trim()
            ?.let { rest -> subtitles.keys.firstOrNull { it.equals(rest, ignoreCase = true) } }
        val winners = subtitles.keys.mapNotNull { weekly ->
            val candidates = items.indices.filter { prefixed(items[it]) == weekly } +
                items.indices.filter { name(items[it]) == weekly && owned(items[it]) }
            (candidates.firstOrNull { trackCount(items[it]) > 0 } ?: candidates.firstOrNull())?.let { it to weekly }
        }.toMap()
        return items.indices.mapNotNull { index ->
            val item = items[index]
            when {
                index in winners -> item to winners.getValue(index)
                prefixed(item) != null || isWeekly(name(item)) || !owned(item) -> null
                else -> item to name(item)
            }
        }
    }

    /** Sin renombrar, borrar ni editar. `isSmart = false` deja "Añadir a otra lista". */
    fun protect(playlist: Playlist): Playlist =
        if (!isWeekly(playlist.name)) playlist
        else playlist.copy(canEdit = false, canManage = false, isSmart = false, kindUnresolved = false)

    /** Las que existen y tienen canciones, en el orden de [subtitles]. */
    fun pick(playlists: List<Playlist>): List<Playlist> =
        subtitles.keys.mapNotNull { name ->
            playlists.firstOrNull { it.name == name && it.trackCount > 0 }?.let(::protect)
        }

    /** La limpieza de radios viejas nunca puede llevarse una de estas. */
    fun deletable(ids: List<String>, playlists: List<Playlist>): List<String> {
        val mixes = playlists.filter { isWeekly(it.name) }.map { it.id }.toSet()
        return ids.filterNot { it in mixes }
    }
}
