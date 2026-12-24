package app.naviamp.presentation

import app.naviamp.domain.Playlist
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.settings.ForkHomeMixes
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Fork: sincroniza los datos compartidos de Nazmo con la playlist privada "Nazmo · datos". */
internal object ForkCloudSync {
    private val lock = Mutex()

    private var likedAttempted = false

    /** Crea (una vez) la lista inteligente "Canciones que te gustan" si el usuario no la tiene. */
    suspend fun withLiked(provider: MediaProvider, playlists: List<Playlist>): List<Playlist> {
        // Las listas inteligentes pueden venir como "no editables": se busca solo por nombre.
        val liked = playlists.filter { it.name == ForkCloud.LikedName }
        if (liked.size > 1) {
            // Duplicadas (creadas por versiones anteriores): se deja la primera y se borran las demás.
            val extras = liked.drop(1)
            extras.forEach { extra -> runCatching { provider.deletePlaylist(extra.id) } }
            val extraIds = extras.map { it.id }.toSet()
            return playlists.filterNot { it.id in extraIds }
        }
        if (liked.isNotEmpty() || likedAttempted) return playlists
        likedAttempted = true
        return runCatching {
            val definition = app.naviamp.domain.smartplaylist.SmartPlaylistDefinition(
                name = ForkCloud.LikedName,
                rules = listOf(
                    app.naviamp.domain.smartplaylist.SmartPlaylistCondition(
                        operator = app.naviamp.domain.smartplaylist.SmartPlaylistOperator.Is,
                        field = app.naviamp.domain.smartplaylist.SmartPlaylistFields.Loved,
                        value = app.naviamp.domain.smartplaylist.SmartPlaylistValue.Flag(true),
                    ),
                ),
                sort = listOf(
                    app.naviamp.domain.smartplaylist.SmartPlaylistSort(
                        app.naviamp.domain.smartplaylist.SmartPlaylistFields.DateLoved,
                        descending = true,
                    ),
                ),
                isPublic = false,
            )
            listOf(provider.createSmartPlaylist(definition)) + playlists
        }.getOrElse { playlists }
    }

    /** Al cargar las playlists: trae lo que hayan guardado otros dispositivos. */
    fun pull(playlists: List<Playlist>) {
        runCatching {
            ForkCloud.merge(playlists.firstOrNull { it.name == ForkCloud.PlaylistName && it.canEdit }?.comment)
            ForkCloud.retainExisting(playlists.map { it.id }.toSet())
        }
    }

    /** Mezcla con el servidor y guarda. */
    suspend fun push(provider: MediaProvider) {
        lock.withLock {
            runCatching {
                val all = provider.playlists(1000)
                val existing = all.firstOrNull { it.name == ForkCloud.PlaylistName && it.canEdit }
                ForkCloud.merge(existing?.comment)
                ForkCloud.retainExisting(all.map { it.id }.toSet())
                // v25: la limpieza de radios viejas se hace en cada guardado, no solo al crear una radio.
                val playing = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId
                val toDelete = ForkHomeMixes.deletable(ForkCloud.radiosToDelete(naviampNowEpochMillis()), all)
                    .filterNot { it == playing }
                val deleted = toDelete.filter { id -> runCatching { provider.deletePlaylist(id) }.isSuccess }
                ForkCloud.forget(deleted)
                val store = existing ?: provider.createPlaylist(ForkCloud.PlaylistName, emptyList())
                provider.forkSetPlaylistComment(store.id, ForkCloud.encode())
            }
        }
    }

    /** Se ha escuchado una playlist (o una radio): apuntarlo y guardar. */
    suspend fun touch(provider: MediaProvider, playlistId: String) {
        ForkCloud.touch(playlistId, naviampNowEpochMillis())
        push(provider)
    }

    /** Nueva radio: apuntarla, borrar las que sobran según la regla y guardar. */
    suspend fun addRadio(provider: MediaProvider, playlistId: String) {
        val now = naviampNowEpochMillis()
        ForkCloud.addRadio(playlistId, now)
        val all = runCatching { provider.playlists(1000) }.getOrDefault(emptyList())
        val toDelete = ForkHomeMixes.deletable(ForkCloud.radiosToDelete(now), all).filterNot { it == playlistId }
        val deleted = toDelete.filter { id -> runCatching { provider.deletePlaylist(id) }.isSuccess }
        ForkCloud.forget(deleted)
        push(provider)
    }
}
