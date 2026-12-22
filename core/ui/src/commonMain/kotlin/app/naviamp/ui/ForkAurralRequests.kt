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
)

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
    val mine = acquisitions.sortedByDescending { it.createdAtMillis }.map { record ->
        val same = pending.filter { it.matches(record) }
        pending.removeAll(same)
        val server = same.firstOrNull()
        val own = forkRequestVisualState(record.phase)
        val state = server?.let { forkRequestVisualState(acquisitionPhase(it.status)) }
            // "Disponible" en la biblioteca manda sobre un historial antiguo del servidor.
            ?.takeUnless { own == ForkAurralRequestVisualState.Available || it == ForkAurralRequestVisualState.Review && server.status == null }
            ?: own
        ForkRequestRowUi(
            id = "local:${record.id}",
            title = record.trackTitle ?: record.releaseTitle ?: server?.displayTitle() ?: record.artistName,
            subtitle = record.artistName,
            artistName = record.artistName,
            imageUrl = server?.imageUrl,
            state = state,
            isTrack = !record.albumRequest,
        )
    }
    val server = pending.map { item ->
        ForkRequestRowUi(
            id = "remote:${item.id}",
            title = item.displayTitle() ?: item.artistName ?: "Solicitud",
            subtitle = item.artistName ?: if (item.kind == "playlist_import") "Playlist" else "Aurral",
            artistName = item.artistName.orEmpty(),
            imageUrl = item.imageUrl,
            state = forkRequestVisualState(acquisitionPhase(item.status)),
            isTrack = item.trackName != null,
        )
    }
    // Un id repetido por el servidor cerraría la app al pintar la lista.
    return (mine + server).distinctBy { it.id }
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
