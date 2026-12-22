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

/** Muestras que no tienen número de Deezer: Aurral las busca por artista y título. También el archivo que espera tu revisión. */
object ForkAurralPreview {
    private const val Song = "song:"
    private const val Review = "review:"
    private const val Separator = '\u001F'

    fun song(artistName: String, title: String, durationMillis: Long? = null): String =
        Song + listOf(artistName, title, durationMillis?.toString().orEmpty()).joinToString(Separator.toString()) { it.replace(Separator, ' ') }

    fun review(jobId: String): String = Review + jobId

    fun handles(id: String): Boolean = id.startsWith(Song) || id.startsWith(Review)

    fun reviewJob(id: String): String? = id.takeIf { it.startsWith(Review) }?.removePrefix(Review)?.takeIf { it.isNotBlank() }

    /** Artista, título y duración. */
    fun songParts(id: String): Triple<String, String, Long?>? {
        if (!id.startsWith(Song)) return null
        val parts = id.removePrefix(Song).split(Separator)
        if (parts.size != 3 || parts[0].isBlank() || parts[1].isBlank()) return null
        return Triple(parts[0], parts[1], parts[2].toLongOrNull())
    }
}

/** Lo que se puede hacer con una descarga desde Solicitudes. */
enum class ForkRequestAction { Retry, Keep, FindAnother }

data class ForkAurralPlaylistTrack(
    val key: String,
    val title: String,
    val artistName: String,
    val artistMbid: String? = null,
    val trackMbid: String? = null,
    val albumTitle: String? = null,
    val albumMbid: String? = null,
    val durationMillis: Long? = null,
    /** Id de la muestra: el número de Deezer si viene, o una búsqueda por artista y título ([ForkAurralPreview]). */
    val previewId: String? = null,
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
