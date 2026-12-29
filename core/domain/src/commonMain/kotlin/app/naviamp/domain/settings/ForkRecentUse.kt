package app.naviamp.domain.settings

/**
 * Fork: last-use timestamps (epoch millis) for recent radios ("r:<id>") and playlists ("p:<id>"),
 * so Home can show one "Recent" row ordered by real use.
 */
object ForkRecentUse {
    var stamps: Map<String, Long> = emptyMap()

    fun radioKey(id: String): String = "r:$id"
    fun playlistKey(id: String): String = "p:$id"
}

/** Fork: generic access to the app settings store, wired up when the store is created. */
object ForkPrefs {
    var reader: (String) -> String? = { null }
    var writer: (String, String) -> Unit = { _, _ -> }

    fun read(key: String): String? = runCatching { reader(key) }.getOrNull()
    fun write(key: String, value: String) { runCatching { writer(key, value) } }
    /** v47: ajustes de Nazmo que viajan al exportar/importar ajustes. */
    val ExportedKeys = listOf(
        "mini_opacity", "nav_opacity", "nav_radio", "settings_shortcuts", "high_contrast",
        "headset_multi", "pause_on_disconnect", "resume_on_connect", "review_url",
    )
    var onImported: () -> Unit = {}
    fun exportAll(): Map<String, String> = ExportedKeys.mapNotNull { k -> read(k)?.let { k to it } }.toMap()
    fun importAll(values: Map<String, String>?) {
        if (values.isNullOrEmpty()) return
        values.filterKeys { it in ExportedKeys }.forEach { (k, v) -> write(k, v) }
        runCatching { onImported() }
    }
}

/** Fork: saved radio queues for the "choose where to start" picker, plus the chosen start. */
object ForkRadioSessions {
    var tracks: Map<String, List<SavedTrack>> = emptyMap()
    var pendingStartIndex: Int = 0
    /** Playlist "Radio X" que está sonando (para que crezca sola al acabarse). */
    var activePlaylistId: String? = null
    /** Playlist (o radio) que está sonando ahora, para marcarla en verde en Recientes. */
    val currentPlaylist = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** v54 (Nazmo): cuando Anterior viene de cascos/controles externos, salta siempre a la canción anterior. */
    @kotlin.concurrent.Volatile
    var forceAlwaysPrevious: Boolean = false

    /** Nazmo 65: cambia con cada cola nueva, para que una radio a medio guardar no se reactive después. */
    var queueGeneration: Int = 0
        private set

    /** Nazmo 65: se ha puesto otra cosa; solo sigue habiendo radio si es la playlist de una. */
    fun queueReplaced(playlistId: String?) {
        restore(playlistId?.takeIf { it in ForkCloud.radios }, playlistId)
    }

    /** Nazmo 65: «Deshacer» devuelve la cola anterior y, con ella, su radio. */
    fun restore(radioId: String?, playlistId: String?) {
        queueGeneration++
        activePlaylistId = radioId
        currentPlaylist.value = playlistId
    }

    fun remember(streams: List<RecentRadioStream>) {
        tracks = streams.associate { it.id to it.sessionTracks }
    }
}

/**
 * Fork: radios guardadas como playlists del servidor ("Radio nombre"), para verlas como una lista
 * y tenerlas sincronizadas entre dispositivos. Se guardan como mucho [Max]; las más viejas se borran.
 */
object ForkRadioPlaylists {
    const val Prefix = ""
    const val Max = 7
    private const val Key = "naviamp.fork.radioPlaylists"

    fun playlistName(radioLabel: String): String = Prefix + radioLabel.trim()

    /** Petición de abrir la playlist de una radio recién creada (nombre + contador para repetir). */
    val openRequests = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Int>?>(null)
    private var openCounter = 0
    /** v49: estado del botón de radio del reproductor: 0 nada, 1 creando (circulito), 2 falló (✕). */
    val status = kotlinx.coroutines.flow.MutableStateFlow(0)
    fun requestOpen(playlistName: String) {
        status.value = 0
        openCounter += 1
        openRequests.value = playlistName to openCounter
    }

    /** Aviso de que una radio ha crecido (id de la playlist + contador), para refrescarla en pantalla. */
    val grown = kotlinx.coroutines.flow.MutableStateFlow<Pair<String, Int>?>(null)
    private var grownCounter = 0
    fun notifyGrown(playlistId: String) {
        grownCounter += 1
        grown.value = playlistId to grownCounter
    }

    /** Ids de playlists de radio, de la más reciente a la más vieja. */
    private fun load(): List<String> =
        ForkPrefs.read(Key)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    /** Marca la playlist como la más reciente y devuelve las que sobran (para borrarlas). */
    fun touch(playlistId: String): List<String> {
        val all = listOf(playlistId) + load().filterNot { it == playlistId }
        ForkPrefs.write(Key, all.take(Max).joinToString("\n"))
        return all.drop(Max)
    }
}


/** Fork: "Radio Atrevido" en vez de "Atrevido (feat. X, Y) radio". */
fun forkRadioLabel(title: String): String {
    var clean = title.replace(Regex("""\s*[\(\[][^\)\]]*[\)\]]"""), "")
    clean = clean.split(Regex("""\s+(feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)).first()
    clean = clean.split(" - ").first().trim()
    return "Radio " + clean.ifBlank { title.trim() }
}


/**
 * Fork: datos compartidos entre dispositivos, guardados en el comentario de una playlist privada
 * del servidor ([PlaylistName]). Guarda cuándo se usó cada playlist, qué playlists son radios y
 * cuántas veces se ha escuchado cada radio.
 */
object ForkCloud {
    const val PlaylistName = "Nazmo · datos"
    /** v77: perfil de gustos de la cuenta. */
    const val TasteName = "Nazmo · gustos"
    /** Listas internas: no se enseñan. */
    val InternalNames = setOf(PlaylistName, TasteName)
    /** Lista inteligente con los "me gusta" (corazón), como en Spotify. Siempre arriba. */
    const val LikedName = "Canciones que te gustan"

    /** v37: proveedor activo y accesos para la UI ("Canciones que te gustan de X" en la página de artista). */
    var provider: app.naviamp.domain.provider.MediaProvider? = null
    var playTracks: ((List<app.naviamp.domain.Track>, Boolean) -> Unit)? = null
    var downloadTracks: ((String, List<app.naviamp.domain.Track>) -> Unit)? = null
    /** Tus ❤ del artista abierto; mientras se ve su pantalla, las acciones de canción usan esta lista. */
    var artistLiked: List<app.naviamp.domain.Track> = emptyList()
    var artistLikedOpen: Boolean = false
    const val MaxRadios = 7
    const val FixedRadios = 4
    const val RadioIdleMillis = 14L * 24 * 60 * 60 * 1000

    /** Última vez que se usó cada playlist (id → epoch ms). */
    var lastUsed: Map<String, Long> = emptyMap()
    /** Ids de playlists que son radios. */
    var radios: Set<String> = emptySet()
    /** Veces que se ha escuchado cada radio. */
    var plays: Map<String, Int> = emptyMap()
    /** Radios guardadas en Tu biblioteca (id → cuándo se cambió, guardada sí/no). Las guardadas no se borran nunca. */
    var kept: Map<String, Pair<Long, Boolean>> = emptyMap()
    /** Playlists quitadas de "Recientes" (id → cuándo). Vuelven a salir si se usan después. */
    var hidden: Map<String, Long> = emptyMap()
    /** Hay cambios locales (fijar, guardar, quitar de recientes) pendientes de subir al servidor. */
    var localChanged: Boolean = false

    fun isKept(playlistId: String): Boolean = kept[playlistId]?.second == true

    /** v60: AudioMuse vuelve a crear "Sonic Fingerprint" con otro id cada vez; se reconoce por el nombre. */
    fun isAudioMuseFingerprint(name: String): Boolean =
        "sonicfingerprint" in name.lowercase().filter { it.isLetter() }

    /** Las radios solo salen en Tu biblioteca si las has guardado. */
    fun showInLibrary(playlistId: String): Boolean =
        !isDeleted(playlistId) && (playlistId !in radios || isKept(playlistId))

    fun setKept(playlistId: String, keep: Boolean, now: Long) {
        kept = kept + (playlistId to (now to keep))
        localChanged = true
    }

    fun hideFromRecent(playlistId: String, now: Long) {
        hidden = hidden + (playlistId to now)
        localChanged = true
    }

    /** v31: elementos quitados de una sección de Inicio ("seccion~id" → cuándo). */
    var homeHidden: Map<String, Long> = emptyMap()

    fun hideInSection(sectionId: String, itemId: String, now: Long) {
        homeHidden = homeHidden + ("$sectionId~$itemId" to now)
        localChanged = true
    }

    fun isHiddenInSection(sectionId: String, itemId: String): Boolean = "$sectionId~$itemId" in homeHidden

    fun isHiddenFromRecent(playlistId: String): Boolean {
        val at = hidden[playlistId] ?: return false
        val used = maxOf(lastUsed[playlistId] ?: 0L, ForkRecentUse.stamps[ForkRecentUse.playlistKey(playlistId)] ?: 0L)
        return at >= used
    }
    /** Playlists fijadas arriba en Tu biblioteca (en orden) y cuándo se cambió la lista. */
    private var pinnedLoaded = false
    var pinned: List<String> = emptyList()
        get() { loadPins(); return field }
        private set
    private var pinnedAt: Long = 0L
    private const val PinsKey = "naviamp.fork.pins"

    private fun loadPins() {
        if (pinnedLoaded) return
        pinnedLoaded = true
        val raw = ForkPrefs.read(PinsKey) ?: return
        pinnedAt = raw.substringBefore('|').toLongOrNull() ?: 0L
        pinned = raw.substringAfter('|', "").split(',').filter { it.isNotBlank() }
    }

    private fun savePins() { ForkPrefs.write(PinsKey, "$pinnedAt|" + pinned.joinToString(",")) }

    fun togglePin(playlistId: String, now: Long) {
        loadPins()
        pinned = if (playlistId in pinned) pinned - playlistId else pinned + playlistId
        pinnedAt = now
        savePins()
        localChanged = true
    }

    // v27: orden elegido para ver cada playlist ("name+", "name-", "date+", "date-"), con su hora para
    // quedarse con el más reciente entre dispositivos. No cambia la playlist en el servidor.
    private var sortsLoaded = false
    var sorts: Map<String, Pair<Long, String>> = emptyMap()
        private set
    val sortsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
    private const val SortsKey = "naviamp.fork.sorts"

    private fun loadSorts() {
        if (sortsLoaded) return
        sortsLoaded = true
        val raw = ForkPrefs.read(SortsKey) ?: return
        sorts = sorts + raw.split(';').mapNotNull { entry ->
            val id = entry.substringBefore('=')
            val at = entry.substringAfter('=', "").substringBefore(',').toLongOrNull() ?: return@mapNotNull null
            val mode = entry.substringAfter(',', "")
            if (id.isBlank()) null else id to (at to mode)
        }.filter { (id, v) -> v.first > (sorts[id]?.first ?: 0L) }
    }

    private fun saveSorts() {
        ForkPrefs.write(SortsKey, sorts.entries.joinToString(";") { "${it.key}=${it.value.first},${it.value.second}" })
    }

    fun sortOf(playlistId: String): String {
        loadSorts()
        return sorts[playlistId]?.second.orEmpty()
    }

    fun setSort(playlistId: String, mode: String, now: Long) {
        loadSorts()
        sorts = sorts + (playlistId to (now to mode))
        saveSorts()
        localChanged = true
        sortsVersion.value = sortsVersion.value + 1
    }

    /** Líneas del comentario que esta versión no entiende: se devuelven tal cual al guardar. */
    private var others: List<String> = emptyList()
    private val KnownKinds = setOf("s", "r", "k", "h", "x", "o", "p")

    fun encode(): String = buildString {
        append("nazmo1")
        lastUsed.entries.sortedByDescending { it.value }.take(60).forEach { append("|s:").append(it.key).append('=').append(it.value) }
        radios.forEach { append("|r:").append(it).append('=').append(plays[it] ?: 0) }
        loadPins()
        append("|p:").append(pinnedAt).append('=').append(pinned.joinToString(","))
        kept.forEach { (id, v) -> append("|k:").append(id).append('=').append(v.first).append(',').append(if (v.second) 1 else 0) }
        hidden.forEach { (id, at) -> append("|h:").append(id).append('=').append(at) }
        homeHidden.entries.sortedByDescending { it.value }.take(200).forEach { append("|x:").append(it.key).append('=').append(it.value) }
        loadSorts()
        sorts.forEach { (id, v) -> append("|o:").append(id).append('=').append(v.first).append(',').append(v.second) }
        others.forEach { append('|').append(it) }
    }

    /** Mezcla lo guardado en el servidor con lo local (se queda con lo más reciente / mayor). */
    fun merge(comment: String?) {
        if (comment == null || !comment.startsWith("nazmo1")) {
            others = emptyList() // Otra cuenta sin datos: no arrastrar lo de la anterior.
            return
        }
        others = comment.split('|').drop(1).filter { it.isNotBlank() && it.substringBefore(':', "") !in KnownKinds }
            .let { if (ForkWebDefaults.reviewWorks) ForkReviewAddress.withAddress(it, ForkWebDefaults.reviewUrl) else it }
            .let { if (ForkWebDefaults.aurralWorks) ForkReviewAddress.withAddress(it, ForkWebDefaults.aurralUrl, ForkReviewAddress.AurralLine) else it }
        val used = lastUsed.toMutableMap()
        val radioSet = radios.toMutableSet()
        val playMap = plays.toMutableMap()
        comment.split('|').drop(1).forEach { part ->
            val kind = part.substringBefore(':', "")
            val body = part.substringAfter(':', "")
            val key = body.substringBefore('=')
            val value = body.substringAfter('=', "")
            if (key.isBlank()) return@forEach
            when (kind) {
                "s" -> value.toLongOrNull()?.let { v -> if (v > (used[key] ?: 0L)) used[key] = v }
                "r" -> {
                    radioSet += key
                    value.toIntOrNull()?.let { v -> if (v > (playMap[key] ?: 0)) playMap[key] = v }
                }
                "k" -> {
                    val at = value.substringBefore(',').toLongOrNull() ?: 0L
                    val on = value.substringAfter(',', "0") == "1"
                    if (at > (kept[key]?.first ?: 0L)) kept = kept + (key to (at to on))
                }
                "h" -> value.toLongOrNull()?.let { v -> if (v > (hidden[key] ?: 0L)) hidden = hidden + (key to v) }
                "x" -> value.toLongOrNull()?.let { v -> if (v > (homeHidden[key] ?: 0L)) homeHidden = homeHidden + (key to v) }
                "o" -> {
                    loadSorts()
                    val at = value.substringBefore(',').toLongOrNull() ?: 0L
                    if (at > (sorts[key]?.first ?: 0L)) {
                        sorts = sorts + (key to (at to value.substringAfter(',', "")))
                        saveSorts()
                        sortsVersion.value = sortsVersion.value + 1
                    }
                }
                "p" -> {
                    loadPins()
                    val at = key.toLongOrNull() ?: 0L
                    if (at > pinnedAt) {
                        pinnedAt = at
                        pinned = value.split(',').filter { it.isNotBlank() }
                        savePins()
                    }
                }
            }
        }
        lastUsed = used; radios = radioSet; plays = playMap
        ForkRecentUse.stamps = ForkRecentUse.stamps + used.mapKeys { ForkRecentUse.playlistKey(it.key) }
            .filter { (k, v) -> v > (ForkRecentUse.stamps[k] ?: 0L) }
    }

    fun touch(playlistId: String, now: Long) {
        lastUsed = lastUsed + (playlistId to now)
        if (playlistId in radios) plays = plays + (playlistId to ((plays[playlistId] ?: 0) + 1))
        ForkRecentUse.stamps = ForkRecentUse.stamps + (ForkRecentUse.playlistKey(playlistId) to now)
    }

    fun addRadio(playlistId: String, now: Long) {
        radios = radios + playlistId
        touch(playlistId, now)
    }

    /** Quita del registro las playlists que ya no existen en el servidor. */
    fun retainExisting(existingIds: Set<String>) {
        lastUsed = lastUsed.filterKeys { it in existingIds }
        radios = radios.filter { it in existingIds }.toSet()
        plays = plays.filterKeys { it in existingIds }
        kept = kept.filterKeys { it in existingIds }
        hidden = hidden.filterKeys { it in existingIds }
    }

    /**
     * Radios que sobran: las [FixedRadios] más escuchadas se quedan siempre; el resto se borra si
     * lleva [RadioIdleMillis] sin usarse, y nunca hay más de [MaxRadios].
     */
    fun radiosToDelete(now: Long): List<String> {
        // Las fijas son las más escuchadas que además se han usado en los últimos 60 días.
        val recentEnough = radios.filter { now - (lastUsed[it] ?: 0L) <= 60L * 24 * 60 * 60 * 1000 }
        val byPlays = recentEnough.sortedWith(compareByDescending<String> { plays[it] ?: 0 }.thenByDescending { lastUsed[it] ?: 0L })
        val fixed = byPlays.take(FixedRadios).toSet()
        // Las guardadas en la biblioteca no cuentan ni se borran nunca.
        val others = radios.filterNot { it in fixed || isKept(it) }.sortedByDescending { lastUsed[it] ?: 0L }
        val idle = others.filter { now - (lastUsed[it] ?: 0L) > RadioIdleMillis }
        val overflow = (others - idle.toSet()).drop((MaxRadios - fixed.size).coerceAtLeast(0))
        return idle + overflow
    }

    /** Radios ya borradas del servidor en esta sesión: no deben salir en Recientes ni en la biblioteca. */
    var deleted: Set<String> = emptySet()

    fun isDeleted(playlistId: String): Boolean = playlistId in deleted

    fun forget(playlistIds: Collection<String>) {
        val gone = playlistIds.toSet()
        if (gone.isEmpty()) return
        lastUsed = lastUsed - gone
        radios = radios - gone
        plays = plays - gone
        kept = kept - gone
        hidden = hidden - gone
        deleted = deleted + gone
        // v25: que tampoco queden en Recientes.
        ForkRecentUse.stamps = ForkRecentUse.stamps -
            gone.flatMap { listOf(ForkRecentUse.playlistKey(it), ForkRecentUse.radioKey(it)) }.toSet()
        deletedVersion.value = deletedVersion.value + 1
    }

    /** Cambia cada vez que se borran radios, para refrescar Inicio y la biblioteca. */
    val deletedVersion = kotlinx.coroutines.flow.MutableStateFlow(0)
}
