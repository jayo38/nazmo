package app.naviamp.presentation

import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.provider.*
import app.naviamp.ui.*
import kotlin.test.*

class ForkAurralPlaylistControllerTest {
    private fun track(id: String, title: String, artist: String) = Track(id = TrackId(id), title = title, artistName = artist,
        albumTitle = null, durationSeconds = null, coverArtId = null, audioInfo = null, replayGain = null)

    @Test fun matchesTheSameSongButNotAnotherArtistsSong() {
        val mine = track("1", "Clandestino (Remastered)", "Manu Chao")
        assertTrue(ForkAurralPlaylistController.matches(mine, "Clandestino", "Manu Chao"))
        assertTrue(ForkAurralPlaylistController.matches(mine, "Clandestino - Remastered 2011", "Manu Chao feat. Otro"))
        assertFalse(ForkAurralPlaylistController.matches(mine, "Clandestino", "Shakira"))
        assertFalse(ForkAurralPlaylistController.matches(mine, "Bongo Bong", "Manu Chao"))
        // Títulos sin letras latinas: no deben parecer todos iguales.
        assertFalse(ForkAurralPlaylistController.matches(track("2", "夜に駆ける", "YOASOBI"), "アイドル", "YOASOBI"))
    }

    @Test fun searchPlaylistsPutMineFirstWithoutRepeatingNames() {
        val local = listOf(SharedMediaItemUi("1", "Verano 2024", ""), SharedMediaItemUi("2", "Rock español", ""))
        val remote = listOf(ForkAurralPlaylist("deezer", "9", "Rock Español"), ForkAurralPlaylist("deezer", "10", "Rock clásico"))
        val result = ForkUnifiedSearch.mergePlaylists("rock", local, remote)
        assertEquals("2", assertIs<ForkSearchPlaylistEntry.Local>(result[0]).playlist.id)
        assertEquals("10", assertIs<ForkSearchPlaylistEntry.Remote>(result[1]).playlist.id)
        assertEquals(2, result.size)
    }

    @Test fun backClosesTheAurralPlaylist() {
        val initial = NaviampCoreState()
        val open = initial.copy(shell = initial.shell.copy(home = initial.shell.home.copy(
            aurralPlaylist = ForkAurralPlaylistPageUi(ForkAurralPlaylist("mix", "1", "Mix")))))
        assertEquals(NaviampCoreCommand.ForkPlaylist.Close, open.systemBackCommand())
    }
}
