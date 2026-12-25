package app.naviamp.ui

import app.naviamp.domain.provider.DiscoveryAcquisitionPhase
import app.naviamp.domain.provider.DiscoveryAcquisitionRecord
import app.naviamp.domain.provider.ProviderDiscoveryActivity
import app.naviamp.domain.provider.acquisitionPhase

/** Una fila de Solicitudes: sin textos de estado, el icono lo dice todo. */
data class ForkRequestRowUi(
    val id: String,
    val title: String,
    val subtitle: String,
    val artistName: String,
    val imageUrl: String?,
    val state: ForkAurralRequestVisualState,
    val isTrack: Boolean,
    val atMillis: Long = 0L,
    /** Descargas del servidor detrás de la fila; vacío si no se puede actuar desde aquí. */
    val jobIds: List<String> = emptyList(),
    /** El archivo está descargado y espera que digas si vale. */
    val awaitingReview: Boolean = false,
) {
    val canRetry: Boolean get() = state == ForkAurralRequestVisualState.Failed && jobIds.isNotEmpty()
    val canReview: Boolean get() = state == ForkAurralRequestVisualState.Review && awaitingReview && jobIds.isNotEmpty()
}

/** Cuántas solicitudes se ven; se recuerda en el dispositivo. */
internal object ForkRequestLimit {
    val Options = listOf(10, 30, 50, 100)
    private const val Default = 30
    private const val Key = "naviamp.fork.aurral_requests_limit"

    fun read(): Int = app.naviamp.domain.settings.ForkPrefs.read(Key)?.toIntOrNull()?.takeIf { it in Options } ?: Default
    fun write(value: Int) = app.naviamp.domain.settings.ForkPrefs.write(Key, value.toString())
}

fun forkRequestVisualState(phase: DiscoveryAcquisitionPhase): ForkAurralRequestVisualState = when (phase) {
    DiscoveryAcquisitionPhase.Available,
    DiscoveryAcquisitionPhase.Complete,
    -> ForkAurralRequestVisualState.Available

    DiscoveryAcquisitionPhase.Saved,
    DiscoveryAcquisitionPhase.Queued,
    DiscoveryAcquisitionPhase.Searching,
    DiscoveryAcquisitionPhase.Processing,
    DiscoveryAcquisitionPhase.Downloading,
    DiscoveryAcquisitionPhase.Importing,
    DiscoveryAcquisitionPhase.WaitingForRelease,
    -> ForkAurralRequestVisualState.Downloading

    DiscoveryAcquisitionPhase.Failed,
    DiscoveryAcquisitionPhase.Rejected,
    DiscoveryAcquisitionPhase.Cancelled,
    -> ForkAurralRequestVisualState.Failed

    DiscoveryAcquisitionPhase.Partial,
    DiscoveryAcquisitionPhase.Blocked,
    DiscoveryAcquisitionPhase.MissingSource,
    DiscoveryAcquisitionPhase.Conflict,
    DiscoveryAcquisitionPhase.Uncertain,
    DiscoveryAcquisitionPhase.Unknown,
    -> ForkAurralRequestVisualState.Review
}

private val ForkRequestKinds = setOf("album_requested", "track_download", "album_grab", "album_download", "playlist_import")

/** Junta lo pedido desde Nazmo con la actividad del servidor en una sola lista, sin repetir la misma canción. */
internal fun forkRequestRows(
    acquisitions: List<DiscoveryAcquisitionRecord>,
    activity: List<ProviderDiscoveryActivity>,
): List<ForkRequestRowUi> {
    val pending = activity.filter { it.releaseGroupMbid != null || it.identity?.managedAlbumId != null || it.kind in ForkRequestKinds }
        .toMutableList()
    // Las canceladas (las que Aurral anula al renovar las listas) no son fallos: no se enseñan.
    fun ProviderDiscoveryActivity.cancelled() = acquisitionPhase(status) == DiscoveryAcquisitionPhase.Cancelled
    val mine = acquisitions.sortedByDescending { it.createdAtMillis }.mapNotNull { record ->
        val same = pending.filter { it.matches(record) }
        pending.removeAll(same)
        // Si se volvió a pedir, manda la que no está cancelada.
        val server = same.firstOrNull { !it.cancelled() } ?: same.firstOrNull()
        val own = forkRequestVisualState(record.phase)
        val state = server?.let { forkRequestVisualState(acquisitionPhase(it.status)) }
            // "Disponible" en la biblioteca manda sobre un historial antiguo del servidor.
            ?.takeUnless { own == ForkAurralRequestVisualState.Available || it == ForkAurralRequestVisualState.Review && server.status == null }
            ?: own
        val serverDecides = server != null && own != ForkAurralRequestVisualState.Available &&
            !(forkRequestVisualState(acquisitionPhase(server.status)) == ForkAurralRequestVisualState.Review && server.status == null)
        val cancelled = if (serverDecides) server?.cancelled() == true
            else own != ForkAurralRequestVisualState.Available && record.phase == DiscoveryAcquisitionPhase.Cancelled
        if (cancelled) return@mapNotNull null
        ForkRequestRowUi(
            id = "local:${record.id}",
            title = record.trackTitle ?: record.releaseTitle ?: server?.displayTitle() ?: record.artistName,
            subtitle = record.artistName,
            artistName = record.artistName,
            imageUrl = server?.imageUrl,
            state = state,
            isTrack = !record.albumRequest,
            atMillis = maxOf(record.createdAtMillis, server?.requestedAtMillis ?: 0L),
            jobIds = if (server?.canControl == false) emptyList()
                else (server?.identity ?: record.operation.identity)?.jobIds.orEmpty().map { it.value },
            awaitingReview = server?.status == "blocked",
        )
    }
    val server = pending.filterNot { it.cancelled() }.map { item ->
        ForkRequestRowUi(
            id = "remote:${item.id}",
            title = item.displayTitle() ?: item.artistName ?: "Solicitud",
            subtitle = item.artistName ?: if (item.kind == "playlist_import") "Playlist" else "Aurral",
            artistName = item.artistName.orEmpty(),
            imageUrl = item.imageUrl,
            state = forkRequestVisualState(acquisitionPhase(item.status)),
            isTrack = item.trackName != null,
            atMillis = item.requestedAtMillis ?: 0L,
            jobIds = if (item.canControl) item.identity?.jobIds.orEmpty().map { it.value } else emptyList(),
            awaitingReview = item.status == "blocked",
        )
    }
    // Un id repetido por el servidor cerraría la app al pintar la lista.
    return (mine + server).distinctBy { it.id }.sortedByDescending { it.atMillis }
}

private fun ProviderDiscoveryActivity.displayTitle(): String? = trackName ?: title?.takeIf { it.isNotBlank() }

private fun ProviderDiscoveryActivity.matches(record: DiscoveryAcquisitionRecord): Boolean {
    val wanted = record.operation.identity
    val group = wanted?.requestGroupId
    if (group != null && identity?.requestGroupId == group) return true
    if (wanted != null && identity?.jobIds.orEmpty().any { it in wanted.jobIds }) return true
    if (record.albumRequest) return trackName == null && record.releaseId != null && releaseGroupMbid?.value == record.releaseId
    return trackName != null && trackName.equals(record.trackTitle, ignoreCase = true) &&
        artistName.equals(record.artistName, ignoreCase = true)
}
