@file:OptIn(ExperimentalWasmJsInterop::class)

package app.naviamp.web

import app.naviamp.domain.bass.BassAudioBackend
import app.naviamp.domain.bass.BassStreamHandle
import app.naviamp.domain.playback.EqualizerPlaybackEngine
import app.naviamp.domain.playback.EqualizerSettings
import app.naviamp.domain.playback.ForkDirectUrlPlaybackEngine
import app.naviamp.domain.playback.OutputFadePlaybackEngine
import app.naviamp.domain.playback.PlaybackFailureReason
import app.naviamp.domain.playback.PlaybackProgress
import app.naviamp.domain.playback.PlaybackRequest
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.playback.PlaybackStreamMetadata
import app.naviamp.domain.playback.PreviewPlaybackEngine
import app.naviamp.domain.playback.downloadFallbackRequest
import app.naviamp.presentation.NaviampExternalPlaybackAudioEvent
import app.naviamp.presentation.NaviampExternalPlaybackSnapshot
import app.naviamp.presentation.NaviampExternalPlaybackState
import app.naviamp.presentation.NaviampExternalPlaybackSurface
import app.naviamp.presentation.NaviampExternalPlaybackSurfaceAction
import app.naviamp.presentation.NaviampExternalPlaybackSurfaceCommand
import app.naviamp.ui.NaviampExternalPlaybackLabels
import kotlinx.coroutines.CoroutineScope

/** El reproductor del navegador. Cola, radios y cola inteligente siguen siendo de la app. */
internal class WebPlaybackEngine : OutputFadePlaybackEngine, ForkDirectUrlPlaybackEngine, PreviewPlaybackEngine,
    EqualizerPlaybackEngine {
    override val name = "Navegador"
    override val supportsPause = true
    override val supportsSeek = true
    override val supportsGapless = false
    override val supportsCrossfade = false
    override val supportsReplayGain = false
    override val supportsSoftwareVolume = true
    override val prefersOriginalStream = false
    override val supportsEqualizer = !isApplePhone()
    private var volume = 1.0
    private var fade = 1.0

    override fun play(
        scope: CoroutineScope,
        request: PlaybackRequest,
        onStateChanged: (PlaybackState) -> Unit,
        onProgressChanged: (PlaybackProgress) -> Unit,
        onMetadataChanged: (PlaybackStreamMetadata) -> Unit,
    ) {
        onStateChanged(PlaybackState.Loading)
        applyVolume()
        nazmoAudio.poner(request.url, request.startPositionSeconds ?: 0.0) { event, detail ->
            when (event) {
                "suena" -> {
                    // Primero por dónde va: si arranca a mitad, Navidrome tiene que saberlo.
                    onProgressChanged(PlaybackProgress(nazmoAudio.posicion(), nazmoAudio.duracion().takeIf { it > 0 }))
                    onStateChanged(PlaybackState.Playing)
                }
                "carga" -> onStateChanged(PlaybackState.Loading)
                "pausa" -> onStateChanged(PlaybackState.Paused)
                "fin" -> onStateChanged(PlaybackState.Finished)
                "tiempo" -> onProgressChanged(
                    PlaybackProgress(nazmoAudio.posicion(), nazmoAudio.duracion().takeIf { it > 0 }),
                )
                "error" -> request.downloadFallbackRequest(nazmoAudio.posicion())
                    ?.let { play(scope, it, onStateChanged, onProgressChanged, onMetadataChanged) }
                    ?: onStateChanged(
                        PlaybackState.Error(
                            "El navegador no puede reproducir esta canción ($detail)",
                            PlaybackFailureReason.UnsupportedFormat.takeIf { detail == "3" || detail == "4" },
                        ),
                    )
            }
        }
    }

    override fun pause() = nazmoAudio.pausar()
    override fun resume() = nazmoAudio.seguir()
    override fun seek(positionSeconds: Double) = nazmoAudio.saltar(positionSeconds)
    override fun stop() = nazmoAudio.parar()
    override fun setEqualizer(settings: EqualizerSettings) {
        if (supportsEqualizer) nazmoAudio.ecualizar(settings.enabled, settings.normalized().bandsDb.joinToString(","))
    }
    override fun setVolume(percent: Int) { volume = percent / 100.0; applyVolume() }
    override fun setOutputFadeFactor(factor: Float) { fade = factor.toDouble(); applyVolume() }
    private fun applyVolume() = nazmoAudio.volumen(volume * fade)

    override suspend fun forkTemporaryUrl(load: suspend (write: (ByteArray, Int) -> Unit) -> Unit): String {
        val parts = nazmoArchivos.empezar()
        load { bytes, count -> if (count > 0) nazmoArchivos.anadir(parts, bytes.toJsBytes(count)) }
        return nazmoArchivos.temporal(parts)
    }

    // Muestras de 30 s: suenan aparte, sin tocar la canción de la cola.
    override fun playPreview(
        scope: CoroutineScope,
        request: PlaybackRequest,
        verifyNetworkCertificates: Boolean,
        volumePercent: Int,
        onStateChanged: (PlaybackState) -> Unit,
    ) {
        onStateChanged(PlaybackState.Loading)
        nazmoMuestra.volumen(volumePercent / 100.0)
        nazmoMuestra.poner(request.url, 0.0) { event, _ ->
            when (event) {
                "suena" -> onStateChanged(PlaybackState.Playing)
                "pausa" -> onStateChanged(PlaybackState.Paused)
                "fin" -> onStateChanged(PlaybackState.Finished)
                "error" -> onStateChanged(PlaybackState.Error("No se puede escuchar la muestra"))
            }
        }
    }
    override fun pausePreview() = nazmoMuestra.pausar()
    override fun resumePreview() = nazmoMuestra.seguir()
    override fun stopPreview() = nazmoMuestra.parar()
}

/** En la web no hay BASS: la forma de onda se queda sin analizar. */
internal object NoBass : BassAudioBackend {
    private fun <T> none(): Result<T> = Result.failure(UnsupportedOperationException("Sin BASS en la web"))
    override fun createFileDecodeStream(path: String): Result<BassStreamHandle> = none()
    override fun createUrlDecodeStream(url: String): Result<BassStreamHandle> = none()
    override fun lengthBytes(stream: BassStreamHandle): Long? = null
    override fun readFloatData(stream: BassStreamHandle, buffer: FloatArray): Result<Int> = none()
    override fun freeStream(stream: BassStreamHandle): Result<Unit> = Result.success(Unit)
}

/** Botones y carátula de la pantalla de bloqueo. La carátula es una dirección temporal del navegador. */
internal class WebPlaybackSurface : NaviampExternalPlaybackSurface<String> {
    private var artwork: String? = null
    private var shown: List<String?>? = null
    private lateinit var command: (NaviampExternalPlaybackSurfaceCommand) -> Boolean

    override fun attach(
        command: (NaviampExternalPlaybackSurfaceCommand) -> Boolean,
        audioEvent: (NaviampExternalPlaybackAudioEvent) -> Unit,
    ) {
        this.command = command
        nazmoTeclas { key ->
            this.command(
                when (key) {
                    "siguiente" -> NaviampExternalPlaybackSurfaceCommand.Next
                    "anterior" -> NaviampExternalPlaybackSurfaceCommand.Previous
                    else -> NaviampExternalPlaybackSurfaceCommand.Toggle
                },
            )
        }
    }

    override fun decodeArtwork(bytes: ByteArray): String? =
        if (bytes.isEmpty()) null else nazmoMedia.imagen(bytes.toJsBytes())

    override fun publish(
        snapshot: NaviampExternalPlaybackSnapshot,
        actions: Set<NaviampExternalPlaybackSurfaceAction>,
        artwork: String?,
        labels: NaviampExternalPlaybackLabels,
    ) {
        action("play", NaviampExternalPlaybackSurfaceAction.Play in actions) { NaviampExternalPlaybackSurfaceCommand.Play }
        action("pause", NaviampExternalPlaybackSurfaceAction.Pause in actions) { NaviampExternalPlaybackSurfaceCommand.Pause }
        action("previoustrack", NaviampExternalPlaybackSurfaceAction.Previous in actions) { NaviampExternalPlaybackSurfaceCommand.Previous }
        action("nexttrack", NaviampExternalPlaybackSurfaceAction.Next in actions) { NaviampExternalPlaybackSurfaceCommand.Next }
        action("seekto", NaviampExternalPlaybackSurfaceAction.Seek in actions) { NaviampExternalPlaybackSurfaceCommand.Seek(it) }
        val item = snapshot.current
        val next = listOf(item?.title, item?.subtitle, item?.albumTitle, artwork)
        if (next != shown) {
            shown = next
            nazmoMedia.datos(item?.title, item?.subtitle.orEmpty(), item?.albumTitle.orEmpty(), artwork)
            if (artwork != this.artwork) { this.artwork?.let(nazmoMedia::soltar); this.artwork = artwork }
        }
        nazmoMedia.estado(
            when (snapshot.state) {
                NaviampExternalPlaybackState.Playing -> "playing"
                NaviampExternalPlaybackState.Paused, NaviampExternalPlaybackState.Loading -> "paused"
                NaviampExternalPlaybackState.Idle -> "none"
            },
            (snapshot.positionMillis ?: 0L) / 1000.0,
            (snapshot.durationMillis ?: 0L) / 1000.0,
        )
    }

    private fun action(name: String, enabled: Boolean, build: (Double) -> NaviampExternalPlaybackSurfaceCommand) =
        nazmoMedia.accion(name, if (enabled) { value -> command(build(value)) } else null)

    override fun close() {
        listOf("play", "pause", "previoustrack", "nexttrack", "seekto").forEach { nazmoMedia.accion(it, null) }
        nazmoMedia.datos(null, "", "", null)
    }
}
