package app.naviamp.ui

import app.naviamp.domain.provider.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForkAurralRequestsTest {
    private fun record(id: String, title: String, phase: DiscoveryAcquisitionPhase, job: String? = null, at: Long = 1L) =
        DiscoveryAcquisitionRecord(id, "artist", "Artista", id, albumRequest = false,
            operation = ProviderDiscoveryOperation(ProviderDiscoveryOperationStatus.Queued,
                identity = job?.let { ProviderDiscoveryRequestIdentity(jobIds = listOf(DiscoveryJobId(it))) }),
            phase = phase, createdAtMillis = at, trackTitle = title)

    @Test fun eachPhaseHasOneOfTheFourIcons() {
        fun state(raw: String) = forkRequestVisualState(acquisitionPhase(raw))
        assertEquals(ForkAurralRequestVisualState.Downloading, state("pending"))
        assertEquals(ForkAurralRequestVisualState.Downloading, state("processing"))
        assertEquals(ForkAurralRequestVisualState.Available, state("completed"))
        assertEquals(ForkAurralRequestVisualState.Available, state("available"))
        assertEquals(ForkAurralRequestVisualState.Failed, state("failed"))
        assertEquals(ForkAurralRequestVisualState.Failed, state("cancelled"))
        assertEquals(ForkAurralRequestVisualState.Review, state("blocked"))
        val shown = setOf(ForkAurralRequestVisualState.Downloading, ForkAurralRequestVisualState.Available,
            ForkAurralRequestVisualState.Failed, ForkAurralRequestVisualState.Review)
        assertTrue(DiscoveryAcquisitionPhase.entries.all { forkRequestVisualState(it) in shown })
    }

    @Test fun sameSongAppearsOnceWithTheCleanNameAndTheServerState() {
        val rows = forkRequestRows(
            listOf(record("a", "Canción", DiscoveryAcquisitionPhase.Queued, job = "1"),
                record("b", "Otra", DiscoveryAcquisitionPhase.Uncertain, at = 2L)),
            listOf(
                ProviderDiscoveryActivity("x", "completed", ProviderDiscoveryRequestIdentity(jobIds = listOf(DiscoveryJobId("1"))),
                    title = "Downloaded Canción", artistName = "Artista", kind = "track_download", trackName = "Canción", imageUrl = "cover"),
                ProviderDiscoveryActivity("y", "failed", null, title = "Failed Otra", artistName = "artista", kind = "track_download", trackName = "otra"),
                ProviderDiscoveryActivity("z", "blocked", null, title = "Review needed for Tercera", artistName = "B", kind = "track_download", trackName = "Tercera"),
                ProviderDiscoveryActivity("w", "completed", null, title = "Refreshed", kind = "discovery_refresh"),
            ))
        assertEquals(listOf("Otra", "Canción", "Tercera"), rows.map { it.title })
        assertEquals(listOf(ForkAurralRequestVisualState.Failed, ForkAurralRequestVisualState.Available, ForkAurralRequestVisualState.Review), rows.map { it.state })
        assertEquals("cover", rows[1].imageUrl)
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
    }

    @Test fun knownMixNamesAreShownInSpanish() {
        fun name(value: String, provider: String = "mix") = ForkAurralPlaylist(provider, "1", value).spanishName()
        assertEquals("Nuevo para ti", name("New to You", "discovery"))
        assertEquals("Mix diario 2", name("Daily Mix 2"))
        assertEquals("Lo mejor de Muse", name("Best of Muse"))
        assertEquals("Radio de Muse", name("Muse Radio"))
        assertEquals("80s Mix", name("80s Mix"))
        assertEquals("Muse Radio", name("Muse Radio", "deezer"))
    }
}
