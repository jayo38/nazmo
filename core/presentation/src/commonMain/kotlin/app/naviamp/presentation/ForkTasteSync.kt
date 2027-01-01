package app.naviamp.presentation

import app.naviamp.domain.Playlist
import app.naviamp.domain.provider.AlbumListType
import app.naviamp.domain.provider.MediaPageRequest
import app.naviamp.domain.provider.MaximumMediaPageSize
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.settings.ForkPrefs
import app.naviamp.domain.sonicautoplay.ForkTaste
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Fork (Nazmo 77): el perfil de gustos va en una lista privada de cada cuenta y la sigue en todos sus aparatos. */
internal object ForkTasteSync {
    private const val EveryMillis = 3L * 60 * 1000
    private const val MaxSongs = 30_000
    private val lock = Mutex()
    private var savedAt = 0L
    private var scanned: String? = null

    /** Al cargar las listas: elige el perfil de la cuenta, mezcla lo de otros aparatos y sube lo que falte. */
    suspend fun open(provider: MediaProvider, sourceId: String?, playlists: List<Playlist>) {
        if (!ForkTaste.enabled) return
        ForkTaste.useProfile(sourceId.orEmpty())
        if (mergeAll(mine(provider, playlists))) save(provider, sourceId)
    }

    /** Lo que esta persona más ha puesto, según Navidrome. Aparte, para no retrasar las listas. */
    suspend fun inherit(provider: MediaProvider, sourceId: String?) {
        if (!ForkTaste.enabled || ForkTaste.knowsPlayed) return
        val albums = runCatching { provider.albumList(AlbumListType.Frequent, 100) }.getOrNull() ?: return
        if (ForkTaste.isProfile(sourceId.orEmpty())) ForkTaste.inherit(albums)
    }

    /** Tras escuchar o saltar algo: como mucho una vez cada pocos minutos. */
    suspend fun learned(provider: MediaProvider, sourceId: String?) {
        if (!ForkTaste.enabled || naviampNowEpochMillis() - savedAt < EveryMillis) return
        savedAt = naviampNowEpochMillis()
        runCatching { nameSongs(provider, sourceId) }.onFailure { if (it is CancellationException) throw it }
        save(provider, sourceId)
    }

    private suspend fun mine(provider: MediaProvider, playlists: List<Playlist>) =
        playlists.filter { it.name == ForkCloud.TasteName && provider.playlistOwnedByCurrentUser(it) != false }

    /** Mezcla todas las copias que haya y dice si a la que se usa le falta algo. */
    private fun mergeAll(stored: List<Playlist>): Boolean {
        stored.forEach { ForkTaste.merge(it.comment) }
        return ForkTaste.merge((stored.firstOrNull { it.canEdit } ?: stored.firstOrNull())?.comment)
    }

    /** Perfiles de antes de la v80: recorre la biblioteca una vez para guardar cada canción por su nombre. */
    internal suspend fun nameSongs(provider: MediaProvider, sourceId: String?) {
        val done = "nazmo.taste.unnamed.$sourceId"
        if (scanned == sourceId || ForkTaste.unnamed() <= (ForkPrefs.read(done)?.toIntOrNull() ?: 0)) return
        var request: MediaPageRequest? = MediaPageRequest(limit = MaximumMediaPageSize)
        var seen = 0
        while (request != null && seen < MaxSongs) {
            val page = provider.tracksPage(request)
            if (!ForkTaste.isProfile(sourceId.orEmpty())) return
            ForkTaste.link(page.items)
            seen += page.items.size
            request = page.nextRequest.takeIf { page.items.isNotEmpty() && ForkTaste.unnamed() > 0 }
        }
        // Con la biblioteca vacía (disco desconectado) no se da por hecho: se prueba otro día.
        if (seen == 0) return
        scanned = sourceId
        ForkPrefs.write(done, ForkTaste.unnamed().toString())
    }

    /** Siempre lee y mezcla justo antes de escribir: un aparato nuevo o a medio cargar no puede pisar lo bueno. */
    private suspend fun save(provider: MediaProvider, sourceId: String?) = lock.withLock {
        savedAt = naviampNowEpochMillis()
        runCatching {
            val stored = mine(provider, provider.playlists(1000))
            if (!ForkTaste.isProfile(sourceId.orEmpty()) || !mergeAll(stored)) return@runCatching
            // Si existe pero el servidor aún no confirma que se puede editar, se espera: otra lista nueva la taparía.
            val target = stored.firstOrNull { it.canEdit }
                ?: if (stored.isEmpty()) provider.createPlaylist(ForkCloud.TasteName, emptyList()) else return@runCatching
            // Escrita por una versión que esta no entiende: no se toca.
            if (!target.comment.isNullOrBlank() && !ForkTaste.understands(target.comment)) return@runCatching
            provider.forkSetPlaylistComment(target.id, ForkTaste.encode())
        }.onFailure { if (it is CancellationException) throw it }
        Unit
    }
}
