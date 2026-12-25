package app.naviamp.domain.provider

import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForkSavedQueueTest {
    private fun song(id: String) = Track(id = TrackId(id), title = id, artistName = "x", albumTitle = null,
        durationSeconds = null, coverArtId = null, audioInfo = null, replayGain = null)
    private fun playing(id: String, player: String = "Naviamp nz-iPhone-aa") = ForkElsewhere(song(id), 0.0, false, "iPhone", true, player)
    private fun queue(vararg ids: String, current: String?, by: String = "Naviamp nz-iPhone-aa") =
        ForkSavedQueue(ids.map(::song), current, by)

    @Test fun usesTheMarkedSong() = assertEquals(1, queue("a", "b", "c", current = "b").indexFor(playing("b")))
    @Test fun followsWhenTheOtherDeviceMovedOn() = assertEquals(2, queue("a", "b", "c", current = "b").indexFor(playing("c")))
    @Test fun repeatedSongAfterTheMarkedOneWins() = assertEquals(2, queue("a", "b", "a", current = "b").indexFor(playing("a")))
    @Test fun ignoresAQueueSavedByAnotherDevice() {
        assertNull(queue("a", current = "a", by = "Naviamp nz-iPhone-bb").indexFor(playing("a")))
        assertNull(queue("a", current = "a", by = "Naviamp").indexFor(playing("a")))
        assertNull(queue("a", current = "a", by = "").indexFor(playing("a")))
    }
    @Test fun ignoresAQueueWithoutTheSong() = assertNull(queue("a", "b", current = "a").indexFor(playing("z")))
}
