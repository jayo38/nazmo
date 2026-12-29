package app.naviamp.provider.aurral

import app.naviamp.domain.provider.*
import app.naviamp.provider.navidrome.*
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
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
            if (url.endsWith("/auth/login")) return """{"token":"token","expiresAt":9999999999999,"user":{"permissions":$permissions}}"""
            if ("/rejected/" in url) throw NavidromeHttpException(409)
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
        assertEquals(listOf("42", ForkAurralPreview.song("Grupo", "Otro")), detail.tracks.map { it.previewId })
        assertTrue(assertNotNull(detail.tracks.first().imageUrl).contains("/cover?artistName="))
        assertTrue(detail.canSave && detail.canRequest)
        assertEquals(ProviderDiscoveryOperationStatus.Saved, client.forkSavePlaylist(playlist))
        assertEquals("$base/api/discover/playlists/mix/daily-1/library", http.posts.single())
    }

    @Test fun retryAndReviewUseTheirRoutesAndKeepGoingAfterOneRejection() = runTest {
        val http = Http(); val client = client(http)
        assertEquals(ProviderDiscoveryOperationStatus.Queued, client.forkRequestAction(listOf("job-1", "job-1", "rejected"), ForkRequestAction.Retry))
        assertEquals(ProviderDiscoveryOperationStatus.Queued, client.forkRequestAction(listOf("c"), ForkRequestAction.Keep))
        assertEquals(ProviderDiscoveryOperationStatus.Queued, client.forkRequestAction(listOf("c"), ForkRequestAction.FindAnother))
        assertEquals(listOf("job-1/retry", "c/approve", "c/deny").map { "$base/api/playlists/jobs/$it" }, http.posts)
        assertEquals(ProviderDiscoveryOperationStatus.Unavailable, client.forkRequestAction(listOf("rejected"), ForkRequestAction.Retry))
    }

    @Test fun searchedPreviewStreamsWithTheSessionWhichNeverReachesTheAudioHost() = searchedPreview { ktor ->
        companionProvider(object : app.naviamp.domain.provider.MediaProvider by NavidromeProvider(
            NavidromeConnection.fromPassword(baseUrl = "https://music.test", username = "u", password = "p")) {},
            app.naviamp.domain.source.AurralCompanion(enabled = true, baseUrl = base, username = "u", password = "p"), KtorNavidromeHttpClient(ktor))
    }

    @Test fun searchedPreviewAlsoWorksWithAurralAsTheMainServer() = searchedPreview { ktor ->
        NavidromeProvider(NavidromeConnection.fromPassword(baseUrl = base, username = "u", password = "p",
            providerId = ProviderIdAurral), KtorNavidromeHttpClient(ktor))
    }

    @Test fun plainNavidromeHasNoSampleTransport() {
        assertNull(NavidromeProvider(NavidromeConnection.fromPassword(baseUrl = "https://music.test", username = "u", password = "p"))
            .discoveryPreviewProvider)
    }

    private fun searchedPreview(create: (io.ktor.client.HttpClient) -> app.naviamp.domain.provider.MediaProvider) = runTest {
        val seen = mutableListOf<io.ktor.client.request.HttpRequestData>()
        val ktor = io.ktor.client.HttpClient(io.ktor.client.engine.mock.MockEngine { request ->
            seen += request
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                request.url.host == "audio.test" -> respond(byteArrayOf(1, 2, 3), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "audio/x-m4a"))
                request.url.encodedPath.endsWith("/bootstrap") -> respond("""{"api":{"version":2}}""", HttpStatusCode.OK, json)
                request.url.encodedPath.endsWith("/login") -> respond("""{"token":"token","expiresAt":9999999999999,"user":{}}""", HttpStatusCode.OK, json)
                else -> respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://audio.test/clip.m4a"))
            }
        })
        try {
            val provider = create(ktor)
            val samples = assertNotNull(provider.discoveryPreviewProvider)
            val id = ForkAurralPreview.song("Buhos & Co", "Niebla?", 200000)
            var bytes = 0
            assertTrue(samples.streamTrackBytes(app.naviamp.domain.StreamRequest(app.naviamp.domain.TrackId(DiscoveryPreviewTrackPrefix + id),
                app.naviamp.domain.StreamQuality.Original), null, false, {}, { _, count -> bytes += count }))
            assertEquals(3, bytes)
            val search = seen.single { it.url.encodedPath.endsWith("/deezer/preview") }
            assertEquals("Buhos & Co", search.url.parameters["artist"])
            assertEquals("Niebla?", search.url.parameters["track"])
            assertEquals("200000", search.url.parameters["durationMs"])
            assertEquals("Bearer token", search.headers[HttpHeaders.Authorization])
            assertNull(seen.last().headers[HttpHeaders.Authorization])
        } finally { ktor.close() }
    }

    @Test fun newRequestsSendMyOlderWaitingOnesToTheBackAndNothingElse() = runTest {
        fun row(job: String, minute: Int, status: String = "pending", user: String = "u", playlist: String = "library", album: String? = null) =
            """{"id":"h-$job","jobId":"$job","status":"$status","playlistId":"$playlist","requestedBy":{"id":1,"username":"$user"},"requestedAt":"2026-12-29T10:${minute.toString().padStart(2, '0')}:00.000Z","canControl":true${album?.let { ",\"albumMbid\":\"$it\"" }.orEmpty()}}"""
        val rows = listOf(row("new", 59), row("batch", 55), row("old2", 20), row("old1", 10), row("other", 5, user = "x"),
            row("flow", 5, playlist = "77"), row("busy", 5, status = "processing", album = "d"), row("busy-album", 5, album = "d"),
            row("done", 5, status = "completed"))
        val posts = mutableListOf<String>()
        var failOnce = true
        val inner = Http()
        val http = object : NavidromeHttpClient by inner {
            override suspend fun get(url: String, headers: Map<String, String>) =
                if (url.endsWith("/api/requests")) rows.joinToString(",", "[", "]") else inner.get(url, headers)
            override suspend fun postJson(url: String, body: String, headers: Map<String, String>): String {
                if (!url.endsWith("/retry")) return inner.postJson(url, body, headers)
                posts += url.substringAfter("/jobs/").substringBefore('/')
                if ("old2" in url && failOnce) { failOnce = false; throw NavidromeHttpException(409) }
                return "{}"
            }
        }
        val now = kotlin.time.Instant.parse("2026-12-29T11:00:00Z").toEpochMilliseconds()
        AurralDiscoveryClient(NavidromeConnection.fromPassword(providerId = ProviderIdAurral, baseUrl = base, username = "U", password = "p"),
            http, nowMillis = { now - 0L }).forkMoveOlderBack(setOf("new"))
        assertEquals(listOf("old1", "old2", "old2"), posts)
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
