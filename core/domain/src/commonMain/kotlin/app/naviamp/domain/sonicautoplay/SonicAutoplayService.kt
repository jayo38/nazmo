package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.provider.isDiscoveryPreview

import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.queue.PlaybackQueue
import app.naviamp.domain.radio.SimilarityRequest
import app.naviamp.domain.radio.SimilarityService
import app.naviamp.domain.radio.SimilaritySeedMatches
import kotlinx.coroutines.withTimeoutOrNull

class SonicAutoplayService(
    private val provider: () -> MediaProvider?,
    private val seedCount: Int = DefaultSonicAutoplaySeedCount,
    private val candidatesPerSeed: Int = DefaultSonicAutoplayCandidatesPerSeed,
) {
    suspend fun continuationTracks(
        queue: PlaybackQueue,
        limit: Int = DefaultSonicAutoplayAppendCount,
        preferSonicSimilarity: Boolean = true,
        onResult: (app.naviamp.domain.radio.SimilarityResult) -> Unit = {},
    ): List<Track> {
        val activeProvider = provider() ?: return emptyList()
        val seeds = queue.sonicAutoplaySeeds(seedCount)
        if (seeds.isEmpty()) return emptyList()

        val blockedTrackIds = queue.tracks.map { it.id }.toSet()
        val targetCount = limit.coerceIn(1, MaxSonicAutoplayAppendCount)
        val result = SimilarityService(activeProvider).load(SimilarityRequest(
            seeds.map { it.id }, excludedTrackIds = blockedTrackIds,
            countPerSeed = maxOf(candidatesPerSeed, targetCount * if (ForkTaste.enabled) 4 else 2), preferSonic = preferSonicSimilarity,
        ))
        onResult(result)
        fun ranked(matches: List<SimilaritySeedMatches>): List<Track> =
            matches.flatMapIndexed { seedIndex, seed ->
                seed.matches.mapIndexed { matchIndex, match ->
                    SonicAutoplayCandidate(match.track, match.score(seedIndex, matchIndex))
                }
            }.groupBy { it.track.id }
                .mapNotNull { (_, candidates) -> candidates.maxByOrNull { it.score } }
                .sortedByDescending { it.score }
                .map { it.track }
        // Fork (Nazmo, v30): lo que sonó hace poco va al final (no repetir al cambiar de radio).
        return ForkPlayHistory.preferFresh(ranked(result.seedMatches).distinctBy { it.id }, targetCount)
    }
}

fun PlaybackQueue.sonicAutoplaySeeds(limit: Int = DefaultSonicAutoplaySeedCount): List<Track> {
    val current = current?.takeUnless { it.id.isDiscoveryPreview() } ?: return emptyList()
    return (listOf(current) + backTo()).filterNot { it.id.isDiscoveryPreview() }
        .distinctBy { track -> track.id }
        .take(limit.coerceAtLeast(1))
}

private data class SonicAutoplayCandidate(
    val track: Track,
    val score: Double,
)

private fun app.naviamp.domain.provider.SonicSimilarTrack.score(seedIndex: Int, matchIndex: Int): Double =
    (similarity ?: 0.5) - (seedIndex * SeedPenalty) - (matchIndex * MatchPenalty)

private const val SeedPenalty = 0.02
private const val MatchPenalty = 0.001
const val DefaultSonicAutoplaySeedCount = 3
const val DefaultSonicAutoplayCandidatesPerSeed = 12
const val DefaultSonicAutoplayAppendCount = app.naviamp.domain.radio.DefaultRadioMinimumTracks
const val MaxSonicAutoplayAppendCount = app.naviamp.domain.radio.MaxRadioMinimumTracks

/**
 * Fork (Nazmo): radios que crecen como en Spotify. Cuando se acaba la cola de una radio guardada
 * ("Radio X"), las canciones nuevas se piden por sonido mezclando la semilla original, una de las
 * primeras y las últimas que sonaron; se añaden a la playlist hasta [MaxTracks] y, a partir de ahí,
 * se quitan las que menos se parecen a la semilla. Las [ProtectedTracks] primeras nunca se tocan.
 */
object ForkRadioGrowth {
    const val MaxTracks = 100
    const val ProtectedTracks = 6
    /** v54 (Nazmo): las radios empiezan con 20 canciones y crecen de 10 en 10. */
    const val InitialBatch = 20
    const val Batch = 10
    /** Lo que se espera como mucho antes de sonar la lista de siempre. */
    private const val RenewMillis = 4_000L

    fun seeds(playlistTrackIds: List<TrackId>, queue: PlaybackQueue): List<TrackId> {
        val anchor = playlistTrackIds.firstOrNull()
        val early = playlistTrackIds.drop(1).take(ProtectedTracks - 1).shuffled().firstOrNull()
        // v79: si se ha cambiado de rumbo, la radio sigue por ahí y no vuelve a la canción inicial.
        if (ForkTaste.enabled && ForkTaste.drifted()) ForkTaste.courseSeeds().takeIf { it.isNotEmpty() }?.let { return it }
        val recent = queue.sonicAutoplaySeeds(2).map { it.id }
        return (listOfNotNull(anchor, early) + recent).distinct().take(4)
    }

    suspend fun candidates(
        provider: MediaProvider,
        seedIds: List<TrackId>,
        excluded: Set<TrackId>,
        count: Int,
        preferSonic: Boolean,
    ): List<Track> {
        if (seedIds.isEmpty()) return emptyList()
        val target = count.coerceIn(1, MaxSonicAutoplayAppendCount)
        val result = SimilarityService(provider).load(SimilarityRequest(
            seedIds, excludedTrackIds = excluded,
            countPerSeed = maxOf(DefaultSonicAutoplayCandidatesPerSeed, target * if (ForkTaste.enabled) 4 else 2), preferSonic = preferSonic,
        ))
        return result.seedMatches.flatMapIndexed { seedIndex, seed ->
            seed.matches.mapIndexed { matchIndex, match ->
                match.track to ((match.similarity ?: 0.5) - seedIndex * 0.02 - matchIndex * 0.001)
            }
        }.filterNot { it.first.id in excluded || it.first.id.isDiscoveryPreview() }
            .groupBy { it.first.id }
            .mapNotNull { (_, all) -> all.maxByOrNull { it.second } }
            .sortedByDescending { it.second }
            .map { it.first }
            .let { ForkPlayHistory.preferFresh(it, target) }
    }

    /**
     * Nazmo 80: al volver a poner una radio guardada, canciones elegidas de nuevo: la inicial y otras
     * parecidas a ella y a alguna de las suyas que gustan. Null si no salen bastantes o tarda.
     */
    suspend fun renewed(provider: MediaProvider, saved: List<Track>, preferSonic: Boolean): List<Track>? {
        val anchor = saved.firstOrNull() ?: return null
        val liked = saved.drop(1).sortedByDescending { ForkTaste.taste(it) }.take(10).shuffled(ForkTaste.random).take(2)
        val found = withTimeoutOrNull(RenewMillis) {
            candidates(provider, listOf(anchor.id) + liked.map { it.id }, setOf(anchor.id), InitialBatch - 1, preferSonic)
        }.orEmpty()
        return if (found.size < InitialBatch / 2) null else listOf(anchor) + found
    }

    /** Lo nuevo delante y lo que ya tenía detrás, hasta [MaxTracks]. */
    suspend fun saveRenewed(provider: MediaProvider, playlistId: String, saved: List<Track>, renewed: List<Track>) {
        provider.replacePlaylistTracks(playlistId, saved.map { it.id }, (renewed + saved).map { it.id }.distinct().take(MaxTracks))
        app.naviamp.domain.settings.ForkRadioPlaylists.notifyGrown(playlistId)
    }

    /** Añade [added] a la playlist de la radio y recorta a [MaxTracks] quitando las que menos encajan. */
    suspend fun grow(provider: MediaProvider, playlistId: String, added: List<Track>, preferSonic: Boolean) {
        val currentIds = provider.playlistTracks(playlistId).map { it.id }
        val newIds = added.map { it.id }.distinct().filterNot { it in currentIds }
        if (newIds.isEmpty() || currentIds.isEmpty()) return
        var next = currentIds + newIds
        val excess = next.size - MaxTracks
        if (excess > 0) {
            val anchor = currentIds.first()
            val ranking = SimilarityService(provider).load(SimilarityRequest(
                listOf(anchor), countPerSeed = 150, preferSonic = preferSonic,
            )).seedMatches.firstOrNull()?.matches.orEmpty()
                .mapIndexed { index, match -> match.track.id to index }.toMap()
            val toRemove = next.withIndex()
                .filter { (index, id) -> index >= ProtectedTracks && id !in newIds }
                // Peor primero: las que no salen entre las parecidas a la semilla y, a igualdad, las de más abajo.
                .sortedByDescending { (index, id) -> ranking[id] ?: (100_000 + index) }
                .take(excess)
                .map { it.value }
                .toSet()
            next = next.filterNot { it in toRemove }
        }
        provider.replacePlaylistTracks(playlistId, currentIds, next)
        app.naviamp.domain.settings.ForkRadioPlaylists.notifyGrown(playlistId)
    }
}

/**
 * Fork (Nazmo, v30): historial de lo que ha sonado (canción → cuándo), compartido por todas las radios.
 * Las recomendaciones por sonido dejan para el final lo que sonó en las últimas [RecentWindowMillis],
 * para no repetir canciones al pasar de una radio a otra. Se guarda en el dispositivo (ForkPrefs).
 */
object ForkPlayHistory {
    const val RecentWindowMillis = 8L * 60 * 60 * 1000
    private const val MaxEntries = 500
    private const val PrefKey = "nazmo.playHistory"
    private var loaded = false
    private var plays: Map<String, Long> = emptyMap()
    /** Nazmo 83: lo cansada que estaba cada canción al sonar por última vez (1 = una sola vez). */
    private var heat: Map<String, Double> = emptyMap()
    private const val RestMillis = 48.0 * 60 * 60 * 1000

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val heats = mutableMapOf<String, Double>()
        plays = app.naviamp.domain.settings.ForkPrefs.read(PrefKey).orEmpty()
            .split(';').mapNotNull { entry ->
                val cut = entry.lastIndexOf('=')
                if (cut <= 0) return@mapNotNull null
                val (id, played) = entry.substring(0, cut) to entry.substring(cut + 1).split(',')
                played.getOrNull(1)?.toDoubleOrNull()?.let { heats[id] = it }
                id to (played[0].toLongOrNull() ?: return@mapNotNull null)
            }.toMap()
        heat = heats
    }

    fun ids(): Set<String> {
        ensureLoaded()
        return plays.keys
    }

    /** 0 = descansada; 1 = acaba de sonar; más de 1 = ha sonado muchas veces estos días. */
    fun tiredness(trackId: String, now: Long): Double {
        ensureLoaded()
        val played = plays[trackId] ?: return 0.0
        return (heat[trackId] ?: 1.0) * kotlin.math.exp(-(now - played).coerceAtLeast(0) / RestMillis)
    }

    fun record(trackId: String, at: Long) {
        if (trackId.isBlank()) return
        val tired = tiredness(trackId, at) + 1
        plays = (plays - trackId + (trackId to at)).entries
            .sortedByDescending { it.value }.take(MaxEntries).associate { it.key to it.value }
        heat = (heat + (trackId to tired)).filterKeys { it in plays }
        app.naviamp.domain.settings.ForkPrefs.write(PrefKey, plays.entries.joinToString(";") {
            "${it.key}=${it.value},${((heat[it.key] ?: 1.0) * 100).toInt() / 100.0}"
        })
    }

    /**
     * Las [target] mejores de [ranked] (ya ordenadas), saltándose lo que sonó hace poco. Si no hay
     * bastantes nuevas, completa con las que sonaron hace más tiempo (nunca deja la radio vacía).
     */
    fun preferFresh(ranked: List<Track>, target: Int): List<Track> {
        ensureLoaded()
        if (ForkTaste.enabled) return ForkTaste.choose(ranked, target)
        val now = app.naviamp.domain.diagnostics.NaviampLog.nowEpochMillis()
        val (recent, fresh) = ranked.partition { track ->
            plays[track.id.value]?.let { now - it < RecentWindowMillis } == true
        }
        if (fresh.size >= target) return fresh.take(target)
        return fresh + recent.sortedBy { plays[it.id.value] ?: 0L }.take(target - fresh.size)
    }
}
