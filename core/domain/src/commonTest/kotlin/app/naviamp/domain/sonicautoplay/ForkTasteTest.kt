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

private object System0 { fun now() = app.naviamp.domain.diagnostics.NaviampLog.nowEpochMillis() }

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
            ForkTaste.record(song, Outcome.Skipped, now)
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
        assertEquals(Outcome.Skipped, ForkTaste.outcome(0.1, true))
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
        repeat(3) { ForkTaste.record(bad, Outcome.Skipped); ForkTaste.record(good, Outcome.Finished) }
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
        ForkTaste.record(c, Outcome.Skipped)
        assertEquals(listOf(b, a), ForkTaste.reordered(listOf(a, b)))
    }

    @Test fun oldOpinionsFade() {
        val t = track("old")
        val year = 365L * 24 * 60 * 60 * 1000
        ForkTaste.record(t, Outcome.Skipped, at = 1_000)
        assertTrue(ForkTaste.taste(t, 1_000 + year) > 0.98)
    }

    @Test fun removingOnceIsSoftAndUndoForgetsIt() {
        val t = track("quitada")
        ForkTaste.recordRemoved(t)
        assertTrue(ForkTaste.taste(t) < 1.0)
        ForkTaste.undoRemoved()
        assertEquals(1.0, ForkTaste.taste(t))
        val now = System0.now()
        repeat(6) { ForkTaste.recordRemoved(t, now) }
        assertTrue(ForkTaste.taste(t, now) < 0.6)
        assertTrue(ForkTaste.taste(t, now + 200L * 24 * 60 * 60 * 1000) > 0.9, "vuelve a probar")
    }

    @Test fun severalSkipsWithSongsInBetweenChangeCourse() {
        val now = System0.now()
        fun sad(n: Int) = track("triste$n", "x$n", "Bolero")
        fun ok(n: Int) = track("bien$n", "y$n", "Rock")
        ForkTaste.record(sad(1), Outcome.Skipped, now - 60_000)
        ForkTaste.record(ok(1), Outcome.Finished, now - 50_000)
        ForkTaste.record(sad(2), Outcome.Skipped, now - 40_000)
        assertEquals(false, ForkTaste.needsNewCourse(now))
        ForkTaste.record(ok(2), Outcome.Finished, now - 30_000)
        ForkTaste.record(sad(3), Outcome.Skipped, now - 20_000)
        assertTrue(ForkTaste.needsNewCourse(now))
        // Otro triste de un artista que no se ha saltado también baja; uno neutro no.
        assertTrue(ForkTaste.taste(track("otra", "z", "Bolero triste"), now) < 0.75)
        assertEquals(1.0, ForkTaste.taste(track("neutra", "w", "Pop"), now))
        assertEquals(listOf("taste-bien1", "taste-bien2"), ForkTaste.courseSeeds(now).map { it.value })
        ForkTaste.courseChanged(now - 10_000)
        assertEquals(false, ForkTaste.needsNewCourse(now))
        assertTrue(ForkTaste.drifted(now))
        // El rumbo nuevo tampoco: bastan dos.
        ForkTaste.record(track("n1"), Outcome.Skipped, now - 5_000)
        ForkTaste.record(track("n2"), Outcome.Skipped, now)
        assertTrue(ForkTaste.needsNewCourse(now))
    }

    @Test fun addedSongsPlayInOrderAndThenTheListGoesOn() {
        val (a, b, c) = listOf(track("a"), track("b"), track("c"))
        val group = app.naviamp.domain.queue.PlaybackQueueGroup(id = "g", target = app.naviamp.domain.playback.PlaybackProfileTarget(app.naviamp.domain.playback.PlaybackProfileTargetType.Playlist, "g"), label = "Lista", startIndex = 0, endIndexExclusive = 3)
        var queue = app.naviamp.domain.queue.PlaybackQueue(listOf(a, b, c), 0, groups = listOf(group))
        val manager = app.naviamp.domain.playback.PlaybackQueueMutationManager()
        listOf("1", "2", "3").forEach { queue = manager.forkQueueTracks(queue, listOf(track(it)), "tracks").queue }
        assertEquals(listOf("a", "1", "2", "3", "b", "c"), queue.tracks.map { it.title })
        assertEquals(3, queue.playNextCount)
        // Si la radio cambia de rumbo, lo añadido a mano se queda delante.
        assertEquals(listOf("a", "1", "2", "3", "z"), queue.replaceUpcomingTracks(a, listOf(track("z"))).tracks.map { it.title })
    }

    @Test fun theSoonerTheSkipTheHarderItCounts() {
        val now = System0.now()
        fun after(seconds: Double): Double {
            ForkTaste.reset()
            val t = track("s")
            ForkTaste.record(t, Outcome.Skipped, now, ForkTaste.rejection(seconds / 180))
            return ForkTaste.affinity(t.id.value, null, "otro", "otro", now)
        }
        listOf(0.0 to 0.75, 5.0 to 0.75, 10.0 to 0.80, 30.0 to 0.87, 90.0 to 0.93, 152.9 to 1.0).forEach { (seconds, expected) ->
            assertEquals(expected, after(seconds), 0.003, "a los $seconds s")
        }
        val steps = (5..150 step 5).map { after(it.toDouble()) }
        assertEquals(steps.sorted(), steps)
    }

    @Test fun lateSkipsTakeLongerToChangeCourse() {
        val now = System0.now()
        fun changesAfter(skips: Int, seconds: Int): Boolean {
            ForkTaste.reset()
            repeat(skips) { ForkTaste.record(track("l$it"), Outcome.Skipped, now - 1000 + it, ForkTaste.rejection(seconds / 180.0)) }
            return ForkTaste.needsNewCourse(now)
        }
        assertEquals(listOf(false, true), listOf(changesAfter(2, 5), changesAfter(3, 30)))
        assertEquals(listOf(false, true), listOf(changesAfter(3, 90), changesAfter(4, 90)))
        assertEquals(false, changesAfter(6, 150))
        assertEquals(emptyList(), ForkTaste.recentlySkipped(now), "casi entera: no se aparta lo que suena parecido")
    }

    @Test fun skippingALovedSongIsOnlyForToday() {
        val now = System0.now()
        val loved = track("loved").copy(favoritedAtIso8601 = "2026-01-01"); val other = track("other")
        listOf(loved, other).forEach { ForkTaste.record(it, Outcome.Skipped, now) }
        fun index(t: Track) = ForkTaste.affinity(t.id.value, null, "x", "x", now)
        assertEquals(0.9, index(loved), 0.001)
        assertEquals(0.75, index(other), 0.001)
    }

    @Test fun whatWasAlreadyPlayedGivesAHeadStartPerPerson() {
        val album = app.naviamp.domain.Album(app.naviamp.domain.AlbumId("al"), "Disco", "Estopa", null, null, playCount = 80)
        val known = track("k", "id-estopa").copy(artistName = "Estopa")
        assertEquals(1.0, ForkTaste.taste(known))
        ForkTaste.inherit(listOf(album))
        assertTrue(ForkTaste.taste(known) in 1.1..1.16)
        assertTrue(ForkTaste.taste(known.copy(playCount = 30)) > ForkTaste.taste(known))
        assertEquals(1.0, ForkTaste.taste(track("nadie")))
        ForkTaste.reset()
        assertEquals(false, ForkTaste.knowsPlayed)
    }

    @Test fun tasteSurvivesANewServerIdAndOldProfilesAreConverted() {
        val now = System0.now()
        val old = track("Vino Tinto", "estopa")
        val again = old.copy(id = TrackId("otro-id"), title = "Vino tinto (feat. Alguien)")
        // Perfil de la v79: solo por id.
        ForkTaste.merge("nazmo-gustos1\nt:taste-vino tinto\t0.512\t$now\na:estopa\t1.3\t$now", now)
        assertEquals(1, ForkTaste.unnamed())
        assertEquals(1.3, ForkTaste.taste(again, now), 0.001, "aún no se sabe qué canción es")
        ForkTaste.link(listOf(old, track("otra")))
        assertEquals(0, ForkTaste.unnamed())
        assertEquals(0.512 * 1.3, ForkTaste.taste(again, now), 0.001)
        assertEquals(0.512 * 1.3, ForkTaste.taste(old, now), 0.001)
        val cloud = ForkTaste.encode(now)
        assertTrue("s:estopa|vinotinto" in cloud && "t:" !in cloud, cloud)
        // Servidor nuevo, aparato nuevo y otro id.
        ForkTaste.reset()
        ForkTaste.merge(cloud, now)
        assertEquals(0.512 * 1.3, ForkTaste.taste(again, now), 0.001)
        // Otro aparato la oye después: aquí cambia también por el id y no queda nada sin nombre.
        ForkTaste.reset()
        ForkTaste.merge(cloud, now); ForkTaste.link(listOf(old))
        ForkTaste.merge(cloud.replace("0.512\t$now", "0.9\t${now + 5}"), now)
        assertEquals(0.9 * 1.3, ForkTaste.taste(old, now), 0.001)
        assertEquals(0, ForkTaste.unnamed())
    }

    @Test fun aFullProfileStaysSmallAndAnEmptyOneHasNothingToSay() {
        val now = System0.now()
        assertEquals(false, ForkTaste.merge(null, now), "vacío: no se sube")
        repeat(1500) { ForkTaste.record(track("Una canción con un título bastante largo $it", "Artista de nombre largo $it"), Outcome.Finished, now + it) }
        val bytes = ForkTaste.encode(now + 1500).encodeToByteArray().size
        println("PERFIL_BYTES=$bytes")
        assertTrue(bytes < 50_000, "$bytes")
        assertEquals(501, ForkTaste.encode(now + 1500).lines().size)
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
