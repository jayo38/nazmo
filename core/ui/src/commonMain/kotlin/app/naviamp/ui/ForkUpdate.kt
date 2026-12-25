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

    suspend fun check(manual: Boolean) {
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
                dialogOpen = true
            } else if (manual) {
                status = "Ya tienes la última versión ($currentVersion)"
            }
        }.onFailure {
            if (manual) status = "No se pudo comprobar. Revisa la conexión a internet."
        }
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
                status = error?.let { "No se pudo descargar: $it" } ?: "Descargada. Pulsa Instalar en la ventana de Android."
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
