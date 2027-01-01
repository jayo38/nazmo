package app.naviamp.presentation

import app.naviamp.domain.ArtistId
import app.naviamp.domain.Playlist
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.provider.MediaPage
import app.naviamp.domain.provider.MediaPageRequest
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.sonicautoplay.ForkTaste
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Nazmo 80: el perfil de gustos no se pierde ni se pisa. */
class ForkTasteSyncTest {
    private val now = naviampNowEpochMillis()
    private val good = "nazmo-gustos1\n" + (1..50).joinToString("\n") { "s:estopa|tema$it\t1.5\t$now" }
    private val song = FakeCoreMediaProvider().track.copy(id = TrackId("nueva"), title = "Nueva", artistId = ArtistId("z"), artistName = "Z")

    @BeforeTest fun start() { ForkTaste.reset(); ForkTaste.enabled = true; ForkTaste.useProfile("") }
    @AfterTest fun end() { ForkTaste.enabled = false; ForkTaste.useProfile(""); ForkTaste.reset() }

    private class Server(var lists: List<Playlist>, private val library: List<Track> = emptyList(),
        base: FakeCoreMediaProvider = FakeCoreMediaProvider()) : MediaProvider by base {
        val written = mutableListOf<String>()
        var created = 0
        override suspend fun playlists(limit: Int) = lists
        override suspend fun playlistOwnedByCurrentUser(playlist: Playlist): Boolean? = playlist.owner?.let { it == "yo" }
        override suspend fun createPlaylist(name: String, trackIds: List<TrackId>) =
            Playlist("creada", name, 0).also { created++; lists = lists + it }
        override suspend fun forkSetPlaylistComment(playlistId: String, comment: String) { written += comment }
        override suspend fun tracksPage(request: MediaPageRequest) = MediaPage(library, 0, request.limit, hasMore = false)
    }

    private fun stored(comment: String?, canEdit: Boolean = true, owner: String? = null) =
        Playlist("g", ForkCloud.TasteName, 0, comment = comment, canEdit = canEdit, owner = owner)

    private fun hear() = ForkTaste.record(song, ForkTaste.Outcome.Finished)

    @Test fun aNewDeviceKeepsEverythingThatWasSaved() = runTest {
        val server = Server(listOf(stored(good)))
        ForkTasteSync.open(server, "", server.lists)
        assertEquals(0, server.written.size, "sin nada nuevo no se escribe")
        // Las listas se cargaron sin el perfil (a medias), y aun así no se pierde nada al guardar.
        ForkTaste.reset(); hear()
        ForkTasteSync.open(server, "", emptyList())
        val saved = server.written.single()
        assertEquals(50, saved.lines().count { it.startsWith("s:estopa|") })
        assertTrue("s:z|nueva" in saved)
        assertEquals(0, server.created)
    }

    @Test fun nothingIsWrittenOrCreatedWhenTheServerIsNotSure() = runTest {
        hear()
        for (list in listOf(stored(good, canEdit = false), stored("nazmo-gustos9\notra cosa"))) {
            val server = Server(listOf(list))
            ForkTasteSync.open(server, "", server.lists)
            assertEquals(0, server.written.size + server.created)
        }
        // La de otra persona no se mezcla ni se toca: se crea la propia.
        ForkTaste.reset(); hear()
        val server = Server(listOf(stored(good, owner = "otra")))
        ForkTasteSync.open(server, "", server.lists)
        assertEquals(1, server.created)
        assertTrue("estopa" !in server.written.single())
    }

    @Test fun anEmptyLibraryDoesNotEraseAnythingAndAFullOneNamesOldSongs() = runTest {
        val old = "nazmo-gustos1\nt:abc\t0.5\t$now"
        // El reloj limita a una subida cada 3 min; aquí se mira solo lo que queda en el perfil.
        ForkTaste.merge(old)
        ForkTasteSync.nameSongs(Server(emptyList()), "")
        assertEquals(1, ForkTaste.unnamed())
        assertTrue("t:abc" in ForkTaste.encode())
        ForkTasteSync.nameSongs(Server(emptyList(), listOf(song.copy(id = TrackId("aBc")))), "")
        assertEquals(0, ForkTaste.unnamed())
        assertTrue("s:z|nueva\t0.5" in ForkTaste.encode())
    }
}
