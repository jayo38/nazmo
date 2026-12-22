package app.naviamp.presentation

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Product visibility/lifecycle policy is shared; hosts only supply their normal lifecycle. */
@Composable
internal fun NaviampDiscoveryAcquisitionRefresh(core: NaviampCore, state: NaviampCoreState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var started by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> started = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val discovery = state.shell.home.providerDiscovery
    val searchHasActiveRequests = state.shell.shellChrome.selectedRoute == app.naviamp.ui.SharedRoute.Search && (
        state.shell.search.results.unifiedTracks.any {
            it is app.naviamp.ui.ForkSearchTrackEntry.Remote &&
                it.requestState in setOf(app.naviamp.ui.ForkAurralRequestVisualState.Requested, app.naviamp.ui.ForkAurralRequestVisualState.Downloading)
        } || state.shell.search.results.unifiedAlbums.any {
            it is app.naviamp.ui.ForkSearchAlbumEntry.Remote &&
                it.requestState in setOf(app.naviamp.ui.ForkAurralRequestVisualState.Requested, app.naviamp.ui.ForkAurralRequestVisualState.Downloading)
        }
    )
    val visible = discovery?.requestsOpen == true || discovery?.artistPage == true || searchHasActiveRequests ||
        state.shell.home.aurralPlaylist?.requestStates?.values?.any { it.inProgress } == true
    LaunchedEffect(core, started, visible, discovery?.sourceGeneration, discovery?.requestsOpen, discovery?.artistDetail?.artist?.id,
        discovery?.releasePage?.release?.id, discovery?.artistDetail?.actionBusy, searchHasActiveRequests, visible) {
        if (started && visible && discovery?.artistDetail?.actionBusy != true) core.maintainDiscoveryAcquisitions()
    }
}
