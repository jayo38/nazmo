package app.naviamp.domain.network

import kotlin.test.Test
import kotlin.test.assertEquals

class ForkAurralTrackSearchTest {

    @Test
    fun parsesMusicBrainzRecordingsWithOfficialAlbumPreferenceAndDeduplication() {
        val sampleJson = """
            {
              "recordings": [
                {
                  "id": "11111111-1111-1111-1111-111111111111",
                  "title": "tteo",
                  "length": 201000,
                  "artist-credit": [
                    {
                      "name": "Artista A",
                      "artist": { "id": "22222222-2222-2222-2222-222222222222", "name": "Artista A" }
                    }
                  ],
                  "releases": [
                    {
                      "id": "33333333-3333-3333-3333-333333333333",
                      "title": "Bootleg Live",
                      "status": "Bootleg",
                      "release-group": { "id": "44444444-4444-4444-4444-444444444444", "title": "Bootleg Live", "primary-type": "Other" }
                    },
                    {
                      "id": "55555555-5555-5555-5555-555555555555",
                      "title": "Disco Oficial",
                      "status": "Official",
                      "release-group": { "id": "66666666-6666-6666-6666-666666666666", "title": "Disco Oficial", "primary-type": "Album" }
                    }
                  ]
                },
                {
                  "id": "77777777-7777-7777-7777-777777777777",
                  "title": "Tteo",
                  "length": 201000,
                  "artist-credit": [
                    {
                      "name": "Artista A",
                      "artist": { "id": "22222222-2222-2222-2222-222222222222", "name": "Artista A" }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsed = ForkAurralTrackSearch.parseMusicBrainzRecordings(sampleJson)
        assertEquals(1, parsed.size)
        val track = parsed.single()
        assertEquals("11111111-1111-1111-1111-111111111111", track.recordingMbid)
        assertEquals("tteo", track.title)
        assertEquals("Artista A", track.artistName)
        assertEquals("22222222-2222-2222-2222-222222222222", track.artistMbid)
        assertEquals("Disco Oficial", track.albumTitle)
        assertEquals("66666666-6666-6666-6666-666666666666", track.releaseGroupMbid)
        assertEquals("55555555-5555-5555-5555-555555555555", track.releaseMbid)
        assertEquals(201000L, track.durationMillis)
        assertEquals("https://coverartarchive.org/release-group/66666666-6666-6666-6666-666666666666/front-250", track.coverArtUrl)
    }
}
