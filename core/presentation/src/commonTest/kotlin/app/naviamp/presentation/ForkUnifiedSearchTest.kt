package app.naviamp.presentation

import app.naviamp.domain.network.ForkMusicBrainzTrack
import app.naviamp.domain.provider.DiscoveryAcquisitionPhase
import app.naviamp.domain.provider.DiscoveryAcquisitionRecord
import app.naviamp.domain.provider.DiscoveryArtistMbid
import app.naviamp.domain.provider.ProviderCatalogAlbum
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import app.naviamp.domain.provider.ProviderDiscoveryOperation
import app.naviamp.domain.provider.ProviderDiscoveryOperationStatus
import app.naviamp.domain.provider.ProviderDiscoveryRelease
import app.naviamp.ui.ForkAurralRequestVisualState
import app.naviamp.ui.ForkSearchAlbumEntry
import app.naviamp.ui.ForkSearchArtistEntry
import app.naviamp.ui.ForkSearchTrackEntry
import app.naviamp.ui.SharedMediaItemUi
import app.naviamp.ui.SharedSearchResultsUi
import app.naviamp.ui.SharedTrackRowUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ForkUnifiedSearchTest {

    @Test
    fun exactRemoteMatchRanksAbovePartialLocalMatch() {
        val local = SharedSearchResultsUi(
            tracks = listOf(
                SharedTrackRowUi(id = "loc-1", title = "tateo", subtitle = "Artista Local · Disco"),
            ),
        )
        val remoteTracks = listOf(
            ForkMusicBrainzTrack(
                recordingMbid = "11111111-1111-1111-1111-111111111111",
                title = "tteo",
                artistName = "Artista Remoto",
                artistMbid = "22222222-2222-2222-2222-222222222222",
                albumTitle = "Single",
                durationMillis = 185_000L,
            ),
        )

        val merged = ForkUnifiedSearch.merge(
            query = "tteo",
            local = local,
            remoteTracks = remoteTracks,
            canRequest = true,
        )

        assertEquals(2, merged.unifiedTracks.size)
        val first = assertIs<ForkSearchTrackEntry.Remote>(merged.unifiedTracks[0])
        val second = assertIs<ForkSearchTrackEntry.Local>(merged.unifiedTracks[1])
        assertEquals("tteo", first.title)
        assertTrue(first.canRequest)
        assertEquals("3:05", first.durationLabel)
        assertEquals("tateo", second.track.title)
    }

    @Test
    fun ownedTracksWithTheirAlbumInTheSubtitleAreNotRepeatedAsAvailable() {
        fun remote(id: String, title: String, artist: String, owned: Boolean = false) =
            ForkMusicBrainzTrack(recordingMbid = id, title = title, artistName = artist, inLibrary = owned)
        val merged = ForkUnifiedSearch.merge(
            query = "otra noche",
            local = SharedSearchResultsUi(tracks = listOf(SharedTrackRowUi(id = "mine", title = "Otra Noche",
                subtitle = "Grupo Uno, Ana - Mi Disco", albumTitle = "Mi Disco"))),
            remoteTracks = listOf(
                remote("a", "Otra noche", "Grupo Uno"),
                remote("b", "Otra noche - Remastered", "Grupo Uno feat. Ana"),
                remote("c", "Otra noche", "Grupo 1", owned = true),
                remote("d", "Otra noche", "Otro Grupo"),
                remote("e", "Otra noche sin ti", "Grupo Uno", owned = true),
            ),
        )
        assertEquals(listOf("d", "e"), merged.unifiedTracks.filterIsInstance<ForkSearchTrackEntry.Remote>().map { it.recordingMbid }.sorted())
    }

    @Test
    fun spanishPlaylistsGoFirstAndUnrelatedExtrasAreDropped() {
        fun list(id: String, name: String, count: Int = 30) =
            app.naviamp.domain.provider.ForkAurralPlaylist("deezer", id, name, trackCount = count)
        assertEquals(listOf("gym español", "gym españa"), ForkUnifiedSearch.spanishPlaylistQueries(" gym "))
        assertTrue(ForkUnifiedSearch.spanishPlaylistQueries("Gym en Español").isEmpty())
        val result = ForkUnifiedSearch.spanishPlaylistsFirst("gym", listOf(list("1", "Gym"), list("2", "GYM ESPAÑOL")),
            listOf(list("2", "GYM ESPAÑOL"), list("3", "Éxitos España Gym", 100), list("4", "Éxitos España Gym", 100),
                list("5", "Fuego Latino"), list("6", "Pop español")))
        assertEquals(listOf("2", "3", "1"), result.map { it.id })
    }

    @Test
    fun localTracksArtistsAndAlbumsDeduplicateRemoteMatchesIgnoringAccentsCaseAndParentheses() {
        val local = SharedSearchResultsUi(
            tracks = listOf(
                SharedTrackRowUi(id = "loc-t", title = "Canción Bonita (Remastered)", subtitle = "José · Álbum"),
            ),
            artists = listOf(
                SharedMediaItemUi(id = "loc-ar", title = "Café Tacvba", subtitle = "Rock"),
            ),
            albums = listOf(
                SharedMediaItemUi(id = "loc-al", title = "Álbum Único (Deluxe)", subtitle = "José · 2022"),
            ),
        )
        val remoteTracks = listOf(
            ForkMusicBrainzTrack(
                recordingMbid = "11111111-1111-1111-1111-111111111111",
                title = "cancion bonita",
                artistName = "Jose",
            ),
            ForkMusicBrainzTrack(
                recordingMbid = "22222222-2222-2222-2222-222222222222",
                title = "Otra Cancion",
                artistName = "Jose",
            ),
        )
        val remoteArtists = listOf(
            ProviderDiscoveryArtist(id = "33333333-3333-3333-3333-333333333333", name = "Cafe Tacvba"),
            ProviderDiscoveryArtist(id = "44444444-4444-4444-4444-444444444444", name = "Cafe Quijano"),
        )
        val remoteAlbums = listOf(
            ProviderCatalogAlbum(
                release = ProviderDiscoveryRelease("55555555-5555-5555-5555-555555555555", "Album Unico"),
                artistName = "Jose",
                artistMbid = DiscoveryArtistMbid("66666666-6666-6666-6666-666666666666"),
            ),
            ProviderCatalogAlbum(
                release = ProviderDiscoveryRelease("77777777-7777-7777-7777-777777777777", "Album Nuevo"),
                artistName = "Jose",
                artistMbid = DiscoveryArtistMbid("66666666-6666-6666-6666-666666666666"),
            ),
        )

        val merged = ForkUnifiedSearch.merge(
            query = "cancion",
            local = local,
            remoteArtists = remoteArtists,
            remoteAlbums = remoteAlbums,
            remoteTracks = remoteTracks,
            canRequest = true,
        )

        assertEquals(2, merged.unifiedTracks.size)
        assertEquals(1, merged.unifiedTracks.count { it is ForkSearchTrackEntry.Local })
        assertEquals(1, merged.unifiedTracks.count { it is ForkSearchTrackEntry.Remote })
        assertEquals("Otra Cancion", (merged.unifiedTracks.first { it is ForkSearchTrackEntry.Remote } as ForkSearchTrackEntry.Remote).title)

        // v75: solo salen artistas que se parecen a lo escrito.
        assertTrue(merged.unifiedArtists.isEmpty())
        val cafes = ForkUnifiedSearch.merge(query = "cafe", canRequest = true, local = local, remoteArtists = remoteArtists, remoteAlbums = remoteAlbums)
        assertEquals(2, cafes.unifiedArtists.size)
        assertEquals(1, cafes.unifiedArtists.count { it is ForkSearchArtistEntry.Local })
        assertEquals("Cafe Quijano", (cafes.unifiedArtists.first { it is ForkSearchArtistEntry.Remote } as ForkSearchArtistEntry.Remote).artist.name)

        assertEquals(2, cafes.unifiedAlbums.size)
        assertEquals(1, cafes.unifiedAlbums.count { it is ForkSearchAlbumEntry.Local })
        assertEquals("Album Nuevo", (cafes.unifiedAlbums.first { it is ForkSearchAlbumEntry.Remote } as ForkSearchAlbumEntry.Remote).album.release.title)
    }

    @Test
    fun localWinsTieBreakerWhenScoreIsEqual() {
        val local = SharedSearchResultsUi(
            tracks = listOf(
                SharedTrackRowUi(id = "loc-1", title = "Luz Verde", subtitle = "Banda A"),
            ),
        )
        val remoteTracks = listOf(
            ForkMusicBrainzTrack(
                recordingMbid = "11111111-1111-1111-1111-111111111111",
                title = "Luz Rojaa",
                artistName = "Banda B",
            ),
        )

        val merged = ForkUnifiedSearch.merge(
            query = "luz",
            local = local,
            remoteTracks = remoteTracks,
            canRequest = false,
        )

        assertIs<ForkSearchTrackEntry.Local>(merged.unifiedTracks[0])
        val remote = assertIs<ForkSearchTrackEntry.Remote>(merged.unifiedTracks[1])
        assertFalse(remote.canRequest)
    }

    @Test
    fun withoutAurralOnlyLocalResultsAreReturned() {
        val local = SharedSearchResultsUi(
            tracks = listOf(SharedTrackRowUi(id = "loc-1", title = "Tema Local", subtitle = "Artista")),
            artists = listOf(SharedMediaItemUi(id = "ar-1", title = "Artista", subtitle = "")),
        )
        val merged = ForkUnifiedSearch.localOnly("tema", local)
        assertEquals(1, merged.unifiedTracks.size)
        assertIs<ForkSearchTrackEntry.Local>(merged.unifiedTracks.single())
        assertTrue(merged.unifiedArtists.isEmpty())
        assertIs<ForkSearchArtistEntry.Local>(ForkUnifiedSearch.localOnly("artista", local).unifiedArtists.single())
        assertTrue(merged.unifiedAlbums.isEmpty())
    }

    @Test
    fun acquisitionsUpdateRemoteTrackAndAlbumVisualStates() {
        val trackMbid = "11111111-1111-1111-1111-111111111111"
        val albumMbid = "22222222-2222-2222-2222-222222222222"
        val initial = ForkUnifiedSearch.merge(
            query = "test",
            local = SharedSearchResultsUi(),
            remoteTracks = listOf(
                ForkMusicBrainzTrack(recordingMbid = trackMbid, title = "Test Track", artistName = "Artist"),
            ),
            remoteAlbums = listOf(
                ProviderCatalogAlbum(
                    release = ProviderDiscoveryRelease(albumMbid, "Test Album"),
                    artistName = "Artist",
                    artistMbid = DiscoveryArtistMbid("33333333-3333-3333-3333-333333333333"),
                ),
            ),
            canRequest = true,
        )
        val records = listOf(
            DiscoveryAcquisitionRecord(
                id = "r1",
                artistId = "33333333-3333-3333-3333-333333333333",
                artistName = "Artist",
                actionId = trackMbid,
                albumRequest = false,
                operation = ProviderDiscoveryOperation(ProviderDiscoveryOperationStatus.Queued),
                phase = DiscoveryAcquisitionPhase.Downloading,
                createdAtMillis = 1L,
                trackTitle = "Test Track",
            ),
            DiscoveryAcquisitionRecord(
                id = "r2",
                artistId = "33333333-3333-3333-3333-333333333333",
                artistName = "Artist",
                actionId = albumMbid,
                albumRequest = true,
                releaseId = albumMbid,
                releaseTitle = "Test Album",
                operation = ProviderDiscoveryOperation(ProviderDiscoveryOperationStatus.AlreadyOwned),
                phase = DiscoveryAcquisitionPhase.Available,
                createdAtMillis = 2L,
            ),
        )

        val updated = ForkUnifiedSearch.applyAcquisitions(initial, records)
        val track = assertIs<ForkSearchTrackEntry.Remote>(updated.unifiedTracks.single())
        val album = assertIs<ForkSearchAlbumEntry.Remote>(updated.unifiedAlbums.single())
        assertEquals(ForkAurralRequestVisualState.Downloading, track.requestState)
        assertEquals(ForkAurralRequestVisualState.Available, album.requestState)
    }
}
