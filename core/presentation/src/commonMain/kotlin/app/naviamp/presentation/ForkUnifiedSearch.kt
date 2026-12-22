package app.naviamp.presentation

import app.naviamp.domain.network.ForkMusicBrainzTrack
import app.naviamp.domain.provider.DiscoveryAcquisitionPhase
import app.naviamp.domain.provider.DiscoveryAcquisitionRecord
import app.naviamp.domain.provider.ProviderCatalogAlbum
import app.naviamp.domain.provider.ProviderDiscoveryAction
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import app.naviamp.domain.provider.ProviderDiscoveryOperationStatus
import app.naviamp.ui.ForkAurralPlaylistPageUi
import app.naviamp.ui.ForkAurralRequestVisualState
import app.naviamp.ui.ForkSearchAlbumEntry
import app.naviamp.ui.ForkSearchArtistEntry
import app.naviamp.ui.ForkSearchPlaylistEntry
import app.naviamp.ui.ForkSearchTrackEntry
import app.naviamp.ui.forkRequestVisualState
import app.naviamp.ui.SharedMediaItemUi
import app.naviamp.ui.SharedSearchResultsUi
import app.naviamp.ui.SharedTrackRowUi
import kotlin.math.min

/**
 * Motor unificado de búsqueda (Navidrome local + Aurral artist/album + MusicBrainz recordings).
 * Deduplica resultados que ya existen en la biblioteca local y ordena por parecido a la búsqueda;
 * en empate gana lo que ya está en tu biblioteca.
 */
object ForkUnifiedSearch {

    private val ParentheticalRegex = Regex("""\s*[\(\[].*?[\)\]]""")
    private val NonWordRegex = Regex("""[^a-z0-9]+""")

    fun merge(
        query: String,
        local: SharedSearchResultsUi,
        remoteArtists: List<ProviderDiscoveryArtist> = emptyList(),
        remoteAlbums: List<ProviderCatalogAlbum> = emptyList(),
        remoteTracks: List<ForkMusicBrainzTrack> = emptyList(),
        canRequest: Boolean = false,
        acquisitions: List<DiscoveryAcquisitionRecord> = emptyList(),
        pendingTrackKeys: Set<String> = emptySet(),
        pendingAlbumIds: Set<String> = emptySet(),
    ): SharedSearchResultsUi {
        val trackStates = buildTrackStateMap(acquisitions, pendingTrackKeys)
        val albumStates = buildAlbumStateMap(acquisitions, pendingAlbumIds)

        val mergedTracks = mergeTracks(query, local.tracks, remoteTracks, canRequest, trackStates)
        val mergedArtists = mergeArtists(query, local.artists, remoteArtists)
        val mergedAlbums = mergeAlbums(query, local.albums, remoteAlbums, canRequest, albumStates)

        return local.copy(
            unifiedTracks = mergedTracks,
            unifiedArtists = mergedArtists,
            unifiedAlbums = mergedAlbums,
        )
    }

    fun localOnly(query: String, local: SharedSearchResultsUi): SharedSearchResultsUi =
        merge(query = query, local = local)

    /** El subtítulo de una fila es "Artista - Álbum": quedarse solo con el artista. */
    private fun SharedTrackRowUi.ownArtist(): String {
        val album = albumTitle?.trim().orEmpty()
        return (if (album.isNotEmpty()) subtitle.removeSuffix(" - $album") else subtitle).substringBefore(" · ").trim()
    }

    private fun mergeTracks(
        query: String,
        localTracks: List<SharedTrackRowUi>,
        remoteTracks: List<ForkMusicBrainzTrack>,
        canRequest: Boolean,
        trackStates: Map<String, ForkAurralRequestVisualState>,
    ): List<ForkSearchTrackEntry> {
        val localKeys = mutableSetOf<String>()
        val scored = mutableListOf<ScoredEntry<ForkSearchTrackEntry>>()

        localTracks.forEachIndexed { index, track ->
            val artistPart = track.ownArtist()
            val dedupeKey = trackDedupeKey(track.title, artistPart)
            localKeys += dedupeKey
            // También indexar solo título+primera palabra de artista por si viene con "feat."
            val shortArtist = artistPart.substringBefore(",").substringBefore("&").trim()
            if (shortArtist.isNotEmpty()) localKeys += trackDedupeKey(track.title, shortArtist)
            val score = matchScore(query, track.title, artistPart)
            scored += ScoredEntry(ForkSearchTrackEntry.Local(track), score, isLocal = true, originalIndex = index)
        }

        val seenRemote = mutableSetOf<String>()
        remoteTracks.forEachIndexed { index, mb ->
            val dedupeKey = trackDedupeKey(mb.title, mb.artistName)
            val shortArtist = mb.artistName.substringBefore(",").substringBefore("&").trim()
            val shortKey = trackDedupeKey(mb.title, shortArtist)
            if (dedupeKey in localKeys || (shortArtist.isNotEmpty() && shortKey in localKeys)) return@forEachIndexed
            // Ya la tienes y ya sale arriba: no repetirla con "Disponible".
            if (localTracks.any { own ->
                    ForkAurralPlaylistController.matches(own.title, own.ownArtist(), mb.title, mb.artistName) ||
                        (mb.inLibrary && ForkAurralPlaylistController.sameTitle(own.title, mb.title))
                }) return@forEachIndexed
            if (!seenRemote.add(dedupeKey)) return@forEachIndexed
            val state = trackStates[mb.recordingMbid]
                ?: trackStates[dedupeKey]
                ?: if (mb.inLibrary) ForkAurralRequestVisualState.Available else ForkAurralRequestVisualState.Idle
            val entry = ForkSearchTrackEntry.Remote(
                key = mb.recordingMbid,
                recordingMbid = mb.recordingMbid,
                title = mb.title,
                artistName = mb.artistName,
                artistMbid = mb.artistMbid,
                albumTitle = mb.albumTitle,
                releaseGroupMbid = mb.releaseGroupMbid,
                releaseMbid = mb.releaseMbid,
                durationMillis = mb.durationMillis,
                durationLabel = formatTrackDuration(mb.durationMillis),
                coverArtUrl = mb.coverArtUrl,
                canRequest = canRequest,
                requestState = state,
            )
            val score = matchScore(query, mb.title, mb.artistName)
            scored += ScoredEntry(entry, score, isLocal = false, originalIndex = index)
        }

        return scored.sortedWith(ScoredComparator).map { it.entry }
    }

    private fun mergeArtists(
        query: String,
        localArtists: List<SharedMediaItemUi>,
        remoteArtists: List<ProviderDiscoveryArtist>,
    ): List<ForkSearchArtistEntry> {
        val localKeys = mutableSetOf<String>()
        val scored = mutableListOf<ScoredEntry<ForkSearchArtistEntry>>()

        localArtists.forEachIndexed { index, artist ->
            localKeys += normalizeForDedupe(artist.title)
            val score = matchScore(query, artist.title)
            scored += ScoredEntry(ForkSearchArtistEntry.Local(artist), score, isLocal = true, originalIndex = index)
        }

        val seenRemote = mutableSetOf<String>()
        remoteArtists.forEachIndexed { index, artist ->
            val key = normalizeForDedupe(artist.name)
            if (key.isEmpty() || key in localKeys || !seenRemote.add(key)) return@forEachIndexed
            val subtitle = listOfNotNull(
                artist.genres.take(2).takeIf { it.isNotEmpty() }?.joinToString(", "),
                artist.disambiguation?.takeIf { it.isNotBlank() },
            ).firstOrNull().orEmpty()
            val entry = ForkSearchArtistEntry.Remote(artist = artist, subtitle = subtitle)
            val score = matchScore(query, artist.name)
            scored += ScoredEntry(entry, score, isLocal = false, originalIndex = index)
        }

        return scored.sortedWith(ScoredComparator).map { it.entry }
    }

    private fun mergeAlbums(
        query: String,
        localAlbums: List<SharedMediaItemUi>,
        remoteAlbums: List<ProviderCatalogAlbum>,
        canRequest: Boolean,
        albumStates: Map<String, ForkAurralRequestVisualState>,
    ): List<ForkSearchAlbumEntry> {
        val localKeys = mutableSetOf<String>()
        val scored = mutableListOf<ScoredEntry<ForkSearchAlbumEntry>>()

        localAlbums.forEachIndexed { index, album ->
            val artistPart = album.subtitle.substringBefore(" · ").trim()
            localKeys += albumDedupeKey(album.title, artistPart)
            val score = matchScore(query, album.title, artistPart)
            scored += ScoredEntry(ForkSearchAlbumEntry.Local(album), score, isLocal = true, originalIndex = index)
        }

        val seenRemote = mutableSetOf<String>()
        remoteAlbums.forEachIndexed { index, album ->
            val key = albumDedupeKey(album.release.title, album.artistName)
            if (key in localKeys || !seenRemote.add(key)) return@forEachIndexed
            val year = album.release.releaseDate?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            val subtitle = listOfNotNull(album.artistName, year).joinToString(" · ")
            val state = when {
                album.availability.equals("available", ignoreCase = true) -> ForkAurralRequestVisualState.Available
                else -> albumStates[album.release.id] ?: ForkAurralRequestVisualState.Idle
            }
            val entry = ForkSearchAlbumEntry.Remote(
                album = album,
                subtitle = subtitle,
                canRequest = canRequest && album.artistMbid != null && album.release.id.isNotBlank(),
                requestState = state,
            )
            val score = matchScore(query, album.release.title, album.artistName)
            scored += ScoredEntry(entry, score, isLocal = false, originalIndex = index)
        }

        return scored.sortedWith(ScoredComparator).map { it.entry }
    }

    fun applyAcquisitions(
        results: SharedSearchResultsUi,
        acquisitions: List<DiscoveryAcquisitionRecord>,
        pendingTrackKeys: Set<String> = emptySet(),
        pendingAlbumIds: Set<String> = emptySet(),
    ): SharedSearchResultsUi {
        if (results.unifiedTracks.none { it is ForkSearchTrackEntry.Remote } &&
            results.unifiedAlbums.none { it is ForkSearchAlbumEntry.Remote }
        ) return results
        val trackStates = buildTrackStateMap(acquisitions, pendingTrackKeys)
        val albumStates = buildAlbumStateMap(acquisitions, pendingAlbumIds)
        return results.copy(
            unifiedTracks = results.unifiedTracks.map { entry ->
                if (entry is ForkSearchTrackEntry.Remote) {
                    val key = trackDedupeKey(entry.title, entry.artistName)
                    val next = trackStates[entry.recordingMbid] ?: trackStates[key] ?: entry.requestState
                    if (next != entry.requestState) entry.copy(requestState = next) else entry
                } else entry
            },
            unifiedAlbums = results.unifiedAlbums.map { entry ->
                if (entry is ForkSearchAlbumEntry.Remote) {
                    val next = albumStates[entry.album.release.id] ?: entry.requestState
                    if (next != entry.requestState) entry.copy(requestState = next) else entry
                } else entry
            },
        )
    }

    /** Igual que en Buscar, para las filas de una playlist de Aurral abierta. */
    fun applyAcquisitions(page: ForkAurralPlaylistPageUi, acquisitions: List<DiscoveryAcquisitionRecord>): ForkAurralPlaylistPageUi {
        if (page.tracks.isEmpty() || acquisitions.isEmpty()) return page
        val states = buildTrackStateMap(acquisitions, emptySet())
        val updated = page.tracks.mapNotNull { track ->
            // Mientras se envía la solicitud manda su propio estado.
            if (page.requestStates[track.key] == ForkAurralRequestVisualState.Requesting) return@mapNotNull null
            (track.trackMbid?.let(states::get) ?: states[trackDedupeKey(track.title, track.artistName)])?.let { track.key to it }
        }
        return if (updated.all { (key, state) -> page.requestStates[key] == state }) page
        else page.copy(requestStates = page.requestStates + updated)
    }

    /** Búsquedas extra para que salgan playlists de gente española; ninguna si ya lo has escrito tú. */
    fun spanishPlaylistQueries(query: String): List<String> {
        val words = normalizeForScore(query)
        return if (words.isEmpty() || words.saysSpanish()) emptyList() else listOf("${query.trim()} español", "${query.trim()} españa")
    }

    /** Las españolas delante. De las búsquedas extra solo valen las que llevan lo que buscas y dicen ser españolas. */
    fun spanishPlaylistsFirst(
        query: String,
        found: List<app.naviamp.domain.provider.ForkAurralPlaylist>,
        extra: List<app.naviamp.domain.provider.ForkAurralPlaylist>,
    ): List<app.naviamp.domain.provider.ForkAurralPlaylist> {
        val words = normalizeForScore(query).split(' ').filter { it.isNotEmpty() }
        val spanish = extra.filter { playlist ->
            normalizeForScore(playlist.name).let { name -> name.saysSpanish() && words.all { it in name } }
        }
        // La misma lista subida varias veces (mismo nombre y mismas canciones) sale una sola vez.
        return (spanish + found).distinctBy { it.key }.distinctBy { normalizeForScore(it.name).ifEmpty { it.key } to it.trackCount }
    }

    private fun String.saysSpanish(): Boolean = "espan" in this || "spain" in this || "spanish" in this || "castellano" in this

    /** Playlists tuyas (por nombre) primero y luego las de Aurral, sin repetir nombre. */
    fun mergePlaylists(query: String, local: List<SharedMediaItemUi>, remote: List<app.naviamp.domain.provider.ForkAurralPlaylist> = emptyList()): List<ForkSearchPlaylistEntry> {
        val words = normalizeForScore(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val mine = local.filter { item -> normalizeForScore(item.title).let { title -> words.all { it in title } } }
            .sortedByDescending { matchScore(query, it.title) }
        val names = mine.mapTo(mutableSetOf()) { normalizeForScore(it.title) }
        return mine.map(ForkSearchPlaylistEntry::Local) +
            remote.filter { normalizeForScore(it.name) !in names }.distinctBy { it.key }.map(ForkSearchPlaylistEntry::Remote)
    }

    private fun buildTrackStateMap(
        acquisitions: List<DiscoveryAcquisitionRecord>,
        pendingTrackKeys: Set<String>,
    ): Map<String, ForkAurralRequestVisualState> {
        val map = mutableMapOf<String, ForkAurralRequestVisualState>()
        acquisitions.forEach { record ->
            if (!record.albumRequest) {
                val state = visualStateFor(record.phase)
                map[record.actionId] = state
                record.trackTitle?.let { title ->
                    map[trackDedupeKey(title, record.artistName)] = state
                }
            }
        }
        pendingTrackKeys.forEach { key -> map[key] = ForkAurralRequestVisualState.Requesting }
        return map
    }

    private fun buildAlbumStateMap(
        acquisitions: List<DiscoveryAcquisitionRecord>,
        pendingAlbumIds: Set<String>,
    ): Map<String, ForkAurralRequestVisualState> {
        val map = mutableMapOf<String, ForkAurralRequestVisualState>()
        acquisitions.forEach { record ->
            if (record.albumRequest) {
                val state = visualStateFor(record.phase)
                map[record.actionId] = state
                record.releaseId?.let { map[it] = state }
            }
        }
        pendingAlbumIds.forEach { id -> map[id] = ForkAurralRequestVisualState.Requesting }
        return map
    }

    fun visualStateFor(phase: DiscoveryAcquisitionPhase): ForkAurralRequestVisualState = when (phase) {
        DiscoveryAcquisitionPhase.Available,
        DiscoveryAcquisitionPhase.Complete,
        -> ForkAurralRequestVisualState.Available

        DiscoveryAcquisitionPhase.Downloading,
        DiscoveryAcquisitionPhase.Importing,
        DiscoveryAcquisitionPhase.Processing,
        DiscoveryAcquisitionPhase.Searching,
        -> ForkAurralRequestVisualState.Downloading

        DiscoveryAcquisitionPhase.Queued,
        DiscoveryAcquisitionPhase.Saved,
        DiscoveryAcquisitionPhase.WaitingForRelease,
        -> ForkAurralRequestVisualState.Requested

        else -> forkRequestVisualState(phase)
    }

    fun visualStateFor(status: ProviderDiscoveryOperationStatus): ForkAurralRequestVisualState = when (status) {
        ProviderDiscoveryOperationStatus.AlreadyOwned -> ForkAurralRequestVisualState.Available
        ProviderDiscoveryOperationStatus.Queued,
        ProviderDiscoveryOperationStatus.AlreadyQueued,
        ProviderDiscoveryOperationStatus.Saved,
        ProviderDiscoveryOperationStatus.WaitingForRelease,
        -> ForkAurralRequestVisualState.Requested

        ProviderDiscoveryOperationStatus.MissingSource,
        ProviderDiscoveryOperationStatus.Conflict,
        ProviderDiscoveryOperationStatus.Uncertain,
        -> ForkAurralRequestVisualState.Review

        else -> ForkAurralRequestVisualState.Failed
    }

    fun trackDedupeKey(title: String, artistName: String): String =
        "${normalizeForDedupe(title)}|${normalizeForDedupe(artistName)}"

    fun albumDedupeKey(title: String, artistName: String): String =
        "${normalizeForDedupe(title)}|${normalizeForDedupe(artistName)}"

    /** Normaliza tildes, mayúsculas, paréntesis y espacios para deduplicar local vs remoto. */
    fun normalizeForDedupe(text: String): String {
        val withoutParens = ParentheticalRegex.replace(text, " ")
        return normalizeForScore(withoutParens)
    }

    /** Normaliza tildes, mayúsculas y signos manteniendo palabras para puntuar parecido. */
    fun normalizeForScore(text: String): String {
        if (text.isBlank()) return ""
        val folded = buildString(text.length) {
            for (ch in text.lowercase()) {
                append(foldDiacritic(ch))
            }
        }
        return NonWordRegex.replace(folded, " ").trim()
    }

    /**
     * Puntuación de parecido (mayor = mejor coincidencia):
     * 500: coincidencia exacta
     * 400..449: empieza por la búsqueda (cuanto más ajustado el largo, más alto)
     * 300..349: contiene la palabra completa
     * 200..249: contiene la subcadena
     * 100..150: coincide en el texto secundario (artista)
     * 0..90: parecido difuso (Levenshtein / subsecuencia)
     */
    fun matchScore(query: String, primary: String, secondary: String = ""): Int {
        val q = normalizeForScore(query)
        if (q.isEmpty()) return 0
        val p = normalizeForScore(primary)
        val pClean = normalizeForDedupe(primary)
        if (p == q || (pClean.isNotEmpty() && pClean == q)) return 500
        if (p.startsWith(q) || (pClean.isNotEmpty() && pClean.startsWith(q))) {
            val base = if (pClean.startsWith(q)) pClean else p
            val excess = (base.length - q.length).coerceAtMost(45)
            return 449 - excess
        }
        val words = p.split(' ').filter { it.isNotEmpty() }
        if (words.any { it == q } || p.contains(" $q ") || p.endsWith(" $q")) {
            val excess = (p.length - q.length).coerceAtMost(45)
            return 349 - excess
        }
        if (words.any { it.startsWith(q) }) {
            val excess = (p.length - q.length).coerceAtMost(45)
            return 280 - excess
        }
        if (p.contains(q)) {
            val excess = (p.length - q.length).coerceAtMost(45)
            return 249 - excess
        }
        val s = normalizeForScore(secondary)
        if (s.isNotEmpty()) {
            val sWords = s.split(' ').filter { it.isNotEmpty() }
            when {
                s == q -> return 150
                s.startsWith(q) -> return 135
                sWords.any { it == q } -> return 120
                s.contains(q) -> return 105
            }
        }
        // Coincidencia parcial/difusa contra el título o sus palabras (ej. "tteo" vs "tateo")
        val bestWordDist = (listOf(p) + words).minOfOrNull { candidate ->
            if (candidate.isEmpty()) Int.MAX_VALUE else levenshtein(q, candidate)
        } ?: Int.MAX_VALUE
        val maxLen = maxOf(q.length, 1)
        val similarity = ((1.0 - (bestWordDist.toDouble() / maxOf(maxLen, q.length + 1))) * 90.0).toInt().coerceIn(0, 90)
        return similarity
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            for (j in 0..b.length) prev[j] = curr[j]
        }
        return prev[b.length]
    }

    private fun foldDiacritic(ch: Char): Char = when (ch) {
        'á', 'à', 'ä', 'â', 'ã', 'å', 'ā' -> 'a'
        'é', 'è', 'ë', 'ê', 'ē' -> 'e'
        'í', 'ì', 'ï', 'î', 'ī' -> 'i'
        'ó', 'ò', 'ö', 'ô', 'õ', 'ø', 'ō' -> 'o'
        'ú', 'ù', 'ü', 'û', 'ū' -> 'u'
        'ñ' -> 'n'
        'ç' -> 'c'
        'ý', 'ÿ' -> 'y'
        else -> ch
    }

    private fun formatTrackDuration(durationMillis: Long?): String {
        val totalSeconds = (durationMillis ?: return "") / 1000L
        if (totalSeconds <= 0L) return ""
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return "$minutes:${seconds.toString().padStart(2, '0')}"
    }

    private data class ScoredEntry<T>(
        val entry: T,
        val score: Int,
        val isLocal: Boolean,
        val originalIndex: Int,
    )

    private val ScoredComparator = Comparator<ScoredEntry<*>> { a, b ->
        // Mayor puntuación primero
        val scoreCmp = b.score.compareTo(a.score)
        if (scoreCmp != 0) return@Comparator scoreCmp
        // En empate, gana lo local (ya en biblioteca)
        val localCmp = b.isLocal.compareTo(a.isLocal)
        if (localCmp != 0) return@Comparator localCmp
        a.originalIndex.compareTo(b.originalIndex)
    }
}
