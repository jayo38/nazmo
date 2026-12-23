package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.Track
import app.naviamp.domain.TrackId

/** Sin conexión: parecidas entre lo descargado, por artista y género. */
object ForkOfflineSimilar {
    fun pick(seed: Track, downloads: List<Track>, exclude: Set<TrackId>, limit: Int): List<Track> {
        val genres = seed.genres.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        fun score(track: Track): Int {
            val sameArtist = if (seed.artistId != null) track.artistId == seed.artistId
                else track.artistName.equals(seed.artistName, ignoreCase = true)
            return (if (sameArtist) 3 else 0) + 2 * track.genres.count { it.trim().lowercase() in genres }
        }
        return downloads.distinctBy { it.id }
            .filterNot { it.id == seed.id || it.id in exclude }
            .shuffled()
            .map { it to score(it) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .take(limit.coerceAtLeast(1))
            .map { it.first }
    }
}
