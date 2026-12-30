package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.ForkDislike
import app.naviamp.domain.ForkSimilar
import app.naviamp.domain.Track
import app.naviamp.domain.radio.SimilarityEndpoint
import app.naviamp.domain.TrackId
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.isDiscoveryPreview
import app.naviamp.domain.queue.PlaybackQueue
import app.naviamp.domain.radio.SimilarityRequest
import app.naviamp.domain.radio.SimilarityRequestTimeoutMillis
import app.naviamp.domain.radio.SimilarityResult
import app.naviamp.domain.radio.SimilarityService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Fork (Nazmo, v62): cola inteligente. Al acabar la cola, la música sigue sola con canciones parecidas.
 * Primero manda AudioMuse (parecido por sonido). Si no conoce la canción, falla o tarda demasiado, se
 * prueba el otro método de similares del servidor, luego el mismo artista y por último el mismo género.
 */
class ForkSmartQueue(private val provider: () -> MediaProvider?) {
    private val sonic = SonicAutoplayService(provider)

    /** Lo que ha puesto la cola inteligente; true = del plan B, a cambiar cuando AudioMuse responda. */
    private val added = mutableMapOf<TrackId, Boolean>()

    fun isFromSmartQueue(id: TrackId): Boolean = id in added

    private fun List<Track>.mark(weak: Boolean): List<Track> = onEach { added[it.id] = weak }
        .also { marked -> ForkSimilar.ids.value = ForkSimilar.ids.value + marked.map { it.id.value } }

    /** Canciones que entran por otro camino (descargas sin conexión). */
    fun adopt(tracks: List<Track>): List<Track> = tracks.mark(weak = false)

    /** Cola nueva: nada de la anterior cuenta como recomendación. */
    fun reset() {
        added.clear()
        ForkSimilar.ids.value = emptySet()
    }

    /**
     * Vuelve a preguntar a AudioMuse y devuelve lo que viene detrás con las recomendaciones del plan B
     * cambiadas por las suyas (en su mismo sitio). Null si no hay nada que cambiar o sigue sin responder.
     * Lo que no puso la cola inteligente no se toca.
     */
    suspend fun upgradedUpcoming(queue: PlaybackQueue): List<Track>? {
        val active = provider() ?: return null
        val upcoming = queue.tracks.drop(queue.currentIndex + 1)
        val weak = upcoming.count { added[it.id] == true }
        if (weak == 0) return null
        val queued = queue.tracks.mapTo(mutableSetOf()) { it.id }
        // Si la que suena no la conoce, se prueba con las anteriores.
        for (seed in queue.sonicAutoplaySeeds(3)) {
            val found = attempt { active.sonicSimilarTrackMatches(seed.id, maxOf(20, weak * 3)).map { it.track } }
            val better = ForkPlayHistory.preferFresh(
                ForkDislike.skip(found).filterNot { it.id in queued || it.id.isDiscoveryPreview() }.distinctBy { it.id },
                weak.coerceAtMost(MaxSonicAutoplayAppendCount),
            )
            if (better.isEmpty()) continue
            val next = better.mark(weak = false).iterator()
            return upcoming.map { if (added[it.id] == true && next.hasNext()) next.next() else it }
        }
        return null
    }

    /** Radio tipo DJ (v79): canciones de otro ambiente, lejos de lo que se acaba de saltar. Vacía si no hay. */
    suspend fun newCourse(queue: PlaybackQueue, limit: Int, preferSonic: Boolean): List<Track> {
        val active = provider() ?: return emptyList()
        val skipped = ForkTaste.recentlySkipped()
        ForkTaste.avoid(skipped)
        for (id in skipped) ForkTaste.avoid(attempt { active.sonicSimilarTrackMatches(id, 40).map { it.track } }.map { it.id })
        val seeds = ForkTaste.courseSeeds()
        if (seeds.isEmpty()) return emptyList()
        val queued = queue.tracks.mapTo(mutableSetOf()) { it.id }
        return attempt { ForkRadioGrowth.candidates(active, seeds, queued, limit * 2, preferSonic) }
            .filterNot { ForkTaste.isAvoided(it.id) }.take(limit).mark(weak = false)
    }

    suspend fun continuationTracks(
        queue: PlaybackQueue,
        limit: Int,
        preferSonic: Boolean,
        onResult: (SimilarityResult) -> Unit = {},
    ): List<Track> {
        val active = provider() ?: return emptyList()
        val seed = queue.sonicAutoplaySeeds(1).firstOrNull() ?: return emptyList()
        val queued = queue.tracks.mapTo(mutableSetOf()) { it.id }

        fun usable(tracks: List<Track>): List<Track> = ForkPlayHistory.preferFresh(
            ForkDislike.skip(tracks).filterNot { it.id in queued || it.id.isDiscoveryPreview() }.distinctBy { it.id },
            limit.coerceIn(1, MaxSonicAutoplayAppendCount),
        )

        var source: SimilarityEndpoint? = null
        val first = ForkDislike.skip(sonic.continuationTracks(queue, limit, preferSonic) { source = it.source; onResult(it) })
        if (first.isNotEmpty()) return first.mark(weak = preferSonic && source != SimilarityEndpoint.Sonic)

        val supportsSonic = active.capabilities.supportsSonicSimilarity
        if (supportsSonic) {
            val other = SimilarityService(active).load(SimilarityRequest(
                listOf(seed.id), excludedTrackIds = queued, countPerSeed = limit * 2, preferSonic = !preferSonic,
            )).seedMatches.flatMap { it.matches }.map { it.track }
            usable(other).ifEmpty { null }?.let { return it.mark(weak = preferSonic) }
        }
        seed.artistId?.let { artist ->
            usable(attempt { active.artistRadio(artist, maxOf(50, limit * 2)) }).ifEmpty { null }
                ?.let { return it.mark(weak = preferSonic) }
        }
        for (genre in seed.genres.filter { it.isNotBlank() }.take(2)) {
            usable(attempt { active.genreRadio(genre, limit * 3) }).ifEmpty { null }?.let { return it.mark(weak = preferSonic) }
        }
        return emptyList()
    }

    private suspend fun attempt(load: suspend () -> List<Track>): List<Track> = try {
        withTimeoutOrNull(SimilarityRequestTimeoutMillis) { load() }.orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }
}
