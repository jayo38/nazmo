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

    private fun at(seconds: Double, paused: Boolean = false) =
        ForkElsewhere(song("b").copy(durationSeconds = 200), seconds, paused, "iPhone", true, "Naviamp nz-iPhone-aa")
    private val abc = queue("a", "b", "c", current = "b")
    private fun result(next: ForkContinuation) = Triple(next.tracks[next.index].id.value, next.tracks.size, next.seconds)

    @Test fun continuesTheSameSongWhereItGoes() = assertEquals(Triple("b", 3, 52.0), result(forkContinuation(at(50.0), abc, 2.0, fresh = true)))
    /** El fallo del 25-dic: con la tarjeta atrasada se daba por acabada y sonaba otra canción. */
    @Test fun oldInformationNeverChangesTheSong() = assertEquals(Triple("b", 3, 50.0), result(forkContinuation(at(50.0), abc, 600.0, fresh = false)))
    @Test fun aSongThatHasJustEndedGivesWayToTheNext() = assertEquals(Triple("c", 3, 0.0), result(forkContinuation(at(199.0), abc, 1.0, fresh = true)))
    @Test fun pausedStaysWhereItWas() = assertEquals(Triple("b", 3, 50.0), result(forkContinuation(at(50.0, paused = true), abc, 900.0, fresh = true)))
    @Test fun withoutAQueueOnlyTheSong() = assertEquals(Triple("b", 1, 51.0), result(forkContinuation(at(50.0), null, 1.0, fresh = true)))

    @Test fun aClosedDeviceDoesNotHideTheOneInUse() {
        val closed = playing("z", player = "Naviamp nz-iPhone-zz")
        assertEquals("b", forkActive(listOf(closed, playing("b")), abc)?.track?.id?.value)
        assertEquals("z", forkActive(listOf(closed, playing("b")), null)?.track?.id?.value)
        assertNull(forkActive(emptyList(), abc))
    }
}
