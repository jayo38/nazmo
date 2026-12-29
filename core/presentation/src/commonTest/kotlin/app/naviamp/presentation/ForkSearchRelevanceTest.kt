package app.naviamp.presentation

import app.naviamp.domain.network.ForkMusicBrainzTrack
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import app.naviamp.ui.ForkSearchArtistEntry
import app.naviamp.ui.ForkSearchTrackEntry
import app.naviamp.ui.SharedSearchResultsUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForkSearchRelevanceTest {
    private fun artist(name: String) = ProviderDiscoveryArtist(id = name, name = name)
    private fun song(title: String, by: String) = ForkMusicBrainzTrack(recordingMbid = "$title|$by", title = title, artistName = by)
    private fun search(query: String, artists: List<ProviderDiscoveryArtist>, songs: List<ForkMusicBrainzTrack>) =
        ForkUnifiedSearch.merge(query, SharedSearchResultsUi(), remoteArtists = artists, remoteTracks = songs)
    private fun SharedSearchResultsUi.artists() = unifiedArtists.map { (it as ForkSearchArtistEntry.Remote).artist.name }
    private fun SharedSearchResultsUi.songs() = unifiedTracks.map { (it as ForkSearchTrackEntry.Remote).title }

    @Test
    fun aFirstNameFindsTheFamousOne() {
        val found = search("manuel",
            listOf("Manuel Carrasco", "Manuel Turizo", "Víctor Manuel", "Manuel", "Manuel Medrano", "Otra Cosa").map(::artist),
            listOf(song("Qué bonito es querer", "Manuel Carrasco"), song("Ya no", "Manuel Carrasco"), song("La Bachata", "Manuel Turizo")))
        assertEquals("Manuel Carrasco", found.artists().first())
        assertEquals(3, found.artists().size)
        assertEquals(0, found.artistPositions.first())
    }

    @Test
    fun aSongTitlePutsTheSongFirst() {
        val found = search("la bachata", listOf(artist("Bachata Heightz"), artist("La Bachata Band")),
            listOf(song("La Bachata (Karaoke)", "Karaoke Hits"), song("La Bachata", "Manuel Turizo"), song("Bachata Rosa", "Juan Luis Guerra")))
        assertEquals("La Bachata", found.songs().first())
        assertTrue(found.songs().indexOf("La Bachata (Karaoke)") > 0)
        assertTrue(found.artistPositions.all { it >= 1 })
    }

    @Test
    fun titleAndArtistTogether() {
        val found = search("bachata turizo", listOf(artist("Manuel Turizo")), listOf(song("Bachata", "Otro"), song("La Bachata", "Manuel Turizo")))
        assertEquals("La Bachata", found.songs().first())
    }

    @Test
    fun aTypoStillFindsTheArtistAndUnrelatedOnesStayOut() {
        assertEquals(listOf("Estopa"), search("estoppa", listOf(artist("Estopa"), artist("Extremoduro")), emptyList()).artists())
        assertTrue(search("gym", listOf(artist("Pignoise")), emptyList()).artists().isEmpty())
    }
}
