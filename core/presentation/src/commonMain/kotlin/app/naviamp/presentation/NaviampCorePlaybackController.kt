package app.naviamp.presentation
import app.naviamp.ui.NaviampDiagnosticValue
import app.naviamp.domain.provider.isDiscoveryPreview
import app.naviamp.domain.radio.radioDiagnostics
import app.naviamp.domain.radio.whileOffline

import app.naviamp.app.NaviampLivePlaybackController
import app.naviamp.app.NaviampPlaybackCommandController
import app.naviamp.app.NaviampPlaybackReportingController
import app.naviamp.app.NaviampPlaybackStateReportRequest
import app.naviamp.app.NaviampPlaybackSessionController
import app.naviamp.app.NaviampPlaybackSessionSaveRequest
import app.naviamp.app.NaviampPlaybackQueueCommandController
import app.naviamp.app.NaviampPlaybackQueueCoordinator
import app.naviamp.app.NaviampPlaybackRepeatCommandController
import app.naviamp.app.NaviampPlaybackSeekRequest
import app.naviamp.domain.playback.PlaybackQueueNavigationCommand
import app.naviamp.domain.playback.PlaybackTransitionMode
import app.naviamp.domain.playback.PlaybackQueueFinishedCommand
import app.naviamp.domain.playback.PlaybackSource
import app.naviamp.domain.playback.SleepTimerRequest
import app.naviamp.domain.playback.SleepTimerState
import app.naviamp.domain.playback.sleepTimerEndsAfterCurrentTrack
import app.naviamp.domain.playback.sleepTimerFadeProgress
import app.naviamp.domain.playback.sleepTimerSelection
import app.naviamp.domain.playback.withPlaybackActive
import app.naviamp.domain.playback.withoutFade
import app.naviamp.domain.playback.PlaybackQueueSelectionUpdate
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.playback.PlaybackProgress
import app.naviamp.domain.playback.PlaybackStreamMetadata
import app.naviamp.domain.playback.PlaybackVisualizerFrame
import app.naviamp.domain.isInternetRadioTrack
import app.naviamp.domain.StreamQuality
import app.naviamp.domain.settings.streamQualityForNetwork
import app.naviamp.domain.settings.PlaybackSettings
import app.naviamp.domain.settings.effectiveSonicSimilarityEnabled
import app.naviamp.domain.settings.PlaybackSessionRestorePlan
import app.naviamp.domain.settings.PlaybackSessionSavePlan
import app.naviamp.domain.radio.internetRadioTrack
import app.naviamp.domain.queue.PlaybackQueue
import app.naviamp.domain.queue.RepeatMode
import app.naviamp.domain.queue.groupAt
import app.naviamp.domain.queue.groupForTransition
import app.naviamp.domain.sonicautoplay.ForkSmartQueue
import app.naviamp.ui.NowPlayingPlaybackAction
import app.naviamp.ui.NowPlayingPlaybackActionRequest
import app.naviamp.ui.NowPlayingQueueAction
import app.naviamp.ui.NowPlayingQueueActionRequest
import app.naviamp.ui.NowPlayingSleepTimerAction
import app.naviamp.ui.NowPlayingSleepTimerActionRequest
import app.naviamp.ui.NaviampVisualizer
import app.naviamp.ui.NaviampStatusMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Owns Now Playing transport, queue commands, volume, repeat/shuffle, and sleep-timer policy. */
class NaviampCorePlaybackController(
    private val scope: CoroutineScope,
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val playback: NaviampLivePlaybackController,
    private val queue: NaviampPlaybackQueueCoordinator,
    private val effects: NaviampCorePlaybackEffectPort,
    private val settings: NaviampCorePlaybackSettingsPort,
    private val sidecars: NaviampCoreNowPlayingSidecarPort,
    private val sessions: NaviampPlaybackSessionController,
    private val presenter: NaviampCoreNowPlayingPresenter,
    private val nowEpochMillis: () -> Long,
    private val onTrackPlayed: (String, app.naviamp.domain.Track, Long) -> Unit = { _, _, _ -> },
    private val queueUndo: NaviampCoreQueueUndoController? = null,
) : NaviampCoreCommandController {
    private var display = NaviampCoreNowPlayingDisplayState()
    private val commands = NaviampPlaybackCommandController(effects, playback)
    private val mutations = NaviampPlaybackQueueCommandController(queue) { update ->
        effects.applyQueue(update.queue, update.clearPreparedNext)
    }
    private val repeat = NaviampPlaybackRepeatCommandController(queue, effects::applyRepeatMode)
    private val reporting = NaviampPlaybackReportingController()
    private data class ListenObservation(
        val provider: app.naviamp.domain.provider.MediaProvider,
        val track: app.naviamp.domain.Track,
        val state: PlaybackState,
        val progress: PlaybackProgress,
        val now: Long,
        val presenceState: app.naviamp.domain.provider.PlaybackReportState?,
    )
    private val listenReporting = app.naviamp.app.NaviampListenReporting()
    private var listenReportJob: Job? = null
    private var reportingSessionId = 0L
    private var lastHistoryTrack: Pair<String, app.naviamp.domain.TrackId>? = null
    private var reportingTrackId: app.naviamp.domain.TrackId? = null
    private var sidecarTrackId: app.naviamp.domain.TrackId? = null
    private var sidecarLoadJob: Job? = null
    private var streamMetadata = PlaybackStreamMetadata()
    private var streamMetadataTrackId: app.naviamp.domain.TrackId? = null
    private var observedPlaybackTrackId = playback.state.value.currentTrack?.id
    private var sonicAutoplayJob: Job? = null
    private val smartQueue = ForkSmartQueue(providerSource::current)
    private var persistedQueue = PlaybackQueue()
    private var persistedStationId: String? = null
    private var persistedSeekGeneration = 0L
    private var sourceTransitionTargetId: String? = null
    private var connectHandoffAwaitingStart = false
    private val sleepTimerClock = NaviampCoreSleepTimerClock(
        scope = scope,
        nowEpochMillis = nowEpochMillis,
        applyFadeFactor = effects::setOutputFadeFactor,
        onDeadline = ::sleepTimerDeadlineReached,
    )
    private var sleepTimerFadeAwaitingResume = false
    private var sleepTimerFadeSawPause = false
    private var stopAfterCurrentApplied = false

    init {
        presenter.forkFetchingSimilar = ::forkFetchingSimilar
        queue.endAfterCurrentTrack = ::sleepTimerHoldsAtTrackEnd
        queue.onEndedAfterCurrentTrack = ::sleepTimerReachedTrackBoundary
    }

    override fun dispatch(command: NaviampCoreCommand): NaviampCoreImmediateCommandResult = when (command) {
        is NaviampCoreCommand.NowPlaying.Playback,
        is NaviampCoreCommand.NowPlaying.Queue,
        is NaviampCoreCommand.NowPlaying.SleepTimer,
        -> NaviampCoreImmediateCommandResult.Deferred
        else -> NaviampCoreImmediateCommandResult.Unhandled
    }

    override suspend fun execute(command: NaviampCoreCommand): NaviampCoreCommandResult? {
        when (command) {
            is NaviampCoreCommand.NowPlaying.Playback -> playback(command.request)
            is NaviampCoreCommand.NowPlaying.Queue -> queue(command.request)
            is NaviampCoreCommand.NowPlaying.SleepTimer -> sleepTimer(command.request)
            else -> return null
        }
        presenter.publish(display)
        return NaviampCoreCommandResult.Completed
    }

    fun updateLiveState(
        transform: (app.naviamp.app.NaviampLivePlaybackState) -> app.naviamp.app.NaviampLivePlaybackState,
    ) {
        playback.replace(transform(playback.state.value))
        presenter.publish(display)
    }

    fun updateDisplay(transform: (NaviampCoreNowPlayingDisplayState) -> NaviampCoreNowPlayingDisplayState) {
        display = transform(display)
        effects.setVisualizerFramesEnabled(display.visualizerVisible)
        presenter.publish(display)
    }

    fun currentDisplay(): NaviampCoreNowPlayingDisplayState = display

    /** Executes the remote-control subset against the same shared owners used by local UI. */
    internal fun executeConnectPlayback(command: app.naviamp.domain.connect.NaviampConnectCommand): Boolean =
        when (command) {
            app.naviamp.domain.connect.NaviampConnectPlay -> when {
                connectHandoffAwaitingStart -> startConnectHandoff()
                else -> commands.play()
            }
            app.naviamp.domain.connect.NaviampConnectPause -> when {
                connectHandoffAwaitingStart -> true
                else -> commands.pause()
            }
            app.naviamp.domain.connect.NaviampConnectTogglePlayPause ->
                if (connectHandoffAwaitingStart) startConnectHandoff() else commands.playPause()
            app.naviamp.domain.connect.NaviampConnectPrevious ->
                navigate(queue.previousCommand(stateStore.state.value.shell.playback.settings.previousButtonBehavior)) !=
                    PlaybackQueueNavigationCommand.None
            app.naviamp.domain.connect.NaviampConnectNext ->
                navigate(queue.nextCommand()) != PlaybackQueueNavigationCommand.None
            app.naviamp.domain.connect.NaviampConnectStop -> {
                commands.stop()
                true
            }
            is app.naviamp.domain.connect.NaviampConnectSeek -> commands.seek(
                NaviampPlaybackSeekRequest(
                    positionSeconds = command.positionMillis / 1_000.0,
                    streamQuality = effects.playbackQuality
                        ?: stateStore.state.value.shell.playback.settings.streamQualityForNetwork(false),
                    playbackSource = effects.playbackSource,
                    issuedAtMillis = nowEpochMillis(),
                ),
            ) != null
            is app.naviamp.domain.connect.NaviampConnectSetRepeat -> {
                val requested = when (command.mode) {
                    app.naviamp.domain.connect.NaviampConnectRepeatMode.Off -> RepeatMode.Off
                    app.naviamp.domain.connect.NaviampConnectRepeatMode.All -> RepeatMode.Queue
                    app.naviamp.domain.connect.NaviampConnectRepeatMode.One -> RepeatMode.Track
                }
                if (playback.state.value.repeatMode != requested) {
                    playback.updateRepeatMode(requested)
                    effects.applyRepeatMode(requested)
                }
                true
            }
            is app.naviamp.domain.connect.NaviampConnectSetShuffle -> {
                val enabled = playback.state.value.shuffledUpNextSnapshot != null
                if (enabled != command.enabled) {
                    val update = queue.toggleUpcomingShuffle()
                    if (!update.changed) return false
                    effects.applyQueue(update.queue, clearPreparedNext = true)
                }
                true
            }
            else -> false
        }.also { presenter.publish(display) }

    internal fun selectConnectQueueIndex(index: Int): Boolean {
        if (index !in playback.state.value.queue.tracks.indices) return false
        navigate(PlaybackQueueNavigationCommand.JumpTo(index, moveSelectedToCurrent = true))
        presenter.publish(display)
        return true
    }

    internal fun moveConnectQueueIndex(fromIndex: Int, beforeIndex: Int?): Boolean {
        val current = playback.state.value.queue
        val upcoming = (current.currentIndex + 1)..current.tracks.lastIndex
        if (fromIndex !in upcoming || (beforeIndex != null && beforeIndex !in upcoming)) return false
        val destination = when {
            beforeIndex == null -> current.tracks.lastIndex
            fromIndex < beforeIndex -> beforeIndex - 1
            else -> beforeIndex
        }
        val update = mutations.moveUpcoming(fromIndex, destination)
        presenter.publish(display)
        return update.changed || fromIndex == destination
    }

    /** Fork: «No me gusta» en la que suena pasa a la siguiente y la quita de la cola. */
    internal fun forkDropDisliked(trackId: app.naviamp.domain.TrackId) {
        val before = playback.state.value.queue
        if (before.current?.id == trackId && before.hasNext()) navigate(queue.nextCommand())
        val after = playback.state.value.queue
        after.tracks.indices.reversed()
            .filter { it != after.currentIndex && after.tracks[it].id == trackId }
            .forEach { mutations.removeAt(it) }
        presenter.publish(display)
    }

    internal fun removeConnectQueueIndex(index: Int): Boolean {
        val current = playback.state.value.queue
        if (index <= current.currentIndex || index !in current.tracks.indices) return false
        val update = mutations.removeAt(index)
        presenter.publish(display)
        return update.changed
    }

    internal fun clearConnectUpNext(): Boolean {
        val update = queue.retainCurrentOnly()
        if (update.changed) effects.applyQueue(update.queue, update.clearPreparedNext)
        presenter.publish(display)
        return update.changed
    }

    internal suspend fun handoffConnectQueue(
        command: app.naviamp.domain.connect.NaviampConnectHandoffQueue,
    ): Boolean {
        if (command.queue.occurrences.isEmpty() || command.queue.currentIndex !in command.queue.occurrences.indices) {
            return false
        }
        providerSource.current() ?: return false
        val locallyKnownTracks = playback.state.value.queue.tracks.associateBy { it.id.value }
        val tracks = command.queue.occurrences.map { occurrence ->
            val known = locallyKnownTracks[occurrence.mediaId]
            known?.copy(
                title = occurrence.title.ifBlank { known.title },
                artistId = occurrence.artistId?.let { app.naviamp.domain.ArtistId(it) }
                    ?: known.artistId,
                artistName = occurrence.artistName.ifBlank { known.artistName },
                albumId = occurrence.albumId?.let { app.naviamp.domain.AlbumId(it) }
                    ?: known.albumId,
                albumTitle = occurrence.albumTitle ?: known.albumTitle,
                durationSeconds = occurrence.durationMillis?.div(1_000L)?.toInt()
                    ?: known.durationSeconds,
                coverArtId = occurrence.artworkId ?: known.coverArtId,
                favoritedAtIso8601 = ConnectHandoffFavoriteMarker.takeIf { occurrence.favorite },
            ) ?: app.naviamp.domain.Track(
                id = app.naviamp.domain.TrackId(occurrence.mediaId),
                title = occurrence.title,
                artistId = occurrence.artistId?.let { app.naviamp.domain.ArtistId(it) },
                artistName = occurrence.artistName,
                albumId = occurrence.albumId?.let { app.naviamp.domain.AlbumId(it) },
                albumTitle = occurrence.albumTitle,
                durationSeconds = occurrence.durationMillis?.div(1_000L)?.toInt(),
                coverArtId = occurrence.artworkId,
                audioInfo = null,
                replayGain = null,
                favoritedAtIso8601 = ConnectHandoffFavoriteMarker.takeIf { occurrence.favorite },
            )
        }
        val handedOffQueue = app.naviamp.domain.queue.PlaybackQueue(
            tracks = tracks,
            currentIndex = command.queue.currentIndex,
            playNextCount = command.queue.playNextCount,
            groups = command.queue.groups.map { group ->
                app.naviamp.domain.queue.PlaybackQueueGroup(
                    id = group.groupId,
                    target = app.naviamp.domain.playback.PlaybackProfileTarget(
                        type = group.targetType,
                        id = group.targetId,
                    ),
                    label = group.label.orEmpty(),
                    startIndex = group.startIndex,
                    endIndexExclusive = group.endIndexExclusive,
                    profile = group.playbackProfile,
                    shuffled = group.shuffled,
                )
            },
        )
        val repeatMode = when (command.repeatMode) {
            app.naviamp.domain.connect.NaviampConnectRepeatMode.Off -> RepeatMode.Off
            app.naviamp.domain.connect.NaviampConnectRepeatMode.All -> RepeatMode.Queue
            app.naviamp.domain.connect.NaviampConnectRepeatMode.One -> RepeatMode.Track
        }
        val positionSeconds = command.positionMillis / 1_000.0
        val previous = playback.state.value
        val previousHandoffAwaitingStart = connectHandoffAwaitingStart
        // A handoff replaces the native playback session as well as Core's queue. Pausing the
        // previous stream leaves that stream alive, and some native engines then report the new
        // handoff as logically playing without ever activating its audio output.
        effects.stop()
        playback.replace(
            playback.state.value.copy(
                currentTrack = handedOffQueue.current,
                currentStation = null,
                queue = handedOffQueue,
                progress = app.naviamp.domain.playback.PlaybackProgress(
                    positionSeconds,
                    handedOffQueue.current?.durationSeconds?.toDouble(),
                ),
                playbackState = if (command.playing) PlaybackState.Playing else PlaybackState.Paused,
                repeatMode = repeatMode,
                // The controller's original order is not sent, so turning shuffle off keeps this order.
                shuffledUpNextSnapshot = handedOffQueue.upcomingShuffleSnapshot().takeIf { command.shuffled },
            ),
        )
        effects.restoreQueue(handedOffQueue, positionSeconds)
        effects.applyRepeatMode(repeatMode)
        connectHandoffAwaitingStart = true
        if (command.playing) {
            if (!startConnectHandoff()) {
                restorePlaybackAfterRejectedConnectHandoff(previous, previousHandoffAwaitingStart)
                presenter.publish(display)
                return false
            }
        }
        presenter.publish(display)
        return true
    }

    private fun restorePlaybackAfterRejectedConnectHandoff(
        previous: app.naviamp.app.NaviampLivePlaybackState,
        previousHandoffAwaitingStart: Boolean,
    ) {
        effects.stop()
        playback.replace(previous)
        effects.restoreQueue(previous.queue, previous.progress.positionSeconds)
        effects.applyRepeatMode(previous.repeatMode)
        connectHandoffAwaitingStart = previousHandoffAwaitingStart
        if (previous.playbackState == PlaybackState.Playing ||
            previous.playbackState == PlaybackState.Loading
        ) {
            effects.startOrRestore()
        }
    }

    private fun startConnectHandoff(): Boolean {
        if (!connectHandoffAwaitingStart) return false
        val started = effects.startOrRestore()
        if (started) connectHandoffAwaitingStart = false
        return started
    }

    internal fun connectLiveState(): app.naviamp.app.NaviampLivePlaybackState = playback.state.value

    fun diagnostics(): List<Pair<String, String>> =
        effects.diagnostics() + sessions.performanceDiagnostics() + listenReporting.diagnostics()

    fun playbackProfileDiagnostics(): app.naviamp.ui.NaviampDiagnosticsSectionUi {
        val liveQueue = playback.state.value.queue
        val global = stateStore.state.value.shell.playback.settings
        return playbackProfileDiagnosticRows(liveQueue, global)
    }

    fun attachNativePlayback() {
        effects.setVisualizerFramesEnabled(display.visualizerVisible)
        playback.observe { live ->
            sleepTimerPlaybackChanged(live.playbackState)
            if (live.currentTrack?.id != observedPlaybackTrackId) {
                observedPlaybackTrackId = live.currentTrack?.id
                lastHistoryTrack = null
                // Invalidate synchronously when leaving a track, even if the next track never
                // reaches Playing or its queued sidecar load is cancelled before starting.
                sidecarLoadJob?.cancel()
                sidecarTrackId = null
                streamMetadata = PlaybackStreamMetadata()
                streamMetadataTrackId = null
                presenter.updateStreamMetadata(PlaybackStreamMetadata())
            }
            persistSession(force = false)
        }
        effects.attach(object : NaviampCorePlaybackObserver {
            override fun onStateChanged(state: PlaybackState) {
                stateStore.update { current -> current.copy(
                    readyPlaybackSelectionGeneration = if (state == PlaybackState.Playing)
                        current.playbackSelectionGeneration else -1L,
                    failedPlaybackSelectionGeneration = if (state is PlaybackState.Error)
                        current.playbackSelectionGeneration else -1L,
                ) }
                if (state == PlaybackState.Playing) connectHandoffAwaitingStart = false
                val repeatedFinished = state == PlaybackState.Finished &&
                    playback.state.value.playbackState == PlaybackState.Finished
                if (state != PlaybackState.Finished) {
                    sonicAutoplayJob?.cancel()
                    sonicAutoplayJob = null
                }
                playback.updatePlaybackState(state)
                reportPlayback(state, playback.state.value.progress)
                persistSession(force = state == PlaybackState.Paused || state == PlaybackState.Stopped)
                if (state == PlaybackState.Playing) loadCurrentTrackSidecars()
                if (state == PlaybackState.Finished && !repeatedFinished) {
                    val finished = queue.finishCurrentTrack()
                    if (!finished.endedBySleepTimer) when (finished.command) {
                        PlaybackQueueFinishedCommand.ReplayCurrent -> effects.replayCurrent(0.0)
                        PlaybackQueueFinishedCommand.PlayNext -> {
                            playback.updateCurrentTrack(finished.queue.current)
                            // A gapless engine may remain Playing without publishing another state
                            // callback, so advance sidecars from the authoritative queue transition.
                            loadCurrentTrackSidecars()
                            effects.applyAutomaticNavigation(PlaybackQueueNavigationCommand.Next)
                        }
                        PlaybackQueueFinishedCommand.None -> startSonicAutoplayContinuation()
                    }
                }
                presenter.publish(display)
                trackNotDownloadedStateChanged(state)
            }

            override fun onProgressChanged(progress: PlaybackProgress) {
                // Native Pause can precede its final clock sample. That sample is the resume
                // checkpoint even when Pause just saved an older position inside the throttle.
                val pausedPositionChanged = playback.state.value.let { live ->
                    live.playbackState == PlaybackState.Paused &&
                        progress.positionSeconds != null &&
                        live.progress.positionSeconds != progress.positionSeconds
                }
                playback.updateProgress(progress)
                reportPlayback(playback.state.value.playbackState, progress)
                persistSession(force = pausedPositionChanged)
            }

            override fun onMetadataChanged(metadata: PlaybackStreamMetadata) {
                streamMetadata = metadata
                streamMetadataTrackId = playback.state.value.currentTrack?.id
                publishStreamMetadata(metadata)
            }

            override fun onSourceChanged(source: PlaybackSource, quality: StreamQuality?) {
                presenter.publish(display)
            }

            override fun onVisualizerFrameChanged(frame: PlaybackVisualizerFrame?) {
                presenter.updateVisualizerFrame(frame)
                presenter.publish(display)
            }
        })
    }

    fun resetAfterDatabaseClear() {
        sonicAutoplayJob?.cancel()
        sonicAutoplayJob = null
        sidecarLoadJob?.cancel()
        sidecarLoadJob = null
        sidecarTrackId = null
        val sourceId = stateStore.state.value.shell.connectionSettings.currentSourceId
        effects.stop()
        queue.clearQueue()
        playback.replace(
            app.naviamp.app.NaviampLivePlaybackState(
                playbackState = PlaybackState.Stopped,
            ),
        )
        sessions.clear(sourceId)
        persistedQueue = PlaybackQueue()
        persistedStationId = null
        display = NaviampCoreNowPlayingDisplayState()
        replaceSleepTimer(null)
        presenter.publish(display)
    }

    /** Enforces single-source playback until deliberate multi-server playback is implemented. */
    fun resetForSourceChange(previousSourceId: String?, newSourceId: String) {
        sonicAutoplayJob?.cancel()
        sonicAutoplayJob = null
        sourceTransitionTargetId = newSourceId
        sidecarLoadJob?.cancel()
        sidecarLoadJob = null
        sidecarTrackId = null
        effects.stop()
        queue.clearQueue()
        playback.replace(
            app.naviamp.app.NaviampLivePlaybackState(
                playbackState = PlaybackState.Stopped,
            ),
        )
        previousSourceId?.let(sessions::clear)
        persistedQueue = PlaybackQueue()
        persistedStationId = null
        display = NaviampCoreNowPlayingDisplayState()
        replaceSleepTimer(null)
        presenter.publish(display)
    }

    internal var forkOthers: ForkOtherDevices? = null
    /** Fork: cuántas veces se ha recuperado lo guardado aquí, que pisa lo que se enseñara de otro aparato. */
    internal var forkRestores = 0
        private set
    private var forkPlayJob: Job? = null

    /** Fork: enseña lo que tiene otro aparato de la cuenta, parado y listo para seguir aquí con el play. */
    internal fun forkMirror(tracks: List<app.naviamp.domain.Track>, index: Int, seconds: Double) {
        val mirrored = PlaybackQueue(tracks, index)
        // Lo que hubiera aquí en pausa se suelta: Navidrome no debe dar este aparato por usado.
        if (playback.state.value.playbackState == PlaybackState.Paused) effects.stop()
        forkQueueReplaced()
        queue.restoreQueue(mirrored)
        playback.replace(
            playback.state.value.copy(
                currentTrack = mirrored.current,
                currentStation = null,
                queue = mirrored,
                progress = PlaybackProgress(seconds, mirrored.current?.durationSeconds?.toDouble()),
                playbackState = PlaybackState.Idle,
            ),
        )
        effects.restoreQueue(mirrored, seconds)
        loadCurrentTrackSidecars()
        presenter.publish(display)
    }

    internal fun forkMirrorPosition(seconds: Double) {
        if (playback.state.value.playbackState == PlaybackState.Idle) effects.seek(seconds)
    }

    suspend fun restoreSession(sourceId: String, allowAutoPlay: Boolean = true): Boolean {
        forkRestores += 1
        val restored = sessions.restorePlan(sourceId)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        when (restored) {
            PlaybackSessionRestorePlan.None -> {
                if (sourceTransitionTargetId == sourceId) sourceTransitionTargetId = null
                presenter.publish(display)
                return false
            }
            is PlaybackSessionRestorePlan.TrackSession -> {
                queue.restoreQueue(restored.playbackQueue)
                playback.replace(
                    playback.state.value.copy(
                        currentTrack = restored.currentTrack,
                        currentStation = null,
                        queue = restored.playbackQueue,
                        progress = restored.playbackProgress,
                        playbackState = PlaybackState.Idle,
                    ),
                )
                effects.restoreQueue(restored.playbackQueue, restored.restoredStartPositionSeconds)
                persistedQueue = restored.playbackQueue
                persistedStationId = null
                // Restored metadata and transport state must be usable immediately. Waveform,
                // lyrics, and tag loading can be expensive for long tracks, so resume that work
                // in the controller's cancellable background sidecar job.
                loadCurrentTrackSidecars()
                if (allowAutoPlay && stateStore.state.value.shell.general.interfaceSettings.startPlayingOnLaunch) {
                    effects.startOrRestore()
                }
            }
            is PlaybackSessionRestorePlan.InternetRadio -> {
                val track = restored.currentTrack ?: internetRadioTrack(restored.station)
                val restoredQueue = PlaybackQueue(listOf(track), 0)
                queue.restoreQueue(restoredQueue)
                playback.replace(
                    playback.state.value.copy(
                        currentTrack = track,
                        currentStation = restored.station,
                        queue = restoredQueue,
                        progress = restored.playbackProgress,
                        playbackState = PlaybackState.Idle,
                    ),
                )
                effects.restoreInternetRadio(restored.station)
                persistedQueue = restoredQueue
                persistedStationId = restored.station.id
                if (allowAutoPlay && stateStore.state.value.shell.general.interfaceSettings.startPlayingOnLaunch) {
                    effects.startOrRestore()
                }
            }
        }
        if (sourceTransitionTargetId == sourceId) sourceTransitionTargetId = null
        presenter.publish(display)
        return true
    }

    private fun persistSession(force: Boolean) {
        if (sourceTransitionTargetId != null) return
        val live = playback.state.value
        val structuralChange = live.queue != persistedQueue || live.currentStation?.id != persistedStationId
        val plan = runCatching {
            sessions.planAndSaveThrottled(
                request = NaviampPlaybackSessionSaveRequest(
                    sourceId = stateStore.state.value.shell.connectionSettings.currentSourceId,
                    station = live.currentStation,
                    currentTrack = live.currentTrack,
                    playbackQueue = live.queue,
                    progressPositionSeconds = live.progress.positionSeconds,
                ),
                // A seek can follow Pause within the telemetry save interval and then receive no
                // further clock updates. Persist each accepted seek independently of that throttle.
                force = force || structuralChange || live.progress.seekGeneration != persistedSeekGeneration,
                nowMillis = nowEpochMillis(),
                saveIntervalMillis = PlaybackSessionSaveIntervalMillis,
            )
        }.getOrNull()
        if (plan is PlaybackSessionSavePlan.Save) {
            persistedQueue = live.queue
            persistedStationId = live.currentStation?.id
            persistedSeekGeneration = live.progress.seekGeneration
        }
    }

    private fun loadCurrentTrackSidecars() {
        val track = playback.state.value.currentTrack ?: return
        if (track.id == sidecarTrackId) return
        sidecarTrackId = track.id
        forkPrefetchIfLast()
        forkUpgradeWeak()
        sidecarLoadJob?.cancel()
        sidecarLoadJob = scope.launch {
            loadTrackSidecars(track)
            if (playback.state.value.currentTrack?.id == track.id) presenter.publish(display)
        }
    }

    fun playbackSettingsChanged(previous: PlaybackSettings, current: PlaybackSettings) {
        presenter.publish(display)
        if (previous.effectiveSonicSimilarityEnabled() == current.effectiveSonicSimilarityEnabled()) return
        sidecarTrackId = null
        loadCurrentTrackSidecars()
    }

    // Fork: al empezar la última canción de la cola, se piden ya las siguientes (radio guardada o
    // autoplay), para que "Siguiente" funcione sin esperar a que acabe.
    private var forkPrefetchJob: Job? = null
    private var forkPrefetchedFor: app.naviamp.domain.TrackId? = null

    private fun forkPrefetchIfLast() {
        val expectedQueue = playback.state.value.queue
        // Fork (Nazmo 67): cuando ya manda la cola inteligente, se rellena antes de llegar al final.
        val left = expectedQueue.tracks.lastIndex - expectedQueue.currentIndex
        val smart = expectedQueue.current?.let { smartQueue.isFromSmartQueue(it.id) } == true
        if (expectedQueue.tracks.isEmpty() || expectedQueue.currentIndex < 0 || left > if (smart) 2 else 0) return
        val settings = stateStore.state.value.shell.playback.settings
        val isActiveRadio = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId != null
        if (!settings.sonicAutoplayEnabled && !isActiveRadio) return
        if (forkOffline()) {
            if (settings.sonicAutoplayEnabled) forkPrefetchOffline(expectedQueue)
            return
        }
        val provider = providerSource.current() ?: return
        val currentId = expectedQueue.current?.id ?: return
        if (forkPrefetchedFor == currentId) return
        forkPrefetchedFor = currentId
        forkPrefetchJob?.cancel()
        val token = Any()
        forkFetching = token
        forkPrefetchJob = scope.launch {
          try {
            val growth = app.naviamp.domain.sonicautoplay.ForkRadioGrowth
            val preferSonic = settings.effectiveSonicSimilarityEnabled()
            val radioId = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId
            var matchedRadio: String? = null
            val radioTracks = if (radioId != null) {
                val ids = runCatching { provider.playlistTracks(radioId).map { it.id } }.getOrDefault(emptyList())
                val idSet = ids.toSet()
                if (ids.isNotEmpty() && expectedQueue.tracks.count { it.id in idSet } >= minOf(3, ids.size)) {
                    matchedRadio = radioId
                    runCatching {
                        growth.candidates(provider, growth.seeds(ids, expectedQueue),
                            (expectedQueue.tracks.map { it.id } + ids).toSet(), growth.Batch, preferSonic)
                    }.getOrDefault(emptyList())
                } else emptyList()
            } else emptyList()
            val tracks = radioTracks.ifEmpty {
                runCatching {
                    smartQueue.continuationTracks(expectedQueue,
                        limit = settings.sonicAutoplayMinimumTracks, preferSonic = preferSonic)
                }.getOrDefault(emptyList())
            }
            if (tracks.isEmpty() || playback.state.value.queue.current?.id != currentId ||
                playback.state.value.queue.tracks.size != expectedQueue.tracks.size) return@launch
            val update = queue.appendSonicContinuationTracks(tracks)
            if (!update.tracksChanged) return@launch
            effects.applyQueue(update.queue, clearPreparedNext = true)
            presenter.publish(display)
            matchedRadio?.let { id -> scope.launch { runCatching { growth.grow(provider, id, tracks, preferSonic) } } }
          } finally {
            if (forkFetching === token) {
                forkFetching = null
                presenter.publish(display)
            }
          }
        }
    }

    // Fork (Nazmo 67): en cada canción nueva se vuelve a preguntar a AudioMuse, y si responde se cambian
    // las recomendaciones flojas que aún no han sonado.
    private var forkUpgradeJob: Job? = null

    private fun forkUpgradeWeak() {
        if (stateStore.state.value.shell.connectionSettings.connection.offline) return
        if (!stateStore.state.value.shell.playback.settings.effectiveSonicSimilarityEnabled()) return
        forkUpgradeJob?.cancel()
        forkUpgradeJob = scope.launch {
            forkPrefetchJob?.join()
            val before = playback.state.value.queue
            val current = before.current ?: return@launch
            val upcoming = runCatching { smartQueue.upgradedUpcoming(before) }.getOrNull() ?: return@launch
            val now = playback.state.value.queue
            if (now.current?.id != current.id || now.tracks.map { it.id } != before.tracks.map { it.id }) return@launch
            val update = queue.replaceUpcomingTracks(current, upcoming)
            effects.applyQueue(update.queue, clearPreparedNext = true)
            presenter.publish(display)
        }
    }

    /** Fork: las descargas de la cuenta actual, para seguir sin conexión. */
    var forkDownloadedTracks: suspend () -> List<app.naviamp.domain.Track> = { emptyList() }

    private fun forkOffline(): Boolean = stateStore.state.value.shell.let {
        it.connectionSettings.connection.offline || it.cache.settings.offlineModeEnabled
    }

    private suspend fun forkOfflinePicks(
        seed: app.naviamp.domain.Track,
        exclude: Set<app.naviamp.domain.TrackId>,
        limit: Int,
    ): List<app.naviamp.domain.Track> {
        val downloads = app.naviamp.domain.ForkDislike.skip(runCatching { forkDownloadedTracks() }.getOrDefault(emptyList()))
        return smartQueue.adopt(app.naviamp.domain.sonicautoplay.ForkOfflineSimilar.pick(seed, downloads, exclude, limit))
    }

    private fun forkPrefetchOffline(expectedQueue: app.naviamp.domain.queue.PlaybackQueue) {
        val current = expectedQueue.current ?: return
        if (forkPrefetchedFor == current.id) return
        forkPrefetchedFor = current.id
        forkPrefetchJob?.cancel()
        forkPrefetchJob = scope.launch {
            val tracks = forkOfflinePicks(current, expectedQueue.tracks.mapTo(mutableSetOf()) { it.id },
                stateStore.state.value.shell.playback.settings.sonicAutoplayMinimumTracks)
            val now = playback.state.value.queue
            if (tracks.isEmpty() || now.current?.id != current.id || now.tracks.size != expectedQueue.tracks.size) return@launch
            val update = queue.appendSonicContinuationTracks(tracks)
            if (!update.tracksChanged) return@launch
            effects.applyQueue(update.queue, clearPreparedNext = true)
            presenter.publish(display)
        }
    }

    // Fork (Nazmo 64): «Siguiente» mientras aún se piden las parecidas espera y salta al llegar.
    private var forkFetching: Any? = null
    private var forkNextJob: Job? = null

    private fun forkFetchingSimilar(): Boolean =
        forkFetching != null && forkPrefetchedFor == playback.state.value.queue.current?.id

    private fun forkNextAfterSimilar(): Boolean {
        if (forkNextJob?.isActive == true || sonicAutoplayJob?.isActive == true) return true
        forkPrefetchIfLast()
        val ready = queue.nextCommand()
        if (ready != PlaybackQueueNavigationCommand.None) {
            navigate(ready)
            presenter.publish(display)
            return true
        }
        if (!forkFetchingSimilar()) return false
        val pending = forkPrefetchJob ?: return false
        val currentId = playback.state.value.queue.current?.id
        forkNextJob = scope.launch {
            pending.join()
            if (pending.isCancelled || playback.state.value.queue.current?.id != currentId) return@launch
            val command = queue.nextCommand()
            if (command != PlaybackQueueNavigationCommand.None) {
                navigate(command)
                presenter.publish(display)
            } else publishStatus(NaviampStatusMessage.NoNextTrack)
        }
        return true
    }

    private var forkSimilarJob: Job? = null

    /**
     * Fork (Nazmo 66): «Seguir con parecidas». Lo que venía detrás se cambia por canciones parecidas a
     * [track], aunque la Cola inteligente esté apagada. Si no es la que suena, [start] la pone antes.
     */
    internal fun forkPlaySimilar(track: app.naviamp.domain.Track, start: (app.naviamp.domain.Track) -> Unit) {
        forkSimilarJob?.cancel()
        if (playback.state.value.queue.current?.id != track.id) start(track)
        forkSimilarJob = scope.launch {
            var tries = 0
            while (playback.state.value.queue.current?.id != track.id && tries++ < 100) kotlinx.coroutines.delay(100)
            val current = playback.state.value.queue.current?.takeIf { it.id == track.id } ?: return@launch
            forkForgetRadio() // Sin radio anterior ni adelantos a medias que pisen esta petición.
            forkPrefetchedFor = current.id
            val token = Any()
            forkFetching = token
            forkPrefetchJob = scope.launch {
                try {
                    val before = playback.state.value.queue
                    val played = before.tracks.take(before.currentIndex + 1).mapTo(mutableSetOf()) { it.id }
                    val settings = stateStore.state.value.shell.playback.settings
                    val similar = if (forkOffline()) forkOfflinePicks(current, played, settings.sonicAutoplayMinimumTracks)
                    else runCatching {
                        smartQueue.continuationTracks(
                            app.naviamp.domain.queue.PlaybackQueue(listOf(current), 0),
                            limit = settings.sonicAutoplayMinimumTracks,
                            preferSonic = settings.effectiveSonicSimilarityEnabled(),
                        )
                    }.getOrDefault(emptyList()).filterNot { it.id in played }
                    if (playback.state.value.queue.current?.id != current.id) return@launch
                    if (similar.isEmpty()) {
                        publishStatus(NaviampStatusMessage.NoNextTrack)
                        return@launch
                    }
                    val update = queue.replaceUpcomingTracks(current, similar)
                    effects.applyQueue(update.queue, clearPreparedNext = true)
                } finally {
                    if (forkFetching === token) forkFetching = null
                    presenter.publish(display)
                }
            }
        }
    }

    /** Fork (Nazmo 65): antes de una cola nueva, fuera la radio anterior y lo que se estaba pidiendo. */
    internal fun forkQueueReplaced(playlistId: String? = null) {
        forkForgetRadio(playlistId)
        sidecarLoadJob?.cancel()
        sidecarTrackId = null
    }

    /** Fork (Nazmo 65): como lo anterior, pero sigue sonando la misma canción. */
    internal fun forkForgetRadio(playlistId: String? = null) {
        app.naviamp.domain.settings.ForkRadioSessions.queueReplaced(playlistId)
        smartQueue.reset()
        forkUpgradeJob?.cancel()
        forkNextJob?.cancel()
        forkFetching = null
        forkPrefetchJob?.cancel()
        forkExtendJob?.cancel()
        sonicAutoplayJob?.cancel()
        sonicAutoplayJob = null
        // La misma canción otra vez también tiene que volver a pedir parecidas.
        forkPrefetchedFor = null
    }

    // v54 (Nazmo): al pulsar "Siguiente" en la última canción de una radio, genera 10 canciones nuevas
    // al instante, las añade a la cola y a la playlist de la radio, y salta a la siguiente.
    private var forkExtendJob: Job? = null

    private fun forkExtendRadioAndAdvance() {
        if (forkExtendJob?.isActive == true) return
        val expectedQueue = playback.state.value.queue
        val provider = providerSource.current() ?: return
        val radioId = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId ?: return
        val settings = stateStore.state.value.shell.playback.settings
        val preferSonic = settings.effectiveSonicSimilarityEnabled()
        forkExtendJob = scope.launch {
            val growth = app.naviamp.domain.sonicautoplay.ForkRadioGrowth
            val ids = runCatching { provider.playlistTracks(radioId).map { it.id } }.getOrDefault(emptyList())
            val seeds = growth.seeds(ids.ifEmpty { expectedQueue.tracks.map { it.id } }, expectedQueue)
            val excluded = (expectedQueue.tracks.map { it.id } + ids).toSet()
            val tracks = runCatching {
                growth.candidates(provider, seeds, excluded, growth.Batch, preferSonic)
            }.getOrDefault(emptyList())
            if (tracks.isEmpty()) {
                publishStatus(NaviampStatusMessage.NoNextTrack)
                return@launch
            }
            val update = queue.appendSonicContinuationTracks(tracks)
            if (update.tracksChanged) {
                effects.applyQueue(update.queue, clearPreparedNext = true)
                presenter.publish(display)
                navigate(queue.nextCommand())
                scope.launch { runCatching { growth.grow(provider, radioId, tracks, preferSonic) } }
            } else {
                publishStatus(NaviampStatusMessage.NoNextTrack)
            }
        }
    }

    private fun startSonicAutoplayContinuation() {
        val expectedState = playback.state.value
        val expectedQueue = expectedState.queue
        val expectedProvider = providerSource.current()
        val expectedSourceId = stateStore.state.value.shell.connectionSettings.currentSourceId
        val expectedSettings = stateStore.state.value.shell.playback.settings
        if (!expectedSettings.sonicAutoplayEnabled) return
        if (expectedProvider == null) return
        // Continuation tracks come from the server; offline, the queue just ends.
        if (stateStore.state.value.shell.connectionSettings.connection.offline) return

        // v62 (Nazmo): si el adelanto sigue pidiendo canciones, ya no debe añadirlas: cambiaría la cola
        // a medias, esta petición se daría por vieja y la música se quedaría parada.
        forkPrefetchJob?.cancel()
        sonicAutoplayJob?.cancel()
        sonicAutoplayJob = scope.launch {
            var diagnostics: app.naviamp.domain.radio.RadioBuildDiagnostics? = null
            // Fork: si suena una radio guardada ("Radio X"), sigue por sonido desde la semilla + lo último
            // que sonó, y las canciones nuevas se añaden a su playlist (máx. 50, como Spotify).
            val forkRadioId = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId
            val forkGrowth = app.naviamp.domain.sonicautoplay.ForkRadioGrowth
            var forkRadioMatched = false
            val forkTracks = if (forkRadioId != null) {
                val ids = runCatching { expectedProvider.playlistTracks(forkRadioId).map { it.id } }.getOrDefault(emptyList())
                val idSet = ids.toSet()
                val inQueue = expectedQueue.tracks.count { it.id in idSet }
                if (ids.isNotEmpty() && inQueue >= minOf(3, ids.size)) {
                    forkRadioMatched = true
                    runCatching {
                        forkGrowth.candidates(
                            expectedProvider,
                            forkGrowth.seeds(ids, expectedQueue),
                            (expectedQueue.tracks.map { it.id } + ids).toSet(),
                            forkGrowth.Batch,
                            expectedSettings.effectiveSonicSimilarityEnabled(),
                        )
                    }.getOrDefault(emptyList())
                } else emptyList()
            } else emptyList()
            val tracks = forkTracks.ifEmpty {
                smartQueue.continuationTracks(expectedQueue,
                    limit = expectedSettings.sonicAutoplayMinimumTracks,
                    preferSonic = expectedSettings.effectiveSonicSimilarityEnabled(),
                    onResult = { diagnostics = it.radioDiagnostics(autoplay = true) })
            }
            val currentState = playback.state.value
            val currentShell = stateStore.state.value.shell
            val requestIsCurrent =
                currentState.playbackState == PlaybackState.Finished &&
                    currentState.queue == expectedQueue &&
                    currentShell.connectionSettings.currentSourceId == expectedSourceId &&
                    currentShell.playback.settings.sonicAutoplayEnabled &&
                    currentShell.playback.settings.sonicAutoplayMinimumTracks == expectedSettings.sonicAutoplayMinimumTracks &&
                    currentShell.playback.settings.effectiveSonicSimilarityEnabled() == expectedSettings.effectiveSonicSimilarityEnabled() &&
                    providerSource.isCurrent(expectedProvider)
            if (!requestIsCurrent) return@launch

            stateStore.update { state ->
                val notice = diagnostics.takeIf { tracks.isEmpty() }?.whileOffline(state.shell.connectionSettings.connection.offline)
                state.copy(
                    shell = state.shell.copy(playback = state.shell.playback.copy(radioDiagnostics = notice)),
                    overlays = state.overlays.copy(radioNotice = notice),
                )
            }
            val update = queue.appendSonicContinuationTracks(tracks)
            if (!update.tracksChanged) return@launch
            effects.applyQueue(update.queue, clearPreparedNext = true)
            navigate(queue.nextCommand(), automatic = true)
            if (forkRadioMatched && forkRadioId != null) {
                val preferSonic = expectedSettings.effectiveSonicSimilarityEnabled()
                scope.launch { runCatching { forkGrowth.grow(expectedProvider, forkRadioId, tracks, preferSonic) } }
            }
        }
    }

    private fun publishStreamMetadata(metadata: PlaybackStreamMetadata) {
        presenter.updateStreamMetadata(metadata)
        presenter.publish(display)
        playback.state.value.currentStation?.let { station ->
            scope.launch {
                sidecars.loadInternetRadioArtwork(station, metadata)
                presenter.publish(display)
            }
        }
    }

    private suspend fun loadTrackSidecars(track: app.naviamp.domain.Track) {
        // Loading sidecars starts the track from empty sidecars, stream metadata included. The engine only
        // publishes metadata when it changes, and a live stream usually reports its first title before this
        // asynchronous load starts, so restore what the engine already published for this same track.
        // The cache is consumed by this load: it bridges one sidecar load only, never a later playback
        // of the same track, so returning to a station cannot resurface its previous session's title.
        val cachedMetadata = if (streamMetadataTrackId == track.id) streamMetadata else null
        streamMetadata = PlaybackStreamMetadata()
        streamMetadataTrackId = null
        sidecars.loadForTrack(track)
        // A native/file sidecar operation can finish after cancellation. Returning to the same
        // track does not make that earlier playback's cached title current again.
        currentCoroutineContext().ensureActive()
        if (cachedMetadata != null && streamMetadataTrackId == null) publishStreamMetadata(cachedMetadata)
        val lyricsNeeded = display.lyricsVisible ||
            stateStore.state.value.shell.shellChrome.selectedVisualizer == NaviampVisualizer.LyricMirrorTunnel
        if (lyricsNeeded && playback.state.value.currentTrack?.id == track.id) {
            sidecars.loadLyrics(track)
        }
    }

    // Fork (Nazmo 77): cuánto se ha oído de cada canción y si se saltó, para aprender los gustos.
    private var forkHeardTrack: app.naviamp.domain.Track? = null
    private var forkHeardSeconds = 0.0
    private var forkHeardPosition: Double? = null
    private var forkHeardFraction = 0.0
    private var forkSkippedId: app.naviamp.domain.TrackId? = null

    private fun forkListen(track: app.naviamp.domain.Track, state: PlaybackState, progress: PlaybackProgress) {
        if (forkHeardTrack?.id != track.id) {
            forkFinishHeard()
            forkHeardTrack = track.takeUnless { it.isInternetRadioTrack() || it.id.isDiscoveryPreview() }
            forkHeardSeconds = 0.0
            forkHeardFraction = 0.0
            forkHeardPosition = null
            return // El primer aviso puede traer aún la posición de la canción anterior.
        }
        val position = progress.positionSeconds ?: return
        // Sin posición anterior, o si era aún de la otra canción, se cuenta desde el principio: así no se pierde el primer segundo.
        val step = position - (forkHeardPosition?.takeIf { it <= position } ?: 0.0)
        forkHeardPosition = position
        // Los saltos por la barra no cuentan como escuchado.
        if (state == PlaybackState.Playing && step > 0 && step < 5) forkHeardSeconds += step
        // Sin duración conocida se toma la normal: si no, saltarla al final contaría como nada más empezar.
        val duration = listOf(progress.durationSeconds, track.durationSeconds?.toDouble()).firstOrNull { it != null && it > 0 } ?: 180.0
        forkHeardFraction = (forkHeardSeconds / duration).coerceIn(0.0, 1.0)
    }

    private fun forkFinishHeard() {
        val track = forkHeardTrack ?: return
        val skipped = forkSkippedId == track.id
        forkHeardTrack = null
        forkSkippedId = null
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        if (!taste.enabled) return
        val outcome = taste.outcome(forkHeardFraction, skipped)
        stateStore.state.value.shell.connectionSettings.currentSourceId?.let(taste::useProfile)
        taste.record(track, outcome, strength = kotlin.math.abs(taste.signal(forkHeardFraction)))
        if (outcome != app.naviamp.domain.sonicautoplay.ForkTaste.Outcome.Neutral) providerSource.current()?.let { provider ->
            scope.launch { ForkTasteSync.learned(provider, stateStore.state.value.shell.connectionSettings.currentSourceId) }
        }
        if (outcome == app.naviamp.domain.sonicautoplay.ForkTaste.Outcome.Skipped) scope.launch { forkAfterSkip() }
    }

    private fun forkIsRecommended(now: app.naviamp.domain.queue.PlaybackQueue): Boolean {
        val upcoming = now.contextUpNext()
        return app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId != null ||
            (upcoming.isNotEmpty() && upcoming.all { smartQueue.isFromSmartQueue(it.id) })
    }

    /** Nazmo 79: canción quitada a mano. Solo enseña algo en una radio o con la cola inteligente. */
    internal fun forkRemovedByHand(track: app.naviamp.domain.Track) {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        taste.forgetUndo()
        if (!taste.enabled || (!forkIsRecommended(playback.state.value.queue) && !smartQueue.isFromSmartQueue(track.id))) return
        stateStore.state.value.shell.connectionSettings.currentSourceId?.let(taste::useProfile)
        taste.recordRemoved(track)
    }

    /** Quitada en la página de la radio: cuenta para los gustos y, si es la que suena, sale también de la cola. */
    internal fun forkRemovedFromRadio(track: app.naviamp.domain.Track, playlistId: String) {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        if (!taste.enabled) return
        stateStore.state.value.shell.connectionSettings.currentSourceId?.let(taste::useProfile)
        taste.recordRemoved(track)
        if (app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId != playlistId) return
        val now = playback.state.value.queue
        val index = now.tracks.withIndex().firstOrNull { it.index > now.currentIndex && it.value.id == track.id }?.index ?: return
        val update = queue.removeAt(index)
        effects.applyQueue(update.queue, clearPreparedNext = true)
        presenter.publish(display)
    }

    private var forkCourseJob: Job? = null

    /** Nazmo 79, radio tipo DJ: con varios saltos se buscan canciones de otro ambiente; con uno, solo se reordena. */
    private suspend fun forkAfterSkip() {
        val before = playback.state.value.queue
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        if (!forkIsRecommended(before)) return
        if (forkCourseJob?.isActive == true) return
        if (!taste.needsNewCourse() || forkOffline()) return forkReorderAfterSkip()
        forkCourseJob = scope.launch {
            val radioId = app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId
            val settings = stateStore.state.value.shell.playback.settings
            val preferSonic = settings.effectiveSonicSimilarityEnabled()
            val tracks = smartQueue.newCourse(before, maxOf(10, settings.sonicAutoplayMinimumTracks), preferSonic)
            val now = playback.state.value.queue
            val current = now.current ?: return@launch
            // Mientras se buscaba puede haber cambiado la cola entera; pasar de canción no importa.
            if (now.tracks.map { it.id } != before.tracks.map { it.id } ||
                radioId != app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId) return@launch
            if (tracks.isEmpty()) return@launch forkReorderAfterSkip()
            taste.courseChanged()
            val update = queue.replaceUpcomingTracks(current, tracks)
            effects.applyQueue(update.queue, clearPreparedNext = true)
            presenter.publish(display)
            val provider = providerSource.current()
            if (radioId != null && provider != null) runCatching {
                app.naviamp.domain.sonicautoplay.ForkRadioGrowth.grow(provider, radioId, tracks, preferSonic)
            }
        }
    }

    /** Tras un salto, en una radio o con la cola inteligente, lo que ya no pega pasa al final. */
    private fun forkReorderAfterSkip() {
        val now = playback.state.value.queue
        val current = now.current ?: return
        // Lo que ha puesto el usuario a mano no se mueve: replaceUpcomingTracks lo conserva delante.
        val upcoming = now.contextUpNext()
        if (!forkIsRecommended(now)) return
        val next = app.naviamp.domain.sonicautoplay.ForkTaste.reordered(upcoming) ?: return
        val update = queue.replaceUpcomingTracks(current, next)
        effects.applyQueue(update.queue, clearPreparedNext = true)
        presenter.publish(display)
    }

    private fun reportPlayback(state: PlaybackState, progress: PlaybackProgress) {
        val track = playback.state.value.currentTrack ?: return
        forkListen(track, state, progress)
        val provider = providerSource.current() ?: return
        if (track.id != reportingTrackId) {
            reportingTrackId = track.id
            reportingSessionId += 1
        }
        val now = nowEpochMillis()
        val sourceId = stateStore.state.value.shell.connectionSettings.currentSourceId
        val historyTrack = sourceId?.let { it to track.id }
        if (state == PlaybackState.Playing && historyTrack != null && historyTrack != lastHistoryTrack &&
            !track.isInternetRadioTrack() && !track.id.isDiscoveryPreview()) {
            lastHistoryTrack = historyTrack
            onTrackPlayed(historyTrack.first, track, now)
            app.naviamp.domain.sonicautoplay.ForkPlayHistory.record(track.id.value, now)
        }
        val presenceReport = reporting.stateReport(
            NaviampPlaybackStateReportRequest(
                sessionId = reportingSessionId,
                trackId = track.id,
                isInternetRadioTrack = track.isInternetRadioTrack(),
                supportsPlayReporting = provider.capabilities.supportsPlayReporting,
                playbackState = state,
                progress = progress,
                nowEpochMillis = now,
            ),
        )
        val observation = ListenObservation(provider, track, state, progress, now, presenceReport?.state)
        val previous = listenReportJob
        listenReportJob = scope.launch {
            previous?.join()
            listenReporting.observe(
                observation.provider,
                observation.track,
                observation.state,
                observation.progress,
                observation.now,
                observation.presenceState,
            )
        }
    }

    private fun playback(request: NowPlayingPlaybackActionRequest) {
        val playbackSettings = stateStore.state.value.shell.playback.settings
        // Fork: parar, pausar o ir atrás anula un «Siguiente» que estaba esperando.
        if (request.action in setOf(NowPlayingPlaybackAction.Stop, NowPlayingPlaybackAction.Pause,
                NowPlayingPlaybackAction.TogglePlayPause, NowPlayingPlaybackAction.Previous)) {
            forkNextJob?.cancel()
        }
        // Fork: recién abierta, antes del play se mira si otro aparato va por otra canción.
        if (request.action in setOf(NowPlayingPlaybackAction.TogglePlayPause, NowPlayingPlaybackAction.Resume, NowPlayingPlaybackAction.PlayCurrent)) {
            if (forkPlayJob?.isActive == true) return
            val others = forkOthers
            if (others?.needsLookBeforePlay() == true) {
                forkPlayJob = scope.launch {
                    others.beforePlay()
                    if (!commands.play()) publishStatus(NaviampStatusMessage.NoTracksAvailable)
                }
                return
            }
        }
        when (request.action) {
            NowPlayingPlaybackAction.Stop -> commands.stop()
            NowPlayingPlaybackAction.Pause -> commands.pause()
            NowPlayingPlaybackAction.TogglePlayPause -> commands.playPause()
            NowPlayingPlaybackAction.Resume,
            NowPlayingPlaybackAction.PlayCurrent,
            -> if (!commands.play()) publishStatus(NaviampStatusMessage.NoTracksAvailable)
            NowPlayingPlaybackAction.Seek -> request.seekSeconds?.let { seconds ->
                commands.seek(
                    NaviampPlaybackSeekRequest(
                        positionSeconds = seconds,
                        streamQuality = effects.playbackQuality
                            ?: playbackSettings.streamQualityForNetwork(false),
                        playbackSource = effects.playbackSource,
                        issuedAtMillis = nowEpochMillis(),
                    ),
                ) ?: publishStatus(NaviampStatusMessage.StreamNotSeekable)
            }
            NowPlayingPlaybackAction.Previous -> {
                val forcePrev = app.naviamp.domain.settings.ForkRadioSessions.forceAlwaysPrevious
                if (forcePrev) app.naviamp.domain.settings.ForkRadioSessions.forceAlwaysPrevious = false
                val behavior = if (forcePrev) {
                    app.naviamp.domain.settings.PreviousButtonBehavior.AlwaysPrevious
                } else {
                    playbackSettings.previousButtonBehavior
                }
                navigate(queue.previousCommand(behavior))
                    .publishIfUnavailable(NaviampStatusMessage.NoPreviousTrack)
            }
            NowPlayingPlaybackAction.Next -> {
                forkSkippedId = playback.state.value.currentTrack?.id
                val cmd = queue.nextCommand()
                if (cmd != PlaybackQueueNavigationCommand.None) {
                    navigate(cmd)
                } else if (app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId != null &&
                    !stateStore.state.value.shell.connectionSettings.connection.offline
                ) {
                    forkExtendRadioAndAdvance()
                } else if (!forkNextAfterSimilar()) {
                    publishStatus(NaviampStatusMessage.NoNextTrack)
                }
            }
            NowPlayingPlaybackAction.ToggleShuffle -> {
                val update = queue.toggleUpcomingShuffle()
                if (update.changed) effects.applyQueue(update.queue, clearPreparedNext = true)
                else publishStatus(NaviampStatusMessage.ShuffleNeedsMoreTracks)
            }
            NowPlayingPlaybackAction.CycleRepeatMode -> repeat.cycle()
            NowPlayingPlaybackAction.ChangeVolume -> {
                val requested = request.volumePercent
                if (requested != null) {
                    val softwareVolumeEnabled = effects.capabilities.supportsSoftwareVolume &&
                        stateStore.state.value.shell.capabilities.softwareVolumeControl
                    display.sleepTimer
                        ?.takeIf { sleepTimerFadeProgress(it, nowEpochMillis()) > 0f }
                        ?.let { replaceSleepTimer(it.withoutFade(nowEpochMillis())) }
                    if (sleepTimerFadeAwaitingResume) {
                        sleepTimerFadeAwaitingResume = false
                        sleepTimerClock.restore()
                    }
                    val command = commands.changeVolume(requested, softwareVolumeEnabled)
                    val updated = playbackSettings.copy(volumePercent = command.volumePercent)
                    settings.apply(updated, redownload = false)
                    stateStore.updateShell { shell -> shell.copy(playback = shell.playback.copy(settings = updated)) }
                }
            }
        }
    }

    private suspend fun queue(request: NowPlayingQueueActionRequest) {
        when (request.action) {
            NowPlayingQueueAction.SaveQueueAsPlaylist -> saveQueue(request.playlistName)
            NowPlayingQueueAction.MoveToNext -> request.queueIndex?.let(mutations::moveToNext)
            NowPlayingQueueAction.MoveQueueItem -> {
                if (request.expectedQueue != null && request.expectedQueue != playback.state.value.queue) return
                val fromIndex = request.queueIndex
                val toIndex = request.destinationQueueIndex
                if (fromIndex != null && toIndex != null) mutations.moveUpcoming(fromIndex, toIndex)
            }
            NowPlayingQueueAction.RemoveFromQueue -> request.queueIndex?.let(::removeFromQueue)
            NowPlayingQueueAction.EmptyQueue -> {
                val capture = queueUndo?.capture()
                val update = queue.retainCurrentOnly()
                if (update.changed) {
                    queueUndo?.record(capture, app.naviamp.ui.NaviampQueueUndoKind.ClearedQueue, update.queue)
                    effects.applyQueue(update.queue, update.clearPreparedNext)
                }
            }
        }
    }

    private fun removeFromQueue(index: Int) {
        val current = playback.state.value.queue
        val capture = queueUndo?.capture()?.takeIf { index != current.currentIndex }
        val update = mutations.removeAt(index)
        if (update.changed) {
            queueUndo?.record(capture, app.naviamp.ui.NaviampQueueUndoKind.RemovedTrack, update.queue,
                current.tracks.getOrNull(index)?.title)
        }
    }

    private suspend fun saveQueue(requestedName: String?) {
        val provider = providerSource.current()
        // Saving the queue creates a playlist on the server: while offline, say so instead of calling it.
        if (provider == null || stateStore.connectionOffline()) {
            publishPlaylistStatus(NaviampStatusMessage.ConnectionRequired)
            return
        }
        val name = requestedName?.trim().orEmpty()
        val tracks = playback.state.value.queue.tracks.filterNot { it.id.isDiscoveryPreview() }
        when {
            name.isEmpty() -> publishPlaylistStatus(NaviampStatusMessage.PlaylistNameBlank)
            tracks.isEmpty() -> publishPlaylistStatus(NaviampStatusMessage.QueueEmpty)
            else -> runCatching { provider.createPlaylist(name, tracks.map { it.id }) }
                .onSuccess { publishPlaylistStatus(NaviampStatusMessage.QueueSaved(name)) }
                .onFailure { publishPlaylistStatus(NaviampStatusMessage.PlaylistFailed, it.message) }
        }
    }

    private fun sleepTimer(request: NowPlayingSleepTimerActionRequest) {
        when (request.action) {
            NowPlayingSleepTimerAction.Select -> {
                val selectionRequest = request.request
                if (selectionRequest == null) return
                display = display.withSleepTimer(selectionRequest)
                replaceSleepTimer(display.sleepTimer)
            }
            NowPlayingSleepTimerAction.Cancel -> {
                display = display.copy(sleepTimerNowEpochMillis = nowEpochMillis())
                replaceSleepTimer(null)
            }
        }
    }

    fun expireSleepTimer() {
        commands.stop()
        playback.updatePlaybackState(PlaybackState.Stopped)
        display = display.copy(sleepTimerNowEpochMillis = nowEpochMillis())
        replaceSleepTimer(null)
        publishStatus(NaviampStatusMessage.SleepTimerStoppedPlayback)
        presenter.publish(display)
    }

    private fun sleepTimerDeadlineReached(timer: SleepTimerState) {
        if (display.sleepTimer != timer) return
        if (!timer.pauseAtEnd) {
            expireSleepTimer()
            return
        }
        // A track that is still loading cannot pause, and must not start audibly after the timer.
        if (!commands.pause()) {
            commands.stop()
            playback.updatePlaybackState(PlaybackState.Stopped)
        }
        // The clock has already silenced the output; keep it silent until the listener resumes.
        display = display.copy(sleepTimer = null, sleepTimerNowEpochMillis = nowEpochMillis())
        sleepTimerFadeAwaitingResume = true
        sleepTimerFadeSawPause = false
        publishStatus(NaviampStatusMessage.SleepTimerStoppedPlayback)
        presenter.publish(display)
    }

    private fun replaceSleepTimer(timer: SleepTimerState?) {
        display = display.copy(sleepTimer = timer)
        sleepTimerFadeAwaitingResume = false
        sleepTimerClock.schedule(timer)
        refreshSleepTimerBoundary()
    }

    private fun sleepTimerHoldsAtTrackEnd(): Boolean = playback.state.value.let { live ->
        sleepTimerEndsAfterCurrentTrack(display.sleepTimer, live.queue, live.repeatMode)
    }

    private fun refreshSleepTimerBoundary() {
        val stop = sleepTimerHoldsAtTrackEnd()
        if (stop == stopAfterCurrentApplied) return
        stopAfterCurrentApplied = stop
        effects.setStopAfterCurrent(stop)
    }

    /** The finished track stays current, so Play starts it again rather than the next item. */
    private fun sleepTimerReachedTrackBoundary() {
        display = display.copy(sleepTimerNowEpochMillis = nowEpochMillis())
        replaceSleepTimer(null)
        publishStatus(NaviampStatusMessage.SleepTimerStoppedPlayback)
        presenter.publish(display)
    }

    private fun sleepTimerPlaybackChanged(state: PlaybackState) {
        refreshSleepTimerBoundary()
        val playing = state == PlaybackState.Playing
        if (sleepTimerFadeAwaitingResume) {
            if (!playing) sleepTimerFadeSawPause = true
            else if (sleepTimerFadeSawPause) {
                sleepTimerFadeAwaitingResume = false
                sleepTimerClock.restore()
            }
        }
        val timer = display.sleepTimer?.takeIf { it.fadeMillis > 0L } ?: return
        val updated = timer.withPlaybackActive(playing, nowEpochMillis())
        if (updated != timer) replaceSleepTimer(updated)
    }

    fun tickSleepTimer(nowMillis: Long) {
        display = display.copy(sleepTimerNowEpochMillis = nowMillis)
        presenter.publish(display)
    }

    private fun NaviampCoreNowPlayingDisplayState.withSleepTimer(
        request: SleepTimerRequest,
    ): NaviampCoreNowPlayingDisplayState {
        val live = playback.state.value
        val selection = sleepTimerSelection(
            request = request,
            nowEpochMillis = nowEpochMillis(),
            nowPlaying = live.currentTrack ?: live.queue.current,
            playbackQueue = live.queue,
            playbackProgress = live.progress,
            playbackState = live.playbackState,
            fadeMinutes = stateStore.state.value.shell.playback.settings.sleepTimerFadeMinutes,
        )
        return copy(sleepTimer = selection.timer, sleepTimerNowEpochMillis = selection.nowEpochMillis)
    }

    private fun PlaybackQueueNavigationCommand.publishIfUnavailable(message: NaviampStatusMessage) {
        if (this == PlaybackQueueNavigationCommand.None) publishStatus(message)
    }

    private fun navigate(
        command: PlaybackQueueNavigationCommand,
        automatic: Boolean = false,
    ): PlaybackQueueNavigationCommand {
        val selection = when (command) {
            PlaybackQueueNavigationCommand.Previous -> queue.selectPrevious()
            PlaybackQueueNavigationCommand.Next -> queue.selectNext()
            is PlaybackQueueNavigationCommand.JumpTo ->
                queue.selectIndex(command.index, command.moveSelectedToCurrent)
            PlaybackQueueNavigationCommand.RestartCurrent,
            PlaybackQueueNavigationCommand.None,
            -> null
        }
        when (command) {
            PlaybackQueueNavigationCommand.Previous -> skippingBackward = true
            PlaybackQueueNavigationCommand.Next, is PlaybackQueueNavigationCommand.JumpTo -> skippingBackward = false
            PlaybackQueueNavigationCommand.RestartCurrent, PlaybackQueueNavigationCommand.None -> Unit
        }
        selection?.applyToLivePlayback()
        if (command != PlaybackQueueNavigationCommand.None) {
            if (automatic) effects.applyAutomaticNavigation(command) else effects.applyNavigation(command)
        }
        return command
    }

    private fun PlaybackQueueSelectionUpdate.applyToLivePlayback() {
        if (!changed) return
        // The previous track's sidecar load (waveform/audio download) must not outlive the skip:
        // a slow stream may not reach Playing before the next skip, so nothing else cancels it.
        sidecarLoadJob?.cancel()
        sidecarLoadJob = null
        sidecarTrackId = null
        playback.updateCurrentTrack(queue.current)
    }

    /** [dialogText] keeps the playlist dialog's existing in-place line; the notice is the translated outcome. */
    private fun publishPlaylistStatus(message: NaviampStatusMessage, providerMessage: String? = null) {
        display = display.copy(playlistActionStatus = app.naviamp.ui.providerMessageOr(providerMessage) { message })
        publishStatus(message)
    }

    private fun publishStatus(message: NaviampStatusMessage) = stateStore.publishStatus(message)

    /** Tracks passed over in a row because they had no saved file; reset once something plays. */
    private var tracksNotDownloadedSkipped = 0

    /** The last move was Previous, so a track without a saved file is passed over toward the start. */
    private var skippingBackward = false

    /** The skip notice was shown for the current run of skips, which may turn around once. */
    private var skipNoticeShown = false

    /**
     * Offline Mode and downloaded-only queues play saved files only. A track without one moves on to
     * the next track instead of stopping, with one notice per run of skips, until the whole queue has
     * been tried or there is no next track. After Previous it moves on in that direction instead; when
     * no earlier track is left it turns around once and goes forward.
     */
    private fun trackNotDownloadedStateChanged(state: PlaybackState) {
        if (state == PlaybackState.Playing) {
            tracksNotDownloadedSkipped = 0
            skippingBackward = false
            skipNoticeShown = false
        }
        if (state !is PlaybackState.Error || state.message != app.naviamp.domain.playback.PlaybackTrackNotDownloaded) return
        var command = if (skippingBackward) {
            queue.previousCommand(app.naviamp.domain.settings.PreviousButtonBehavior.AlwaysPrevious)
        } else {
            queue.nextCommand()
        }
        if (skippingBackward && command == PlaybackQueueNavigationCommand.None) {
            // Nothing earlier is downloaded: turn around and look forward from here instead.
            skippingBackward = false
            tracksNotDownloadedSkipped = 0
            command = queue.nextCommand()
        }
        tracksNotDownloadedSkipped += 1
        if (command == PlaybackQueueNavigationCommand.None ||
            tracksNotDownloadedSkipped >= playback.state.value.queue.tracks.size
        ) {
            tracksNotDownloadedSkipped = 0
            skippingBackward = false
            skipNoticeShown = false
            publishStatus(NaviampStatusMessage.NoDownloadedTracksLeft)
            return
        }
        if (!skipNoticeShown) publishStatus(NaviampStatusMessage.SkippedTracksNotDownloaded)
        skipNoticeShown = true
        navigate(command)
    }
}

internal fun playbackProfileDiagnosticRows(
    queue: PlaybackQueue,
    global: PlaybackSettings,
): app.naviamp.ui.NaviampDiagnosticsSectionUi {
    val group = queue.groupAt()
    val trackProfile = app.naviamp.domain.playback.resolvePlaybackProfile(group, global)
    val resolvedTrack = trackProfile.settings
    val replayGainSource = when {
        group == null -> NaviampDiagnosticValue.GlobalPlayerSettings
        else -> when (trackProfile.replayGainSource) {
            app.naviamp.domain.playback.PlaybackProfileLayer.Group -> NaviampDiagnosticValue.CustomGroupProfile
            app.naviamp.domain.playback.PlaybackProfileLayer.AlbumDefaults -> NaviampDiagnosticValue.AlbumPlaybackDefault
            app.naviamp.domain.playback.PlaybackProfileLayer.Global -> NaviampDiagnosticValue.GroupInheritsGlobal
        }
    }
    val nextIndex = queue.nextIndex(repeatTrack = false)
    val transitionGroup = nextIndex?.let { queue.groupForTransition(toIndex = it) }
    val transition = app.naviamp.domain.playback.resolvePlaybackProfile(transitionGroup, global)
    val resolvedTransition = transition.settings
    val transitionSource = when {
        nextIndex == null -> NaviampDiagnosticValue.NoNextTrack
        transitionGroup != null -> when (transition.transitionSource) {
            app.naviamp.domain.playback.PlaybackProfileLayer.Group -> NaviampDiagnosticValue.CustomGroupProfile
            app.naviamp.domain.playback.PlaybackProfileLayer.AlbumDefaults -> NaviampDiagnosticValue.AlbumPlaybackDefault
            app.naviamp.domain.playback.PlaybackProfileLayer.Global -> NaviampDiagnosticValue.GroupInheritsGlobal
        }
        group != null -> NaviampDiagnosticValue.GlobalAtGroupBoundary
        else -> NaviampDiagnosticValue.GlobalPlayerSettings
    }
    return app.naviamp.ui.naviampDiagnosticsSection("Playback profile") {
        row("Custom profile active", group?.profile?.isInherited == false)
        val groupLabel = group?.label?.ifBlank { group.target.type.name }
        if (groupLabel == null) row("Queue group", NaviampDiagnosticValue.None) else row("Queue group", groupLabel)
        val target = group?.let { "${it.target.type.name}: ${it.target.id}" }
        if (target.isNullOrBlank()) row("Profile target", NaviampDiagnosticValue.None) else row("Profile target", target)
        group?.profile?.transitionMode?.name?.let { row("Transition override", it) }
            ?: row("Transition override", NaviampDiagnosticValue.None)
        group?.profile?.replayGainMode?.name?.let { row("ReplayGain override", it) }
            ?: row("ReplayGain override", NaviampDiagnosticValue.None)
        row("Resolved ReplayGain", resolvedTrack.replayGainMode.displayName)
        row("ReplayGain source", replayGainSource)
        row("Shuffled group", group?.shuffled == true)
        row("Next transition source", transitionSource)
        when {
            nextIndex == null -> row("Next transition", NaviampDiagnosticValue.None)
            resolvedTransition.crossfadeDurationSeconds > 0 -> row(
                "Next transition",
                app.naviamp.ui.naviampDiagnosticCrossfade(resolvedTransition.crossfadeDurationSeconds),
                "Crossfade ${resolvedTransition.crossfadeDurationSeconds}s",
            )
            resolvedTransition.gaplessEnabled -> row(
                "Next transition",
                app.naviamp.ui.naviampDiagnosticGapless(),
                PlaybackTransitionMode.Gapless.name,
            )
            else -> row("Next transition", NaviampDiagnosticValue.TrackBreak)
        }
    }
}

private const val PlaybackSessionSaveIntervalMillis = 5_000L
private const val ConnectHandoffFavoriteMarker = "1970-01-01T00:00:00Z"
