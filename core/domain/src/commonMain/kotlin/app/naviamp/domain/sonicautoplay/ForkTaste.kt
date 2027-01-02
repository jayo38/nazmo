package app.naviamp.domain.sonicautoplay

import app.naviamp.domain.Album
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.radio.RadioArtistRunMode
import app.naviamp.domain.radio.RadioTuningSettings
import app.naviamp.domain.settings.ForkPrefs
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.concurrent.Volatile
import kotlin.random.Random

/**
 * Fork (Nazmo 77): los gustos, aprendidos de lo que se escucha. Cada canción, artista y género tiene un
 * índice que empieza en 1 y sube o baja según la parte oída ([signal]). Con el tiempo vuelve poco a poco a 1.
 * Nazmo 83: el índice es la personalidad y cada día solo puede moverse un poco, más si se repite en días distintos;
 * lo de hoy va aparte, en [mood], y se apaga solo. Las radios y la cola inteligente eligen con los dos y algo de azar.
 */
object ForkTaste {
    /** Apagado en las pruebas del código heredado, que esperan un orden fijo. Lo enciende el almacén de ajustes. */
    var enabled: Boolean = false
    var random: Random = Random.Default

    enum class Outcome { Skipped, Finished, Neutral, Removed }

    /**
     * Nazmo 83: lo que dice la parte oída (0 a 1), sin escalones: de -1 (saltada nada más empezar) a casi 1 (entera).
     * En una de 3 min: 5 s -0,93 · 30 s -0,66 · mitad -0,27 · tres cuartos 0 · 85 % 0,26 · entera 0,92.
     */
    fun signal(fraction: Double): Double = fraction.coerceIn(0.0, 1.0).let { it.pow(6) - exp(-2.5 * it) }

    /** [fraction] = parte escuchada (0 a 1); [skipped] = se pulsó «Siguiente». */
    fun outcome(fraction: Double, skipped: Boolean): Outcome = when {
        signal(fraction) > 0 -> Outcome.Finished
        skipped -> Outcome.Skipped
        else -> Outcome.Neutral
    }

    /**
     * [base] = cuánto valía al empezar el día, que empezó en [since] (0 = perfil de antes de la v83).
     * [streak] = veces que otro día ha vuelto a subir (+) o bajar (-): cuantas más, más rápido se aprende.
     */
    private data class Index(val value: Double, val at: Long, val base: Double = value, val since: Long = 0, val streak: Int = 0)
    private data class Heard(val id: TrackId, val artist: String, val genres: Set<String>, val vibes: Set<Vibe>, val liked: Boolean, val at: Long,
        /** Cuánto pesa en lo que apetece ahora (0 a 1). */
        val weight: Double = 1.0)

    private const val PrefKey = "nazmo.taste"
    /** Cada canción ocupa dos: por su id (solo en este aparato) y por su nombre. */
    private const val MaxEntries = 2400
    private const val MaxShared = 500
    private const val CloudHeader = "nazmo-gustos1"
    private const val HalfLifeMillis = 45.0 * 24 * 60 * 60 * 1000
    private const val SessionMillis = 3L * 60 * 60 * 1000
    /** El mood de hoy pesa la mitad cada 3 h y a las 12 se olvida. */
    private const val MoodMillis = 12L * 60 * 60 * 1000
    private const val MoodKey = "nazmo.mood"
    /** Un día de escucha, contado desde lo primero que suena; así no importan la medianoche ni la zona horaria. */
    private const val DayMillis = 16L * 60 * 60 * 1000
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
        session = ForkPrefs.read("$MoodKey.$profile").orEmpty().split('\n').mapNotNull { line ->
            val parts = line.split('\t').takeIf { it.size == 7 } ?: return@mapNotNull null
            fun list(at: Int) = parts[at].split(ListMark).filter { it.isNotEmpty() }
            Heard(TrackId(parts[0]), parts[1], list(2).toSet(), list(3).mapNotNull { name -> Vibe.entries.find { it.name == name } }.toSet(),
                parts[4] == "1", parts[5].toLongOrNull() ?: return@mapNotNull null, parts[6].toDoubleOrNull() ?: return@mapNotNull null)
        }
    }
    private const val ListMark = '\u001f'

    private fun parse(text: String): Map<String, Index> = text.split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        val value = parts.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 0.2..2.0 } ?: return@mapNotNull null
        val at = parts.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
        val base = parts.getOrNull(3)?.toDoubleOrNull()?.takeIf { it in 0.2..2.0 }
        val age = parts.getOrNull(4)?.toLongOrNull()
        parts[0] to if (base == null || age == null) Index(value, at) else
            Index(value, at, base, at - age * 1000, (parts.getOrNull(5)?.toIntOrNull() ?: 0).coerceIn(-MaxStreak, MaxStreak))
    }.toMap()

    private fun text(entries: Collection<Map.Entry<String, Index>>) = entries.joinToString("\n") {
        val index = it.value
        "${it.key}\t${short(index.value)}\t${index.at}" +
            if (index.since == 0L) "" else "\t${short(index.base)}\t${(index.at - index.since) / 1000}\t${index.streak}"
    }
    private fun short(value: Double) = (value * 1000).toInt() / 1000.0

    private fun save() {
        ForkPrefs.write("$PrefKey.$profile", text(indexes.entries))
        ForkPrefs.write("$MoodKey.$profile", session.joinToString("\n") {
            listOf(it.id.value, it.artist, it.genres.joinToString("$ListMark"), it.vibes.joinToString("$ListMark") { vibe -> vibe.name },
                if (it.liked) "1" else "0", it.at, it.weight).joinToString("\t")
        })
    }

    /** Lo que se guarda en la cuenta: lo que más dice de los gustos, con ventaja para artistas y géneros. */
    private fun strongest(now: Long) = strongestTastes(now) + indexes.entries
        .filter { it.key.startsWith(HabitMark) && it.value.streak != 0 }.sortedByDescending { abs(ln(index(it.key, now))) }.take(MaxSharedHabits)

    private fun strongestTastes(now: Long) = indexes.entries.filterNot { it.key.startsWith(HabitMark) }.sortedByDescending {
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
            indexes = trimmed(indexes + here + newer)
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

    private const val MaxStreak = 4

    /** Gustos y costumbres tienen cada uno su sitio; de las costumbres se quedan antes las que se han repetido. */
    private fun trimmed(all: Map<String, Index>): Map<String, Index> {
        val (habits, tastes) = all.entries.partition { it.key.startsWith(HabitMark) }
        if (tastes.size <= MaxEntries && habits.size <= MaxHabits) return all
        return (tastes.sortedByDescending { it.value.at }.take(MaxEntries) +
            habits.sortedWith(compareByDescending<Map.Entry<String, Index>> { it.value.streak != 0 }.thenByDescending { it.value.at }).take(MaxHabits))
            .associate { it.key to it.value }
    }

    /** Mueve un índice, sin pasar de [daily] al día; si se repite otros días en la misma dirección, el tope crece. */
    private fun moved(old: Index?, current: Double, step: Double, daily: Double, range: ClosedFloatingPointRange<Double>, at: Long): Index {
        val sameDay = old != null && at - old.since < DayMillis
        val base = if (sameDay) old!!.base else current
        val streak = when {
            old == null || old.since == 0L -> 0
            sameDay -> old.streak
            else -> ln(old.value / old.base).let { if (abs(it) < 0.01) 0 else it.sign.toInt() }
                .let { if (it * old.streak < 0) it else (old.streak + it).coerceIn(-MaxStreak, MaxStreak) }
        }
        val lowest = base * exp(-daily * (1 + 0.6 * maxOf(0, -streak)))
        val highest = base * exp(daily * (1 + 0.6 * maxOf(0, streak)))
        return Index((current * exp(step)).coerceIn(lowest, highest).coerceIn(range), at, base, if (sameDay) old!!.since else at, streak)
    }

    /** [strength] = cuánto dice lo oído (0 a 1): el valor de [signal] sin signo. */
    fun record(track: Track, outcome: Outcome, at: Long = now(), strength: Double = 1.0) {
        if (outcome == Outcome.Neutral) return
        load()
        // En logaritmos: subir y luego bajar lo mismo deja el índice como estaba.
        val (song, artist, genre) = when (outcome) {
            Outcome.Skipped -> (if (isLoved(track, at)) strength * 0.4 else strength)
                .let { Triple(-0.288 * it, -0.083 * it, -0.025 * it) }
            // Quitarla una vez puede ser solo que hoy no apetece; muchos días, ya cuenta.
            Outcome.Removed -> Triple(-0.105, -0.02, 0.0)
            else -> Triple(0.182 * strength, 0.049 * strength, 0.02 * strength)
        }
        val next = indexes.toMutableMap()
        fun apply(key: String, step: Double, daily: Double, range: ClosedFloatingPointRange<Double>) {
            next[key] = moved(indexes[key], index(key, at), step, daily, range, at)
        }
        val keys = listOfNotNull(key("t", track.id.value), songKey(track))
        val learned = moved(keys.mapNotNull { indexes[it] }.maxByOrNull { it.at }, songIndex(track, at), song, 0.3, 0.2..2.0, at)
        keys.forEach { next[it] = learned }
        apply(artistOf(track), artist, 0.085, 0.5..1.6)
        if (genre != 0.0) genresOf(track).forEach { apply(it, genre, 0.026, 0.7..1.4) }
        if (outcome != Outcome.Removed) learnHabits(track, next, if (outcome == Outcome.Skipped) -strength else strength, at)
        indexes = trimmed(next)
        session = (session + Heard(track.id, artistOf(track), genresOf(track), vibesOf(track), outcome == Outcome.Finished, at,
            sqrt(strength))).filter { at - it.at < MoodMillis }.takeLast(60)
        save()
    }

    // ---- Costumbres (v83): qué se oye a cada hora, cada día de la semana y en el coche. ----
    private const val HabitMark = "x:"
    private const val MaxHabits = 1500
    private const val MaxSharedHabits = 150
    private const val HourMillis = 60L * 60 * 1000

    /** Horas de diferencia con UTC; la pone Core con la hora del aparato. */
    var utcOffsetHours: () -> Int = { 0 }
    /** Conectado a Android Auto. */
    @Volatile var carScreen = false
    /** Sonando por un Bluetooth que parece de un coche. */
    @Volatile var carSound = false
    /** El móvil nota que va en un vehículo. */
    @Volatile var carTravel = false
    private val inCar get() = carScreen || carSound || carTravel

    private val CarNames = Regex("""(?<![a-z])(car|auto|coche|manos ?libres|hands-?free|uconnect|sync|mbux|seat|cupra|vw|volkswagen|skoda|audi|bmw|""" +
        """mercedes|renault|dacia|peugeot|citro[eë]n|opel|ford|fiat|toyota|lexus|nissan|hyundai|kia|mazda|honda|volvo|tesla|jeep|suzuki|mitsubishi|porsche)(?![a-z])""", RegexOption.IGNORE_CASE)
    fun soundsLikeCar(bluetoothName: String): Boolean = CarNames.containsMatchIn(bluetoothName)

    /** Hora local (0 a 24) y día (0 = lunes). El día empieza a las 5: la noche del viernes llega hasta la madrugada. */
    private class Moment(local: Long) {
        val hour = local.mod(24 * HourMillis) / HourMillis.toDouble()
        val day = ((local - 5 * HourMillis).floorDiv(24 * HourMillis) + 3).mod(7)
        /** Las horas del fin de semana van aparte: los domingos por la mañana no dicen nada de los miércoles. */
        val hours = if (day >= 5) "e" else "h"
    }
    private fun moment(now: Long) = Moment(now + utcOffsetHours() * HourMillis)

    private fun habitKey(place: String, what: String) = "$HabitMark$place|$what"
    private fun traits(track: Track) = genresOf(track) + artistOf(track) + vibesOf(track).map { "v:$it" }

    private fun learnHabits(track: Track, into: MutableMap<String, Index>, signed: Double, at: Long) {
        val moment = moment(at)
        for (place in listOf("${moment.hours}${(moment.hour / 3).toInt()}", "d${moment.day}", if (inCar) "c1" else "c0")) for (what in traits(track)) {
            val key = habitKey(place, what)
            into[key] = moved(indexes[key], index(key, at), 0.05 * signed, 0.12, 0.5..1.8, at)
        }
    }

    /** Cuánto pega [what] aquí comparado con los demás sitios: lo que gusta siempre ya cuenta en los gustos. */
    private fun habit(what: String, moment: Moment, now: Long): Double {
        // Una sola vez no es costumbre: con dos días cuenta la mitad y con tres, entera.
        fun at(place: String) = habitKey(place, what).let { key -> indexes[key]?.let { ln(index(key, now)) * (abs(it.streak) / 2.0).coerceAtMost(1.0) } ?: 0.0 }
        val hours = (0..7).map { at("${moment.hours}$it") }
        val days = (0..6).map { at("d$it") }
        val car = listOf(at("c0"), at("c1"))
        // Entre dos tramos de tres horas se pasa poco a poco.
        val slot = moment.hour / 3 - 0.5
        val before = kotlin.math.floor(slot)
        val hour = hours[before.toInt().mod(8)] * (1 - slot + before) + hours[(before.toInt() + 1).mod(8)] * (slot - before)
        return (hour - hours.average()) + (days[moment.day] - days.average()) + (car[if (inCar) 1 else 0] - car.average())
    }

    /** Punto de partida mientras se aprende: fiesta las noches de jueves a sábado y algo con ritmo en el coche. */
    private fun usual(vibes: Set<Vibe>, moment: Moment): Double {
        val night = if (moment.hour < 5) 1.0 else ((moment.hour - 17) / 4).coerceIn(0.0, 1.0)
        val party = night * when (moment.day) { 3 -> 0.5; 4, 5 -> 1.0; else -> 0.0 }
        var score = 0.0
        if (Vibe.Happy in vibes) score += 0.25 * party
        if (Vibe.Sad in vibes) score -= 0.1 * party
        if (inCar) {
            if (Vibe.Happy in vibes || Vibe.Strong in vibes) score += 0.15
            if (Vibe.Calm in vibes || Vibe.Sad in vibes) score -= 0.1
        }
        return score
    }

    /** Lo que suele apetecer a esta hora, este día y en este sitio (1 = nada en especial). [known] evita repetir cuentas. */
    private fun habits(track: Track, now: Long, known: MutableMap<String, Double> = mutableMapOf()): Double {
        load()
        val moment = moment(now)
        fun of(what: Collection<String>) = what.map { known.getOrPut(it) { habit(it, moment, now) } }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        val vibes = vibesOf(track)
        val total = of(listOf(artistOf(track))) + of(genresOf(track)) + of(vibes.map { "v:$it" }) + usual(vibes, moment)
        return exp(0.6 * tanh(total / 0.6)) // Entre ×0,55 y ×1,8, sin llegar de golpe.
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
            if (has("happy", "alegre", "feliz", "party", "fiesta", "cheer", "upbeat", "reggaeton", "salsa", "disco", "cumbia", "dance", "house", "merengue", "dembow")) add(Vibe.Happy)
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
        return heard.takeLast(if (tired) 4 else 6).filter { !it.liked }.sumOf { it.weight } >= if (tired) 1.5 else 2.05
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
        val heard = session.filter { it.liked && it.weight >= 0.7 && now - it.at < SessionMillis && it.id.value !in avoided }
            .map { it.id }.distinct().takeLast(if (courseChanges == 0) 2 else 1)
        val loved = ForkPlayHistory.ids().filter { it !in avoided && index(key("t", it), now) > 1.1 }
            .sortedByDescending { index(key("t", it), now) }.take(20).shuffled(random).take(3 - heard.size).map(::TrackId)
        return (heard + loved).distinct()
    }

    /** Lo que apetece hoy: parecido a lo que se acaba de oír, y lejos de lo que se acaba de saltar. Se nota al momento. */
    private fun mood(track: Track, now: Long): Double {
        val artist = artistOf(track)
        val genres = genresOf(track)
        val vibes = vibesOf(track)
        var mood = if (track.id.value in avoided) 0.5 else 1.0
        session.filter { now - it.at < MoodMillis }.forEach { heard ->
            val weight = heard.weight * 0.5.pow((now - heard.at).coerceAtLeast(0) / SessionMillis.toDouble())
            if (heard.artist == artist) mood *= if (heard.liked) 1 + 0.08 * weight else 1 - 0.2 * weight
            else if (genres.any { it in heard.genres }) mood *= if (heard.liked) 1 + 0.05 * weight else 1 - 0.06 * weight
            if (vibes.isNotEmpty() && heard.vibes.isNotEmpty() && vibes.any { it in heard.vibes }) mood *= if (heard.liked) 1 + 0.06 * weight else 1 - 0.15 * weight
        }
        return mood.coerceIn(0.2, 1.8)
    }

    /** Índice total de una canción según los gustos (1 = ni fu ni fa). */
    fun taste(track: Track, now: Long = now()): Double = personality(track, now) * mood(track, now) * habits(track, now)

    /** Lo aprendido en muchos días, sin lo de hoy. */
    private fun personality(track: Track, now: Long): Double {
        load()
        var score = songIndex(track, now) * index(artistOf(track), now)
        genresOf(track).map { index(it, now) }.takeIf { it.isNotEmpty() }?.let { score *= it.average() }
        score *= familiar(track.playCount ?: 0) * playedArtist(artistOf(track), track.artistName)
        if (track.favoritedAtIso8601 != null) score *= 1.15
        if (app.naviamp.domain.ForkDislike.isDisliked(track)) score *= 0.3 // Marcadas con el antiguo «No me gusta».
        when (track.userRating) { 5 -> score *= 1.2; 4 -> score *= 1.1; 2 -> score *= 0.7 }
        return score
    }

    /** Seguro contra repetir: recién oída casi no sale, al día 0,4 y a los 3 días 0,8; si se ha oído mucho, descansa más. */
    private fun freshness(id: String, now: Long): Double {
        val rested = (1 - 0.97 * ForkPlayHistory.tiredness(id, now)).coerceAtLeast(0.03)
        return if (suggested[id]?.let { now - it < 24L * 60 * 60 * 1000 } == true) rested * 0.6 else rested
    }

    /** Por mucho que guste, no pasa de 1,9: las favoritas salen más, pero no tapan a las demás. */
    private fun evened(score: Double) = if (score <= 1) score else 1 + 0.9 * (1 - exp(-(score - 1) / 0.9))

    /**
     * [target] canciones de [ranked] (de más a menos parecida). Pesa el parecido, los gustos y si se ha oído
     * hace poco, con azar, sin juntar canciones del mismo artista. Si faltan, completa con las que haya.
     */
    fun choose(ranked: List<Track>, target: Int): List<Track> {
        val pool = ranked.distinctBy { it.id }
        if (target <= 0 || pool.isEmpty()) return emptyList()
        val now = now()
        val size = pool.size.toDouble()
        val known = mutableMapOf<String, Double>()
        val sorted = pool.mapIndexed { position, track ->
            val similar = 1.0 - 0.7 * position / size
            val score = (similar * evened(personality(track, now)) * mood(track, now) * habits(track, now, known) * freshness(track.id.value, now)).coerceAtLeast(1e-6)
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
