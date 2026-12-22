package app.naviamp.provider.aurral

import app.naviamp.domain.provider.*
import app.naviamp.provider.navidrome.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ForkAurralPlaylistsClientTest {
    private val base = "https://music.test/aurral"
    private val mbid = "11111111-1111-1111-1111-111111111111"

    private inner class Http(val permissions: String = """{"accessPlaylists":true,"addAlbum":true}""") : NavidromeHttpClient {
        val posts = mutableListOf<String>()
        val imageHeaders = mutableListOf<Map<String, String>>()
        var failure: Int? = null
        override suspend fun get(url: String) = get(url, emptyMap())
        override suspend fun get(url: String, headers: Map<String, String>): String {
            if (url.endsWith("/bootstrap")) return """{"api":{"version":2}}"""
            assertEquals("Bearer token", headers["Authorization"])
            failure?.let { throw NavidromeHttpException(it) }
            return when {
                url.endsWith("/playlists/made-for-you") -> """{"canBridge":true,"discovery":[{"provider":"discovery","id":"new-to-you","name":"New to You","artworkUrl":"/api/discover/playlists/discovery/new-to-you/cover?v=1","trackCount":30},{"provider":"discovery","id":"empty","name":"Empty","trackCount":0}],"mixes":[{"provider":"mix","id":"daily-1","name":"Daily Mix 1","trackCount":50}]}"""
                "/api/search/playlists?q=" in url -> """{"playlists":[{"type":"playlist","source":"deezer","id":"9","name":"Rock","trackCount":12,"coverUrl":"https://cdn.test/a.jpg"},{"type":"playlist","source":"other","id":"8","name":"No","trackCount":2}]}"""
                "/api/search/unified?q=" in url -> """{"tracks":[{"source":"deezer","id":"5","key":"deezer:5","title":"Tema","artistName":"Grupo","durationMs":1000.5,"coverUrl":"https://cdn.test/b.jpg","inLibrary":true},{"title":"Sin artista"}]}"""
                url.endsWith("/playlists/mix/daily-1") -> """{"id":"daily-1","name":"Daily Mix 1","trackCount":2,"tracks":[{"artistName":"Grupo","trackName":"Tema","trackMbid":"$mbid","albumName":"Disco","albumMbid":"$mbid","durationMs":200000,"preview_url":"/api/deezer/preview/42.mp3","artworkUrl":"/api/artists/release-group/$mbid/cover/image"},{"artistName":"Grupo","trackName":"Otro","preview_url":"/api/deezer/preview?artist=a&track=b"},{"trackName":"Sin artista"}]}"""
                else -> error(url)
            }
        }
        override suspend fun postJson(url: String, body: String, headers: Map<String, String>): String {
            if (url.endsWith("/auth/login")) return """{"token":"token","expiresAt":999999999,"user":{"permissions":$permissions}}"""
            posts += url
            return """{"playlistId":"77","name":"Daily Mix 1","alreadyAdded":false}"""
        }
        override suspend fun getBytes(url: String, headers: Map<String, String>): ByteArray? { imageHeaders += headers; return byteArrayOf(1) }
        override suspend fun download(url: String, headers: Map<String, String>, writeChunk: suspend (ByteArray, Int) -> Unit) = false
    }

    private fun client(http: Http) = AurralDiscoveryClient(
        NavidromeConnection.fromPassword(providerId = ProviderIdAurral, baseUrl = base, username = "u", password = "p"), http, nowMillis = { 0L })

    @Test fun madeForYouPlaylistsAreReadAndTheirCoversUseTheSession() = runTest {
        val http = Http(); val client = client(http)
        val result = client.forkPlaylistsForYou()
        assertEquals(listOf("discovery:new-to-you", "mix:daily-1"), result.playlists.map { it.key })
        val cover = assertNotNull(result.playlists.first().imageUrl)
        assertTrue(client.ownsDiscoveryCoverUrl(cover))
        assertNotNull(client.discoveryCoverBytes(cover))
        assertEquals("Bearer token", http.imageHeaders.single()["Authorization"])
        assertFalse(client.ownsDiscoveryCoverUrl("https://evil.test/api/discover/playlists/mix/1/cover"))
        assertFalse(client.ownsDiscoveryCoverUrl("$base/api/discover/playlists/mix/1/library"))
    }

    @Test fun searchReturnsPlaylistsAndSongs() = runTest {
        val client = client(Http())
        assertEquals(listOf("deezer:9"), client.forkSearchPlaylists("rock & roll").playlists.map { it.key })
        val track = client.forkSearchTracks("tema").single()
        assertEquals("Tema", track.title)
        assertEquals(1000L, track.durationMillis)
        assertTrue(track.inLibrary)
    }

    @Test fun detailKeepsPlayablePreviewsOnlyAndSavingUsesTheLibraryRoute() = runTest {
        val http = Http(); val client = client(http)
        val playlist = ForkAurralPlaylist("mix", "daily-1", "Daily Mix 1")
        val detail = client.forkPlaylistDetail(playlist)
        assertEquals(listOf("Tema", "Otro"), detail.tracks.map { it.title })
        assertEquals(listOf("42", null), detail.tracks.map { it.previewId?.value })
        assertTrue(assertNotNull(detail.tracks.first().imageUrl).contains("/cover?artistName="))
        assertTrue(detail.canSave && detail.canRequest)
        assertEquals(ProviderDiscoveryOperationStatus.Saved, client.forkSavePlaylist(playlist))
        assertEquals("$base/api/discover/playlists/mix/daily-1/library", http.posts.single())
    }

    @Test fun missingPermissionOrOldServerNeverBreaksTheScreen() = runTest {
        val limited = Http(permissions = "{}")
        assertEquals(ProviderDiscoveryOperationStatus.Forbidden, client(limited).forkSavePlaylist(ForkAurralPlaylist("mix", "1", "x")))
        assertTrue(limited.posts.isEmpty())
        val old = Http().also { it.failure = 404 }
        assertEquals(ProviderDiscoveryStatus.Unsupported, client(old).forkPlaylistsForYou().status)
        assertTrue(client(old).forkSearchTracks("x").isEmpty())
    }
}
