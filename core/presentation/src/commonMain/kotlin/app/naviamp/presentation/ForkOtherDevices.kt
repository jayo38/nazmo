package app.naviamp.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.provider.ForkDevice
import app.naviamp.domain.provider.ForkElsewhere
import app.naviamp.app.NaviampLivePlaybackController
import app.naviamp.ui.ForkElsewhereUi
import app.naviamp.ui.ForkUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** Fork: mientras la app está a la vista, sigue lo que pasa con esta cuenta en otros aparatos. */
class ForkOtherDevices internal constructor(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val home: NaviampCoreHomeController,
    private val playlists: NaviampCorePlaylistBrowseController,
    private val playback: NaviampLivePlaybackController,
    private val playFrom: (app.naviamp.domain.Track, Double) -> Unit,
) {
    suspend fun follow(): Unit = coroutineScope {
        launch {
            playback.state.map { it.playbackState == PlaybackState.Playing }.distinctUntilChanged()
                .collect { ForkUi.playingHere = it }
        }
        var round = 0
        while (isActive) {
            val provider = providerSource.current()
            if (provider == null || stateStore.state.value.shell.connectionSettings.connection.offline) {
                ForkUi.elsewhere = null
            } else {
                quietly { show(provider.forkPlayingElsewhere()) { id -> id?.let(provider::coverArtUrl) } }
                if (round++ % 2 == 0) {
                    quietly { playlists.forkRefreshIfChanged() }
                    quietly { home.forkMergeServerHistory() }
                }
            }
            delay(PollMillis)
        }
    }

    private fun show(found: List<ForkElsewhere>, cover: (String?) -> String?) {
        // Primero lo que suena; si no, lo que está en pausa.
        val other = found.firstOrNull { !it.paused } ?: found.firstOrNull()
        val seenAt = TimeSource.Monotonic.markNow()
        ForkUi.continueElsewhere = {
            if (other != null) {
                // Sin volver a preguntar: el iPhone solo deja sonar justo al pulsar.
                val passed = if (other.paused) 0.0 else seenAt.elapsedNow().inWholeMilliseconds / 1_000.0
                val length = other.track.durationSeconds?.toDouble() ?: Double.MAX_VALUE
                val from = (other.positionSeconds + passed).takeIf { it < length - 2 } ?: 0.0
                ForkUi.elsewhere = null
                playFrom(other.track, from)
            }
        }
        ForkUi.elsewhere = other?.let {
            ForkElsewhereUi(it.track.title, it.track.artistName, cover(it.track.coverArtId), whereText(it), it.paused)
        }
    }

    private fun whereText(other: ForkElsewhere): String = when (val kind = other.kind) {
        null -> if (other.isNazmo) "la app de Nazmo" else "otro aparato"
        "Navegador" -> if (ForkDevice.tag.startsWith(kind)) "otro navegador" else "el ordenador"
        else -> if (ForkDevice.tag.startsWith(kind)) "otro $kind" else "el $kind"
    }

    private suspend fun quietly(work: suspend () -> Unit) {
        try { work() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }

    private companion object { const val PollMillis = 15_000L }
}

@Composable
internal fun ForkFollowOtherDevices(core: NaviampCore) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Al volver a la app se mira enseguida; con la pantalla apagada no se pregunta nada.
    LaunchedEffect(core, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { core.forkOtherDevices.follow() }
    }
}
