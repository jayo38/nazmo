package app.naviamp.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.isInternetRadioTrack
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.provider.ForkDevice
import app.naviamp.domain.provider.ForkElsewhere
import app.naviamp.domain.provider.ForkSavedQueue
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.forkActive
import app.naviamp.domain.provider.forkContinuation
import app.naviamp.domain.provider.isDiscoveryPreview
import app.naviamp.app.NaviampLivePlaybackController
import app.naviamp.ui.ForkElsewhereUi
import app.naviamp.ui.ForkUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.TimeSource

/** Fork: mientras la app está a la vista, sigue lo que pasa con esta cuenta en otros aparatos. */
class ForkOtherDevices internal constructor(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val home: NaviampCoreHomeController,
    private val playlists: NaviampCorePlaylistBrowseController,
    private val playback: NaviampLivePlaybackController,
    private val scope: CoroutineScope,
    private val pauseHere: () -> Unit,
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
        val playing = MutableStateFlow(playback.state.value.playbackState == PlaybackState.Playing)
        launch {
            playback.state.map { it.playbackState == PlaybackState.Playing }.distinctUntilChanged()
                .collect { ForkUi.playingHere = it; playing.value = it }
        }
        // Aparte: con datos lentos, listas e historial no pueden retrasar la tarjeta.
        launch {
            while (isActive) {
                if (online() != null) {
                    quietly { playlists.forkRefreshIfChanged() }
                    quietly { home.forkMergeServerHistory() }
                }
                delay(HistoryMillis)
            }
        }
        while (isActive) {
            val provider = online()
            var answered = true
            if (provider == null) ForkUi.elsewhere = null
            else quietly { answered = look(provider) }
            // Si aquí suena algo la tarjeta no se ve: se pregunta menos, y en cuanto se para se mira enseguida.
            val here = playing.value
            withTimeoutOrNull(if (!answered) RetryMillis else if (here) PlayingPollMillis else PollMillis) {
                playing.first { it != here }
            }
        }
    }

    private fun online(): MediaProvider? = providerSource.current()
        ?.takeUnless { stateStore.state.value.shell.connectionSettings.connection.offline }

    private var queue: ForkSavedQueue? = null
    private var queueFor: List<Pair<String, TrackId>>? = null
    private var queueTries = 0

    /** Devuelve si el servidor contestó. Al volver a la app, el iPhone puede dejar la primera petición colgada. */
    private suspend fun look(provider: MediaProvider): Boolean {
        val asked = TimeSource.Monotonic.markNow()
        val found = withTimeoutOrNull(AnswerMillis) { provider.forkPlayingElsewhere() } ?: return false
        // El segundo que dice el servidor es de mitad de camino, no de cuando llega la respuesta.
        val seenAt = asked + asked.elapsedNow() / 2
        val cover = { id: String? -> id?.let(provider::coverArtUrl) }
        // La cola pesa: solo se pide al cambiar algo, y se insiste un poco si el otro aún no la ha guardado.
        val key = found.map { it.player to it.track.id }
        val changed = key != queueFor
        if (changed) { queueFor = key; queueTries = 0 }
        // Con varios no se enseña nada hasta saber cuál es el bueno: un aparato cerrado sigue «sonando» un rato.
        if (!changed || found.size < 2) show(forkActive(found, queue), queue, seenAt, cover)
        val other = forkActive(found, queue)
        if (other != null && (changed && found.size > 1 || queue?.indexFor(other) == null && queueTries < QueueTries)) {
            queueTries++
            quietly { withTimeoutOrNull(AnswerMillis) { provider.forkSavedQueue() }?.let { queue = it } }
            show(forkActive(found, queue), queue, seenAt, cover)
        }
        return true
    }

    private var taking = false
    /** Cuándo se siguió aquí la música de otro: mientras aquel se para, este no se para por él. */
    private var takenAt: TimeSource.Monotonic.ValueTimeMark? = null

    private fun show(other: ForkElsewhere?, queue: ForkSavedQueue?, seenAt: TimeSource.Monotonic.ValueTimeMark, cover: (String?) -> String?) {
        if (taking) return
        ForkUi.continueElsewhere = { if (other != null && !taking) scope.launch { take(other, queue, seenAt) } }
        ForkUi.elsewhere = other?.let {
            ForkElsewhereUi(it.track.title, it.track.artistName, cover(it.track.coverArtId), whereText(it), it.paused)
        }
    }

    /** Sigue aquí lo del otro aparato. Se pregunta en el momento: la tarjeta puede llevar un rato sin renovarse. */
    private suspend fun take(shown: ForkElsewhere, known: ForkSavedQueue?, shownAt: TimeSource.Monotonic.ValueTimeMark) {
        taking = true
        try {
            var other = shown
            var saved = known
            var seenAt = shownAt
            var fresh = shownAt.elapsedNow().inWholeMilliseconds < FreshMillis
            val provider = online()
            if (!fresh) ForkUi.elsewhere = ForkUi.elsewhere?.copy(connecting = true)
            if (!fresh && provider != null) quietly {
                val asked = TimeSource.Monotonic.markNow()
                withTimeoutOrNull(TakeAnswerMillis) { provider.forkPlayingElsewhere() }?.find { it.player == shown.player }?.let {
                    other = it; seenAt = asked + asked.elapsedNow() / 2; fresh = true
                }
            }
            if (saved?.indexFor(other) == null && provider != null) {
                ForkUi.elsewhere = ForkUi.elsewhere?.copy(connecting = true)
                quietly { withTimeoutOrNull(TakeAnswerMillis) { provider.forkSavedQueue() }?.let { saved = it } }
            }
            takenAt = TimeSource.Monotonic.markNow()
            val next = forkContinuation(other, saved, seenAt.elapsedNow().inWholeMilliseconds / 1_000.0, fresh)
            playFrom(next.tracks, next.index, next.seconds)
        } finally {
            taking = false
            ForkUi.elsewhere = null
        }
    }

    /**
     * Si otro aparato ha seguido lo que suena aquí, este se para solo. Se nota en que los dos llevan la misma canción
     * por el mismo sitio y en que la última cola guardada es la del otro. También con la pantalla apagada.
     */
    suspend fun yieldToOthers() {
        if (ForkDevice.tag.isBlank()) return
        playback.state.map { it.playbackState == PlaybackState.Playing }.distinctUntilChanged().collectLatest { playing ->
            while (playing) {
                delay(YieldMillis)
                quietly {
                    if ((takenAt?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE) < TakenMillis) return@quietly
                    val provider = online() ?: return@quietly
                    val mine = playback.state.value
                    val track = mine.queue.current ?: return@quietly
                    val found = withTimeoutOrNull(AnswerMillis) { provider.forkPlayingElsewhere() } ?: return@quietly
                    val here = playback.state.value.progress.positionSeconds ?: return@quietly
                    val followers = found.filter {
                        !it.paused && it.kind != null && it.track.id == track.id && abs(it.positionSeconds - here) < SamePlaceSeconds
                    }
                    if (followers.isEmpty()) return@quietly
                    val saved = withTimeoutOrNull(AnswerMillis) { provider.forkSavedQueue() } ?: return@quietly
                    if (followers.any(saved::isFrom) && playback.state.value.queue.current?.id == track.id) pauseHere()
                }
            }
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
        const val PollMillis = 6_000L
        const val PlayingPollMillis = 20_000L
        const val RetryMillis = 2_000L
        const val AnswerMillis = 8_000L
        const val HistoryMillis = 30_000L
        const val QueueTries = 4
        const val FreshMillis = 2_500L
        const val TakeAnswerMillis = 4_000L
        const val YieldMillis = 5_000L
        const val TakenMillis = 12_000L
        const val SamePlaceSeconds = 8.0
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
