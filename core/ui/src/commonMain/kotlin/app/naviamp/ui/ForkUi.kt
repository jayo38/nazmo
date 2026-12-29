package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import app.naviamp.domain.settings.ForkPrefs

/** Fork (Navidaz): small shared UI state so Spotify-like touches need no new plumbing. */
object ForkUi {
    var nowPlayingId by mutableStateOf<String?>(null)
    /** v74: color de acento para las ventanas que pinta la app de Android. */
    val accent: androidx.compose.ui.graphics.Color get() = ForkTheme.accentState.value
    var navigate: (SharedRoute) -> Unit = {}
    /** v28: canciones descargadas (por id de canción) y descargas en marcha. */
    var downloaded by mutableStateOf<Map<String, NaviampDownloadedTrackUi>>(emptyMap())
    var downloadJobs by mutableStateOf<List<NaviampDownloadJobUi>>(emptyList())
    var removeDownload: (NaviampDownloadedTrackUi) -> Unit = {}
    /** v29: reproduce una canción descargada (con el resto de descargas detrás). */
    var playDownload: (NaviampDownloadedTrackUi) -> Unit = {}
    /** v29: canciones en cola de descarga (id → 0f) o bajándose ahora (id → -1f). Lo rellena el controlador de descargas. */
    var downloadingTracks by mutableStateOf<Map<String, Float>>(emptyMap())
    fun trackDownloadProgress(trackId: String?): Float? = trackId?.let { downloadingTracks[it] }
    /** Progreso (0..1) de la descarga de algo con este nombre (canción, álbum o playlist), si se está descargando. */
    fun downloadProgressFor(title: String?): Float? {
        if (title.isNullOrBlank()) return null
        val job = downloadJobs.firstOrNull { it.label.equals(title, true) || it.activeTrackTitle.equals(title, true) } ?: return null
        return if (job.label.equals(title, true)) job.progress.coerceIn(0f, 1f) else -1f
    }
    /** v28: Descargas se abrió desde Inicio → Atrás vuelve a Inicio (no a Ajustes). */
    var downloadsFromHome = false
    /** v28: ajustes de descargas abiertos desde Descargas → Atrás vuelve a Descargas. */
    var settingsBackToDownloads = false
    var pendingSettingsCategory by mutableStateOf<NaviampSettingsCategory?>(null)
    /** v39: buscador de Ajustes → nombre de la subpágina que hay que abrir al entrar en la categoría. */
    var settingsJump by mutableStateOf<String?>(null)
    var radioPicker by mutableStateOf<SharedMediaItemUi?>(null)
    var playlistsByTitle: Map<String, SharedMediaItemUi> = emptyMap()
    var refreshPlaylists: () -> Unit = {}
    var allPlaylists: List<SharedMediaItemUi> = emptyList()
    /** Canción mantenida pulsada (id + contador): abre su menú ⋮. */
    var longPress by mutableStateOf<Pair<String, Int>?>(null)
    private var longPressCounter = 0
    private var menuKeyCounter = 0
    /** v28: clave única por fila, para que mantener pulsado abra SOLO el menú de esa fila. */
    fun newMenuKey(): String { menuKeyCounter += 1; return "lp#$menuKeyCounter" }
    /** v31 (Ajustes): nombre de la categoría abierta, subsecciones abiertas y si hay categoría abierta. */
    var settingsCategoryLabel: String = ""
    var settingsSubTitle by mutableStateOf<String?>(null)
    /** v34: explicación de cada ajuste (título → texto), para enseñarla dentro de su pantalla y no fuera. */
    val settingsSubtitles = mutableMapOf<String, String>()

    // v37: tus ❤ de un artista (se piden al servidor y se guardan 60 s para no repetir).
    private var likedCache: List<app.naviamp.domain.Track>? = null
    private var likedCacheMark: kotlin.time.TimeMark? = null
    suspend fun likedOfArtist(artistId: String, name: String): List<app.naviamp.domain.Track> {
        val provider = app.naviamp.domain.settings.ForkCloud.provider ?: return emptyList()
        val fresh = likedCacheMark?.let { it.elapsedNow().inWholeSeconds < 60 } == true
        val all = if (fresh) likedCache.orEmpty() else {
            runCatching { provider.favoriteTracks() }.getOrNull()?.also {
                likedCache = it
                likedCacheMark = kotlin.time.TimeSource.Monotonic.markNow()
            } ?: return emptyList()
        }
        val wanted = name.trim().lowercase()
        return all.filter { track ->
            track.artistId?.value == artistId ||
                track.artistCredits.any { it.id?.value == artistId } ||
                track.artistName.trim().lowercase() == wanted
        }
    }
    fun likedRows(tracks: List<app.naviamp.domain.Track>): List<SharedTrackRowUi> {
        val provider = app.naviamp.domain.settings.ForkCloud.provider
        return tracks.map { track -> track.toSharedTrackRowUi({ id -> id?.let { provider?.coverArtUrl(it) } }) }
    }
    var settingsSubBack by mutableStateOf<(() -> Unit)?>(null)
    var settingsCategoryOpen by mutableStateOf(false)
    /** v48: título de la página abierta desde la lista principal ("Aspecto", "Reproductor"…). */
    var settingsEntryTitle by mutableStateOf<String?>(null)
    /** v48: la subpágina se abrió directa (globo o buscador): Atrás vuelve a la lista principal. */
    var settingsDirect by mutableStateOf(false)
    /** v57: acción para volver directo a portada de Ajustes sin pasar por la lista intermedia. */
    var settingsDirectBack: (() -> Unit)? = null
    /** v48: qué parte de la antigua "Experiencia" se enseña: "Aspecto", "Reproductor" o null (todo). */
    var settingsExperienceMode by mutableStateOf<String?>(null)
    /** v48: desplazamiento de TODO Ajustes (cabecera, accesos y lista) al cambiar de pantalla. */
    val settingsSlide = androidx.compose.animation.core.Animatable(0f)
    /** v42: en Ajustes el minirreproductor se oculta, salvo en la pantalla que ajusta su transparencia (vista previa). */
    var settingsMiniPreview by mutableStateOf(false)
    /** v55: vista previa en vivo de la pantalla de Inicio al editar colores/fondo/fuente en Ajustes. */
    var settingsLiveHomePreview by mutableStateOf(false)
    /** v55: curva estándar suave (Material emphasized decelerate) para transiciones sin destellos. */
    val transitionEasing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
    init {
        // v47: al importar ajustes, se vuelven a leer los de Nazmo.
        app.naviamp.domain.settings.ForkPrefs.onImported = {
            navOpacityState = -1f; miniOpacityState = -1f; navRadioState = null; shortcutsState = null
        }
    }
    /** v47: % de transparencia (0..100) ↔ opacidad, con curva para que la barra sea proporcional a lo que se ve. */
    fun transparencyPct(opacity: Float): Float = (kotlin.math.sqrt((1f - opacity).coerceIn(0f, 1f)) * 100f)
    fun opacityFromPct(pct: Float): Float = 1f - (pct / 100f).let { it * it }
    private var navOpacityState by mutableStateOf(-1f)
    /** v46: opacidad del fondo de la barra de abajo (0.3..1). */
    var navOpacity: Float
        get() {
            if (navOpacityState < 0f) navOpacityState = app.naviamp.domain.settings.ForkPrefs.read("nav_opacity")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
            return navOpacityState
        }
        set(value) {
            navOpacityState = value.coerceIn(0f, 1f)
            app.naviamp.domain.settings.ForkPrefs.write("nav_opacity", navOpacityState.toString())
        }
    private var shortcutsState by mutableStateOf<Boolean?>(null)
    /** v46: accesos Descargas/Biblioteca/Radio arriba en Ajustes (activados por defecto). */
    var settingsShortcuts: Boolean
        get() {
            if (shortcutsState == null) shortcutsState = app.naviamp.domain.settings.ForkPrefs.read("settings_shortcuts") != "0"
            return shortcutsState != false
        }
        set(value) {
            shortcutsState = value
            app.naviamp.domain.settings.ForkPrefs.write("settings_shortcuts", if (value) "1" else "0")
        }
    private var navRadioState by mutableStateOf<Boolean?>(null)
    /** v46: pestaña Radio en la barra de abajo (desactivada por defecto). */
    var navRadio: Boolean
        get() {
            if (navRadioState == null) navRadioState = app.naviamp.domain.settings.ForkPrefs.read("nav_radio") == "1"
            return navRadioState == true
        }
        set(value) {
            navRadioState = value
            app.naviamp.domain.settings.ForkPrefs.write("nav_radio", if (value) "1" else "0")
        }
    private var miniOpacityState by mutableStateOf(-1f)
    /** v42: opacidad del minirreproductor (0.3..1), guardada en ForkPrefs. */
    var miniOpacity: Float
        get() {
            if (miniOpacityState < 0f) miniOpacityState = app.naviamp.domain.settings.ForkPrefs.read("mini_opacity")?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
            return miniOpacityState
        }
        set(value) {
            miniOpacityState = value.coerceIn(0f, 1f)
            app.naviamp.domain.settings.ForkPrefs.write("mini_opacity", miniOpacityState.toString())
        }
    /** v31: fila cuyo menú está abierto (por mantener pulsado o ⋮): se resalta en gris claro. */
    var menuOpenKey by mutableStateOf<String?>(null)
    fun requestLongPressMenu(trackId: String) {
        longPressCounter += 1
        longPress = trackId to longPressCounter
    }
    /** Móvil: ventana inferior con la cola (lo que viene después). */
    var queueSheetOpen by mutableStateOf(false)
    /** Playlists a las que se puede añadir una canción (para "Añadir a playlist" fuera del reproductor). */
    var playlistChoices: List<NaviampPlaylistChoiceUi> = emptyList()
    /** Canción de Inicio que se quiere añadir a una playlist (abre el selector). */
    var homeAddToPlaylist by mutableStateOf<Pair<SharedHomeCollectionItemUi, SharedTrackRowUi>?>(null)
    /** Sin conexión con el servidor: Inicio enseña solo lo descargado. */
    var offline by mutableStateOf(false)
    /** «Sonando en otro dispositivo»: lo que enseña el reproductor suena ahora en otro aparato de la cuenta. */
    var elsewhere by mutableStateOf<String?>(null)
    /** Cambia cuando cambian las playlists o su uso, para redibujar "Recientes". */
    var recentVersion by mutableStateOf(0)
    /** Pantalla ancha (PC/tablet): barra lateral en vez de la de abajo. */
    var wideLayout by mutableStateOf(false)
    /** Pantalla de conexión (aún no conectado): sin barras de navegación. */
    var connectionScreen by mutableStateOf(false)
    var pinsVersion by mutableStateOf(0)
    /** Alto de la burbuja + barra inferior flotantes: las listas añaden este margen al final. */
    var bottomOverlay by mutableStateOf(0.dp)
    /** Playlist recién fijada/desfijada: se ilumina un momento para ver dónde ha ido. */
    var flashId by mutableStateOf<String?>(null)
    /** Botón de cola dentro del reproductor (PC): abre/cierra la cola en el panel izquierdo. */
    var toggleQueue: (() -> Unit)? = null
    /** Acciones sobre playlists (añadir a la cola, descargar, borrar…) desde cualquier pantalla. */
    var mediaAction: (NaviampMediaItemActionRequest) -> Unit = {}
    /** Pila de playlists para que Atrás vuelva a la anterior. */
    val playlistStack = mutableListOf<SharedMediaItemUi>()
    var lastPlaylist: SharedMediaItemUi? = null
    var routeJumped = false
    var queueOpen by mutableStateOf(false)
    /** v27: nombre de la playlist/radio desde la que se puso a sonar + sus canciones (para la barra del reproductor). */
    var playingFrom by mutableStateOf<Pair<String, Set<String>>?>(null)
    /** v27: menú ⋮ abierto ahora mismo (para cerrarlo con cualquier pulsación fuera). */
    var openMenuDismiss: (() -> Unit)? = null

    /** Al tocar fuera de un menú se cierra; si ese toque era el propio ⋮, no debe reabrirlo. */
    private var menuDismissMark: kotlin.time.TimeSource.Monotonic.ValueTimeMark? = null
    fun menuDismissed() { menuDismissMark = kotlin.time.TimeSource.Monotonic.markNow() }
    fun menuJustDismissed(): Boolean =
        // v25: margen más amplio (toques lentos): el mismo toque que cierra no debe volver a abrir.
        menuDismissMark?.elapsedNow()?.let { it.inWholeMilliseconds < 900 } == true

    @OptIn(kotlin.time.ExperimentalTime::class)
    fun togglePin(playlistId: String) {
        app.naviamp.domain.settings.ForkCloud.togglePin(playlistId, kotlin.time.Clock.System.now().toEpochMilliseconds())
        pinsVersion += 1
    }

    /** Icono de "Tu biblioteca" estilo Spotify (tres barras, la última inclinada). */
    val LibraryIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = "ForkLibrary", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(
                stroke = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
            ) {
                moveTo(5f, 4f); lineTo(5f, 20f)
                moveTo(10f, 4f); lineTo(10f, 20f)
                moveTo(14.5f, 4.8f); lineTo(19.5f, 19.5f)
            }
        }.build()
    }

    /** Iconos de la barra inferior estilo Spotify: el de la pestaña activa, relleno o más grueso. */
    private fun forkIcon(name: String, block: androidx.compose.ui.graphics.vector.ImageVector.Builder.() -> Unit) =
        androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
        ).apply(block).build()

    private val forkInk = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black)

    private fun androidx.compose.ui.graphics.vector.ImageVector.Builder.forkStroke(
        width: Float,
        pathBuilder: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ) = path(
        stroke = forkInk, strokeLineWidth = width,
        strokeLineCap = androidx.compose.ui.graphics.StrokeCap.Round,
        strokeLineJoin = androidx.compose.ui.graphics.StrokeJoin.Round,
        pathBuilder = pathBuilder,
    )

    val HomeOutline by lazy { forkIcon("ForkHome") {
        forkStroke(2f) { moveTo(3.5f, 10.5f); lineTo(12f, 3.5f); lineTo(20.5f, 10.5f); lineTo(20.5f, 20.5f)
            lineTo(14.5f, 20.5f); lineTo(14.5f, 14.5f); lineTo(9.5f, 14.5f); lineTo(9.5f, 20.5f); lineTo(3.5f, 20.5f); close() }
    } }
    val HomeFilled by lazy { forkIcon("ForkHomeFilled") {
        path(fill = forkInk, pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd) {
            moveTo(12f, 2.2f); lineTo(21.8f, 10.2f); lineTo(21.8f, 21.8f); lineTo(2.2f, 21.8f); lineTo(2.2f, 10.2f); close()
            moveTo(9.8f, 15f); lineTo(14.2f, 15f); lineTo(14.2f, 21.8f); lineTo(9.8f, 21.8f); close()
        }
    } }
    val SearchOutline by lazy { forkIcon("ForkSearch") {
        forkStroke(2f) { moveTo(17f, 10.5f); arcTo(6.5f, 6.5f, 0f, true, true, 4f, 10.5f); arcTo(6.5f, 6.5f, 0f, true, true, 17f, 10.5f); close()
            moveTo(15.4f, 15.4f); lineTo(20.5f, 20.5f) }
    } }
    val SearchBold by lazy { forkIcon("ForkSearchBold") {
        forkStroke(3f) { moveTo(17f, 10.5f); arcTo(6.5f, 6.5f, 0f, true, true, 4f, 10.5f); arcTo(6.5f, 6.5f, 0f, true, true, 17f, 10.5f); close()
            moveTo(15.4f, 15.4f); lineTo(20.5f, 20.5f) }
    } }
    val LibraryBold by lazy { forkIcon("ForkLibraryBold") {
        forkStroke(3f) { moveTo(5f, 4f); lineTo(5f, 20f); moveTo(10f, 4f); lineTo(10f, 20f); moveTo(14.5f, 4.8f); lineTo(19.5f, 19.5f) }
    } }
    val SettingsOutline by lazy { forkIcon("ForkSettings") {
        forkStroke(1.8f) { moveTo(22.07f, 10.40f); lineTo(22.07f, 13.60f); lineTo(19.58f, 13.82f); lineTo(18.65f, 16.08f); lineTo(20.25f, 18.00f); lineTo(18.00f, 20.25f); lineTo(16.08f, 18.65f); lineTo(13.82f, 19.58f); lineTo(13.60f, 22.07f); lineTo(10.40f, 22.07f); lineTo(10.18f, 19.58f); lineTo(7.92f, 18.65f); lineTo(6.00f, 20.25f); lineTo(3.75f, 18.00f); lineTo(5.35f, 16.08f); lineTo(4.42f, 13.82f); lineTo(1.93f, 13.60f); lineTo(1.93f, 10.40f); lineTo(4.42f, 10.18f); lineTo(5.35f, 7.92f); lineTo(3.75f, 6.00f); lineTo(6.00f, 3.75f); lineTo(7.92f, 5.35f); lineTo(10.18f, 4.42f); lineTo(10.40f, 1.93f); lineTo(13.60f, 1.93f); lineTo(13.82f, 4.42f); lineTo(16.08f, 5.35f); lineTo(18.00f, 3.75f); lineTo(20.25f, 6.00f); lineTo(18.65f, 7.92f); lineTo(19.58f, 10.18f); close() }
        forkStroke(1.8f) { moveTo(15.2f, 12f); arcTo(3.2f, 3.2f, 0f, true, true, 8.8f, 12f); arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 12f); close() }
    } }
    val SettingsFilled by lazy { forkIcon("ForkSettingsFilled") {
        path(fill = forkInk, pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd) {
            moveTo(22.07f, 10.40f); lineTo(22.07f, 13.60f); lineTo(19.58f, 13.82f); lineTo(18.65f, 16.08f); lineTo(20.25f, 18.00f); lineTo(18.00f, 20.25f); lineTo(16.08f, 18.65f); lineTo(13.82f, 19.58f); lineTo(13.60f, 22.07f); lineTo(10.40f, 22.07f); lineTo(10.18f, 19.58f); lineTo(7.92f, 18.65f); lineTo(6.00f, 20.25f); lineTo(3.75f, 18.00f); lineTo(5.35f, 16.08f); lineTo(4.42f, 13.82f); lineTo(1.93f, 13.60f); lineTo(1.93f, 10.40f); lineTo(4.42f, 10.18f); lineTo(5.35f, 7.92f); lineTo(3.75f, 6.00f); lineTo(6.00f, 3.75f); lineTo(7.92f, 5.35f); lineTo(10.18f, 4.42f); lineTo(10.40f, 1.93f); lineTo(13.60f, 1.93f); lineTo(13.82f, 4.42f); lineTo(16.08f, 5.35f); lineTo(18.00f, 3.75f); lineTo(20.25f, 6.00f); lineTo(18.65f, 7.92f); lineTo(19.58f, 10.18f); close()
            moveTo(15.2f, 12f); arcTo(3.2f, 3.2f, 0f, true, true, 8.8f, 12f); arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 12f); close()
        }
    } }

    /** Icono de cada pestaña de la barra inferior (null = el de siempre). */
    fun navIcon(route: SharedRoute, active: Boolean): androidx.compose.ui.graphics.vector.ImageVector? = when (route) {
        SharedRoute.Home -> if (active) HomeFilled else HomeOutline
        SharedRoute.Search -> if (active) SearchBold else SearchOutline
        SharedRoute.Playlists -> if (active) LibraryBold else LibraryIcon
        SharedRoute.Settings -> if (active) SettingsFilled else SettingsOutline
        else -> null
    }

    /** Chincheta para las playlists fijadas. */
    val PinIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
        androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = "ForkPin", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            path(fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black)) {
                moveTo(16f, 3f); lineTo(8f, 3f); lineTo(8f, 5f); lineTo(9f, 5f); lineTo(9f, 10f)
                lineTo(6f, 13f); lineTo(6f, 15f); lineTo(11f, 15f); lineTo(11f, 21f); lineTo(12f, 22f)
                lineTo(13f, 21f); lineTo(13f, 15f); lineTo(18f, 15f); lineTo(18f, 13f); lineTo(15f, 10f)
                lineTo(15f, 5f); lineTo(16f, 5f); close()
            }
        }.build()
    }

    /** Ids de playlists ordenados por último uso (de este y otros dispositivos). */
    fun recentIds(fallback: List<String>): List<String> {
        val stamps = app.naviamp.domain.settings.ForkRecentUse.stamps
        val byStamp = allPlaylists
            .mapNotNull { pl -> stamps[app.naviamp.domain.settings.ForkRecentUse.playlistKey(pl.id)]?.let { pl.id to it } }
            .sortedByDescending { it.second }
            .map { it.first }
        return (byStamp + fallback).distinct()
    }
    var coverUrl: (String) -> String? = { null }
}

/** Fork: recent searches, persisted in the app settings store. */
object ForkRecentSearches {
    private const val Key = "naviamp.fork.recentSearches"
    private const val Max = 10

    fun load(): List<String> =
        ForkPrefs.read(Key)?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    fun add(query: String): List<String> {
        val clean = query.trim()
        if (clean.length < 2) return load()
        val updated = (listOf(clean) + load().filterNot { it.equals(clean, ignoreCase = true) }).take(Max)
        ForkPrefs.write(Key, updated.joinToString("\n"))
        return updated
    }

    fun clear(): List<String> {
        ForkPrefs.write(Key, "")
        return emptyList()
    }
}

/** Fork: small translucent pill notice (Spotify-like toast). Tap to dismiss. */
@androidx.compose.runtime.Composable
internal fun ForkToast(
    text: String,
    onDismiss: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    androidx.compose.foundation.layout.Box(
        modifier = androidx.compose.ui.Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.material3.Text(
            text = text,
            color = androidx.compose.ui.graphics.Color.White,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = modifier
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF2A2A2A).copy(alpha = 0.82f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Fork: Spotify-like sheet to choose which song of a saved radio to start from. */
@androidx.compose.runtime.Composable
internal fun ForkRadioPickerDialog(colors: NaviampColors, onStart: (SharedMediaItemUi) -> Unit) {
    val radio = ForkUi.radioPicker ?: return
    val tracks = app.naviamp.domain.settings.ForkRadioSessions.tracks[radio.id].orEmpty()
    fun start(index: Int) {
        app.naviamp.domain.settings.ForkRadioSessions.pendingStartIndex = index
        ForkUi.radioPicker = null
        onStart(radio)
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = { ForkUi.radioPicker = null },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f)
                .clip(RoundedCornerShape(12.dp))
                .background(colors.background)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                NaviampCoverArt(radio.coverArtUrl, colors, 56.dp, 6.dp, mediaKind = SharedMediaItemKind.RadioStation)
                androidx.compose.material3.Text(
                    radio.title,
                    color = colors.primaryText,
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = androidx.compose.ui.Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                androidx.compose.material3.Text(
                    "▶",
                    color = colors.onAccent,
                    fontSize = 18.sp,
                    modifier = androidx.compose.ui.Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.accent)
                        .clickable { start(0) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            androidx.compose.foundation.lazy.LazyColumn(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                items(tracks.size) { index ->
                    val track = tracks[index]
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = androidx.compose.ui.Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (track.id == ForkUi.nowPlayingId) androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f)
                                else androidx.compose.ui.graphics.Color.Transparent,
                            )
                            .clickable { start(index) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    ) {
                        NaviampCoverArt(
                            (track.coverArtId ?: track.albumId)?.let { ForkUi.coverUrl(it) },
                            colors, 44.dp, 4.dp, mediaKind = SharedMediaItemKind.Track,
                        )
                        androidx.compose.foundation.layout.Column(modifier = androidx.compose.ui.Modifier.weight(1f)) {
                            androidx.compose.material3.Text(
                                track.title,
                                color = if (track.id == ForkUi.nowPlayingId) colors.accent else colors.primaryText,
                                fontSize = 14.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            androidx.compose.material3.Text(
                                track.artistName,
                                color = colors.secondaryText,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}


/** Fork: barra lateral (PC/tablet) con Inicio, Buscar, Tu biblioteca y Ajustes abajo del todo. */
@androidx.compose.runtime.Composable
internal fun ForkNavigationRail(
    colors: NaviampColors,
    selectedRoute: SharedRoute,
    /** Hueco para el mini reproductor, que si no tapa «Ajustes». */
    bottomSpace: androidx.compose.ui.unit.Dp = 0.dp,
    onRouteSelected: (SharedRoute) -> Unit,
) {
    @androidx.compose.runtime.Composable
    fun item(route: SharedRoute) {
        val selected = route == selectedRoute
        androidx.compose.foundation.layout.Column(
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) colors.controlSurface else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onRouteSelected(route) }
                .padding(vertical = 12.dp),
        ) {
            androidx.compose.material3.Icon(
                ForkUi.navIcon(route, selected) ?: route.icon,
                contentDescription = null,
                tint = if (selected) colors.accent else colors.secondaryText,
                modifier = androidx.compose.ui.Modifier.size(30.dp),
            )
            androidx.compose.material3.Text(
                if (route == SharedRoute.Playlists) "Biblioteca" else org.jetbrains.compose.resources.stringResource(route.label),
                color = if (selected) colors.primaryText else colors.secondaryText,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
    androidx.compose.foundation.layout.Column(
        modifier = androidx.compose.ui.Modifier
            .width(92.dp)
            .fillMaxHeight()
            .padding(bottom = bottomSpace)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(SharedRoute.Home)
        item(SharedRoute.Search)
        item(SharedRoute.Playlists)
        androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.weight(1f))
        item(SharedRoute.Settings)
    }
}

/** Fork: botón verde de la cola, dentro del reproductor. */
@androidx.compose.runtime.Composable
internal fun ForkQueueButton(
    colors: NaviampColors,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
) {
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) colors.primaryText else colors.accent)
            .clickable(onClick = onClick),
    ) {
        androidx.compose.material3.Icon(
            NaviampIcons.Queue,
            contentDescription = null,
            tint = colors.onAccent,
            modifier = androidx.compose.ui.Modifier.size(24.dp),
        )
    }
}


/** Fork: portada de "Canciones que te gustan" (degradado y corazón, como en Spotify). */
@androidx.compose.runtime.Composable
internal fun ForkLikedArt(size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.layout.Box(
        contentAlignment = androidx.compose.ui.Alignment.Center,
        modifier = androidx.compose.ui.Modifier
            .size(size)
            .clip(RoundedCornerShape(4.dp))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(androidx.compose.ui.graphics.Color(0xFF4A1FD6), androidx.compose.ui.graphics.Color(0xFF8FD3C3)),
                ),
            ),
    ) {
        androidx.compose.material3.Icon(
            NaviampTransportIcons.HeartFilled,
            contentDescription = null,
            tint = androidx.compose.ui.graphics.Color.White,
            modifier = androidx.compose.ui.Modifier.size(size * 0.42f),
        )
    }
}


/** v31: resalta en blanco translúcido la fila/tarjeta seleccionada (menú abierto o pulsada). */
internal fun androidx.compose.ui.Modifier.forkMenuHighlight(key: String?, extra: Boolean = false): androidx.compose.ui.Modifier =
    if (extra || (key != null && ForkUi.menuOpenKey == key)) {
        this.then(
            androidx.compose.ui.Modifier
                .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.18f)),
        )
    } else this

/** v33: pulsación suave (sin ripple): fondo blanquecino redondeado mientras se pulsa. */
internal fun androidx.compose.ui.Modifier.forkSoftClick(enabled: Boolean = true, onClick: () -> Unit): androidx.compose.ui.Modifier =
    this.composed {
        val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val pressed by source.collectIsPressedAsState()
        val alpha by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.12f else 0f)
        androidx.compose.ui.Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = alpha))
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
    }

/** Fork: clic derecho (ratón) para abrir menús en el PC. */
internal fun androidx.compose.ui.Modifier.forkSecondaryClick(onSecondary: () -> Unit): androidx.compose.ui.Modifier =
    this.then(
        androidx.compose.ui.Modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press && event.buttons.isSecondaryPressed) {
                        event.changes.forEach { it.consume() }
                        onSecondary()
                    }
                }
            }
        },
    )

/** Fork: «Guardar en / Quitar de Tu biblioteca» de una lista semanal; null si no lo es. */
internal fun forkWeeklyKeepItem(playlistId: String, title: String): NaviampRowMenuItem? {
    if (!app.naviamp.domain.settings.ForkHomeMixes.isHomeMix(title)) return null
    ForkUi.pinsVersion
    val cloud = app.naviamp.domain.settings.ForkCloud
    val kept = cloud.isKept(playlistId)
    return NaviampRowMenuItem(if (kept) "Quitar de Tu biblioteca" else "Guardar en Tu biblioteca", ForkUi.LibraryIcon, {
        @OptIn(kotlin.time.ExperimentalTime::class)
        cloud.setKept(playlistId, !kept, kotlin.time.Clock.System.now().toEpochMilliseconds())
        ForkUi.pinsVersion += 1
        ForkUi.refreshPlaylists()
    })
}

/**
 * Fork: menú de una playlist (Recientes o biblioteca). Las opciones que no borran nada van arriba;
 * "Eliminar playlist" va al final, separada y con confirmación.
 */
@androidx.compose.runtime.Composable
internal fun ForkPlaylistContextMenu(
    playlist: SharedMediaItemUi,
    colors: NaviampColors,
    expanded: Boolean,
    recent: Boolean,
    onDismiss: () -> Unit,
) {
    var confirmDelete by androidx.compose.runtime.remember { mutableStateOf(false) }
    var confirmRemoveRadio by androidx.compose.runtime.remember { mutableStateOf(false) }
    val cloud = app.naviamp.domain.settings.ForkCloud
    ForkUi.pinsVersion
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun now() = kotlin.time.Clock.System.now().toEpochMilliseconds()
    fun detail(command: NaviampPlaylistDetailCommand) =
        ForkUi.mediaAction(playlist.playlistActionRequest(NaviampPlaylistMediaCommand.Detail(command)))
    val isRadio = playlist.id in cloud.radios
    NaviampDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        // v31: "Quitar de esta sección". En una radio también la borra (con confirmación).
        if (recent) NaviampDropdownMenuItem("Quitar de esta sección", NaviampIcons.Close, onClick = {
            onDismiss()
            if (isRadio) confirmRemoveRadio = true
            else {
                cloud.hideFromRecent(playlist.id, now())
                ForkUi.recentVersion += 1
                ForkUi.refreshPlaylists()
            }
        })
        NaviampDropdownMenuItem("Añadir a la cola", NaviampIcons.Queue, onClick = {
            onDismiss(); detail(NaviampPlaylistDetailCommand.AddToQueue)
        })
        val forkWeekly = app.naviamp.domain.settings.ForkHomeMixes.isHomeMix(playlist.title)
        if (isRadio || forkWeekly) {
            val kept = cloud.isKept(playlist.id)
            NaviampDropdownMenuItem(if (kept) "Quitar de Tu biblioteca" else "Guardar en Tu biblioteca", ForkUi.LibraryIcon, onClick = {
                onDismiss()
                cloud.setKept(playlist.id, !kept, now())
                ForkUi.pinsVersion += 1
                ForkUi.refreshPlaylists()
            })
        }
        if (if (forkWeekly) cloud.isKept(playlist.id) else cloud.showInLibrary(playlist.id)) {
            val pinned = playlist.id in cloud.pinned
            NaviampDropdownMenuItem(if (pinned) "Quitar de fijadas" else "Fijar en Tu biblioteca", ForkUi.PinIcon, onClick = {
                onDismiss(); ForkUi.togglePin(playlist.id); ForkUi.refreshPlaylists()
            })
        }
        NaviampDropdownMenuItem("Descargar", NaviampIcons.Downloads, onClick = {
            onDismiss(); detail(NaviampPlaylistDetailCommand.Download(null))
        })
        // v31: desde Inicio no se borra nada (las playlists se borran en Tu biblioteca).
        if (!recent && !forkWeekly && playlist.title != app.naviamp.domain.settings.ForkCloud.LikedName) {
            androidx.compose.material3.HorizontalDivider(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f))
            NaviampDropdownMenuItem("Eliminar playlist…", NaviampIcons.Trash, onClick = {
                onDismiss(); confirmDelete = true
            })
        }
    }
    if (confirmDelete) {
        ConfirmActionDialog(
            title = "¿Eliminar \"${playlist.title}\"?",
            message = "Se borra la playlist del servidor para siempre.",
            confirmLabel = "Eliminar",
            colors = colors,
            onDismissRequest = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                detail(NaviampPlaylistDetailCommand.Delete)
            },
        )
    }
    if (confirmRemoveRadio) {
        ConfirmActionDialog(
            title = "¿Quitar \"${playlist.title}\"?",
            message = "Es una radio: al quitarla de aquí también se borra su playlist.",
            confirmLabel = "Quitar y borrar",
            colors = colors,
            onDismissRequest = { confirmRemoveRadio = false },
            onConfirm = {
                confirmRemoveRadio = false
                cloud.hideFromRecent(playlist.id, now())
                ForkUi.recentVersion += 1
                detail(NaviampPlaylistDetailCommand.Delete)
            },
        )
    }
}

/**
 * v46 (Nazmo): indicación de pulsación de TODA la app. Nada de ripple ni flash: una gota grisácea suave que aparece
 * donde tocas, crece un poco y se desvanece enseguida.
 */
internal object ForkSoftIndication : androidx.compose.foundation.IndicationNodeFactory {
    override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
        ForkSoftIndicationNode(interactionSource)
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = 4646
}

private class ForkSoftIndicationNode(
    private val source: androidx.compose.foundation.interaction.InteractionSource,
) : androidx.compose.ui.Modifier.Node(), androidx.compose.ui.node.DrawModifierNode {
    private val alpha = androidx.compose.animation.core.Animatable(0f)
    private val grow = androidx.compose.animation.core.Animatable(0.6f)
    private var center: androidx.compose.ui.geometry.Offset? = null

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is androidx.compose.foundation.interaction.PressInteraction.Press -> {
                        center = interaction.pressPosition
                        launch { grow.snapTo(0.25f); grow.animateTo(1f, androidx.compose.animation.core.tween(320)) }
                        launch { alpha.animateTo(0.16f, androidx.compose.animation.core.tween(60)) }
                    }
                    is androidx.compose.foundation.interaction.PressInteraction.Release,
                    is androidx.compose.foundation.interaction.PressInteraction.Cancel -> {
                        launch { grow.animateTo(1f, androidx.compose.animation.core.tween(120)); alpha.animateTo(0f, androidx.compose.animation.core.tween(280)) }
                    }
                }
            }
        }
    }

    override fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.draw() {
        drawContent()
        val a = alpha.value
        if (a <= 0f) return
        val c = center ?: androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        // v51: gota como la de un móvil normal: crece desde el dedo hasta cubrir el botón/fila, recortada a su borde.
        val full = kotlin.math.hypot(size.width, size.height)
        val radius = minOf(30.dp.toPx(), maxOf(20.dp.toPx(), full)) * grow.value
        clipRect { drawCircle(androidx.compose.ui.graphics.Color(0xFFBDBDBD).copy(alpha = a), radius = radius, center = c) }
    }
}

/** v51 (Nazmo): sin ripple ni destellos en todo lo que haya dentro; solo la gota suave. Usar tras cada MaterialTheme. */
@androidx.compose.runtime.Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
fun ForkNoRipple(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.LocalIndication provides ForkSoftIndication,
        androidx.compose.material3.LocalRippleConfiguration provides null,
        content = content,
    )
}
