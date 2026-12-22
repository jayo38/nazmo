package app.naviamp.domain.provider

/** Playlist que ofrece Aurral (mezclas a tu gusto o resultados de búsqueda). Todavía no está en tu biblioteca. */
data class ForkAurralPlaylist(
    val provider: String,
    val id: String,
    val name: String,
    val description: String? = null,
    val curator: String? = null,
    val imageUrl: String? = null,
    val trackCount: Int? = null,
) {
    val key: String get() = "$provider:$id"
}

data class ForkAurralPlaylistTrack(
    val key: String,
    val title: String,
    val artistName: String,
    val artistMbid: String? = null,
    val trackMbid: String? = null,
    val albumTitle: String? = null,
    val albumMbid: String? = null,
    val durationMillis: Long? = null,
    val previewId: DiscoveryDeezerPreviewId? = null,
    val imageUrl: String? = null,
)

data class ForkAurralPlaylists(
    val status: ProviderDiscoveryStatus = ProviderDiscoveryStatus.Unsupported,
    val playlists: List<ForkAurralPlaylist> = emptyList(),
)

data class ForkAurralPlaylistDetail(
    val status: ProviderDiscoveryStatus = ProviderDiscoveryStatus.Unsupported,
    val playlist: ForkAurralPlaylist? = null,
    val tracks: List<ForkAurralPlaylistTrack> = emptyList(),
    /** Presente si ya la añadiste a la biblioteca de Aurral. */
    val savedPlaylistId: String? = null,
    val canSave: Boolean = false,
    val canRequest: Boolean = false,
)
