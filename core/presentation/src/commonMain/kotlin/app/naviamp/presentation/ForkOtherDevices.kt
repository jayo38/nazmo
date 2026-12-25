package app.naviamp.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.naviamp.domain.Track
import app.naviamp.domain.isInternetRadioTrack
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.provider.ForkDevice
import app.naviamp.domain.provider.ForkElsewhere
import app.naviamp.domain.provider.ForkSavedQueue
import app.naviamp.domain.provider.isDiscoveryPreview
import app.naviamp.app.NaviampLivePlaybackController
import app.naviamp.ui.ForkElsewhereUi
import app.naviamp.ui.ForkUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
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
    private val playFrom: (List<Track>, Int, Double) -> Unit,
) {
    /**
     * Deja la cola de aquí en el servidor cada vez que cambia, para poder seguirla en otro aparato.
     * Va aparte de [follow]: también con la pantalla apagada.
     */
    suspend fun shareQueue() {
        playback.state.distinctUntilChanged { a, b -> a.queue === b.queue && a.playbackState == b.playbackState }.map { live ->
            val current = live.queue.current
            if (live.playbackState != PlaybackState.Playing || current == null || !shareable(current)) null
            else live.queue.tracks.map { it.id } to live.queue.currentIndex
        }.filterNotNull().distinctUntilChanged().collectLatest { (ids, index) ->
            delay(ShareDelayMillis)
            val provider = providerSource.current() ?: return@collectLatest
            if (stateStore.state.value.shell.connectionSettings.connection.offline) return@collectLatest
            val tracks = playback.state.value.queue.tracks.takeIf { it.size == ids.size } ?: return@collectLatest
            // Un trozo alrededor de la que suena: basta para seguir y la petición no se hace enorme.
            val near = tracks.subList((index - 20).coerceAtLeast(0), (index + 130).coerceAtMost(tracks.size)).filter(::shareable)
            quietly { provider.forkSaveQueue(near.map { it.id }, ids[index]) }
        }
    }

    private fun shareable(track: Track) = !track.isInternetRadioTrack() && !track.id.isDiscoveryPreview()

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
                quietly {
                    val found = provider.forkPlayingElsewhere()
                    // Primero lo que suena; si no, lo que está en pausa.
                    val other = found.firstOrNull { !it.paused } ?: found.firstOrNull()
                    val seenAt = TimeSource.Monotonic.markNow()
                    var queue: ForkSavedQueue? = null
                    if (other != null) quietly { queue = provider.forkSavedQueue() }
                    show(other, queue, seenAt) { id -> id?.let(provider::coverArtUrl) }
                }
                if (round++ % 2 == 0) {
                    quietly { playlists.forkRefreshIfChanged() }
                    quietly { home.forkMergeServerHistory() }
                }
            }
            delay(PollMillis)
        }
    }

    private fun show(other: ForkElsewhere?, queue: ForkSavedQueue?, seenAt: TimeSource.Monotonic.ValueTimeMark, cover: (String?) -> String?) {
        ForkUi.continueElsewhere = {
            if (other != null) {
                // Sin volver a preguntar: el iPhone solo deja sonar justo al pulsar.
                val passed = if (other.paused) 0.0 else seenAt.elapsedNow().inWholeMilliseconds / 1_000.0
                val length = other.track.durationSeconds?.toDouble() ?: Double.MAX_VALUE
                val from = other.positionSeconds + passed
                val index = queue?.indexFor(other)
                ForkUi.elsewhere = null
                when {
                    queue == null || index == null -> playFrom(listOf(other.track), 0, from.takeIf { it < length - 2 } ?: 0.0)
                    from < length - 2 -> playFrom(queue.tracks, index, from)
                    // Desde la última vez que se miró, el otro ya ha pasado a la siguiente.
                    else -> playFrom(queue.tracks, (index + 1).coerceAtMost(queue.tracks.lastIndex), 0.0)
                }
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

    private companion object {
        const val PollMillis = 15_000L
        const val ShareDelayMillis = 1_500L
    }
}

@Composable
internal fun ForkFollowOtherDevices(core: NaviampCore) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Al volver a la app se mira enseguida; con la pantalla apagada no se pregunta nada.
    LaunchedEffect(core, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { core.forkOtherDevices.follow() }
    }
}
