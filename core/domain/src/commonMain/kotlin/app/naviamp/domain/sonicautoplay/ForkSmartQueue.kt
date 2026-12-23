package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.ForkDislike
import app.naviamp.domain.Track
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

        ForkDislike.skip(sonic.continuationTracks(queue, limit, preferSonic, onResult)).ifEmpty { null }?.let { return it }

        val supportsSonic = active.capabilities.supportsSonicSimilarity
        if (supportsSonic) {
            val other = SimilarityService(active).load(SimilarityRequest(
                listOf(seed.id), excludedTrackIds = queued, countPerSeed = limit * 2, preferSonic = !preferSonic,
            )).seedMatches.flatMap { it.matches }.map { it.track }
            usable(other).ifEmpty { null }?.let { return it }
        }
        seed.artistId?.let { artist ->
            usable(attempt { active.artistRadio(artist, maxOf(50, limit * 2)) }).ifEmpty { null }?.let { return it }
        }
        for (genre in seed.genres.filter { it.isNotBlank() }.take(2)) {
            usable(attempt { active.genreRadio(genre, limit * 3) }).ifEmpty { null }?.let { return it }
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
