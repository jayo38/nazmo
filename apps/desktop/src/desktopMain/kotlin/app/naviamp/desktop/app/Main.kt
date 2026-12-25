package app.naviamp.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.naviamp.desktop.platform.DesktopWindowGeometry
import app.naviamp.desktop.platform.DesktopWindowGeometryStore
import app.naviamp.desktop.platform.MinDesktopWindowHeightDp
import app.naviamp.desktop.platform.MinDesktopWindowWidthDp
import app.naviamp.desktop.platform.availableDesktopScreenBounds
import app.naviamp.desktop.platform.configureDesktopHostAppearance
import app.naviamp.desktop.platform.configureDesktopApplicationIcon
import app.naviamp.desktop.platform.configureDesktopWindowAppearance
import app.naviamp.desktop.platform.configureDesktopWindowIcon
import app.naviamp.ui.NaviampWindowController
import app.naviamp.ui.NaviampWindowSnapshot
import app.naviamp.ui.naviampAppIconPainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

fun main() {
    // Native boundary: main() is the JVM process entry; install the log and fatal hook before anything else.
    app.naviamp.domain.diagnostics.NaviampLog.install(
        store = app.naviamp.app.diagnostics.JvmNaviampLogFileStore(
            app.naviamp.desktop.settings.defaultDesktopDeviceIdentityPath().parent.resolve("logs").toFile(),
        ),
        scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
        platform = app.naviamp.domain.diagnostics.NaviampReportContext(
            appVersion = app.naviamp.domain.network.NaviampAppVersion,
            appBuild = app.naviamp.domain.network.NaviampAppBuildNumber,
            os = "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
            abi = System.getProperty("os.arch"),
        ),
    )
    app.naviamp.app.diagnostics.installNaviampJvmFatalHook { ProcessHandle.current().pid().toInt() }
    installDesktopCleanQuitHandler()
    // Fork: nombre propio para la sesión compartida entre aparatos.
    val idFile = app.naviamp.desktop.settings.defaultDesktopDeviceIdentityPath().parent.resolve("nazmo-aparato").toFile()
    app.naviamp.domain.provider.ForkDevice.start("PC", runCatching { idFile.readText() }.getOrNull()) { id ->
        runCatching { idFile.parentFile.mkdirs(); idFile.writeText(id) }
    }
    armDesktopCrashTestIfPresent()
    app.naviamp.ui.configureNaviampDesktopRasterLayers()
    configureDesktopHostAppearance()
    configureDesktopApplicationIcon()
    // exitProcessOnExit = false: Compose returns here instead of calling exitProcess(0) itself, so the
    // clean exit is recorded first; the process then exits exactly as Compose would have.
    application(exitProcessOnExit = false) {
        val scope = rememberCoroutineScope()
        val lifecycle = remember(scope) { app.naviamp.presentation.NaviampCoreLifecycleController(scope) }
        val composition = remember { DesktopComposition.create(scope) }
        val windowGeometryStore = remember { DesktopWindowGeometryStore() }
        val initialWindowGeometry = remember {
            windowGeometryStore.load().normalized(availableDesktopScreenBounds())
        }
        val windowState = rememberWindowState(
            size = DpSize(initialWindowGeometry.widthDp.dp, initialWindowGeometry.heightDp.dp),
            position = initialWindowGeometry.windowPosition(),
        )
        val windowEffect = remember(windowState) { DesktopWindowEffect(windowState) }
        val windowController = remember(windowEffect) { NaviampWindowController(windowEffect, windowEffect.snapshot()) }
        LaunchedEffect(windowEffect, windowController) {
            snapshotFlow(windowEffect::snapshot).collect(windowController::observe)
        }
        DisposableEffect(composition) {
            onDispose {
                windowGeometryStore.save(windowController.windowedSnapshot.geometry())
                composition.close()
            }
        }
        LaunchedEffect(windowController) {
            snapshotFlow { windowController.windowedSnapshot.geometry() }
                .distinctUntilChanged()
                .collectLatest { geometry ->
                    delay(250L)
                    windowGeometryStore.save(geometry)
                }
        }
        val isWindows = remember { System.getProperty("os.name").contains("Windows", ignoreCase = true) }
        DisposableEffect(isWindows) {
            if (isWindows) {
                app.naviamp.ui.ForkUpdate.desktopInstaller = { msiUrl, portableUrl, onProgress, onDone ->
                    installWindowsUpdateInBackground(
                        msiUrl = msiUrl,
                        portableUrl = portableUrl,
                        onProgress = onProgress,
                        onDone = onDone,
                        onRequestClose = { lifecycle.requestClose(::exitApplication) },
                    )
                }
            }
            onDispose {
                if (isWindows) app.naviamp.ui.ForkUpdate.desktopInstaller = null
            }
        }
        Window(
            state = windowState,
            onCloseRequest = { lifecycle.requestClose(::exitApplication) },
            title = "Nazmo",
            icon = naviampAppIconPainter(),
            undecorated = isWindows,
        ) {
            DisposableEffect(window, windowEffect, windowController) {
                val observer = windowEffect.attachNativeFullscreenObserver(window, windowController::observe)
                onDispose { observer.close() }
            }
            val darkTitleBar = true // Fork: barra de título siempre oscura
            LaunchedEffect(window, darkTitleBar) {
                configureDesktopWindowIcon(window)
                configureDesktopWindowAppearance(window, darkTitleBar)
                if (isWindows) {
                    // v54 (Nazmo): en ventana sin bordes de Windows, respetar la barra de tareas al maximizar.
                    runCatching {
                        val gc = window.graphicsConfiguration
                        val sb = gc.bounds
                        val ins = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc)
                        window.maximizedBounds = java.awt.Rectangle(
                            sb.x + ins.left,
                            sb.y + ins.top,
                            sb.width - ins.left - ins.right,
                            sb.height - ins.top - ins.bottom,
                        )
                    }
                }
            }
            window.minimumSize = java.awt.Dimension(
                MinDesktopWindowWidthDp.toInt(),
                MinDesktopWindowHeightDp.toInt(),
            )
            app.naviamp.ui.NaviampDesktopRasterHost(window, windowState) {
                // Fork: todo un poco más grande en el PC.
                val forkDensity = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                        forkDensity.density * 1.15f,
                        forkDensity.fontScale,
                    ),
                ) {
                    if (isWindows && windowState.placement != androidx.compose.ui.window.WindowPlacement.Fullscreen) {
                        ForkWindowsChromeFrame(
                            window = window,
                            windowState = windowState,
                            onMinimize = { windowState.isMinimized = true },
                            onToggleMaximize = {
                                windowState.placement = if (windowState.placement == androidx.compose.ui.window.WindowPlacement.Maximized) {
                                    androidx.compose.ui.window.WindowPlacement.Floating
                                } else {
                                    androidx.compose.ui.window.WindowPlacement.Maximized
                                }
                            },
                            onClose = { lifecycle.requestClose(::exitApplication) },
                        ) {
                            DesktopNaviampCoreHost(composition.environment, window, windowController = windowController, lifecycle = lifecycle)
                        }
                    } else {
                        DesktopNaviampCoreHost(composition.environment, window, windowController = windowController, lifecycle = lifecycle)
                    }
                }
            }
        }
    }
    // Native boundary: the window loop returned normally, so the JVM is exiting cleanly.
    app.naviamp.domain.diagnostics.NaviampLog.recordCleanExit()
    kotlin.system.exitProcess(0)
}

private fun DesktopWindowGeometry.windowPosition(): WindowPosition =
    xDp?.let { x -> yDp?.let { y -> WindowPosition.Absolute(x.dp, y.dp) } } ?: WindowPosition.PlatformDefault

private fun NaviampWindowSnapshot.geometry(): DesktopWindowGeometry = DesktopWindowGeometry(
    widthDp = width,
    heightDp = height,
    xDp = x,
    yDp = y,
)

/**
 * Native boundary: the AWT application quit handler (macOS Cmd-Q, Dock → Quit). Java's default
 * quit calls System.exit directly, skipping the end of main(); record the clean exit, then quit
 * exactly as the default would.
 */
private fun installDesktopCleanQuitHandler() {
    runCatching {
        if (!java.awt.Desktop.isDesktopSupported()) return
        val desktop = java.awt.Desktop.getDesktop()
        if (!desktop.isSupported(java.awt.Desktop.Action.APP_QUIT_HANDLER)) return
        desktop.setQuitHandler { _, response ->
            app.naviamp.domain.diagnostics.NaviampLog.recordCleanExit()
            response.performQuit()
        }
    }
}

/** Calls the crash-acceptance trigger, which exists only in `-Pnaviamp.crashTestHook=true` builds. */
private fun armDesktopCrashTestIfPresent() {
    runCatching {
        Class.forName("app.naviamp.desktop.app.NaviampDesktopCrashTest").getMethod("arm").invoke(null)
    }
}

/**
 * v54.1 (Nazmo): descarga la actualización de Windows con barra de progreso y la instala encima
 * sin obligar a desinstalar (MSI con msiexec /passive; si es portable, lanza el nuevo portable).
 */
private fun installWindowsUpdateInBackground(
    msiUrl: String?,
    portableUrl: String?,
    onProgress: (Int) -> Unit,
    onDone: (String?) -> Unit,
    onRequestClose: () -> Unit,
) {
    val cmd = runCatching { ProcessHandle.current().info().command().orElse("") }.getOrDefault("")
    val isPortable = cmd.contains("\\Nazmo\\portable\\", ignoreCase = true)
    val initialUrl = if (isPortable) (portableUrl ?: msiUrl) else (msiUrl ?: portableUrl)
    if (initialUrl.isNullOrBlank()) {
        onDone("No se encontró el instalador de Windows.")
        return
    }
    Thread({
        try {
            var currentUrl: String = initialUrl
            var conn: java.net.HttpURLConnection? = null
            // v59: parar en cuanto responde de verdad (antes volvía a abrir la descarga hasta 6 veces).
            for (attempt in 0 until 6) {
                val c = (java.net.URI(currentUrl).toURL().openConnection() as java.net.HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "Nazmo-Updater")
                }
                val code = c.responseCode
                if (code in 300..399) {
                    val loc = c.getHeaderField("Location") ?: error("Redirección sin destino")
                    c.disconnect()
                    currentUrl = java.net.URI(currentUrl).resolve(loc).toString()
                } else {
                    conn = c
                    break
                }
            }
            val activeConn = conn ?: error("Demasiadas redirecciones")
            if (activeConn.responseCode !in 200..299) error("HTTP ${activeConn.responseCode}")
            val total = activeConn.contentLengthLong
            // v59: mirar el enlace original; GitHub redirige a una dirección sin ".msi" y se guardaba como .exe.
            val isMsi = initialUrl.substringBefore('?').endsWith(".msi", ignoreCase = true)
            val ext = if (isMsi) ".msi" else ".exe"
            val target = java.io.File(System.getProperty("java.io.tmpdir"), "nazmo-update-${System.currentTimeMillis()}$ext")
            activeConn.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var readTotal = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        readTotal += n
                        if (total > 0) {
                            val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                java.awt.EventQueue.invokeLater { onProgress(pct) }
                            }
                        }
                    }
                }
            }
            activeConn.disconnect()
            if (isMsi) {
                ProcessBuilder("msiexec", "/i", target.absolutePath, "/passive").start()
            } else {
                ProcessBuilder(target.absolutePath).start()
            }
            java.awt.EventQueue.invokeLater {
                onDone(null)
                onRequestClose()
            }
        } catch (t: Throwable) {
            java.awt.EventQueue.invokeLater { onDone(t.message ?: "Error al descargar") }
        }
    }, "nazmo-win-updater").apply { isDaemon = true }.start()
}
