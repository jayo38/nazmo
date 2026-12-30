package app.naviamp.domain.playback

import app.naviamp.domain.Track
import app.naviamp.domain.queue.PlaybackQueue
import app.naviamp.domain.queue.PlaybackQueueGroup
import app.naviamp.domain.queue.UpcomingShufflePolicy

class PlaybackQueueMutationManager(
    private val upcomingShuffle: UpcomingShufflePolicy = UpcomingShufflePolicy(),
) {
    fun appendTracks(
        currentQueue: PlaybackQueue,
        tracksToAdd: List<Track>,
        label: String = "tracks",
        existingTracks: List<Track> = currentQueue.tracks,
        deduplicateExisting: Boolean = false,
        maxHistory: Int? = null,
        group: PlaybackQueueGroup? = null,
    ): PlaybackQueueUpdate {
        val tracks = appendableTracks(
            // Fork: al añadir varias se saltan las de «No me gusta»; una sola es a propósito.
            tracksToAdd = if (tracksToAdd.size > 1) app.naviamp.domain.ForkDislike.skip(tracksToAdd) else tracksToAdd,
            existingTracks = existingTracks,
            deduplicateExisting = deduplicateExisting,
        )
        val nextQueue = when {
            tracks.isEmpty() -> currentQueue
            currentQueue.isInactiveEmpty -> PlaybackQueue(
                tracks = tracks,
                currentIndex = 0,
                groups = group?.copy(startIndex = 0, endIndexExclusive = tracks.size)?.let(::listOf).orEmpty(),
            )
            group != null -> currentQueue.appendGroupedTracks(tracks, group, maxHistory = maxHistory)
            else -> currentQueue.appendTracks(tracks, maxHistory = maxHistory)
        }
        return PlaybackQueueUpdate(
            queue = nextQueue,
            tracksChanged = tracks.isNotEmpty(),
            status = queueAppendStatus(
                originalTracks = tracksToAdd,
                tracksToAdd = tracks,
                label = label,
                deduplicateExisting = deduplicateExisting,
            ),
            outcome = playbackQueueAddOutcome(tracksToAdd, tracks, deduplicateExisting, playNext = false),
        )
    }

    fun appendQueueTracks(
        currentQueue: PlaybackQueue,
        tracksToAdd: List<Track>,
        maxHistory: Int? = null,
    ): PlaybackQueueMutationUpdate {
        val update = appendTracks(
            currentQueue = currentQueue,
            tracksToAdd = tracksToAdd,
            maxHistory = maxHistory,
        )
        return PlaybackQueueMutationUpdate(
            queue = update.queue,
            changed = update.tracksChanged,
        )
    }

    fun playNextTracks(
        currentQueue: PlaybackQueue,
        tracksToAdd: List<Track>,
        label: String = "tracks",
        existingTracks: List<Track> = currentQueue.tracks,
        deduplicateExisting: Boolean = false,
        maxHistory: Int? = null,
        group: PlaybackQueueGroup? = null,
    ): PlaybackQueueUpdate {
        val tracks = appendableTracks(
            // Fork: al añadir varias se saltan las de «No me gusta»; una sola es a propósito.
            tracksToAdd = if (tracksToAdd.size > 1) app.naviamp.domain.ForkDislike.skip(tracksToAdd) else tracksToAdd,
            existingTracks = existingTracks,
            deduplicateExisting = deduplicateExisting,
        )
        val nextQueue = when {
            tracks.isEmpty() -> currentQueue
            currentQueue.isInactiveEmpty -> PlaybackQueue(
                tracks = tracks,
                currentIndex = 0,
                groups = group?.copy(startIndex = 0, endIndexExclusive = tracks.size)?.let(::listOf).orEmpty(),
            )
            group != null -> currentQueue.playNextGroupedTracks(tracks, group, maxHistory = maxHistory)
            else -> currentQueue.playNextTracks(tracks, maxHistory = maxHistory)
        }
        return PlaybackQueueUpdate(
            queue = nextQueue,
            tracksChanged = tracks.isNotEmpty(),
            status = queuePlayNextStatus(
                originalTracks = tracksToAdd,
                tracksToAdd = tracks,
                label = label,
                deduplicateExisting = deduplicateExisting,
            ),
            outcome = playbackQueueAddOutcome(tracksToAdd, tracks, deduplicateExisting, playNext = true),
        )
    }

    /** Fork (Nazmo 79): «Añadir a la cola» suena tras la actual, en orden, y luego sigue lo que había. */
    fun forkQueueTracks(currentQueue: PlaybackQueue, tracksToAdd: List<Track>, label: String, group: PlaybackQueueGroup? = null): PlaybackQueueUpdate {
        if (currentQueue.isInactiveEmpty) return appendTracks(currentQueue, tracksToAdd, label, group = group)
        return PlaybackQueueUpdate(
            queue = when {
                tracksToAdd.isEmpty() -> currentQueue
                group != null -> currentQueue.playNextGroupedTracks(tracksToAdd, group, direct = true)
                else -> currentQueue.playNextTracks(tracksToAdd, direct = true)
            },
            tracksChanged = tracksToAdd.isNotEmpty(),
            status = queueAppendStatus(originalTracks = tracksToAdd, tracksToAdd = tracksToAdd, label = label, deduplicateExisting = false),
            outcome = playbackQueueAddOutcome(tracksToAdd, tracksToAdd, false, playNext = false),
        )
    }

    fun playNextTrack(
        currentQueue: PlaybackQueue,
        track: Track,
        maxHistory: Int? = null,
    ): PlaybackQueueUpdate {
        val nextQueue = currentQueue.playNextTrack(track, maxHistory)
        return PlaybackQueueUpdate(
            queue = nextQueue,
            tracksChanged = true,
            status = "Added 1 track to play next.",
            outcome = PlaybackQueueAddOutcome.AddedToPlayNext,
        )
    }

    fun updateTrack(
        currentQueue: PlaybackQueue,
        updatedTrack: Track,
    ): PlaybackQueueMutationUpdate {
        val updatedTracks = currentQueue.tracks.map { track ->
            if (track.id == updatedTrack.id) updatedTrack else track
        }
        if (updatedTracks == currentQueue.tracks) {
            return PlaybackQueueMutationUpdate(queue = currentQueue, changed = false)
        }
        return PlaybackQueueMutationUpdate(
            queue = currentQueue.copy(tracks = updatedTracks),
            changed = true,
        )
    }

    fun replaceUpcomingTracks(
        currentQueue: PlaybackQueue,
        currentTrack: Track,
        upcomingTracks: List<Track>,
        maxHistory: Int? = null,
    ): PlaybackQueueMutationUpdate {
        val nextQueue = currentQueue.replaceUpcomingTracks(currentTrack, upcomingTracks, maxHistory)
        return PlaybackQueueMutationUpdate(
            queue = nextQueue,
            changed = nextQueue != currentQueue,
            clearPreparedNext = true,
        )
    }

    fun toggleUpcomingShuffle(
        currentQueue: PlaybackQueue,
        shuffledSnapshot: app.naviamp.domain.queue.UpcomingShuffleSnapshot?,
    ): PlaybackShuffleUpdate {
        val toggle = currentQueue.toggleUpcomingShuffle(shuffledSnapshot, upcomingShuffle)
            ?: return PlaybackShuffleUpdate(
                queue = currentQueue,
                shuffledSnapshot = shuffledSnapshot,
                changed = false,
            )
        return PlaybackShuffleUpdate(
            queue = toggle.queue,
            shuffledSnapshot = toggle.shuffledSnapshot,
            changed = true,
        )
    }

    private val PlaybackQueue.isInactiveEmpty: Boolean
        get() = currentIndex < 0 && tracks.isEmpty()
}
