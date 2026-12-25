@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalComposeUiApi::class)

package app.naviamp.web

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import app.naviamp.app.NaviampCapabilityPresentation
import app.naviamp.app.NaviampScreenAwakeEffect
import app.naviamp.app.NaviampScreenAwakeLease
import app.naviamp.bootstrap.NaviampRecoverableHostApp
import app.naviamp.bootstrap.NaviampStoredApplication
import app.naviamp.bootstrap.attachPlaybackSurface
import app.naviamp.bootstrap.naviampRecoverableStoredHostController
import app.naviamp.domain.app.PlatformCapabilities
import app.naviamp.domain.app.PlatformCapability
import app.naviamp.domain.app.PlatformCapabilityStatus
import app.naviamp.domain.home.HomeDate
import app.naviamp.domain.network.NetworkMetering
import app.naviamp.domain.settings.ForkWebDefaults
import app.naviamp.presentation.NaviampCoreApp
import app.naviamp.presentation.UnavailableNaviampCoreSettingsSyncPort
import app.naviamp.presentation.toCoreActionAvailability
import app.naviamp.presentation.toShellCapabilitiesUi
import app.naviamp.storage.PassthroughStorageCredentialProtector
import app.naviamp.storage.initializeNaviampStorageDatabase
import app.naviamp.ui.NaviampStorageLocationKind
import app.naviamp.ui.NaviampStorageLocationUi
import app.naviamp.ui.NaviampWindowController
import app.naviamp.ui.NaviampWindowPlacement
import app.naviamp.ui.NaviampWindowSnapshot
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch

private const val StorageLocationId = "app-storage"
private fun location(path: String) = NaviampStorageLocationUi(StorageLocationId, "", path, NaviampStorageLocationKind.AppStorage)

@OptIn(DelicateCoroutinesApi::class)
fun main() {
    GlobalScope.launch {
        nazmoListo().await<JsAny?>()
        start()
    }
}

private fun start() {
    ForkWebDefaults.serverUrl = fixedServerUrl()
    ForkWebDefaults.aurralUrl = fixedAurralUrl()
    ForkWebDefaults.reviewUrl = fixedReviewUrl()
    val touch = isTouchDevice()
    val capabilities = NaviampCapabilityPresentation(
        buildList {
            add(PlatformCapability.BackgroundPlayback)
            add(PlatformCapability.SystemMediaControls)
            add(PlatformCapability.Downloads)
            add(PlatformCapability.OfflinePlayback)
            if (!touch) { add(PlatformCapability.SoftwareVolumeControl); add(PlatformCapability.HoverTooltips) }
        }.fold(PlatformCapabilities()) { all, one -> all.withStatus(one, PlatformCapabilityStatus.Available) },
    )
    val controller = naviampRecoverableStoredHostController(
        open = { scope, onFailure ->
            val engine = WebPlaybackEngine()
            NaviampStoredApplication(
                scope = scope,
                database = initializeNaviampStorageDatabase(WebSqlDriver()),
                credentialProtector = PassthroughStorageCredentialProtector,
                settingsValueStore = WebSettingsStore,
                settingsSyncPort = UnavailableNaviampCoreSettingsSyncPort,
                certificateFiles = null,
                databaseLabel = "Navegador",
                audioCacheDirectory = webAudioDirectory("/cache"),
                downloadDirectory = webAudioDirectory("/descargas"),
                playbackEngine = engine,
                waveformBass = NoBass,
                localFilePath = { null },
                audioFiles = { null },
                externalUri = ::openLink,
                homeDate = { HomeDate(currentYear(), currentDayOfYear(), currentHour()) },
                shellCapabilities = capabilities.toShellCapabilitiesUi(engine, sonicSimilarityAvailable = false),
                actionAvailability = capabilities.toCoreActionAvailability(),
                providerDeviceIdPrefix = "nazmo-web",
                providerDeviceName = "Nazmo Web",
                settingsSyncDeviceId = "web",
                downloadLocations = listOf(location("/descargas")),
                audioCacheLocations = listOf(location("/cache")),
                selectedDownloadLocationId = StorageLocationId,
                selectedAudioCacheLocationId = StorageLocationId,
                networkMetering = { if (online()) NetworkMetering.Unknown else NetworkMetering.Disconnected },
                onAsyncFailure = { _, cause -> onFailure(cause) },
            ).also { it.core.startRuntimeServices() }
        },
        closeNative = { nazmoAudio.parar() },
        erase = null,
        attachApplication = { application, scope, retain, onFailure ->
            application.attachPlaybackSurface(scope, WebPlaybackSurface(), retain, onFailure)
        },
    )
    controller.start()
    // Con «ventana», la app se dibuja como en Windows; sin ella, como en el móvil.
    val window = if (touch) null else NaviampWindowController(
        effect = { setFullscreen(it.placement == NaviampWindowPlacement.Fullscreen); true },
        initial = NaviampWindowSnapshot(),
    )
    ComposeViewport("nazmo") {
        LaunchedEffect(Unit) { hideLoading() }
        NaviampRecoverableHostApp(controller) { application ->
            NaviampCoreApp(
                core = application.core,
                windowController = window,
                screenAwakeEffect = remember {
                    NaviampScreenAwakeEffect {
                        nazmoPantalla.encender(true)
                        NaviampScreenAwakeLease { nazmoPantalla.encender(false) }
                    }
                },
            )
        }
    }
}
