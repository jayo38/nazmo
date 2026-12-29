package app.naviamp.presentation

import app.naviamp.domain.Playlist
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.sonicautoplay.ForkTaste
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Fork (Nazmo 77): el perfil de gustos va en una lista privada de cada cuenta y la sigue en todos sus aparatos. */
internal object ForkTasteSync {
    private const val EveryMillis = 3L * 60 * 1000
    private val lock = Mutex()
    private var savedAt = 0L

    /** Al cargar las listas: elige el perfil de la cuenta, mezcla lo de otros aparatos y sube lo que falte. */
    suspend fun open(provider: MediaProvider, sourceId: String?, playlists: List<Playlist>) {
        if (!ForkTaste.enabled) return
        ForkTaste.useProfile(sourceId.orEmpty())
        val stored = playlists.firstOrNull { it.name == ForkCloud.TasteName && it.canEdit }
        if (ForkTaste.merge(stored?.comment)) save(provider, sourceId, stored)
    }

    /** Tras escuchar o saltar algo: como mucho una vez cada pocos minutos. */
    suspend fun learned(provider: MediaProvider, sourceId: String?) {
        if (!ForkTaste.enabled || naviampNowEpochMillis() - savedAt < EveryMillis) return
        savedAt = naviampNowEpochMillis()
        runCatching {
            val stored = provider.playlists(1000).firstOrNull { it.name == ForkCloud.TasteName && it.canEdit }
            if (ForkTaste.isProfile(sourceId.orEmpty()) && ForkTaste.merge(stored?.comment)) save(provider, sourceId, stored)
        }
    }

    private suspend fun save(provider: MediaProvider, sourceId: String?, stored: Playlist?) = lock.withLock {
        savedAt = naviampNowEpochMillis()
        runCatching {
            if (!ForkTaste.isProfile(sourceId.orEmpty())) return@runCatching
            val content = ForkTaste.encode()
            val target = stored ?: provider.playlists(1000).firstOrNull { it.name == ForkCloud.TasteName && it.canEdit }
                ?: provider.createPlaylist(ForkCloud.TasteName, emptyList())
            provider.forkSetPlaylistComment(target.id, content)
        }
        Unit
    }
}
