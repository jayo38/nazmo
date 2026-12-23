package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.Album
import app.naviamp.domain.AlbumDetails
import app.naviamp.domain.AlbumId
import app.naviamp.domain.Artist
import app.naviamp.domain.ArtistDetails
import app.naviamp.domain.ArtistId
import app.naviamp.domain.ProviderId
import app.naviamp.domain.StreamRequest
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.provider.ConnectionValidation
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.MediaSearchResults
import app.naviamp.domain.provider.ProviderCapabilities
import app.naviamp.domain.provider.SonicSimilarTrack
import app.naviamp.domain.queue.PlaybackQueue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ForkSmartQueueTest {
    private val loose = track("sq-loose")
    private val queue = PlaybackQueue(listOf(loose), 0)

    @Test
    fun audioMuseGoesFirstAndNothingElseIsAsked() = runTest {
        val provider = Fake(sonic = listOf(track("sq-sonic")), regular = listOf(track("sq-regular")))
        assertEquals(listOf("sq-sonic"), ask(provider))
        assertEquals(listOf("sonic"), provider.calls)
    }

    @Test
    fun fallsBackInOrderUntilSomethingIsFound() = runTest {
        assertEquals(listOf("sq-regular"), ask(Fake(regular = listOf(track("sq-regular")), artist = listOf(track("sq-artist")))))
        assertEquals(listOf("sq-artist"), ask(Fake(artist = listOf(loose, track("sq-artist")), genre = listOf(track("sq-genre")))))
        val last = Fake(genre = listOf(loose, track("sq-genre")))
        assertEquals(listOf("sq-genre"), ask(last))
        assertEquals(listOf("sonic", "regular", "artist", "genre"), last.calls)
        assertEquals(emptyList(), ask(Fake()))
    }

    @Test
    fun aFailingStepDoesNotStopTheNextOne() = runTest {
        assertEquals(listOf("sq-genre"), ask(Fake(genre = listOf(track("sq-genre")),
            failing = setOf("sonic", "regular", "artist"))))
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        assertFailsWith<CancellationException> { ask(Fake(cancelled = "artist")) }
    }

    @Test
    fun keepsGoingTrackAfterTrackWithoutRepeating() = runTest {
        val provider = Fake(artist = (1..40).map { track("sq-many-$it") })
        var current = queue
        repeat(4) {
            val added = ForkSmartQueue { provider }.continuationTracks(current, 10, true)
            assertEquals(10, added.size)
            val all = current.tracks + added
            current = PlaybackQueue(all, all.lastIndex)
        }
        assertEquals(41, current.tracks.map { it.id }.distinct().size)
    }

    @Test
    fun whenAudioMuseComesBackItReplacesTheWeakOnesOnly() = runTest {
        val down = mutableSetOf("sonic")
        val provider = Fake(sonic = listOf(track("sq-good-1"), track("sq-good-2")),
            regular = listOf(track("sq-weak-1"), track("sq-weak-2")), failing = down)
        val smart = ForkSmartQueue { provider }
        val weak = smart.continuationTracks(queue, 10, true)
        val mine = track("sq-mine")
        val full = PlaybackQueue(listOf(loose) + weak + mine, 0)
        assertEquals(null, smart.upgradedUpcoming(full)) // Sigue caído: no se toca nada.
        down.clear()
        val better = smart.upgradedUpcoming(full)!!.map { it.id.value }
        assertEquals(listOf("sq-mine"), better.drop(2))
        assertEquals(setOf("sq-good-1", "sq-good-2"), better.take(2).toSet())
        val after = PlaybackQueue(listOf(loose) + smart.upgradedUpcoming(full).orEmpty(), 0)
        assertEquals(null, smart.upgradedUpcoming(after))
    }

    @Test
    fun offlinePicksSameArtistThenSameGenreAmongDownloads() {
        val genreOnly = track("sq-genre").copy(artistId = ArtistId("other"))
        val nothing = track("sq-none").copy(artistId = ArtistId("other"), genres = listOf("Jazz"))
        val picked = ForkOfflineSimilar.pick(loose, listOf(loose, nothing, genreOnly, track("sq-artist")), emptySet(), 10)
        assertEquals(listOf("sq-artist", "sq-genre"), picked.map { it.id.value })
    }

    private suspend fun ask(provider: MediaProvider) =
        ForkSmartQueue { provider }.continuationTracks(queue, 10, true).map { it.id.value }

    private class Fake(
        private val sonic: List<Track> = emptyList(),
        private val regular: List<Track> = emptyList(),
        private val artist: List<Track> = emptyList(),
        private val genre: List<Track> = emptyList(),
        private val failing: Set<String> = emptySet(),
        private val cancelled: String? = null,
    ) : MediaProvider {
        val calls = mutableListOf<String>()
        private fun answer(name: String, tracks: List<Track>): List<Track> {
            if (calls.lastOrNull() != name) calls += name
            if (name == cancelled) throw CancellationException()
            if (name in failing) error("$name unavailable")
            return tracks
        }
        override val id = ProviderId("fake")
        override val displayName = "Fake"
        override val capabilities = ProviderCapabilities(
            supportsStreamingTranscode = false, supportsDownloadTranscode = false, supportsArtistRadio = true,
            supportsAlbumRadio = false, supportsTrackRadio = true, supportsSonicSimilarity = true,
        )
        override suspend fun sonicSimilarTrackMatches(trackId: TrackId, count: Int) =
            answer("sonic", sonic).map { SonicSimilarTrack(it) }
        override suspend fun instantMixTracks(trackId: TrackId, count: Int) = answer("regular", regular)
        override suspend fun artistRadio(artistId: ArtistId, count: Int) = answer("artist", artist)
        override suspend fun genreRadio(genre: String, count: Int) = answer("genre", this.genre)
        override suspend fun validateConnection() = ConnectionValidation(null, null)
        override suspend fun recentlyAddedAlbums(limit: Int) = emptyList<Album>()
        override suspend fun album(albumId: AlbumId): AlbumDetails = error("unused")
        override suspend fun artist(artistId: ArtistId): ArtistDetails = error("unused")
        override suspend fun artists(limit: Int) = emptyList<Artist>()
        override suspend fun tracks(limit: Int) = emptyList<Track>()
        override suspend fun search(query: String, limit: Int) = MediaSearchResults()
        override suspend fun streamUrl(request: StreamRequest): String = error("unused")
        override fun coverArtUrl(coverArtId: String): String = error("unused")
    }

    private fun track(id: String) = Track(
        id = TrackId(id), title = id, artistId = ArtistId("artist"), artistName = "Artist", albumTitle = "Album",
        durationSeconds = 180, coverArtId = null, audioInfo = null, replayGain = null, genres = listOf("Trap"),
    )
}
