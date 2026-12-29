package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.ArtistId
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.playback.ForkCarVolume
import app.naviamp.domain.sonicautoplay.ForkTaste.Outcome
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ForkTasteTest {
    @BeforeTest fun start() { ForkTaste.reset(); ForkTaste.random = Random(7) }
    @AfterTest fun end() { ForkTaste.reset(); ForkTaste.random = Random.Default; ForkCarVolume.release() }

    private fun track(id: String, artist: String = id, genre: String = "g-$artist") = Track(
        id = TrackId("taste-$id"), title = id, artistId = ArtistId(artist), artistName = artist, albumTitle = "A",
        durationSeconds = 180, coverArtId = null, audioInfo = null, replayGain = null, genres = listOf(genre),
    )
    private val pool = (1..100).map { track("$it", "artist-${it % 40}") }

    @Test fun tasteFollowsTheAccountAcrossDevicesAndIsNotMixedBetweenPeople() {
        val saved = mutableMapOf<String, String>()
        val (reader, writer) = app.naviamp.domain.settings.ForkPrefs.reader to app.naviamp.domain.settings.ForkPrefs.writer
        app.naviamp.domain.settings.ForkPrefs.reader = { saved[it] }
        app.naviamp.domain.settings.ForkPrefs.writer = { key, value -> saved[key] = value }
        try {
            val song = pool[5]; val now = 1_800_000_000_000
            ForkTaste.useProfile("diego")
            ForkTaste.record(song, Outcome.SkippedSoon, now)
            assertTrue(ForkTaste.merge(null, now), "falta en la cuenta")
            val cloud = ForkTaste.encode(now)
            assertEquals(false, ForkTaste.merge(cloud, now), "ya está todo subido")
            ForkTaste.useProfile("otra persona")
            assertEquals(1.0, ForkTaste.taste(song, now))
            // Otro aparato de la misma persona, vacío: lo recibe de la cuenta.
            assertEquals(false, ForkTaste.merge(cloud, now))
            assertTrue(ForkTaste.taste(song, now) < 0.8)
            // Y al volver a la primera cuenta sigue lo suyo.
            ForkTaste.useProfile("diego")
            assertTrue(ForkTaste.taste(song, now) < 0.8)
        } finally {
            ForkTaste.useProfile("")
            app.naviamp.domain.settings.ForkPrefs.reader = reader
            app.naviamp.domain.settings.ForkPrefs.writer = writer
        }
    }

    @Test fun outcomesFollowHowMuchWasHeard() {
        assertEquals(Outcome.SkippedSoon, ForkTaste.outcome(0.1, true))
        assertEquals(Outcome.SkippedMid, ForkTaste.outcome(0.5, true))
        assertEquals(Outcome.Neutral, ForkTaste.outcome(0.1, false))
        assertEquals(Outcome.Finished, ForkTaste.outcome(0.95, false))
    }

    @Test fun sameRadioTwiceIsNotTheSameList() {
        val first = ForkTaste.choose(pool, 20).map { it.id }
        val second = ForkTaste.choose(pool, 20).map { it.id }
        assertEquals(20, first.distinct().size)
        assertNotEquals(first, second)
        assertTrue(first.intersect(second.toSet()).size < 14, "repite ${first.intersect(second.toSet()).size}")
    }

    @Test fun skippedOnesComeOutLessAndFinishedOnesMore() {
        val bad = pool[3]; val good = pool[4]
        repeat(3) { ForkTaste.record(bad, Outcome.SkippedSoon); ForkTaste.record(good, Outcome.Finished) }
        assertTrue(ForkTaste.taste(bad) < 0.6 && ForkTaste.taste(good) > 1.4)
        var badCount = 0; var goodCount = 0
        repeat(200) {
            val ids = ForkTaste.choose(pool, 20).map { it.id }
            if (bad.id in ids) badCount++
            if (good.id in ids) goodCount++
        }
        assertTrue(goodCount > badCount * 3, "buena $goodCount, mala $badCount")
    }

    @Test fun closestStillWinMostOfTheTime() {
        var near = 0; var far = 0
        repeat(100) { ForkTaste.choose(pool, 20).forEach { if (it in pool.take(50)) near++ else far++ } }
        assertTrue(near > far * 2, "cerca $near, lejos $far")
    }

    @Test fun artistsAreSpreadAndNothingIsLeftEmpty() {
        val picked = ForkTaste.choose(pool, 20)
        assertTrue(picked.windowed(2).none { it[0].artistName == it[1].artistName })
        assertEquals(5, ForkTaste.choose((1..5).map { track("s$it", "solo") }, 20).size)
        assertEquals(emptyList(), ForkTaste.choose(emptyList(), 20))
    }

    @Test fun afterSkipsTheSameKindGoesLast() {
        val a = track("a", "trap-a", "trap"); val b = track("b", "rock", "rock"); val c = track("c", "trap-a", "trap")
        assertEquals(null, ForkTaste.reordered(listOf(a, b)))
        ForkTaste.record(c, Outcome.SkippedSoon)
        assertEquals(listOf(b, a), ForkTaste.reordered(listOf(a, b)))
    }

    @Test fun oldOpinionsFade() {
        val t = track("old")
        val year = 365L * 24 * 60 * 60 * 1000
        ForkTaste.record(t, Outcome.SkippedSoon, at = 1_000)
        assertTrue(ForkTaste.taste(t, 1_000 + year) > 0.98)
    }

    @Test fun carVolumeGoesBackToFull() {
        ForkCarVolume.set(10)
        assertEquals(0.25f, ForkCarVolume.factor)
        ForkCarVolume.set(-3)
        assertEquals(0f, ForkCarVolume.factor)
        ForkCarVolume.release()
        assertEquals(1f, ForkCarVolume.factor)
    }
}
