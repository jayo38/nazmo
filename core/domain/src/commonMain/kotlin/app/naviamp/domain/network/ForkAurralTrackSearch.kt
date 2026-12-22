package app.naviamp.domain.network

import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/** Resultado de búsqueda de pista en MusicBrainz para solicitar en Aurral. */
data class ForkMusicBrainzTrack(
    val recordingMbid: String,
    val title: String,
    val artistName: String,
    val artistMbid: String? = null,
    val albumTitle: String? = null,
    val releaseGroupMbid: String? = null,
    val releaseMbid: String? = null,
    val durationMillis: Long? = null,
    val coverArtUrl: String? = null,
    val inLibrary: Boolean = false,
)

fun interface ForkMusicBrainzTrackSearcher {
    suspend fun search(query: String, limit: Int): List<ForkMusicBrainzTrack>
}

/**
 * Consulta la API pública de MusicBrainz (/ws/2/recording) sin clave,
 * con timeout corto (5 s) para no frenar nunca los resultados locales.
 */
class ForkAurralTrackSearch(
    private val http: SharedHttpClient,
    private val timeoutMillis: Long = 5_000L,
) : ForkMusicBrainzTrackSearcher {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun search(query: String, limit: Int): List<ForkMusicBrainzTrack> {
        val cleaned = query.trim()
        if (cleaned.isEmpty()) return emptyList()
        val boundedLimit = limit.coerceIn(1, 20)
        val url = "https://musicbrainz.org/ws/2/recording/?query=${cleaned.urlEncodedParameter()}&fmt=json&limit=$boundedLimit"
        val headers = mapOf(
            HttpHeaders.Accept to "application/json",
            HttpHeaders.UserAgent to "Nazmo/1.0 (https://github.com/jayo38/nazmo)",
        )
        return try {
            val body = withTimeoutOrNull(timeoutMillis) {
                http.get(url, headers = headers)
            } ?: return emptyList()
            parseMusicBrainzRecordings(body, json)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        private val MbidPattern = Regex("[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}")

        internal fun parseMusicBrainzRecordings(
            body: String,
            json: Json = Json { ignoreUnknownKeys = true },
        ): List<ForkMusicBrainzTrack> {
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
            val recordings = root["recordings"] as? JsonArray ?: return emptyList()
            val seen = mutableSetOf<String>()
            return recordings.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val recordingId = obj.text("id")?.takeIf(MbidPattern::matches) ?: return@mapNotNull null
                val title = obj.text("title")?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val credits = obj["artist-credit"] as? JsonArray
                val artistName = buildArtistCreditName(credits)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val artistMbid = credits?.firstNotNullOfOrNull { entry ->
                    val creditObj = entry as? JsonObject
                    val artistObj = creditObj?.get("artist") as? JsonObject
                    artistObj?.text("id")?.takeIf(MbidPattern::matches)
                }
                val release = pickBestRelease(obj["releases"] as? JsonArray)
                val releaseGroup = release?.get("release-group") as? JsonObject
                val releaseGroupMbid = releaseGroup?.text("id")?.takeIf(MbidPattern::matches)
                val releaseMbid = release?.text("id")?.takeIf(MbidPattern::matches)
                val albumTitle = releaseGroup?.text("title")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: release?.text("title")?.trim()?.takeIf { it.isNotEmpty() }
                val durationMillis = (obj["length"] as? JsonPrimitive)?.longOrNull?.takeIf { it > 0L }
                val dedupeKey = "${title.lowercase()}|${artistName.lowercase()}"
                if (!seen.add(dedupeKey)) return@mapNotNull null
                ForkMusicBrainzTrack(
                    recordingMbid = recordingId,
                    title = title,
                    artistName = artistName,
                    artistMbid = artistMbid,
                    albumTitle = albumTitle,
                    releaseGroupMbid = releaseGroupMbid,
                    releaseMbid = releaseMbid,
                    durationMillis = durationMillis,
                    coverArtUrl = releaseGroupMbid?.let { "https://coverartarchive.org/release-group/$it/front-250" },
                )
            }
        }

        private fun buildArtistCreditName(credits: JsonArray?): String? {
            if (credits == null || credits.isEmpty()) return null
            return buildString {
                for (entry in credits) {
                    val obj = entry as? JsonObject ?: continue
                    val name = obj.text("name")
                        ?: (obj["artist"] as? JsonObject)?.text("name")
                        ?: continue
                    append(name)
                    obj.text("joinphrase")?.let(::append)
                }
            }.trim()
        }

        private fun pickBestRelease(releases: JsonArray?): JsonObject? {
            if (releases == null || releases.isEmpty()) return null
            val objects = releases.mapNotNull { it as? JsonObject }
            if (objects.isEmpty()) return null
            return objects.maxByOrNull { rel ->
                var score = 0
                val status = rel.text("status")
                if (status.equals("Official", ignoreCase = true)) score += 4
                val group = rel["release-group"] as? JsonObject
                val primaryType = group?.text("primary-type")
                when {
                    primaryType.equals("Album", ignoreCase = true) -> score += 3
                    primaryType.equals("Single", ignoreCase = true) -> score += 2
                    primaryType.equals("EP", ignoreCase = true) -> score += 2
                }
                if (group?.text("id")?.let(MbidPattern::matches) == true) score += 2
                score
            }
        }

        private fun JsonObject.text(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull
    }
}
