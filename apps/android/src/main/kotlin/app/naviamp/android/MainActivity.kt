package app.naviamp.android

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import app.naviamp.presentation.NaviampCoreApp
import app.naviamp.presentation.NaviampCoreCommand
import app.naviamp.presentation.systemBackCommand
import app.naviamp.ui.LocalNaviampSystemBackDispatcher
import app.naviamp.ui.NaviampApplicationSurface
import app.naviamp.ui.NaviampAndroidRasterHost
import app.naviamp.ui.NaviampSystemBackDispatcher

/** Thin Android window and intent/permission boundary for the process-owned Core app. */
class MainActivity : FragmentActivity() {
    private var openNowPlayingRequest by mutableIntStateOf(0)
    private var settingsImportRequest by mutableStateOf<String?>(null)
    private var connectLinkRequest by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity still carries its launch intent; its Connect link was already used.
        handleIntent(intent, acceptConnectLink = savedInstanceState == null)
        AndroidForkUpdateInstaller.attach(this)
        forkWatchNetwork()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Fork (Nazmo): sin franja sólida tras los botones ◁ ○ |||; la pinta la app con su degradado.
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent {
            rememberAndroidCoreUriPickers()
            val runtime = rememberAndroidNaviampRuntime()
            val coreState by runtime.core.state.collectAsState()
            val systemBackDispatcher = remember { NaviampSystemBackDispatcher() }
            val sharedUiBackHandler = systemBackDispatcher.currentHandler
            val systemBackCommand = coreState.systemBackCommand()
            BackHandler(enabled = sharedUiBackHandler != null || systemBackCommand != null) {
                sharedUiBackHandler?.invoke() ?: systemBackCommand?.let(runtime.core::dispatch)
            }
            LaunchedEffect(runtime, openNowPlayingRequest) {
                if (openNowPlayingRequest > 0) {
                    runtime.core.dispatch(NaviampCoreCommand.Navigation.OpenNowPlaying)
                }
            }
            LaunchedEffect(runtime, connectLinkRequest) {
                connectLinkRequest?.let { link ->
                    runtime.core.openConnectLink(link)
                    connectLinkRequest = null
                }
            }
            LaunchedEffect(runtime, settingsImportRequest) {
                settingsImportRequest?.let { path ->
                    runtime.core.dispatch(NaviampCoreCommand.SettingsSync.ImportFilePath(path))
                    settingsImportRequest = null
                }
            }
            AndroidNaviampPlaybackLifecycle(runtime.core, lifecycle)
            CompositionLocalProvider(LocalNaviampSystemBackDispatcher provides systemBackDispatcher) {
                NaviampAndroidRasterHost {
                    Box {
                        NaviampCoreApp(
                            core = runtime.core,
                            applicationSurface = naviampApplicationSurface(),
                            screenAwakeEffect = remember(window) { AndroidScreenAwakeEffect(window) },
                            applicationUpdateChecker = runtime.applicationUpdateChecker,
                            qrScanner = remember { AndroidNaviampQrScanner(this@MainActivity) },
                        )
                        val forkConnection = coreState.shell.connectionSettings
                        if (naviampApplicationSurface() == NaviampApplicationSurface.Standard) {
                            val forkReady = !forkConnection.currentSourceId.isNullOrBlank() &&
                                !forkConnection.connection.isConnecting && !forkConnection.connection.restoringConnection
                            ForkCarPromptHost(ready = forkReady)
                            ForkTravelPromptHost(ready = forkReady)
                        }
                        if (runtime.core.castAvailable) {
                            AndroidView(
                                factory = { context ->
                                    MediaRouteButton(context).also { button ->
                                        // Only a launcher for the Cast SDK picker; the shared Play on control is what users focus.
                                        button.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                        button.isFocusable = false
                                        CastButtonFactory.setUpMediaRouteButton(context, button)
                                        AndroidNaviampCastRoutePickerEffect.attach(button)
                                    }
                                },
                                modifier = Modifier.size(1.dp).alpha(0f),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AndroidNaviampApplicationRuntime.get(applicationContext).core.onAppForegroundChanged(true)
        ForkSilentUpdate.onVisible(applicationContext, true)
    }

    override fun onResume() {
        super.onResume()
        AndroidForkUpdateInstaller.onResume(this)
    }

    override fun onStop() {
        AndroidNaviampApplicationRuntime.get(applicationContext).core.onAppForegroundChanged(false)
        ForkSilentUpdate.onVisible(applicationContext, false)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?, acceptConnectLink: Boolean = true) {
        if (intent?.getBooleanExtra(IntentExtraOpenNowPlaying, false) == true) {
            openNowPlayingRequest += 1
        }
        // A naviamp://connect link is handed to shared Connect; it is never a settings document.
        val data = intent?.data
        if (intent?.action == Intent.ACTION_VIEW && data?.scheme == "naviamp") {
            if (acceptConnectLink) connectLinkRequest = data.toString()
            return
        }
        settingsDocumentUri(intent)?.let { settingsImportRequest = it.toString() }
    }

    @Suppress("DEPRECATION")
    private fun settingsDocumentUri(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        else -> null
    }

    /** Fork (Nazmo, v29): avisa al momento cuando se va o vuelve la red, para cambiar de modo sin reiniciar. */
    private fun forkWatchNetwork() {
        if (forkNetworkWatched) return
        runCatching {
            val manager = applicationContext.getSystemService(android.net.ConnectivityManager::class.java) ?: return
            manager.registerDefaultNetworkCallback(object : android.net.ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: android.net.Network) {
                    app.naviamp.domain.network.ForkNetworkSignal.report(true)
                }

                override fun onLost(network: android.net.Network) {
                    app.naviamp.domain.network.ForkNetworkSignal.report(manager.activeNetwork != null && manager.activeNetwork != network)
                }
            })
            forkNetworkWatched = true
        }
    }

    private companion object {
        @Volatile
        var forkNetworkWatched = false
    }
}

/** Android's UI-mode configuration is the concrete OS boundary selecting the shared TV surface. */
private fun ComponentActivity.naviampApplicationSurface(): NaviampApplicationSurface =
    if (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION) {
        NaviampApplicationSurface.Television
    } else {
        NaviampApplicationSurface.Standard
    }

@Composable
private fun rememberAndroidNaviampRuntime(): AndroidNaviampApplicationRuntime {
    val context = LocalContext.current.applicationContext
    return remember(context) { AndroidNaviampApplicationRuntime.get(context) }
}

const val IntentExtraOpenNowPlaying = "app.naviamp.android.OPEN_NOW_PLAYING"
