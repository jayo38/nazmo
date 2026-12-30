package app.naviamp.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.naviamp.domain.network.KtorSharedHttpClient
import app.naviamp.domain.settings.ApplicationUpdateChannel

/**
 * Fork (Nazmo): actualizaciones desde GitHub (jayo38/nazmo).
 * - Al abrir la app se comprueba y, si hay versión nueva, sale el aviso "¿Actualizar?".
 * - En Acerca de hay "Comprobar actualizaciones".
 * - "Actualizar" descarga el APK y abre el instalador de Android (en el PC, el instalador .exe).
 */
object ForkUpdate {
    /** Versión nueva encontrada (o null). La comparten el aviso y Acerca de. */
    var available by mutableStateOf<NaviampAvailableUpdate?>(null)
    /** Mostrar el aviso emergente. */
    var dialogOpen by mutableStateOf(false)
    /** Texto de estado: "Buscando…", "Descargando… 40 %", "Ya tienes la última versión"… */
    var status by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    /** v42: progreso de la descarga (0..100, -1 = sin saber cuánto, null = no descargando) para la barra del aviso. */
    var progress by mutableStateOf<Int?>(null)

    /**
     * Lo pone la app de Android: descarga el APK de [url] y abre el instalador.
     * [onProgress] recibe 0..100 (o -1 si no se sabe); [onDone] recibe null si fue bien o el error.
     */
    /** v33: etiqueta de la versión instalada (para borrar su APK ya descargado). */
    val installedTag: String get() = ForkBuild.Tag
    var androidInstaller: ((url: String, onProgress: (Int) -> Unit, onDone: (String?) -> Unit) -> Unit)? = null
    /** v54.1 (Nazmo): instalador en PC Windows (descarga con barra de progreso y actualiza encima). */
    var desktopInstaller: ((msiUrl: String?, portableUrl: String?, onProgress: (Int) -> Unit, onDone: (String?) -> Unit) -> Unit)? = null

    val currentVersion: String get() = ForkBuild.versionOr("0")

    /** v78: [direct] = se ha pulsado «Comprobar»: si hay versión nueva se instala ya, sin más preguntas. */
    suspend fun check(manual: Boolean, direct: Boolean = false) {
        // En la web la versión nueva llega sola al actualizar el contenedor.
        if (busy || app.naviamp.domain.settings.ForkWebDefaults.fixedServer) return
        busy = true
        if (manual) status = "Buscando actualizaciones…"
        val update = runCatching {
            checkForNaviampUpdate(currentVersion, ApplicationUpdateChannel.Beta, client)
        }
        busy = false
        update.onSuccess { found ->
            available = found
            if (found != null) {
                status = null
                dialogOpen = manual || !startAuto(found)
                if (direct && androidDirect?.invoke() == true) install(found, isDesktop = false) {}
            } else if (manual) {
                status = "Ya tienes la última versión ($currentVersion)"
            }
        }.onFailure {
            if (manual) status = "No se pudo comprobar. Revisa la conexión a internet."
        }
    }

    /** v78: ajuste «Actualizar sola» ("0" = apagado). */
    const val AutoKey = "auto_update"
    /** Descargar la versión nueva también con datos móviles; encendido de fábrica. */
    const val MeteredKey = "auto_update_metered"
    /** Lo pone la app de Android. Descarga sin molestar y la instala al dejar de usar la app; false si no puede. */
    var androidAuto: ((url: String, onProgress: (Int) -> Unit, onDone: (String?) -> Unit) -> Boolean)? = null

    /** Lo pone la app de Android: puede instalar sin preguntar y no está sonando nada. */
    var androidDirect: (() -> Boolean)? = null

    private fun startAuto(update: NaviampAvailableUpdate): Boolean {
        val apk = update.apkUrl ?: return false
        val started = androidAuto?.invoke(apk, { pct ->
            if (pct in 0..100) status = "Descargando la versión nueva… $pct %"
        }) { error ->
            busy = false
            status = if (error == null) "Descargada. Se instalará sola cuando no uses Nazmo." else null
        } == true
        if (started) busy = true
        return started
    }

    /** Descarga e instala. Devuelve false si esta plataforma no sabe instalar (abre el enlace). */
    fun install(update: NaviampAvailableUpdate, isDesktop: Boolean, openUri: (String) -> Unit) {
        val installer = androidInstaller
        val apk = update.apkUrl
        if (!isDesktop && installer != null && apk != null) {
            // v42: el aviso sigue abierto con una barra de progreso (se puede ocultar; la descarga sigue).
            busy = true
            progress = -1
            status = "Descargando la versión nueva…"
            installer(apk, { pct ->
                progress = if (pct in 0..100) pct else -1
                status = if (pct in 0..100) "Descargando la versión nueva… $pct %" else "Descargando la versión nueva…"
            }) { error ->
                busy = false
                progress = null
                if (error == null) dialogOpen = false
                status = error?.let { "No se pudo descargar: $it" } ?: "Descargada. Si Android pregunta, pulsa Instalar."
            }
            return
        }
        if (isDesktop) {
            val dInstaller = desktopInstaller
            if (dInstaller != null && (update.windowsUrl != null || update.windowsPortableUrl != null)) {
                busy = true
                progress = -1
                status = "Descargando la versión nueva…"
                dInstaller(update.windowsUrl, update.windowsPortableUrl, { pct ->
                    progress = if (pct in 0..100) pct else -1
                    status = if (pct in 0..100) "Descargando la versión nueva… $pct %" else "Descargando la versión nueva…"
                }) { error ->
                    busy = false
                    progress = null
                    if (error == null) dialogOpen = false
                    status = error?.let { "No se pudo descargar: $it" } ?: "Actualizando Nazmo…"
                }
                return
            }
            dialogOpen = false
            openUri(update.windowsUrl ?: update.windowsPortableUrl ?: update.releaseUrl)
            return
        }
        dialogOpen = false
        openUri(apk ?: update.releaseUrl)
    }

    private val client by lazy { KtorSharedHttpClient() }
}
