package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.Album
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.radio.RadioArtistRunMode
import app.naviamp.domain.radio.RadioTuningSettings
import app.naviamp.domain.settings.ForkPrefs
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/**
 * Fork (Nazmo 77): los gustos, aprendidos de lo que se escucha. Cada canción, artista y género tiene un
 * índice que empieza en 1: saltarla lo baja (más cuanto antes, hasta 0,75) y oírla entera lo sube a 1,2. Con el tiempo
 * vuelve poco a poco a 1. Las radios y la cola inteligente eligen con él, con algo de azar para variar.
 */
object ForkTaste {
    /** Apagado en las pruebas del código heredado, que esperan un orden fijo. Lo enciende el almacén de ajustes. */
    var enabled: Boolean = false
    var random: Random = Random.Default

    enum class Outcome { Skipped, Finished, Neutral, Removed }

    /** [fraction] = parte escuchada (0 a 1); [skipped] = se pulsó «Siguiente». */
    fun outcome(fraction: Double, skipped: Boolean): Outcome = when {
        fraction >= 0.85 -> Outcome.Finished
        skipped -> Outcome.Skipped
        else -> Outcome.Neutral
    }

    /** Parte oída → cuánto se rechaza. En una canción de 3 min son 5 s, 10 s, 30 s, la mitad y casi entera. */
    private val Rejections = listOf(0.028 to 1.0, 0.056 to 0.8, 0.167 to 0.52, 0.5 to 0.28, 0.85 to 0.0)

    /** Nazmo 80: un salto pesa más cuanto antes; de 1 (nada más empezar) a 0 (casi entera). */
    fun rejection(fraction: Double): Double {
        val next = Rejections.indexOfFirst { fraction <= it.first }
        if (next < 0) return 0.0
        if (next == 0) return 1.0
        val (from, high) = Rejections[next - 1]
        val (to, low) = Rejections[next]
        return high + (low - high) * (fraction - from) / (to - from)
    }

    private data class Index(val value: Double, val at: Long)
    private data class Heard(val id: TrackId, val artist: String, val genres: Set<String>, val vibes: Set<Vibe>, val liked: Boolean, val at: Long,
        /** Cuánto pesa el salto en lo que apetece ahora (0 a 1). */
        val weight: Double = 1.0)

    private const val PrefKey = "nazmo.taste"
    /** Cada canción ocupa dos: por su id (solo en este aparato) y por su nombre. */
    private const val MaxEntries = 2400
    private const val MaxShared = 500
    private const val CloudHeader = "nazmo-gustos1"
    private const val HalfLifeMillis = 45.0 * 24 * 60 * 60 * 1000
    private const val SessionMillis = 3L * 60 * 60 * 1000
    /** Cada cuenta tiene su perfil. */
    private var profile = ""
    private var loaded = false
    private var indexes: Map<String, Index> = emptyMap()
    private var session: List<Heard> = emptyList()
    /** Lo que ya se ha recomendado, para que repetir la misma radio no dé la misma lista. */
    private var suggested: Map<String, Long> = emptyMap()

    fun reset() {
        loaded = true
        indexes = emptyMap()
        forgetSession()
        suggested = emptyMap()
        played = emptyMap()
    }

    private fun now() = app.naviamp.domain.diagnostics.NaviampLog.nowEpochMillis()

    fun isProfile(id: String): Boolean = id == profile

    /** Cambia al perfil de otra cuenta, con lo que tenga guardado en este aparato. */
    fun useProfile(id: String) {
        if (id == profile) return
        profile = id
        loaded = false
        indexes = emptyMap()
        forgetSession()
        suggested = emptyMap()
        played = emptyMap()
    }

    private fun load() {
        if (loaded) return
        loaded = true
        indexes = parse(ForkPrefs.read("$PrefKey.$profile").orEmpty())
    }

    private fun parse(text: String): Map<String, Index> = text.split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        val value = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 0.2..2.0 } ?: return@mapNotNull null
        parts[0] to Index(value, parts.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null)
    }.toMap()

    private fun text(entries: Collection<Map.Entry<String, Index>>) = entries.joinToString("\n") {
        "${it.key}\t${(it.value.value * 1000).toInt() / 1000.0}\t${it.value.at}"
    }

    private fun save() = ForkPrefs.write("$PrefKey.$profile", text(indexes.entries))

    /** Lo que se guarda en la cuenta: lo que más dice de los gustos, con ventaja para artistas y géneros. */
    private fun strongest(now: Long) = indexes.entries.sortedByDescending {
        abs(ln(index(it.key, now))) * if (it.key.startsWith("t:") || it.key.startsWith("s:")) 1.0 else 4.0
    }.let { all ->
        // El id de una canción puede cambiar si se vuelve a descargar: si ya está por su nombre, se sube solo así.
        val named = all.filter { it.key.startsWith("s:") }.mapTo(mutableSetOf()) { it.value }
        all.filterNot { it.key.startsWith("t:") && it.value in named }
    }.take(MaxShared)

    /** «s:artista|título», sin signos, colaboraciones ni mayúsculas: no depende del servidor ni del archivo. */
    private fun songKey(artist: String, title: String): String? {
        fun clean(text: String, max: Int) = text.split(Featuring).first().lowercase().filter { it.isLetterOrDigit() }.take(max)
        val name = clean(title, 40)
        return if (name.isEmpty()) null else "s:" + clean(artist.split(ArtistEnd).first().ifBlank { artist }, 24) + "|" + name
    }
    private val Featuring = Regex("""[\s(\[]+(?:feat|ft|featuring)[.\s]""", RegexOption.IGNORE_CASE)
    private val ArtistEnd = Regex("""\s*[,;&/•·]\s*""")
    private fun songKey(track: Track) = songKey(track.artistName, track.title)

    /** Índice de una canción: el más reciente entre el de su id y el de su nombre. */
    private fun songIndex(trackId: String?, song: String?, now: Long): Double =
        listOfNotNull(trackId?.let { key("t", it) }, song).filter { it in indexes }.maxByOrNull { indexes.getValue(it).at }
            ?.let { index(it, now) } ?: 1.0
    private fun songIndex(track: Track, now: Long) = songIndex(track.id.value, songKey(track), now)

    /** Nazmo 80: pasa a su nombre lo aprendido por id (perfiles de antes) y al revés; manda lo más reciente. */
    fun link(tracks: List<Track>) {
        load()
        val found = mutableMapOf<String, Index>()
        tracks.forEach { track ->
            val keys = listOfNotNull(key("t", track.id.value), songKey(track))
            val latest = keys.mapNotNull { found[it] ?: indexes[it] }.maxByOrNull { it.at } ?: return@forEach
            keys.forEach { if (indexes[it] != latest) found[it] = latest }
        }
        if (found.isEmpty()) return
        indexes = indexes + found
        save()
    }

    /** Canciones aprendidas solo por su id, aún sin nombre. */
    fun unnamed(): Int {
        load()
        val named = indexes.filterKeys { it.startsWith("s:") }.values.toSet()
        return indexes.count { it.key.startsWith("t:") && it.value !in named }
    }

    fun encode(now: Long = now()): String { load(); return CloudHeader + "\n" + text(strongest(now)) }

    fun understands(cloud: String?): Boolean = cloud?.startsWith(CloudHeader) == true

    /** Mezcla lo aprendido en otros aparatos (manda lo más reciente). Dice si a la cuenta le falta algo de aquí. */
    fun merge(cloud: String?, now: Long = now()): Boolean {
        load()
        val remote = cloud?.takeIf { it.startsWith(CloudHeader) }?.let(::parse).orEmpty()
        val newer = remote.filter { (key, value) -> value.at > (indexes[key]?.at ?: Long.MIN_VALUE) }
        if (newer.isNotEmpty()) {
            // Lo mismo para el id que esta canción tiene aquí.
            val ids = indexes.filterKeys { it.startsWith("t:") }.entries.groupBy({ it.value }, { it.key })
            val here = newer.flatMap { (key, value) ->
                if (key.startsWith("s:")) indexes[key]?.let(ids::get).orEmpty().map { it to value } else emptyList()
            }
            indexes = (indexes + here + newer).entries.sortedByDescending { it.value.at }.take(MaxEntries).associate { it.key to it.value }
            save()
        }
        return strongest(now).any { (key, value) -> value.at > (remote[key]?.at ?: Long.MIN_VALUE) }
    }

    private fun key(kind: String, id: String) = "$kind:" + id.trim().lowercase().replace('\t', ' ').replace('\n', ' ')
    private fun artistOf(track: Track) = key("a", track.artistId?.value ?: track.artistName)
    private fun genresOf(track: Track) = track.genres.filter { it.isNotBlank() }.map { key("g", it) }.toSet()

    private fun index(key: String, now: Long): Double {
        val entry = indexes[key] ?: return 1.0
        return entry.value.pow(0.5.pow((now - entry.at).coerceAtLeast(0) / HalfLifeMillis))
    }

    /** Artistas más oídos según Navidrome (id y nombre → 1 a 1,15). No se guarda: se pide al abrir. */
    private var played: Map<String, Double> = emptyMap()
    val knowsPlayed: Boolean get() = played.isNotEmpty()

    /** Nazmo 80: los gustos no empiezan de cero; los discos que más ha puesto esta persona dicen sus artistas. */
    fun inherit(albums: List<Album>) {
        val plays = mutableMapOf<String, Int>()
        albums.forEach { album ->
            val credits = album.artistCredits.flatMap { listOfNotNull(it.id?.value, it.name) }
            (credits + album.artistName).filter { it.isNotBlank() }.map { key("a", it) }.distinct()
                .forEach { plays[it] = (plays[it] ?: 0) + (album.playCount ?: 0) }
        }
        played = plays.filterValues { it > 0 }.mapValues { familiar(it.value) }
    }

    private fun familiar(plays: Int): Double = 1.0 + (0.03 * ln(1.0 + plays)).coerceIn(0.0, 0.15)

    private fun playedArtist(artist: String, name: String) = played[artist] ?: played[key("a", name)] ?: 1.0

    /** Cuánto le gusta una canción o un artista, para el buscador; 1 = nada en especial. */
    fun affinity(trackId: String?, title: String?, artistId: String?, artistName: String, now: Long = now()): Double {
        load()
        val artist = key("a", artistId ?: artistName)
        return songIndex(trackId, title?.let { songKey(artistName, it) }, now) * index(artist, now) * playedArtist(artist, artistName)
    }

    /** Una de las suyas: saltarla suele ser «hoy no me apetece», no «no me gusta». */
    private fun isLoved(track: Track, now: Long) = track.favoritedAtIso8601 != null || (track.userRating ?: 0) >= 4 ||
        (track.playCount ?: 0) >= 10 || songIndex(track, now) >= 1.3

    /** [rejection] = cuánto se rechaza un salto ([rejection] de la parte oída). */
    fun record(track: Track, outcome: Outcome, at: Long = now(), rejection: Double = 1.0) {
        if (outcome == Outcome.Neutral) return
        load()
        val (song, artist, genre) = when (outcome) {
            Outcome.Skipped -> (if (isLoved(track, at)) rejection * 0.4 else rejection)
                .let { Triple(1 - 0.25 * it, 1 - 0.08 * it, 1 - 0.025 * it) }
            // Quitarla una vez puede ser solo que hoy no apetece; muchas veces, ya cuenta.
            Outcome.Removed -> Triple(0.9, 0.98, 1.0)
            else -> Triple(1.2, 1.05, 1.02)
        }
        val next = indexes.toMutableMap()
        fun apply(key: String, factor: Double, min: Double, max: Double) {
            next[key] = Index((index(key, at) * factor).coerceIn(min, max), at)
        }
        val learned = Index((songIndex(track, at) * song).coerceIn(0.2, 2.0), at)
        listOfNotNull(key("t", track.id.value), songKey(track)).forEach { next[it] = learned }
        apply(artistOf(track), artist, 0.5, 1.6)
        genresOf(track).forEach { apply(it, genre, 0.7, 1.4) }
        indexes = if (next.size <= MaxEntries) next else
            next.entries.sortedByDescending { it.value.at }.take(MaxEntries).associate { it.key to it.value }
        session = (session + Heard(track.id, artistOf(track), genresOf(track), vibesOf(track), outcome == Outcome.Finished, at,
            // Hasta los 30 s de una de 3 min cuenta entero; desde ahí, cada vez menos.
            if (outcome == Outcome.Skipped) (rejection * 2).coerceAtMost(1.0) else 1.0)).takeLast(24)
        save()
    }

    private var beforeRemoval: Pair<Map<String, Index>, List<Heard>>? = null

    /** Lo pone Core: canción quitada en la página de una radio (id de la canción, id de la lista). */
    var removedFromRadio: (String, String) -> Unit = { _, _ -> }

    /** Canción quitada a mano de una radio. «Deshacer» lo olvida con [undoRemoved]. */
    fun recordRemoved(track: Track, at: Long = now()) {
        load()
        beforeRemoval = indexes to session
        record(track, Outcome.Removed, at)
    }

    fun forgetUndo() { beforeRemoval = null }

    fun undoRemoved() {
        val (oldIndexes, oldSession) = beforeRemoval ?: return
        beforeRemoval = null
        indexes = oldIndexes
        session = oldSession
        save()
    }

    // ---- Radio tipo DJ (v79): si se saltan varias seguidas o casi, se cambia de rumbo. ----
    enum class Vibe { Happy, Sad, Calm, Strong }

    /** Ambiente según las etiquetas del archivo; vacío si no dicen nada. */
    fun vibesOf(track: Track): Set<Vibe> {
        val words = (track.moods + track.genres).joinToString(" ").lowercase()
        fun has(vararg keys: String) = keys.any { it in words }
        return buildSet {
            if (has("happy", "alegre", "feliz", "party", "fiesta", "cheer", "upbeat", "reggaeton", "salsa", "disco", "cumbia")) add(Vibe.Happy)
            if (has("sad", "triste", "melanc", "bolero", "heartbreak", "desamor", "blues")) add(Vibe.Sad)
            if (has("calm", "relax", "tranquil", "chill", "ambient", "acoustic", "acústic", "ballad", "balada", "lo-fi", "lofi")) add(Vibe.Calm)
            if (has("aggress", "energetic", "enérg", "metal", "hardcore", "techno", "punk", "drum and bass", "hard rock")) add(Vibe.Strong)
        }
    }

    private var courseChanges = 0
    private var courseChangedAt = 0L
    /** Canciones que suenan como las que se acaban de saltar. */
    private var avoided: Set<String> = emptySet()

    private fun forgetSession() {
        session = emptyList()
        beforeRemoval = null
        avoided = emptySet()
        courseChanges = 0
        courseChangedAt = 0
    }

    private fun sinceCourse(now: Long) = session.filter { it.at > courseChangedAt && now - it.at < SessionMillis }

    /**
     * Toca cambiar: 3 saltos en las 6 últimas, aunque haya otras en medio; bastan 2 en 4 si ya se había
     * cambiado y tampoco funciona, o si se lleva mucho rato con lo mismo. Los saltos tardíos pesan menos.
     */
    fun needsNewCourse(now: Long = now()): Boolean {
        val heard = sinceCourse(now)
        if (heard.lastOrNull()?.liked != false) return false
        val tired = courseChanges > 0 || heard.size >= 15
        return heard.takeLast(if (tired) 4 else 6).filter { !it.liked }.sumOf { it.weight } >= if (tired) 1.5 else 2.2
    }

    fun recentlySkipped(now: Long = now()): List<TrackId> =
        session.filter { !it.liked && it.weight >= 0.5 && now - it.at < SessionMillis }.takeLast(3).map { it.id }.distinct()

    fun avoid(ids: Collection<TrackId>) { avoided = (avoided + ids.map { it.value }).toList().takeLast(400).toSet() }

    fun isAvoided(id: TrackId): Boolean = id.value in avoided

    fun courseChanged(now: Long = now()) { courseChanges += 1; courseChangedAt = now }

    /** Ya se ha cambiado de rumbo en este rato: la canción inicial deja de mandar. */
    fun drifted(now: Long = now()): Boolean = courseChanges > 0 && now - courseChangedAt < SessionMillis

    /** De dónde sacar el rumbo nuevo: lo último oído entero y lo que más gusta, lejos de lo saltado. */
    fun courseSeeds(now: Long = now()): List<TrackId> {
        load()
        val heard = session.filter { it.liked && now - it.at < SessionMillis && it.id.value !in avoided }
            .map { it.id }.distinct().takeLast(if (courseChanges == 0) 2 else 1)
        val loved = ForkPlayHistory.ids().filter { it !in avoided && index(key("t", it), now) > 1.1 }
            .sortedByDescending { index(key("t", it), now) }.take(20).shuffled(random).take(3 - heard.size).map(::TrackId)
        return (heard + loved).distinct()
    }

    /** Lo que apetece ahora: parecido a lo que se acaba de oír entero, y lejos de lo que se acaba de saltar. */
    private fun mood(track: Track, now: Long): Double {
        val artist = artistOf(track)
        val genres = genresOf(track)
        val vibes = vibesOf(track)
        var mood = if (track.id.value in avoided) 0.5 else 1.0
        session.filter { now - it.at < SessionMillis }.forEach { heard ->
            if (heard.artist == artist) mood *= if (heard.liked) 1.04 else 1 - 0.2 * heard.weight
            else if (genres.any { it in heard.genres }) mood *= if (heard.liked) 1.03 else 1 - 0.06 * heard.weight
            if (vibes.isNotEmpty() && heard.vibes.isNotEmpty() && vibes.any { it in heard.vibes }) mood *= if (heard.liked) 1.05 else 1 - 0.15 * heard.weight
        }
        return mood.coerceIn(0.2, 1.4)
    }

    /** Índice total de una canción según los gustos (1 = ni fu ni fa). */
    fun taste(track: Track, now: Long = now()): Double {
        load()
        var score = songIndex(track, now) * index(artistOf(track), now) * mood(track, now)
        genresOf(track).map { index(it, now) }.takeIf { it.isNotEmpty() }?.let { score *= it.average() }
        score *= familiar(track.playCount ?: 0) * playedArtist(artistOf(track), track.artistName)
        if (track.favoritedAtIso8601 != null) score *= 1.15
        if (app.naviamp.domain.ForkDislike.isDisliked(track)) score *= 0.3 // Marcadas con el antiguo «No me gusta».
        when (track.userRating) { 5 -> score *= 1.2; 4 -> score *= 1.1; 2 -> score *= 0.7 }
        return score
    }

    private fun freshness(id: String, now: Long): Double {
        val played = ForkPlayHistory.lastPlayed(id)?.let { now - it }
        val hour = 60L * 60 * 1000
        val heard = when {
            played == null -> 1.0
            played < ForkPlayHistory.RecentWindowMillis -> 0.05
            played < 24 * hour -> 0.4
            played < 72 * hour -> 0.7
            else -> 1.0
        }
        return if (suggested[id]?.let { now - it < 24 * hour } == true) heard * 0.6 else heard
    }

    /**
     * [target] canciones de [ranked] (de más a menos parecida). Pesa el parecido, los gustos y si se ha oído
     * hace poco, con azar, sin juntar canciones del mismo artista. Si faltan, completa con las que haya.
     */
    fun choose(ranked: List<Track>, target: Int): List<Track> {
        val pool = ranked.distinctBy { it.id }
        if (target <= 0 || pool.isEmpty()) return emptyList()
        val now = now()
        val size = pool.size.toDouble()
        val sorted = pool.mapIndexed { position, track ->
            val similar = 1.0 - 0.7 * position / size
            val score = (similar * taste(track, now) * freshness(track.id.value, now)).coerceAtLeast(1e-6)
            // Sorteo con pesos: lo mejor sale más, pero no siempre lo mismo.
            track to ln(score) * Sharpness - ln(-ln(random.nextDouble(1e-9, 1.0 - 1e-9)))
        }.sortedByDescending { it.second }.map { it.first }.toMutableList()
        val perArtist = maxOf(2, (target + 4) / 5)
        val picked = mutableListOf<Track>()
        while (picked.size < target && sorted.isNotEmpty()) {
            val last = picked.takeLast(2).map(::artistOf)
            val counts = picked.groupingBy(::artistOf).eachCount()
            val at = sorted.indexOfFirst { artistOf(it) !in last && (counts[artistOf(it)] ?: 0) < perArtist }
                .takeIf { it >= 0 } ?: sorted.indexOfFirst { artistOf(it) !in last }.takeIf { it >= 0 } ?: 0
            picked += sorted.removeAt(at)
        }
        suggested = (suggested.filterValues { now - it < 24L * 60 * 60 * 1000 } + picked.take(50).associate { it.id.value to now })
        return picked
    }

    /** Tras un salto: lo que queda de la radio, con lo que ya no pega al final. Null si no cambia nada. */
    fun reordered(upcoming: List<Track>): List<Track>? {
        val now = now()
        val (keep, later) = upcoming.partition { taste(it, now) >= 0.8 }
        return (keep + later).takeIf { it != upcoming }
    }

    /** Con los ajustes de radio cambiados a mano mandan esos ajustes. */
    fun appliesTo(tuning: RadioTuningSettings): Boolean =
        enabled && tuning == RadioTuningSettings() && tuning.artistRunMode == RadioArtistRunMode.Mixed

    /** Cuántas parecidas se piden para poder elegir. */
    const val Pool = 100
    private const val Sharpness = 3.0
}
