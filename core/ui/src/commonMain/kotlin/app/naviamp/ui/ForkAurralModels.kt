package app.naviamp.ui

import app.naviamp.domain.provider.ForkAurralPlaylist
import app.naviamp.domain.provider.ForkAurralPlaylistTrack
import app.naviamp.domain.provider.ProviderCatalogAlbum
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import app.naviamp.domain.provider.ProviderDiscoveryStatus

/** Estado visual en vivo de una solicitud de Aurral dentro de Buscar o Inicio. */
enum class ForkAurralRequestVisualState {
    Idle,
    Requesting,
    Requested,
    Downloading,
    Available,
    /** Necesita que lo mires tú en Aurral (icono amarillo). */
    Review,
    Failed,
    ;

    val canRequestAgain: Boolean get() = this == Idle || this == Failed
    val inProgress: Boolean get() = this == Requesting || this == Requested || this == Downloading
}

enum class ForkAurralSaveState { Idle, Saving, Saved, Forbidden, Failed }

/** Página abierta de una playlist de Aurral. */
data class ForkAurralPlaylistPageUi(
    val playlist: ForkAurralPlaylist,
    val loading: Boolean = true,
    val status: ProviderDiscoveryStatus = ProviderDiscoveryStatus.Ready,
    val tracks: List<ForkAurralPlaylistTrack> = emptyList(),
    /** Canciones que ya están en tu biblioteca. */
    val availableKeys: Set<String> = emptySet(),
    /** Aún se está mirando cuáles tienes. */
    val matching: Boolean = false,
    val requestStates: Map<String, ForkAurralRequestVisualState> = emptyMap(),
    val saveState: ForkAurralSaveState = ForkAurralSaveState.Idle,
    val canSave: Boolean = false,
    val canRequest: Boolean = false,
)

data class ForkAurralPlaylistActions(
    val onOpen: (ForkAurralPlaylist) -> Unit = {},
    val onClose: () -> Unit = {},
    val onPlay: (trackKey: String?, shuffle: Boolean) -> Unit = { _, _ -> },
    val onRequestTrack: (String) -> Unit = {},
    val onPreview: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    /** Escuchar una canción ya descargada desde Solicitudes. */
    val onPlayRequested: (title: String, artistName: String) -> Unit = { _, _ -> },
    val onPreviewSample: (previewId: String, title: String, artistName: String, imageUrl: String?) -> Unit = { _, _, _, _ -> },
    val onRequestAction: (rowId: String, jobIds: List<String>, action: app.naviamp.domain.provider.ForkRequestAction) -> Unit = { _, _, _ -> },
)

sealed interface ForkSearchPlaylistEntry {
    data class Local(val playlist: SharedMediaItemUi) : ForkSearchPlaylistEntry
    data class Remote(val playlist: ForkAurralPlaylist) : ForkSearchPlaylistEntry
}

sealed interface ForkSearchTrackEntry {
    val id: String

    data class Local(val track: SharedTrackRowUi) : ForkSearchTrackEntry {
        override val id: String get() = "local:${track.id}"
    }

    data class Remote(
        val key: String,
        val recordingMbid: String,
        val title: String,
        val artistName: String,
        val artistMbid: String? = null,
        val albumTitle: String? = null,
        val releaseGroupMbid: String? = null,
        val releaseMbid: String? = null,
        val durationMillis: Long? = null,
        val durationLabel: String = "",
        val coverArtUrl: String? = null,
        val canRequest: Boolean = false,
        val requestState: ForkAurralRequestVisualState = ForkAurralRequestVisualState.Idle,
    ) : ForkSearchTrackEntry {
        override val id: String get() = "remote:$key"
        val previewId: String get() = app.naviamp.domain.provider.ForkAurralPreview.song(artistName, title, durationMillis)
    }
}

sealed interface ForkSearchArtistEntry {
    val id: String

    data class Local(val artist: SharedMediaItemUi) : ForkSearchArtistEntry {
        override val id: String get() = "local:${artist.id}"
    }

    data class Remote(
        val artist: ProviderDiscoveryArtist,
        val subtitle: String = "",
    ) : ForkSearchArtistEntry {
        override val id: String get() = "remote:${artist.id}"
    }
}

sealed interface ForkSearchAlbumEntry {
    val id: String

    data class Local(val album: SharedMediaItemUi) : ForkSearchAlbumEntry {
        override val id: String get() = "local:${album.id}"
    }

    data class Remote(
        val album: ProviderCatalogAlbum,
        val subtitle: String = "",
        val canRequest: Boolean = false,
        val requestState: ForkAurralRequestVisualState = ForkAurralRequestVisualState.Idle,
    ) : ForkSearchAlbumEntry {
        override val id: String get() = "remote:${album.release.id}"
    }
}
