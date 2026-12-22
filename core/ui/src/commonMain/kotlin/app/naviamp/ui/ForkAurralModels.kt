package app.naviamp.ui

import app.naviamp.domain.provider.ProviderCatalogAlbum
import app.naviamp.domain.provider.ProviderDiscoveryArtist

/** Estado visual en vivo de una solicitud de Aurral dentro de Buscar o Inicio. */
enum class ForkAurralRequestVisualState {
    Idle,
    Requesting,
    Requested,
    Downloading,
    Available,
    Failed,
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
