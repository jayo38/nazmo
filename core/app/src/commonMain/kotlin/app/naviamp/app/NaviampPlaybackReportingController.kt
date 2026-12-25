package app.naviamp.app

import app.naviamp.domain.provider.isDiscoveryPreview

import app.naviamp.domain.TrackId
import app.naviamp.domain.playback.DefaultNowPlayingHeartbeatIntervalMillis
import app.naviamp.domain.playback.PlaybackProgress
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.playback.canReportPlaybackTrack
import app.naviamp.domain.playback.shouldReportNowPlaying
import app.naviamp.domain.provider.PlaybackReportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

const val NaviampPlaybackStateReportIntervalMillis = 15_000L

data class NaviampPlaybackStateReportRequest(
    val sessionId: Long,
    val trackId: TrackId,
    val isInternetRadioTrack: Boolean,
    val supportsPlayReporting: Boolean,
    val playbackState: PlaybackState,
    val progress: PlaybackProgress,
    val nowEpochMillis: Long,
)

data class NaviampPlaybackStateReport(
    val trackId: TrackId,
    val state: PlaybackReportState,
    val positionSeconds: Double?,
)

data class NaviampNowPlayingReportRequest(
    val trackId: TrackId,
    val isInternetRadioTrack: Boolean,
    val supportsPlayReporting: Boolean,
)

data class NaviampNowPlayingReport(val trackId: TrackId)

data class NaviampNowPlayingHeartbeatRequest(
    val trackId: TrackId,
    val isInternetRadioTrack: Boolean,
    val supportsPlayReporting: Boolean,
    val playbackState: PlaybackState,
)

suspend fun runNaviampNowPlayingHeartbeat(
    request: NaviampNowPlayingHeartbeatRequest,
    report: suspend (TrackId) -> Unit,
    waitForNext: suspend () -> Unit = { delay(DefaultNowPlayingHeartbeatIntervalMillis) },
) {
    if (request.trackId.isDiscoveryPreview()) return
    if (
        !shouldReportNowPlaying(
            supportsPlayReporting = request.supportsPlayReporting,
            isInternetRadioTrack = request.isInternetRadioTrack,
            playbackState = request.playbackState,
        )
    ) {
        return
    }
    while (true) {
        try {
            report(request.trackId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // Heartbeats are best effort. Offline-capable provider adapters may persist failures.
        }
        waitForNext()
    }
}

/** Owns cross-platform playback-report mapping, eligibility, and throttling. */
class NaviampPlaybackReportingController(
    private val reportIntervalMillis: Long = NaviampPlaybackStateReportIntervalMillis,
) {
    private var lastSessionId: Long? = null
    private var lastState: PlaybackReportState? = null
    private var lastReportAtMillis: Long = 0L
    private var forkLastPosition: Double = 0.0

    fun nowPlayingReport(request: NaviampNowPlayingReportRequest): NaviampNowPlayingReport? =
        if (
            !request.trackId.isDiscoveryPreview() && canReportPlaybackTrack(
                supportsPlayReporting = request.supportsPlayReporting,
                isInternetRadioTrack = request.isInternetRadioTrack,
            )
        ) {
            NaviampNowPlayingReport(request.trackId)
        } else {
            null
        }

    fun stateReport(request: NaviampPlaybackStateReportRequest): NaviampPlaybackStateReport? {
        if (request.trackId.isDiscoveryPreview()) return null
        val reportState = request.playbackState.toPlaybackReportState() ?: return null
        if (
            !canReportPlaybackTrack(
                supportsPlayReporting = request.supportsPlayReporting,
                isInternetRadioTrack = request.isInternetRadioTrack,
            )
        ) {
            return null
        }
        val shouldReport = lastSessionId != request.sessionId ||
            lastState != reportState ||
            (reportState == PlaybackReportState.Playing &&
                (request.nowEpochMillis - lastReportAtMillis >= reportIntervalMillis || forkJumped(request)))
        if (!shouldReport) return null

        lastSessionId = request.sessionId
        lastState = reportState
        lastReportAtMillis = request.nowEpochMillis
        forkLastPosition = request.progress.positionSeconds ?: 0.0
        return NaviampPlaybackStateReport(
            trackId = request.trackId,
            state = reportState,
            positionSeconds = request.progress.positionSeconds,
        )
    }

    /** Fork: va por otro sitio del que cree el servidor (ha saltado o arrancó a mitad): se avisa ya, para «Continuar aquí». */
    private fun forkJumped(request: NaviampPlaybackStateReportRequest): Boolean {
        val position = request.progress.positionSeconds ?: return false
        val elapsed = request.nowEpochMillis - lastReportAtMillis
        return elapsed >= 1_000 && kotlin.math.abs(position - forkLastPosition - elapsed / 1_000.0) > 3.0
    }
}

fun PlaybackState.toPlaybackReportState(): PlaybackReportState? =
    when (this) {
        PlaybackState.Loading -> PlaybackReportState.Starting
        PlaybackState.Playing -> PlaybackReportState.Playing
        PlaybackState.Paused -> PlaybackReportState.Paused
        PlaybackState.Stopped,
        PlaybackState.Finished,
        is PlaybackState.Error,
        -> PlaybackReportState.Stopped
        PlaybackState.Idle -> null
    }
