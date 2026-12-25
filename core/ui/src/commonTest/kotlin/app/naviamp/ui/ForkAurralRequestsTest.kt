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
        assertEquals(ForkAurralRequestVisualState.Available, state("unchanged"))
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

    @Test fun newestIsFirstAndOnlyFixableRowsOfferActions() {
        fun activity(id: String, status: String, at: Long, control: Boolean = true, job: String? = id) = ProviderDiscoveryActivity(id, status,
            job?.let { ProviderDiscoveryRequestIdentity(jobIds = listOf(DiscoveryJobId(it))) }, artistName = "A", kind = "track_download",
            trackName = id, requestedAtMillis = at, canControl = control)
        val rows = forkRequestRows(listOf(record("mine", "Mía", DiscoveryAcquisitionPhase.Queued, at = 20L)), listOf(
            activity("failed", "failed", 10L), activity("blocked", "blocked", 30L),
            activity("ajena", "failed", 5L, control = false), activity("sin", "failed", 4L, job = null)))
        assertEquals(listOf("blocked", "Mía", "failed", "ajena", "sin"), rows.map { it.title })
        assertEquals(listOf("failed"), rows.filter { it.canRetry }.map { it.title })
        assertEquals(listOf("blocked"), rows.filter { it.canReview }.map { it.title })
    }

    @Test fun cancelledRequestsAreNotListed() {
        fun activity(id: String, status: String, song: String = id) = ProviderDiscoveryActivity(id, status,
            ProviderDiscoveryRequestIdentity(jobIds = listOf(DiscoveryJobId(id))), artistName = "Artista", kind = "track_download",
            trackName = song)
        val rows = forkRequestRows(
            listOf(record("local", "Local", DiscoveryAcquisitionPhase.Cancelled),
                record("anulada", "Anulada", DiscoveryAcquisitionPhase.Queued),
                record("repetida", "Repetida", DiscoveryAcquisitionPhase.Queued)),
            listOf(activity("1", "cancelled", "Anulada"), activity("2", "cancelled", "Repetida"),
                activity("3", "pending", "Repetida"), activity("4", "canceled"), activity("5", "failed")))

        assertEquals(setOf("Repetida", "5"), rows.map { it.title }.toSet())
        assertEquals(listOf("5"), rows.filter { it.canRetry }.map { it.title })
    }

    @Test fun sampleStateBelongsOnlyToItsOwnRow() {
        val id = ForkAurralPreview.song("A", "B")
        val playing = DiscoverySamplePlaybackUi(DiscoveryPreviewTrackPrefix + id, playing = true)
        assertEquals(ForkSampleState.Playing, playing.forkSampleState(id))
        assertEquals(ForkSampleState.Idle, playing.forkSampleState(ForkAurralPreview.song("A", "C")))
        assertEquals(ForkSampleState.Failed, playing.copy(playing = false, failed = true).forkSampleState(id))
        assertEquals(ForkSampleState.Loading, playing.copy(playing = false, canToggle = false).forkSampleState(id))
    }

    @Test fun audioMuseFingerprintIsRecognisedByName() {
        val cloud = app.naviamp.domain.settings.ForkCloud
        assertTrue(cloud.isAudioMuseFingerprint("Sonic Fingerprint (by AudioMuse-AI)"))
        assertTrue(cloud.isAudioMuseFingerprint("sonic_fingerprint_automatic"))
        assertTrue(!cloud.isAudioMuseFingerprint("Sonic Youth"))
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
