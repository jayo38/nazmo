package app.naviamp.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.naviamp.app.NaviampLivePlaybackController
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.isInternetRadioTrack
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.provider.PlaybackReportState
import app.naviamp.domain.provider.ForkDevice
import app.naviamp.domain.provider.ForkElsewhere
import app.naviamp.domain.provider.ForkSavedQueue
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.isDiscoveryPreview
import app.naviamp.ui.ForkUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * Fork: una sola sesión por cuenta, como Spotify. Manda el último aparato en el que se dio al play: al empezar guarda
 * su cola en Navidrome (queda apuntado quién fue). El que sonaba lo ve y se para; el que está parado enseña lo mismo en
 * su reproductor, listo para seguir por donde va. Solo entre aparatos con nombre propio ([ForkDevice.tag]).
 */
class ForkOtherDevices internal constructor(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val home: NaviampCoreHomeController,
    private val playlists: NaviampCorePlaylistBrowseController,
    private val playback: NaviampLivePlaybackController,
    private val player: NaviampCorePlaybackController,
    private val pauseHere: () -> Unit,
) {
    /** Este aparato es el que manda: el servidor ya sabe que aquí se dio al play el último. */
    private var claimed = false
    private var othersPlaying = false

    private fun online(): MediaProvider? = providerSource.current()
        ?.takeUnless { stateStore.state.value.shell.let { it.connectionSettings.connection.offline || it.cache.settings.offlineModeEnabled } }

    private fun shareable(track: Track) = !track.isInternetRadioTrack() && !track.id.isDiscoveryPreview()

    private fun soundingHere() = playback.state.value.playbackState.let { it == PlaybackState.Playing || it == PlaybackState.Loading }

    // ---- El que suena ----

    /** Va aparte de [follow]: también con la pantalla apagada. */
    suspend fun lead(): Unit = coroutineScope {
        if (ForkDevice.tag.isBlank()) return@coroutineScope
        launch {
            playback.state.map { it.playbackState == PlaybackState.Playing || it.playbackState == PlaybackState.Loading }
                .distinctUntilChanged().collectLatest { sounding ->
                    if (sounding) { ForkUi.elsewhere = null; shown = null; live = null; leadWhileSounding() }
                    else if (claimed) {
                        // Se ha parado a mano: se apunta por dónde iba, para seguir en otro aunque este se cierre.
                        claimed = false
                        quietly { save() }
                    }
                }
        }
        launch {
            playback.state.map { live -> live.queue.tracks.map { it.id } to live.queue.currentIndex }.distinctUntilChanged()
                .collectLatest {
                    delay(ShareDelayMillis)
                    if (claimed && !othersPlaying) quietly { save() }
                }
        }
    }

    private suspend fun leadWhileSounding() {
        claimed = false
        othersPlaying = false
        // Primero se apunta que manda este. Hasta que conste no se cede: el servidor aún nombraría al anterior.
        while (true) {
            var saved = false
            quietly { saved = withTimeoutOrNull(AnswerMillis) { save() } == true }
            if (saved) break
            delay(LeadPollMillis)
        }
        claimed = true
        var lastSave = TimeSource.Monotonic.markNow()
        var checks = 0
        while (true) {
            delay(LeadPollMillis)
            quietly {
                val provider = online() ?: return@quietly
                val others = withTimeoutOrNull(AnswerMillis) { provider.forkPlayingElsewhere() } ?: return@quietly
                othersPlaying = others.any { !it.paused && it.kind != null }
                if (!othersPlaying) {
                    checks = 0
                    if (lastSave.elapsedNow().inWholeMilliseconds > PositionSaveMillis) {
                        lastSave = TimeSource.Monotonic.markNow()
                        save()
                    }
                    return@quietly
                }
                // Puede ser uno cerrado de golpe, que sigue «sonando» en Navidrome: con el tiempo se pregunta menos.
                checks++
                if (checks > 5 && checks % 3 != 0) return@quietly
                val owner = withTimeoutOrNull(AnswerMillis) { provider.forkSavedQueue() } ?: return@quietly
                if (owner.isOwn || ForkDevice.kindOf(owner.savedBy) == null) return@quietly
                claimed = false // lo ha cogido otro: no se guarda nada, o se le quitaría
                pauseHere()
            }
        }
    }

    /** Un trozo alrededor de la que suena: basta para seguir y la petición no se hace enorme. */
    private suspend fun save(): Boolean {
        val provider = online() ?: return false
        val live = playback.state.value
        val current = live.queue.current ?: return false
        if (!shareable(current)) return false
        val index = live.queue.currentIndex
        val near = live.queue.tracks.subList((index - 20).coerceAtLeast(0), (index + 130).coerceAtMost(live.queue.tracks.size))
        provider.forkSaveQueue(near.filter(::shareable).map { it.id }, current.id, playback.progress.value.positionSeconds ?: 0.0)
        return true
    }

    // ---- El que está parado ----

    private var shown: Mirror? = null
    private var saved: ForkSavedQueue? = null
    private var savedFor: Any? = null
    private var savedTries = 0
    private var lookedAt: TimeSource.Monotonic.ValueTimeMark? = null
    private var visible = false

    private data class Mirror(val by: String, val ids: List<TrackId>, val index: Int, val restores: Int)

    suspend fun follow(): Unit = coroutineScope {
        // Aparte: con datos lentos, listas e historial no pueden retrasar el reproductor.
        launch {
            while (isActive) {
                if (online() != null) {
                    quietly { playlists.forkRefreshIfChanged() }
                    quietly { home.forkMergeServerHistory() }
                }
                delay(HistoryMillis)
            }
        }
        if (ForkDevice.tag.isBlank()) return@coroutineScope
        savedFor = null // al volver a la app se mira todo otra vez
        lookedAt = null
        launch { try { visible = true; awaitCancellation() } finally { visible = false } }
        launch {
            // El segundo avanza aquí solo; así el play sale siempre por donde va el otro, sin preguntar nada.
            while (isActive) {
                delay(1_000)
                tick()
            }
        }
        while (isActive) {
            var answered = true
            val provider = online()
            if (provider == null) ForkUi.elsewhere = null
            else if (!soundingHere()) quietly { answered = look(provider) }
            val sounding = soundingHere()
            withTimeoutOrNull(if (answered) PollMillis else RetryMillis) {
                playback.state.first { (it.playbackState == PlaybackState.Playing || it.playbackState == PlaybackState.Loading) != sounding }
            }
        }
    }

    private var live: Pair<ForkElsewhere, TimeSource.Monotonic.ValueTimeMark>? = null

    private fun tick() {
        val (other, seenAt) = live ?: return
        if (soundingHere() || other.paused || shown == null) return
        val length = other.track.durationSeconds?.toDouble() ?: return
        player.forkMirrorPosition((other.positionSeconds + seenAt.elapsedNow().inWholeMilliseconds / 1_000.0).coerceAtMost(length - 1))
    }

    /** Devuelve si el servidor contestó. Al volver a la app, el iPhone puede dejar la primera petición colgada. */
    private suspend fun look(provider: MediaProvider): Boolean {
        val asked = TimeSource.Monotonic.markNow()
        val found = withTimeoutOrNull(AnswerMillis) { provider.forkPlayingElsewhere() } ?: return false
        // El segundo que dice el servidor es de mitad de camino, no de cuando llega la respuesta.
        val seenAt = asked + asked.elapsedNow() / 2
        // La cola pesa: solo se pide al cambiar algo, y se insiste un poco por si el otro aún la está guardando.
        val key = found.map { Triple(it.player, it.track.id, it.paused) }
        if (key != savedFor) { savedFor = key; savedTries = 0 }
        val known = saved
        val unclear = known == null || found.any { !it.paused && it.kind != null && !known.isFrom(it) } ||
            found.any { known.isFrom(it) && known.indexFor(it) == null }
        if (savedTries == 0 || unclear && savedTries < SavedTries) {
            savedTries++
            saved = withTimeoutOrNull(AnswerMillis) { provider.forkSavedQueue() } ?: return false
        }
        lookedAt = TimeSource.Monotonic.markNow()
        val queue = saved
        // Mientras se preguntaba se pudo dar al play aquí. La radio por internet y las muestras no se tocan.
        if (soundingHere() || playback.state.value.currentStation != null) return true
        if (queue == null || queue.isOwn || ForkDevice.kindOf(queue.savedBy) == null) {
            live = null
            ForkUi.elsewhere = null
            return true
        }
        val other = found.find(queue::isFrom)
        val index = other?.let(queue::indexFor) ?: queue.tracks.indexOfFirst { it.id.value == queue.currentId }.coerceAtLeast(0)
        val seconds = if (other != null && queue.indexFor(other) != null) other.positionSeconds else queue.positionSeconds
        live = other?.let { it to seenAt }
        val mirror = Mirror(queue.savedBy, queue.tracks.map { it.id }, index, player.forkRestores)
        if (mirror != shown) {
            player.forkMirror(queue.tracks, index, seconds)
            shown = mirror
        } else if (other != null) player.forkMirrorPosition(seconds)
        ForkUi.elsewhere = other?.takeUnless { it.paused }?.let(::whereText)
        return true
    }

    /** Antes del play: si hace rato que no se mira (se acaba de abrir la app), primero se mira qué suena de verdad. */
    suspend fun beforePlay() {
        if (!needsLookBeforePlay()) return
        val provider = online() ?: return
        quietly { withTimeoutOrNull(BeforePlayMillis) { look(provider) } }
    }

    /** Con la app sin verse (cascos, pantalla de bloqueo) se sigue sin más lo que hay en pausa aquí. */
    fun needsLookBeforePlay(): Boolean = ForkDevice.tag.isNotBlank() && !soundingHere() && online() != null &&
        (visible || playback.state.value.playbackState != PlaybackState.Paused) &&
        (lookedAt?.elapsedNow()?.inWholeMilliseconds ?: Long.MAX_VALUE) >= FreshMillis

    /** Dice cuál es solo si se distingue del de aquí: entre dos iPhone, «otro dispositivo». */
    private fun whereText(other: ForkElsewhere): String {
        val kind = other.kind?.takeUnless { ForkDevice.tag.startsWith(it) } ?: return "Sonando en otro dispositivo"
        return "Sonando en el " + when (kind) {
            "Navegador", "PC" -> "ordenador"
            "Android" -> "móvil Android"
            else -> kind
        }
    }

    /** Al cerrar la app: se deja dicho por dónde iba y que aquí ya no suena. */
    suspend fun leave() {
        if (ForkDevice.tag.isBlank() || !claimed) return
        claimed = false
        val provider = online() ?: return
        val track = playback.state.value.queue.current ?: return
        val seconds = playback.progress.value.positionSeconds
        quietly { withTimeoutOrNull(LeaveMillis) { save(); provider.reportPlaybackState(track.id, PlaybackReportState.Stopped, seconds) } }
    }

    private suspend fun quietly(work: suspend () -> Unit) {
        try { work() } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { }
    }

    private companion object {
        const val LeadPollMillis = 2_000L
        const val PositionSaveMillis = 30_000L
        const val ShareDelayMillis = 1_500L
        const val PollMillis = 3_000L
        const val RetryMillis = 1_500L
        const val AnswerMillis = 8_000L
        const val HistoryMillis = 30_000L
        const val SavedTries = 4
        const val FreshMillis = 6_000L
        const val BeforePlayMillis = 3_000L
        const val LeaveMillis = 1_500L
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
