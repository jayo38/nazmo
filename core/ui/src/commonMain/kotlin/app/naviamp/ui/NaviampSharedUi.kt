package app.naviamp.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.border
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import app.naviamp.domain.settings.WideNowPlayingLayout
import app.naviamp.domain.settings.albumArtworkPreference
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import app.naviamp.domain.settings.ConnectionFormHeader
import app.naviamp.domain.settings.ConnectionFormMusicFolder
import app.naviamp.domain.settings.ConnectionFormSecondaryUrl
import app.naviamp.domain.settings.InterfaceSettings
import app.naviamp.domain.settings.AlbumCollectionLayout
import app.naviamp.domain.settings.AlbumSortOrder
import app.naviamp.domain.settings.toggleSelectedMusicFolderId
import app.naviamp.domain.playback.PlaybackProgress
import app.naviamp.ui.generated.resources.Res
import app.naviamp.ui.generated.resources.*
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/** [playbackProgress] is the presented timeline for whichever output plays, including a remote target. */
@Composable
@NonRestartableComposable
fun NaviampSharedAppShell(
    modifier: Modifier = Modifier,
    uiState: NaviampAppShellUiState,
    settingsSync: NaviampSettingsSyncUi = NaviampSettingsSyncUi(),
    playbackProgress: StateFlow<PlaybackProgress>? = null,
    visualizerBandsProvider: () -> List<Float> = { uiState.nowPlaying?.visualizerFrame?.bands.orEmpty() },
    actions: NaviampAppShellActions,
    syncActions: NaviampSettingsSyncActions,
    applicationUpdateChecker: NaviampApplicationUpdateChecker? = null,
    castOutput: NaviampCastOutputUi = NaviampCastOutputUi(),
    onCastPicker: () -> Unit = {},
    onCastSelectLocal: () -> Unit = {},
) {
    NaviampBackNavigation(uiState, actions, modifier) { contentModifier ->
        NaviampSharedAppShellContent(modifier = contentModifier, uiState = uiState, settingsSync = settingsSync, playbackProgress = playbackProgress, visualizerBandsProvider = visualizerBandsProvider, actions = actions, syncActions = syncActions, applicationUpdateChecker = applicationUpdateChecker, castOutput = castOutput, onCastPicker = onCastPicker, onCastSelectLocal = onCastSelectLocal)
    }
}

@Composable
private fun NaviampSharedAppShellContent(
    modifier: Modifier = Modifier,
    uiState: NaviampAppShellUiState,
    settingsSync: NaviampSettingsSyncUi = NaviampSettingsSyncUi(),
    playbackProgress: StateFlow<PlaybackProgress>? = null,
    visualizerBandsProvider: () -> List<Float> = { uiState.nowPlaying?.visualizerFrame?.bands.orEmpty() },
    actions: NaviampAppShellActions,
    syncActions: NaviampSettingsSyncActions,
    applicationUpdateChecker: NaviampApplicationUpdateChecker? = null,
    castOutput: NaviampCastOutputUi = NaviampCastOutputUi(),
    onCastPicker: () -> Unit = {},
    onCastSelectLocal: () -> Unit = {},
) {
    val navigationActions = actions.navigationActions
    val connectionActions = actions.connectionActions
    val valueActions = actions.valueActions
    val maintenanceActions = actions.maintenanceActions
    val searchActions = actions.searchActions
    val artistMixActions = actions.artistMixActions
    val albumMixActions = actions.albumMixActions
    val genreMixActions = actions.genreMixActions
    val sonicPathActions = actions.sonicPathActions
    val sonicMixActions = actions.sonicMixActions
    val downloadsActions = actions.downloadsActions
    val libraryActions = actions.libraryActions
    val playlistsActions = actions.playlistsActions
    val radioActions = actions.radioActions
    val albumDetailActions = actions.albumDetailActions
    val artistDetailActions = actions.artistDetailActions
    val playlistDetailActions = actions.playlistDetailActions
    val homeActions = actions.homeActions
    val mediaActions = actions.mediaActions
    val connectActions = actions.connectActions
    val connectionSettings = uiState.connectionSettings
    val general = uiState.general
    val playback = uiState.playback
    val cache = uiState.cache
    val shellChrome = uiState.shellChrome
    val search = uiState.search
    val home = uiState.home
    val artistMixBuilder = uiState.artistMixBuilder
    val albumMixBuilder = uiState.albumMixBuilder
    val genreMixBuilder = uiState.genreMixBuilder
    val sonicPathBuilder = uiState.sonicPathBuilder
    val sonicMixBuilder = uiState.sonicMixBuilder
    val library = uiState.library
    val downloads = uiState.downloads
    val playlists = uiState.playlists
    val playlistChoices = uiState.playlistChoices
    val radio = uiState.radio
    val albumDetail = uiState.albumDetail
    val artistDetail = uiState.artistDetail
    val playlistDetail = uiState.playlistDetail
    val remoteNowPlaying = uiState.connect.remoteNowPlaying.takeUnless { castOutput.selected }
    var radioDjCreationOpen by remember { mutableStateOf(false) }
    val nowPlaying = rememberEqualInstance((remoteNowPlaying ?: uiState.nowPlaying)?.withSelectedRemoteOutput(uiState.connect)
        ?.withCastOutput(
            castOutput,
            stringResource(Res.string.connect_remote_unavailable).takeIf { castOutput.unavailable },
        )
        ?.let { playing ->
            playing.withDisplaySettings(
                general.interfaceSettings.nowPlaying,
                general.interfaceSettings.albumArtworkPreference(connectionSettings.currentSourceId, playing.albumId),
            )
        })
    val nowPlayingActions = rememberEqualInstance((if (remoteNowPlaying != null) {
        connectActions?.remoteNowPlayingActions?.withLocalDisplayActions(actions.nowPlayingActions)
            ?: actions.nowPlayingActions
    } else {
        actions.nowPlayingActions
    }).withSelectedRemoteOutputAction(uiState.connect, connectActions)
        .withCastOutputActions(castOutput, onCastPicker, onCastSelectLocal)
        .copy(onCreateRadioDj = { radioDjCreationOpen = true }))
    // Opening and closing Now Playing must not recompose the browse screen, which does not
    // read the open flag; it learns about the player layout through showFullNowPlaying.
    val browseUiState = rememberEqualInstance(
        uiState.copy(shellChrome = uiState.shellChrome.copy(nowPlayingOpen = false, playerDocked = false)),
    )
    PreloadNaviampNowPlayingArtwork(nowPlaying)
    val supportsDownloads = shellChrome.supportsDownloads
    val supportsApplicationUpdates = shellChrome.supportsApplicationUpdates
    val selectedRoute = shellChrome.selectedRoute
    val nowPlayingOpen = shellChrome.nowPlayingOpen
    val connection = connectionSettings.connection
    val status = connection.status?.text().orEmpty()
    val serverVersion = connection.serverVersion
    val connected = connection.connected
    val editingConnection = connection.editingConnection
    val restoringConnection = connection.restoringConnection
    androidx.compose.runtime.SideEffect { ForkUi.connectionScreen = !connected || editingConnection || restoringConnection }
    val connectionForm = connection.form
    val interfaceSettings = general.interfaceSettings
    val playbackSettings = playback.settings
    val cacheSettings = cache.settings
    val diagnostics = cache.diagnostics
    val about = general.about
    val savedConnections = connection.savedConnections
    val isConnectionFormOpen = connection.editingConnection
    val isConnecting = connection.isConnecting
    val connectionStatus = connection.status?.text()
    val settingsSyncStatus = settingsSync.statusText()
    val settingsSyncAutoExportEnabled = settingsSync.autoExportEnabled
    val availableMusicFolders = connection.availableMusicFolders
    val musicFoldersStatus = if (connection.musicFoldersLoadFailed) stringResource(Res.string.connection_music_folders_failed) else null
    val hasSavedConnection = connection.hasSavedConnection
    val supportsReplayGain = playback.replayGainAvailable
    val supportsGapless = playback.gaplessAvailable
    val supportsCrossfade = playback.crossfadeAvailable
    val supportsEqualizer = playback.equalizerAvailable
    val supportsSonicSimilarity = playback.sonicSimilarityAvailable
    val connectionCapabilities = connectionSettings.capabilities
    val showMobileNetworkQuality = playback.showMobileNetworkQuality
    val downloadLocations = cache.downloadLocations
    val audioCacheLocations = cache.audioCacheLocations
    val selectedDownloadLocationId = cache.selectedDownloadLocationId
    val selectedAudioCacheLocationId = cache.selectedAudioCacheLocationId
    val forkAccent = naviampColorFromHex(interfaceSettings.accentColorHex) ?: ForkTheme.Default
    val forkBgLight = interfaceSettings.appBackgroundStyle == app.naviamp.domain.settings.AppBackgroundStyle.SingleColor &&
        (naviampColorFromHex(interfaceSettings.singleColorHex)?.let { 0.2126f * it.red + 0.7152f * it.green + 0.0722f * it.blue > 0.45f } ?: false)
    androidx.compose.runtime.SideEffect {
        if (ForkTheme.accentState.value != forkAccent) ForkTheme.accentState.value = forkAccent
        if (ForkTheme.backgroundLight.value != forkBgLight) ForkTheme.backgroundLight.value = forkBgLight
        val hc = app.naviamp.domain.settings.ForkPrefs.read("high_contrast") == "1"
        if (ForkTheme.highContrast.value != hc) ForkTheme.highContrast.value = hc
    }
    val colors = NaviampColors.Dark
    NaviampFontSizeScope(
        fontSize = interfaceSettings.generalFontSize,
        includeStandardScale = true,
    ) {
    CompositionLocalProvider(
        LocalSquareAlbumArtwork provides interfaceSettings.squareAlbumArtwork,
        LocalTrackSwipeSettings provides interfaceSettings.trackSwipes,
        LocalNaviampTooltipsEnabled provides interfaceSettings.showDesktopTooltips,
        LocalForkSamplePlayback provides home.samplePlayback,
    ) {
    NaviampApplicationUpdateEffect(
        enabled = supportsApplicationUpdates && interfaceSettings.checkForUpdates,
        currentVersion = ForkBuild.versionOr(about.version),
        channel = interfaceSettings.applicationUpdateChannel ?: defaultApplicationUpdateChannel(ForkBuild.versionOr(about.version)),
        checker = applicationUpdateChecker,
    )
    val canShowNowPlaying = sharedCanShowNowPlaying(
        connected = connected,
        remoteNowPlayingAvailable = remoteNowPlaying != null,
    )
    val nowPlayingPresentable = canShowNowPlaying &&
        !editingConnection &&
        !restoringConnection &&
        nowPlaying != null
    val outerContentScrollState = rememberScrollState()
    LaunchedEffect(editingConnection) {
        if (editingConnection) {
            outerContentScrollState.scrollTo(0)
        }
    }
    LaunchedEffect(connection.statusIsError, connection.status, connection.errorOccurrence) {
        if (connection.statusIsError && connection.status != null) {
            outerContentScrollState.animateScrollTo(0)
        }
    }
    val routeCanUseOwnScroll = sharedRouteUsesOwnScroll(
        connected = connected,
        editingConnection = editingConnection,
        selectedRoute = selectedRoute,
    ) &&
        !restoringConnection &&
        (
            albumDetail.selectedAlbum != null ||
                artistDetail.selectedArtist != null ||
                playlistDetail.selectedPlaylist != null ||
                selectedRoute == SharedRoute.Home ||
                selectedRoute == SharedRoute.Search ||
                selectedRoute == SharedRoute.Playlists ||
                selectedRoute == SharedRoute.Library ||
                selectedRoute == SharedRoute.ArtistMix ||
                selectedRoute == SharedRoute.AlbumMix ||
                selectedRoute == SharedRoute.GenreMix ||
                selectedRoute == SharedRoute.SonicPath ||
                selectedRoute == SharedRoute.SonicMix ||
                selectedRoute == SharedRoute.Radio ||
                selectedRoute == SharedRoute.Downloads ||
                selectedRoute == SharedRoute.Settings
            )
    val albumPlayerColors = rememberNaviampCoverArtPlayerColors(nowPlaying?.coverArtUrl, colors)
    val appBackground = naviampAppBackgroundUi(
        interfaceSettings = interfaceSettings,
        coverArtUrl = nowPlaying?.coverArtUrl,
        albumPlayerColors = albumPlayerColors,
        colors = colors,
    )
    val nowPlayingPlayerColors = animatedNaviampPlayerColors(appBackground.targetPlayerColors)
    // A new ColorScheme instance would recompose every Material component on each shell update.
    val colorScheme = remember(colors) {
        darkColorScheme(
            background = colors.background,
            surface = colors.controlSurface,
            primary = colors.accent,
            onPrimary = colors.onAccent,
            onBackground = colors.primaryText,
            onSurface = colors.primaryText,
        )
    }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = rememberNaviampTypography(interfaceSettings),
    ) {
    // v46 (Nazmo): NUNCA ripple ni flash; al pulsar, una gota grisácea suave y breve (ForkSoftIndication).
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    CompositionLocalProvider(
        androidx.compose.foundation.LocalIndication provides ForkSoftIndication,
        androidx.compose.material3.LocalRippleConfiguration provides null,
    ) {
        uiState.playlistMembership?.let { membership ->
            NaviampFontSizeScope(interfaceSettings.nowPlayingFontSize, interfaceSettings.generalFontSize) {
                TrackPlaylistMembershipDialog(
                    membership = membership,
                    colors = colors,
                    onToggle = nowPlayingActions.onPlaylistMembershipToggled,
                    onCreate = nowPlayingActions.onMembershipPlaylistCreated,
                    onRetry = nowPlayingActions.onPlaylistMembershipRetried,
                    onApply = nowPlayingActions.onPlaylistMembershipApplied,
                    onDismissRequest = nowPlayingActions.onPlaylistMembershipDismissed,
                )
            }
        }
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
        ) {
            NaviampAppBackground(
                background = appBackground,
                colors = colors,
                playerColors = nowPlayingPlayerColors,
            )
            // Phone-sized windows slide Now Playing over the browse screen; workspace layouts
            // keep replacing the route content as before.
            val sheetPresentation = !supportsPlayerWorkspace(maxWidth.value, maxHeight.value)
            val showFullNowPlaying = nowPlayingPresentable && nowPlayingOpen && !sheetPresentation
            // Nazmo Web en ordenador: con música, el reproductor de la derecha sale abierto, como en la app de PC.
            // Solo la primera vez: si se cierra, se queda cerrado.
            val forkWebDesktop = app.naviamp.domain.settings.ForkWebDefaults.fixedServer && LocalNaviampWindowController.current != null
            var forkPlayerRevealed by remember { mutableStateOf(false) }
            LaunchedEffect(forkWebDesktop, sheetPresentation, nowPlayingPresentable) {
                if (forkWebDesktop && !sheetPresentation && nowPlayingPresentable && !forkPlayerRevealed) {
                    forkPlayerRevealed = true
                    navigationActions.onOpenNowPlaying()
                }
            }
            val routeUsesOwnScroll = routeCanUseOwnScroll && !showFullNowPlaying
            val sheetState = rememberNaviampNowPlayingSheetState(
                open = nowPlayingPresentable && nowPlayingOpen && sheetPresentation,
            )
            NaviampNowPlayingSheetLayers(
                state = sheetState,
                onClose = navigationActions.onCloseNowPlaying,
                sheet = {
                    if (nowPlaying != null) {
                        NaviampFontSizeScope(interfaceSettings.nowPlayingFontSize, interfaceSettings.generalFontSize) {
                            FullNowPlaying(
                                nowPlaying, playbackProgress, colors, nowPlayingPlayerColors, visualizerBandsProvider,
                                shellChrome.selectedVisualizer, nowPlayingActions, interfaceSettings.nowPlaying,
                            )
                        }
                    }
                },
                base = {
                    // Fork: el contenido llega hasta abajo y la burbuja + barra flotan encima, translúcidas (como Spotify).
                    Box(
                        modifier
                            .fillMaxSize()
                            // Fork: abajo no se reserva sitio; la barra translúcida baja hasta el borde
                            // (por detrás de los botones ◁ ○ ||| de Android) y añade ella el margen.
                            .then(
                                if (showFullNowPlaying) Modifier.naviampContentInsets(systemInsets = WindowInsets(0))
                                else Modifier.naviampContentInsets(
                                    systemInsets = WindowInsets.safeDrawing.only(
                                        androidx.compose.foundation.layout.WindowInsetsSides.Top +
                                            androidx.compose.foundation.layout.WindowInsetsSides.Horizontal,
                                    ),
                                    keyboardInsets = WindowInsets(0),
                                ),
                            ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (showFullNowPlaying || routeUsesOwnScroll) {
                                        Modifier
                                    } else {
                                        Modifier.verticalScroll(outerContentScrollState).padding(bottom = ForkUi.bottomOverlay)
                                    },
                                )
                                .padding(
                                    horizontal = if (showFullNowPlaying || routeUsesOwnScroll) 0.dp else 12.dp,
                                    vertical = if (showFullNowPlaying || routeUsesOwnScroll) 0.dp else 12.dp,
                                ),
                            verticalArrangement = if (showFullNowPlaying) Arrangement.spacedBy(0.dp) else Arrangement.spacedBy(8.dp),
                        ) {
                            val showingRouteConnectionForm = editingConnection && selectedRoute != SharedRoute.Settings
                            if (!showFullNowPlaying && (restoringConnection || !connected || showingRouteConnectionForm)) {
                                Text("Nazmo", color = colors.primaryText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                if (!connection.statusIsError) {
                                    Text(status, color = colors.secondaryText, fontSize = 13.sp)
                                }
                                serverVersion?.let {
                                    Text(stringResource(Res.string.misc2_connected_to_navidrome, it), color = colors.secondaryText, fontSize = 13.sp)
                                }
                            }

                            if (restoringConnection && !editingConnection) {
                                RestoringConnectionCard(status = status, colors = colors)
                            } else if (showingRouteConnectionForm || (!connected && selectedRoute != SharedRoute.Settings)) {
                                val fullForm: @Composable ((() -> Unit)?) -> Unit = { back ->
                                    NaviampConnectionForm(
                                        form = connectionForm,
                                        colors = colors,
                                        isReconnect = connection.editingSavedConnection,
                                        saveWithoutReconnect = connection.saveWithoutReconnect,
                                        isConnecting = isConnecting,
                                        connectionStatus = connectionStatus,
                                        connectionStatusIsError = connection.statusIsError,
                                        connectionErrorOccurrence = connection.errorOccurrence,
                                        availableMusicFolders = availableMusicFolders,
                                        musicFoldersStatus = musicFoldersStatus,
                                        capabilities = connectionCapabilities,
                                        settingsSyncStatus = settingsSyncStatus,
                                        onFormChanged = connectionActions.onFormChanged,
                                        onChooseServerCertificate = connectionActions.onChooseServerCertificate,
                                        onChooseCompanionServerCertificate = connectionActions.onChooseCompanionServerCertificate,
                                        onChooseCompanionClientCertificate = connectionActions.onChooseCompanionClientCertificate,
                                        onChooseClientCertificate = connectionActions.onChooseClientCertificate,
                                        onConnect = connectionActions.onConnect,
                                        onImportSettingsSyncFile = syncActions.onImportFile,
                                        onCancel = back,
                                    )
                                }
                                if (connection.editingSavedConnection) fullForm(connectionActions.onCancelConnectionForm.takeIf { connected }) else ForkLoginForm(
                                    form = connectionForm, colors = colors, isConnecting = isConnecting,
                                    status = connectionStatus, statusIsError = connection.statusIsError, errorOccurrence = connection.errorOccurrence,
                                    onFormChanged = connectionActions.onFormChanged, onConnect = connectionActions.onConnect,
                                    onCancel = connectionActions.onCancelConnectionForm.takeIf { connected },
                                ) { back -> fullForm(back) }
                            } else {
                                ConnectedContent(
                                    colors = colors,
                                    uiState = browseUiState,
                                    showFullNowPlaying = showFullNowPlaying,
                                    playbackProgress = playbackProgress,
                                    visualizerBandsProvider = visualizerBandsProvider,
                                    settingsSync = settingsSync,
                                    actions = actions,
                                    syncActions = syncActions,
                                    castOutput = castOutput,
                                    onCastPicker = onCastPicker,
                                    onCastSelectLocal = onCastSelectLocal,
                                    onCreateRadioDj = { radioDjCreationOpen = true },
                                )
                            }
                        }
                        if (!showFullNowPlaying) {
                            val forkDensity = androidx.compose.ui.platform.LocalDensity.current
                            Column(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .onSizeChanged { size ->
                                        ForkUi.bottomOverlay = with(forkDensity) { size.height.toDp() }
                                    }
                                    .background(
                                        androidx.compose.ui.graphics.Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            0.3f to Color.Black.copy(alpha = 0.55f * ForkUi.navOpacity),
                                            0.65f to Color.Black.copy(alpha = 0.88f * ForkUi.navOpacity),
                                            1f to Color.Black.copy(alpha = ForkUi.navOpacity),
                                        ),
                                    )
                                    // Bloquea los toques: nada de pulsar lo que hay debajo de la barra.
                                    // Basta con que la barra "reciba" el toque (lo de debajo es un hermano y ya no lo
                                    // recibe). NO consumir: consumir en la pasada Final anulaba los toques de los botones
                                    // en móviles que mandan micro-movimientos al pulsar (Galaxy Note 10+).
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent()
                                            }
                                        }
                                    }
                                    .windowInsetsPadding(
                                        androidx.compose.foundation.layout.WindowInsets.navigationBars
                                            .union(androidx.compose.foundation.layout.WindowInsets.ime),
                                    ),
                            ) {
                            // v42: en Ajustes no sale (salvo para ver cómo queda su transparencia). v61: en Solicitudes sí.
                            if (canShowNowPlaying && !editingConnection && !restoringConnection && nowPlaying != null &&
                                (selectedRoute != SharedRoute.Settings || ForkUi.settingsMiniPreview ||
                                    home.providerDiscovery?.requestsOpen == true || home.forkReview.open)) {
                                run {
                                    NaviampMiniNowPlaying(
                                        nowPlaying = nowPlaying,
                                        colors = colors,
                                        onOpen = navigationActions.onOpenNowPlaying,
                                        actions = nowPlayingActions,
                                        modifier = Modifier
                                            .then(
                                                if (sheetPresentation) {
                                                    Modifier.naviampNowPlayingOpenGesture(sheetState, navigationActions.onOpenNowPlaying)
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(vertical = 2.dp),
                                    )
                                }
                            }
                            if (!ForkUi.wideLayout && !ForkUi.connectionScreen) SharedBottomNavigationBar(
                                colors = colors,
                                selectedRoute = selectedRoute,
                                supportsDownloads = supportsDownloads,
                                onRouteSelected = {
                                    ForkUi.routeJumped = true
                                    navigationActions.onCloseNowPlaying()
                                    navigationActions.onRouteSelected(it)
                                },
                            )
                            }
                        } else {
                            androidx.compose.runtime.SideEffect { ForkUi.bottomOverlay = 0.dp }
                        }
                    }
                },
            )
        }
        if (radioDjCreationOpen) {
            NaviampRadioDjCreationDialog(
                colors = colors,
                playbackSettings = playbackSettings,
                onPlaybackSettingsChanged = valueActions.onPlaybackSettingsChanged,
                onDismissRequest = { radioDjCreationOpen = false },
            )
        }
        uiState.connect.postConnect?.let { postConnect ->
            connectActions?.let { actions ->
                NaviampConnectPostConnectDialog(postConnect, colors, uiState.connect, actions)
            }
        }
        uiState.connect.linkConfirmationDeviceName?.let { deviceName ->
            connectActions?.let { actions -> NaviampConnectLinkConfirmationDialog(deviceName, colors, actions) }
        }
        uiState.connect.linkStatus?.takeIf { uiState.connect.postConnect == null }?.let { status ->
            connectActions?.let { actions ->
                NaviampConnectLinkStatusDialog(status, uiState.connect.codeEntryBusy, colors, actions)
            }
        }
        if (shouldShowConnectCredentialPrompt(uiState.connect)) connectActions?.let { actions ->
            NaviampConnectCredentialDialog(uiState.connect, colors, actions)
        }
        uiState.connect.sourceMismatchRecovery?.let { recovery ->
            NaviampConnectSourceMismatchDialog(
                recovery = recovery,
                colors = colors,
                onOpenSettings = {
                    connectActions?.onDismissSourceMismatchRecovery?.invoke()
                    navigationActions.onCloseNowPlaying()
                    navigationActions.onRouteSelected(SharedRoute.Settings)
                },
                onProvisionTarget = connectActions?.onProvisionTarget,
                onDismiss = { connectActions?.onDismissSourceMismatchRecovery?.invoke() },
            )
        }
        NaviampCollectionDownloadDialogs(downloads, downloadsActions, colors)
    }

    }
    }
}
}

@Composable
internal fun NaviampConnectSourceMismatchDialog(
    recovery: NaviampConnectSourceMismatchUi,
    colors: NaviampColors,
    onOpenSettings: () -> Unit,
    onProvisionTarget: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val targetName = recovery.targetName ?: stringResource(Res.string.connect_source_mismatch_playback_device)
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.controlSurface,
        title = { Text(stringResource(Res.string.connect_source_mismatch_title), color = colors.primaryText) },
        text = {
            Text(
                stringResource(Res.string.connect_source_mismatch_message, targetName),
                color = colors.secondaryText,
            )
        },
        confirmButton = {
            if (recovery.canProvisionTarget && onProvisionTarget != null) {
                TextButton(
                    onClick = onProvisionTarget,
                    modifier = Modifier.testTag(NaviampConnectSourceMismatchProvisionTestTag),
                ) { Text(stringResource(Res.string.connect_source_mismatch_set_up, targetName)) }
            } else {
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag(NaviampConnectSourceMismatchSettingsTestTag),
                ) { Text(stringResource(Res.string.connect_source_mismatch_open_settings)) }
            }
        },
        dismissButton = {
            if (recovery.canProvisionTarget && onProvisionTarget != null) {
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag(NaviampConnectSourceMismatchSettingsTestTag),
                ) { Text(stringResource(Res.string.connect_source_mismatch_open_settings)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.connect_source_mismatch_not_now)) }
            }
        },
        modifier = Modifier.testTag(NaviampConnectSourceMismatchDialogTestTag),
    )
}

internal const val NaviampConnectSourceMismatchDialogTestTag = "connect-source-mismatch"
internal const val NaviampConnectSourceMismatchProvisionTestTag = "connect-source-mismatch-provision"
internal const val NaviampConnectSourceMismatchSettingsTestTag = "connect-source-mismatch-settings"

private class EqualInstanceHolder<T>(var value: T)

/** Keeps the previous instance while [value] equals it, so equal state does not recompose its readers. */
@Composable
internal fun <T> rememberEqualInstance(value: T): T {
    val holder = remember { EqualInstanceHolder(value) }
    if (holder.value != value) holder.value = value
    return holder.value
}

internal fun sharedRouteCanUseOwnScroll(
    editingConnection: Boolean,
    selectedRoute: SharedRoute,
): Boolean = !editingConnection || selectedRoute == SharedRoute.Settings

internal fun sharedCanShowNowPlaying(
    connected: Boolean,
    remoteNowPlayingAvailable: Boolean,
): Boolean = connected || remoteNowPlayingAvailable

internal fun sharedRouteUsesOwnScroll(
    connected: Boolean,
    editingConnection: Boolean,
    selectedRoute: SharedRoute,
): Boolean = sharedRouteCanUseOwnScroll(editingConnection, selectedRoute) &&
    (connected || selectedRoute == SharedRoute.Settings)

@Composable
internal fun ConnectedContent(
    colors: NaviampColors,
    uiState: NaviampAppShellUiState,
    showFullNowPlaying: Boolean,
    playbackProgress: StateFlow<PlaybackProgress>?,
    visualizerBandsProvider: () -> List<Float>,
    settingsSync: NaviampSettingsSyncUi,
    actions: NaviampAppShellActions,
    syncActions: NaviampSettingsSyncActions,
    castOutput: NaviampCastOutputUi = NaviampCastOutputUi(),
    onCastPicker: () -> Unit = {},
    onCastSelectLocal: () -> Unit = {},
    onCreateRadioDj: () -> Unit = {},
) {
    androidx.compose.runtime.SideEffect {
        ForkUi.nowPlayingId = uiState.nowPlaying?.id
        ForkUi.navigate = { route -> actions.navigationActions.onRouteSelected(route) }
        // "Nazmo · datos" es interna: nunca se enseña (ni en Recientes).
        val forkVisible = uiState.playlists.playlists.filterNot { it.title in app.naviamp.domain.settings.ForkCloud.InternalNames }
        ForkUi.playlistsByTitle = forkVisible.associateBy { it.title }
        ForkUi.refreshPlaylists = actions.playlistsActions.onRefresh
        ForkUi.mediaAction = actions.mediaActions.onMediaItemAction
        ForkUi.allPlaylists = forkVisible
        ForkUi.offline = uiState.connectionSettings.connection.offline
        uiState.nowPlaying?.playlistChoices?.takeIf { it.isNotEmpty() }?.let { ForkUi.playlistChoices = it }
        ForkUi.recentVersion = uiState.playlists.recentPlaylistIds.hashCode() * 31 + uiState.playlists.playlists.hashCode()
    }
    // Fork: al crear una radio, abrir su playlist "📻 Radio …" en vez de quedarse donde estaba.
    val forkOpenRequest by app.naviamp.domain.settings.ForkRadioPlaylists.openRequests.collectAsState()
    LaunchedEffect(forkOpenRequest?.second) {
        if (forkOpenRequest != null) actions.playlistsActions.onRefresh()
    }
    LaunchedEffect(forkOpenRequest?.second, uiState.playlists.playlists) {
        val request = forkOpenRequest ?: return@LaunchedEffect
        val playlist = uiState.playlists.playlists.firstOrNull { it.title == request.first } ?: return@LaunchedEffect
        app.naviamp.domain.settings.ForkRadioPlaylists.openRequests.value = null
        // v49: se pasa antes por Inicio (borra el historial) para que Atrás desde la radio vuelva a Inicio.
        actions.navigationActions.onRouteSelected(SharedRoute.Home)
        actions.mediaActions.onMediaItemAction(playlist.playlistActionRequest(NaviampPlaylistMediaCommand.Select))
    }
    // Fork: si la radio que tienes abierta crece, se recarga en pantalla (sin salir y volver a entrar).
    val forkGrown by app.naviamp.domain.settings.ForkRadioPlaylists.grown.collectAsState()
    LaunchedEffect(forkGrown?.second) {
        val grownId = forkGrown?.first ?: return@LaunchedEffect
        val open = uiState.playlistDetail.selectedPlaylist ?: return@LaunchedEffect
        if (open.id == grownId) actions.mediaActions.onMediaItemAction(open.playlistActionRequest(NaviampPlaylistMediaCommand.Select))
    }
    val connectionActions = actions.connectionActions
    val valueActions = actions.valueActions
    val maintenanceActions = actions.maintenanceActions
    val searchActions = actions.searchActions
    val artistMixActions = actions.artistMixActions
    val albumMixActions = actions.albumMixActions
    val genreMixActions = actions.genreMixActions
    val sonicPathActions = actions.sonicPathActions
    val sonicMixActions = actions.sonicMixActions
    val downloadsActions = actions.downloadsActions
    val libraryActions = actions.libraryActions
    val playlistsActions = actions.playlistsActions
    val radioActions = actions.radioActions
    val albumDetailActions = actions.albumDetailActions
    val artistDetailActions = actions.artistDetailActions
    val playlistDetailActions = actions.playlistDetailActions
    val homeActions = actions.homeActions
    val mediaActions = actions.mediaActions
    val connectActions = actions.connectActions
    val connectionSettings = uiState.connectionSettings
    val general = uiState.general
    val playback = uiState.playback
    val cache = uiState.cache
    val shellChrome = uiState.shellChrome
    val search = uiState.search
    val home = uiState.home
    val artistMixBuilder = uiState.artistMixBuilder
    val albumMixBuilder = uiState.albumMixBuilder
    val genreMixBuilder = uiState.genreMixBuilder
    val sonicPathBuilder = uiState.sonicPathBuilder
    val sonicMixBuilder = uiState.sonicMixBuilder
    val library = uiState.library
    val downloads = uiState.downloads
    // v28: lo descargado y lo que se está descargando, para los menús (Borrar descarga) y el círculo de %.
    LaunchedEffect(downloads.downloads, downloads.jobs) {
        ForkUi.downloaded = downloads.downloads.associateBy { it.track.id }
        ForkUi.downloadJobs = downloads.jobs.filter {
            it.status == app.naviamp.domain.cache.DownloadJobStatus.Running || it.status == app.naviamp.domain.cache.DownloadJobStatus.Queued
        }
    }
    androidx.compose.runtime.SideEffect {
        ForkUi.removeDownload = { d -> downloadsActions.onTrackAction(DownloadedTrackActionRequest(d, DownloadedTrackAction.Remove)) }
        ForkUi.playDownload = { d -> downloadsActions.onTrackAction(DownloadedTrackActionRequest(d, DownloadedTrackAction.Select)) }
    }
    val playlists = uiState.playlists
    val playlistChoices = uiState.playlistChoices
    val radio = uiState.radio
    val albumDetail = uiState.albumDetail
    val artistDetail = uiState.artistDetail
    val playlistDetail = uiState.playlistDetail
    val remoteNowPlaying = uiState.connect.remoteNowPlaying.takeUnless { castOutput.selected }
    val nowPlaying = (remoteNowPlaying ?: uiState.nowPlaying)?.withSelectedRemoteOutput(uiState.connect)
        ?.withCastOutput(
            castOutput,
            stringResource(Res.string.connect_remote_unavailable).takeIf { castOutput.unavailable },
        )
        ?.let { playing ->
            playing.withDisplaySettings(
                general.interfaceSettings.nowPlaying,
                general.interfaceSettings.albumArtworkPreference(connectionSettings.currentSourceId, playing.albumId),
            )
        }
    val nowPlayingActions = (if (remoteNowPlaying != null) {
        connectActions?.remoteNowPlayingActions?.withLocalDisplayActions(actions.nowPlayingActions)
            ?: actions.nowPlayingActions
    } else {
        actions.nowPlayingActions
    }).withSelectedRemoteOutputAction(uiState.connect, connectActions)
        .withCastOutputActions(castOutput, onCastPicker, onCastSelectLocal)
        .copy(onCreateRadioDj = onCreateRadioDj)
    val selectedRoute = shellChrome.selectedRoute
    val selectedVisualizer = shellChrome.selectedVisualizer
    val onTrackAction = mediaActions.onTrackAction
    val onMediaItemAction = mediaActions.onMediaItemAction
    val onTrackSelected: (SharedTrackRowUi) -> Unit = {
        onTrackAction(SharedTrackRowActionRequest(it, SharedTrackRowAction.Select))
    }
    val onAlbumSelected: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.Album(NaviampArtistAlbumCommand.Select)))
    }
    val onAlbumFavoriteToggled: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.Album(NaviampArtistAlbumCommand.ToggleFavorite)))
    }
    val onMixAlbumSelected: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.PlayAlbum))
    }
    val onArtistSelected: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.Artist(NaviampArtistMediaCommand.Select)))
    }
    val onArtistFavoriteToggled: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.Artist(NaviampArtistMediaCommand.ToggleFavorite)))
    }
    val onPlaylistSelected: (SharedMediaItemUi) -> Unit = {
        onMediaItemAction(NaviampMediaItemActionRequest(it, NaviampMediaItemCommand.Playlist(NaviampPlaylistMediaCommand.Select)))
    }
    val connection = connectionSettings.connection
    val availableMusicFolders = connection.availableMusicFolders
    val connectionForm = connection.form
    val interfaceSettings = general.interfaceSettings
    val playbackSettings = playback.settings
    val cacheSettings = cache.settings
    var saveSonicPathDialogOpen by remember { mutableStateOf(false) }
    var saveSonicMixDialogOpen by remember { mutableStateOf(false) }
    val routeStateHolder = rememberSaveableStateHolder()
    val albumPlayerColors = rememberNaviampCoverArtPlayerColors(nowPlaying?.coverArtUrl, colors)
    val appBackground = naviampAppBackgroundUi(
        interfaceSettings = interfaceSettings,
        coverArtUrl = nowPlaying?.coverArtUrl,
        albumPlayerColors = albumPlayerColors,
        colors = colors,
    )
    val nowPlayingPlayerColors = animatedNaviampPlayerColors(appBackground.targetPlayerColors)
    val homeScrollState = rememberScrollState()
    val libraryViewportState = rememberNaviampLibraryViewportState()
    val artistDetailScrollState = rememberScrollState()
    val artistAppearanceState = rememberNaviampArtistAppearanceState(artistDetail.selectedArtist?.id)
    val playlistDetailScrollState = rememberScrollState()
    LaunchedEffect(artistDetail.selectedArtist?.id) {
        artistDetailScrollState.scrollTo(0)
    }
    LaunchedEffect(playlistDetail.selectedPlaylist?.id) {
        playlistDetailScrollState.scrollTo(0)
    }
    // Fork (Nazmo): Atrás desde una playlist abierta desde otra (p. ej. la radio de una canción)
    // vuelve a la playlist anterior, no a Inicio.
    LaunchedEffect(playlistDetail.selectedPlaylist?.id) {
        val now = playlistDetail.selectedPlaylist
        val before = ForkUi.lastPlaylist
        when {
            ForkUi.routeJumped -> ForkUi.playlistStack.clear()
            now != null && before != null && before.id != now.id -> ForkUi.playlistStack.add(before)
            now == null && ForkUi.playlistStack.isNotEmpty() -> {
                val back = ForkUi.playlistStack.removeAt(ForkUi.playlistStack.lastIndex)
                actions.mediaActions.onMediaItemAction(back.playlistActionRequest(NaviampPlaylistMediaCommand.Select))
            }
        }
        ForkUi.routeJumped = false
        ForkUi.lastPlaylist = now
    }

    // v55: cachear el último detalle válido para que la animación de salida (fade/slide) no parpadee ni lea null.
    var lastAlbumDetail by remember { mutableStateOf(albumDetail) }
    if (albumDetail.selectedAlbum != null) lastAlbumDetail = albumDetail
    var lastArtistDetail by remember { mutableStateOf(artistDetail) }
    if (artistDetail.selectedArtist != null) lastArtistDetail = artistDetail
    var lastPlaylistDetail by remember { mutableStateOf(playlistDetail) }
    if (playlistDetail.selectedPlaylist != null) lastPlaylistDetail = playlistDetail
    var lastAurralPlaylist by remember { mutableStateOf(home.aurralPlaylist) }
    if (home.aurralPlaylist != null) lastAurralPlaylist = home.aurralPlaylist
    var lastDiscovery by remember { mutableStateOf(home.providerDiscovery) }
    if (home.providerDiscovery != null) lastDiscovery = home.providerDiscovery

    val currentRouteDest: ForkRouteDest = when {
        home.providerDiscovery?.requestsOpen == true || home.forkReview.open -> ForkRouteDest.DiscoveryRequests
        home.providerDiscovery?.let { it.artistPage && it.artistDetail != null } == true ->
            ForkRouteDest.DiscoveryArtist("${home.providerDiscovery.artistDetail?.artist?.id.orEmpty()}:${home.providerDiscovery.releasePage?.release?.id.orEmpty()}")
        home.providerDiscovery?.browser != null -> ForkRouteDest.DiscoveryBrowser(home.providerDiscovery.browser.page)
        albumDetail.selectedAlbum != null -> ForkRouteDest.Album(albumDetail.selectedAlbum.id)
        artistDetail.selectedArtist != null -> ForkRouteDest.Artist(artistDetail.selectedArtist.id)
        playlistDetail.selectedPlaylist != null -> ForkRouteDest.Playlist(playlistDetail.selectedPlaylist.id)
        home.aurralPlaylist != null -> ForkRouteDest.AurralPlaylist(home.aurralPlaylist.playlist.provider + home.aurralPlaylist.playlist.id)
        else -> ForkRouteDest.Tab(selectedRoute)
    }

    val browseContent: @Composable () -> Unit = {
        AnimatedContent(
            targetState = currentRouteDest,
            transitionSpec = {
                val ease = ForkUi.transitionEasing
                val fromDepth = initialState.depth()
                val toDepth = targetState.depth()
                when {
                    toDepth > fromDepth ->
                        (slideInHorizontally(tween(240, easing = ease)) { it / 6 } + fadeIn(tween(220, easing = ease)))
                            .togetherWith(slideOutHorizontally(tween(200, easing = ease)) { -it / 12 } + fadeOut(tween(150)))
                    toDepth < fromDepth ->
                        (slideInHorizontally(tween(240, easing = ease)) { -it / 12 } + fadeIn(tween(220, easing = ease)))
                            .togetherWith(slideOutHorizontally(tween(200, easing = ease)) { it / 6 } + fadeOut(tween(150)))
                    toDepth >= 2 ->
                        (slideInHorizontally(tween(220, easing = ease)) { it / 8 } + fadeIn(tween(200, easing = ease)))
                            .togetherWith(slideOutHorizontally(tween(180, easing = ease)) { -it / 12 } + fadeOut(tween(140)))
                    else ->
                        (fadeIn(tween(190, easing = ease)) + scaleIn(initialScale = 0.985f, animationSpec = tween(190, easing = ease)))
                            .togetherWith(fadeOut(tween(140)))
                }
            },
            label = "fork_route_transition",
        ) { dest ->
        when (dest) {
        ForkRouteDest.DiscoveryRequests -> {
            // Sin Aurral la pantalla se abre igual, solo con «Para revisar».
            ForkAurralRequestsPage(home.providerDiscovery, home.forkRequestNotice, home.forkRequestBusy, home.forkReview, colors, homeActions)
        }
        is ForkRouteDest.AurralPlaylist -> {
            (home.aurralPlaylist ?: lastAurralPlaylist)?.let {
                ForkAurralPlaylistPage(it, home.samplePlayback, colors, homeActions.forkPlaylist)
            }
        }
        is ForkRouteDest.DiscoveryArtist -> {
            val shown = home.providerDiscovery?.takeIf { it.artistPage && it.artistDetail != null } ?: lastDiscovery
            if (shown != null && shown.artistDetail != null) {
                NaviampDiscoveryArtistPage(shown, colors, homeActions, home.samplePlayback)
            }
        }
        is ForkRouteDest.DiscoveryBrowser -> {
            val shown = home.providerDiscovery?.takeIf { it.browser != null } ?: lastDiscovery
            if (shown != null && shown.browser != null) {
                NaviampDiscoveryBrowserUi(shown, colors, homeActions, home.samplePlayback)
            }
        }
        is ForkRouteDest.Album -> {
            val shown = if (albumDetail.selectedAlbum != null) albumDetail else lastAlbumDetail
            val albumId = shown.selectedAlbum?.id
            NaviampAlbumDetailContent(
                colors = colors,
                screen = shown,
                albumPlaybackDefaults = playback.settings.albumDefaults,
                actions = albumDetailActions,
                albumArtworkPreference = general.interfaceSettings.albumArtworkPreference(
                    connectionSettings.currentSourceId,
                    albumId,
                ),
                playlistChoices = playlistChoices,
                playlistActionStatus = playlists.status?.resolve(),
            )
        }
        is ForkRouteDest.Artist -> {
            val shown = if (artistDetail.selectedArtist != null) artistDetail else lastArtistDetail
            NaviampArtistDetailContent(
                colors = colors,
                screen = shown,
                albumCollectionLayout = interfaceSettings.albumCollectionLayout,
                artistPlaylistLayout = interfaceSettings.artistPlaylistLayout,
                artistAppearanceAlbumLayout = interfaceSettings.artistAppearanceAlbumLayout,
                albumSortOrder = interfaceSettings.albumSortOrder,
                groupAlbumsByReleaseType = interfaceSettings.groupAlbumsByReleaseType,
                actions = artistDetailActions,
                playlistChoices = playlistChoices,
                playlistActionStatus = playlists.status?.resolve(),
                scrollState = artistDetailScrollState,
                appearanceState = artistAppearanceState,
            )
        }
        is ForkRouteDest.Playlist -> {
            val shown = if (playlistDetail.selectedPlaylist != null) playlistDetail else lastPlaylistDetail
            NaviampPlaylistDetailContent(
                colors = colors,
                screen = shown,
                actions = playlistDetailActions,
                playlistsActions = playlistsActions,
                playlistChoices = playlistChoices,
                scrollState = playlistDetailScrollState,
            )
        }
        is ForkRouteDest.Tab -> if (dest.route == SharedRoute.Settings) routeStateHolder.SaveableStateProvider(SharedRoute.Settings.name) {
          val settingsPanel: @Composable (Modifier) -> Unit = { panelModifier ->
            NaviampSettingsContent(
                colors = colors,
                modifier = panelModifier,
                desktopShortcutPlatform = uiState.capabilities.desktopShortcutPlatform,
                connectionSettings = connectionSettings,
                general = general,
                playback = playback,
                cache = cache,
                settingsSync = settingsSync,
                connectionActions = connectionActions,
                syncActions = syncActions,
                valueActions = valueActions,
                maintenanceActions = maintenanceActions,
                connect = uiState.connect,
                connectActions = actions.connectActions,
                debugLog = uiState.debugLog,
                shortcutsContent = if (ForkUi.settingsShortcuts) {
                    {
                        ForkSettingsShortcuts(
                            colors = colors,
                            hasAurral = home.providerDiscovery != null,
                            onOpenRequests = homeActions.onDiscoveryRequests,
                            review = home.forkReview,
                            onRefreshReview = homeActions.forkReview.onRefresh,
                            onRouteSelected = { route -> actions.navigationActions.onRouteSelected(route) },
                        )
                    }
                } else null,
            )
          }
          // v55: vista previa en vivo de Inicio al ajustar apariencia/colores/fuente en Ajustes.
          BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
              val sideBySide = maxWidth >= 780.dp
              val previewWidth = maxWidth * 0.44f
              val previewFullHeight = maxHeight
              val previewTopHeight = maxHeight * 0.42f
              val previewScrollState = rememberScrollState()
              val previewCard: @Composable (Modifier) -> Unit = { cardMod ->
                  Box(
                      modifier = cardMod
                          .clip(RoundedCornerShape(14.dp))
                          .border(1.dp, colors.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp)),
                  ) {
                      NaviampAppBackground(
                          background = appBackground,
                          colors = colors,
                          playerColors = nowPlayingPlayerColors,
                      )
                      NaviampFontSizeScope(interfaceSettings.nowPlayingFontSize, interfaceSettings.generalFontSize) {
                          SharedHomeRoute(
                              colors = colors,
                              home = home,
                              discoveryPlayback = home.samplePlayback,
                              actions = homeActions,
                              mediaActions = mediaActions,
                              scrollState = previewScrollState,
                          )
                      }
                      // Absorbe toques en la vista previa para que al ajustar controles no se abra nada por accidente.
                      Box(
                          modifier = Modifier
                              .matchParentSize()
                              .pointerInput(Unit) {
                                  awaitEachGesture {
                                      awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                                  }
                              },
                      )
                      // Etiqueta discreta + muestra rápida del color de acento.
                      Row(
                          horizontalArrangement = Arrangement.spacedBy(6.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          modifier = Modifier
                              .align(Alignment.TopEnd)
                              .padding(8.dp)
                              .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(999.dp))
                              .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(999.dp))
                              .padding(horizontal = 10.dp, vertical = 4.dp),
                      ) {
                          Box(
                              modifier = Modifier
                                  .size(8.dp)
                                  .background(colors.accent, RoundedCornerShape(999.dp)),
                          )
                          Text(
                              "Vista previa",
                              color = Color.White,
                              fontSize = 11.sp,
                              fontWeight = FontWeight.Medium,
                          )
                      }
                  }
              }
              if (sideBySide) {
                  Row(
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                      modifier = Modifier.fillMaxSize(),
                  ) {
                      AnimatedVisibility(
                          visible = ForkUi.settingsLiveHomePreview,
                          enter = fadeIn(tween(220, easing = ForkUi.transitionEasing)) + expandHorizontally(tween(260, easing = ForkUi.transitionEasing)),
                          exit = fadeOut(tween(160)) + shrinkHorizontally(tween(200, easing = ForkUi.transitionEasing)),
                      ) {
                          previewCard(
                              Modifier
                                  .size(width = previewWidth, height = previewFullHeight)
                                  .padding(vertical = 4.dp),
                          )
                      }
                      settingsPanel(Modifier.weight(1f).fillMaxHeight())
                  }
              } else {
                  Column(
                      verticalArrangement = Arrangement.spacedBy(8.dp),
                      modifier = Modifier.fillMaxSize(),
                  ) {
                      AnimatedVisibility(
                          visible = ForkUi.settingsLiveHomePreview,
                          enter = fadeIn(tween(220, easing = ForkUi.transitionEasing)) + expandVertically(tween(260, easing = ForkUi.transitionEasing)),
                          exit = fadeOut(tween(160)) + shrinkVertically(tween(200, easing = ForkUi.transitionEasing)),
                      ) {
                          previewCard(
                              Modifier
                                  .fillMaxWidth()
                                  .height(previewTopHeight)
                                  .padding(horizontal = 4.dp, vertical = 2.dp),
                          )
                      }
                      settingsPanel(Modifier.weight(1f).fillMaxWidth())
                  }
              }
          }
        } else when (dest.route) {
            SharedRoute.Home -> SharedHomeRoute(
                colors = colors,
                home = home,
                discoveryPlayback = home.samplePlayback,
                actions = homeActions,
                mediaActions = mediaActions,
                scrollState = homeScrollState,
            )
            SharedRoute.Playlists -> PullToRefreshRoute(
                isRefreshing = playlists.refreshing,
                onRefresh = playlistsActions.onRefresh,
            ) {
                NaviampPlaylistsContent(
                    colors = colors,
                    screen = playlists,
                    actions = playlistsActions,
                    mediaActions = mediaActions,
                    playlistChoices = playlistChoices,
                )
            }
            SharedRoute.Library -> PullToRefreshRoute(
                isRefreshing = library.selectedCatalog.syncStatus.isSyncing,
                onRefresh = libraryActions.onRefresh,
            ) {
                NaviampLibraryContent(
                    colors = colors,
                    screen = library,
                    actions = libraryActions,
                    mediaActions = mediaActions,
                    viewportState = libraryViewportState,
                )
            }
            SharedRoute.Search -> NaviampSearchContent(
                colors = colors,
                screen = search,
                actions = searchActions,
                mediaActions = mediaActions,
            )
            SharedRoute.ArtistMix -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NaviampPageTitle(stringResource(Res.string.mix_artist_builder_title), colors)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
                ) {
                    ArtistMixBuilderContent(
                        colors = colors,
                        builder = artistMixBuilder,
                        actions = artistMixActions,
                        showPlayMixButton = false,
                        showTitle = false,
                    )
                }
                if (artistMixBuilder.selectedArtists.isNotEmpty()) {
                    PrimaryButton(stringResource(Res.string.mix_play_mix), colors, onClick = artistMixActions.onPlay)
                }
            }
            SharedRoute.AlbumMix -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NaviampPageTitle(stringResource(Res.string.mix_album_builder_title), colors)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
                ) {
                    AlbumMixBuilderContent(
                        colors = colors,
                        builder = albumMixBuilder,
                        actions = albumMixActions,
                        showPlayMixButton = false,
                        showTitle = false,
                    )
                }
                if (albumMixBuilder.selectedAlbums.isNotEmpty()) {
                    PrimaryButton(stringResource(Res.string.mix_play_mix), colors, onClick = albumMixActions.onPlay)
                }
            }
            SharedRoute.GenreMix -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NaviampPageTitle(stringResource(Res.string.mix_genre_builder_title), colors)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
                ) {
                    GenreMixBuilderContent(
                        colors = colors,
                        builder = genreMixBuilder,
                        actions = genreMixActions,
                        showPlayMixButton = false,
                        showTitle = false,
                    )
                }
                if (genreMixBuilder.selectedGenres.isNotEmpty()) {
                    PrimaryButton(stringResource(Res.string.mix_play_mix), colors, onClick = genreMixActions.onPlay)
                }
            }
            SharedRoute.SonicPath -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NaviampPageTitle(stringResource(Res.string.sonic_path_title), colors)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
                ) {
                    SonicPathBuilderContent(
                        colors = colors,
                        builder = sonicPathBuilder,
                        actions = sonicPathActions,
                        showPathActions = false,
                        showTitle = false,
                    )
                }
                if (sonicPathBuilder.hasPath) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = sonicPathActions.onPlay, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.sonic_path_play))
                        }
                        Button(onClick = sonicPathActions.onAddToQueue, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.mix_add_to_queue))
                        }
                        Button(onClick = { saveSonicPathDialogOpen = true }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.common_save))
                        }
                    }
                }
            }
            SharedRoute.SonicMix -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                NaviampPageTitle(stringResource(Res.string.nav_sonic_mix), colors)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
                ) {
                    SonicMixBuilderContent(
                        colors = colors,
                        builder = sonicMixBuilder,
                        actions = sonicMixActions,
                        showMixActions = false,
                        showTitle = false,
                    )
                }
                if (sonicMixBuilder.hasMix) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = sonicMixActions.onPlay, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.mix_play_mix))
                        }
                        Button(onClick = sonicMixActions.onAddToQueue, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.mix_add_to_queue))
                        }
                        Button(onClick = { saveSonicMixDialogOpen = true }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(Res.string.common_save))
                        }
                    }
                }
            }
            SharedRoute.Radio -> PullToRefreshRoute(
                isRefreshing = radio.refreshing,
                onRefresh = radioActions.onRefresh,
            ) {
                NaviampInternetRadioContent(
                    colors = colors,
                    screen = radio,
                    actions = radioActions,
                )
            }
            SharedRoute.Settings -> Unit
            SharedRoute.Downloads -> NaviampDownloadsContent(
                colors = colors,
                screen = downloads,
                actions = downloadsActions,
                playlistChoices = playlistChoices,
                playlistActionStatus = playlists.status?.resolve(),
            )
        }
        }
        }
    }
    var queueSelected by rememberSaveable { mutableStateOf(false) }
    // v28: el "volver a Inicio" de Descargas solo vale mientras sigas en Descargas (o en sus ajustes).
    LaunchedEffect(selectedRoute) {
        if (selectedRoute != SharedRoute.Downloads && selectedRoute != SharedRoute.Settings) ForkUi.downloadsFromHome = false
    }
    LaunchedEffect(selectedRoute, albumDetail.selectedAlbum?.id, artistDetail.selectedArtist?.id, playlistDetail.selectedPlaylist?.id) {
        queueSelected = false
    }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) {
        // v27: cualquier pulsación fuera de un menú ⋮ abierto lo cierra.
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            ForkUi.openMenuDismiss?.let { close -> ForkUi.openMenuDismiss = null; close() }
        }
    }) {
        val wide = supportsPlayerWorkspace(maxWidth.value, maxHeight.value)
        androidx.compose.runtime.SideEffect { ForkUi.wideLayout = wide }
        val layout = interfaceSettings.nowPlaying.wideLayout
        val docked = showFullNowPlaying && nowPlaying != null && wide && layout == WideNowPlayingLayout.Split
        LaunchedEffect(docked) { actions.navigationActions.onPlayerDockedChanged(docked) }
        val forkSetLayout: (WideNowPlayingLayout) -> Unit = {
            valueActions.onInterfaceSettingsChanged(interfaceSettings.copy(nowPlaying = interfaceSettings.nowPlaying.copy(wideLayout = it)))
        }
        // Fork (Nazmo): si se cierra el reproductor o pasa a pantalla completa, la cola deja de estar abierta (y el botón deja de verse verde).
        LaunchedEffect(showFullNowPlaying, layout) {
            if (!showFullNowPlaying || layout == WideNowPlayingLayout.Full) queueSelected = false
        }
        // v27: el estado del botón Cola se actualiza en cuanto cambia (antes dependía de que se redibujara otra cosa).
        LaunchedEffect(queueSelected, showFullNowPlaying, layout) {
            ForkUi.queueOpen = queueSelected && showFullNowPlaying && layout != WideNowPlayingLayout.Full
        }
        androidx.compose.runtime.SideEffect {
            ForkUi.toggleQueue = {
                if (layout == WideNowPlayingLayout.Full) {
                    forkSetLayout(WideNowPlayingLayout.Split)
                    queueSelected = true
                } else {
                    queueSelected = !queueSelected
                }
            }
        }
        if (showFullNowPlaying && nowPlaying != null) {
            NaviampPlayerWorkspace(wide, layout, onLayoutChanged = forkSetLayout, player = { panelLayout ->
                Box(Modifier.fillMaxSize()) {
                    NaviampFontSizeScope(interfaceSettings.nowPlayingFontSize, interfaceSettings.generalFontSize) {
                        FullNowPlaying(nowPlaying, playbackProgress, colors, nowPlayingPlayerColors,
                            visualizerBandsProvider, selectedVisualizer, nowPlayingActions, interfaceSettings.nowPlaying, panelLayout)
                    }
                }
            }, browser = {
              Row(Modifier.fillMaxSize()) {
                ForkNavigationRail(colors, selectedRoute) { route ->
                    ForkUi.routeJumped = true
                    queueSelected = false
                    actions.navigationActions.onRouteSelected(route)
                }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        NaviampReadableContent(
                            colors,
                            keepDarkSurface = true,
                            surfaceOpacity = interfaceSettings.nowPlaying
                                .splitPaneBackgroundOpacityPercent / 100f,
                        ) {
                            AnimatedContent(
                                targetState = queueSelected,
                                transitionSpec = {
                                    fadeIn(tween(180, easing = ForkUi.transitionEasing))
                                        .togetherWith(fadeOut(tween(130)))
                                },
                                label = "fork_queue_toggle",
                            ) { showQueue ->
                                if (showQueue) {
                                    NaviampFontSizeScope(interfaceSettings.nowPlayingFontSize, interfaceSettings.generalFontSize) {
                                        NaviampQueueContent(nowPlaying, playbackProgress, colors, nowPlayingActions)
                                    }
                                } else browseContent()
                            }
                        }
                    }
                }
              }
            })
        } else if (wide) {
            // Fork: en pantalla ancha, barra lateral también antes de reproducir nada.
            Row(Modifier.fillMaxSize()) {
                if (!ForkUi.connectionScreen) ForkNavigationRail(colors, selectedRoute, bottomSpace = ForkUi.bottomOverlay) { route -> ForkUi.routeJumped = true; actions.navigationActions.onRouteSelected(route) }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    NaviampReadableContent(colors, keepDarkSurface = selectedRoute == SharedRoute.Settings, content = browseContent)
                }
            }
        } else {
            NaviampReadableContent(colors, keepDarkSurface = selectedRoute == SharedRoute.Settings, content = browseContent)
        }
    }
    if (saveSonicPathDialogOpen) {
        SaveQueueAsPlaylistDialog(
            colors = colors,
            status = playlists.status?.resolve(),
            title = stringResource(Res.string.misc2_save_path_as_playlist),
            description = stringResource(Res.string.misc2_save_path_as_playlist_description),
            onDismissRequest = { saveSonicPathDialogOpen = false },
            onSave = { name ->
                sonicPathActions.onSaveAsPlaylist(name)
                saveSonicPathDialogOpen = false
            },
        )
    }
    if (saveSonicMixDialogOpen) {
        SaveQueueAsPlaylistDialog(
            colors = colors,
            status = playlists.status?.resolve(),
            title = stringResource(Res.string.misc2_save_mix_as_playlist),
            description = stringResource(Res.string.misc2_save_mix_as_playlist_description),
            onDismissRequest = { saveSonicMixDialogOpen = false },
            onSave = { name ->
                sonicMixActions.onSaveAsPlaylist(name)
                saveSonicMixDialogOpen = false
            },
        )
    }
}

internal fun NaviampNowPlayingActions.withLocalDisplayActions(
    local: NaviampNowPlayingActions,
): NaviampNowPlayingActions = copy(onDisplayAction = local.onDisplayAction)

internal fun NowPlayingUi.withSelectedRemoteOutput(connect: NaviampConnectSettingsUi): NowPlayingUi =
    connect.trustedDevices.filter { it.playbackTarget }.let { targets -> copy(
        connectOutputsAvailable = connect.connectOutputsAvailable,
        remoteOutputDeviceName = connect.selectedPlaybackDeviceName.takeIf {
            connect.playbackDestinationStatus == NaviampConnectPlaybackDestinationUiStatus.Connected &&
                connect.remotePlaybackAuthorityActive
        },
        playbackOutputs = if (targets.isEmpty()) emptyList() else buildList {
            add(
                NaviampPlaybackOutputUi(
                    deviceId = null,
                    displayName = connect.localDeviceName,
                    selected = !connect.remoteOutputSelected,
                ),
            )
            targets.forEach { device ->
                add(
                    NaviampPlaybackOutputUi(
                        deviceId = device.deviceId,
                        displayName = device.displayName,
                        selected = device.deviceId == connect.selectedPlaybackDeviceId,
                        available = device.reconnectAvailable,
                    ),
                )
            }
        },
    ) }

internal fun NaviampNowPlayingActions.withSelectedRemoteOutputAction(
    connect: NaviampConnectSettingsUi,
    connectActions: NaviampConnectSettingsActions?,
): NaviampNowPlayingActions = if (!connect.remoteOutputSelected || connectActions == null) {
    if (connectActions == null) this else copy(onPlaybackOutputSelected = connectActions.onPlaybackDeviceSelected)
} else {
    copy(
        onRemoteOutputAction = connectActions.remoteNowPlayingActions.onRemoteOutputAction,
        onPlaybackOutputSelected = connectActions.onPlaybackDeviceSelected,
    )
}

internal fun NowPlayingUi.withCastOutput(
    cast: NaviampCastOutputUi,
    unavailableLabel: String?,
): NowPlayingUi = copy(
    castAvailable = cast.available,
    castSelected = cast.selected,
    remoteOutputDeviceName = if (cast.selected) cast.selectedTargetName else remoteOutputDeviceName,
    stateLabel = unavailableLabel ?: stateLabel,
    playbackState = playbackState.takeIf { unavailableLabel == null },
    playbackOutputs = if (cast.selected) playbackOutputs.map { it.copy(selected = false) } else playbackOutputs,
)

internal fun NaviampNowPlayingActions.withCastOutputActions(
    cast: NaviampCastOutputUi,
    onPicker: () -> Unit,
    onSelectLocal: () -> Unit,
): NaviampNowPlayingActions = copy(
    onCastPicker = onPicker,
    onRemoteOutputAction = if (cast.selected) onSelectLocal else onRemoteOutputAction,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullToRefreshRoute(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    useScrollContainer: Boolean = false,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
    content: @Composable () -> Unit,
) {
    // v55.1 (Nazmo): en PC no existe gesto de estirar para recargar; evitar el indicador fantasma.
    if (LocalNaviampWindowController.current != null) {
        if (useScrollContainer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState).padding(bottom = ForkUi.bottomOverlay),
            ) {
                content()
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) { content() }
        }
        return
    }
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (useScrollContainer) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState).padding(bottom = ForkUi.bottomOverlay),
            ) {
                content()
            }
        } else {
            content()
        }
    }
}

@Composable
private fun FullNowPlaying(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    colors: NaviampColors,
    playerColors: NaviampPlayerColors,
    visualizerBandsProvider: () -> List<Float>,
    selectedVisualizer: NaviampVisualizer,
    actions: NaviampNowPlayingActions,
    displaySettings: app.naviamp.domain.settings.NowPlayingDisplaySettings,
    panelLayout: NaviampPlayerPanelLayout = NaviampPlayerPanelLayout.Adaptive,
) {
    // Fork: fondo del color de la carátula, oscurecido (como Spotify).
    val forkTint = playerColors.backgroundMid
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(forkTint.mix(Color.Black, 0.30f), forkTint.mix(Color.Black, 0.62f), colors.background),
                ),
            ),
    ) {
        NaviampNowPlayingPanel(
            panelLayout = panelLayout,
            contentInsets = WindowInsets.safeDrawing,
            nowPlaying = nowPlaying,
            playbackProgress = playbackProgress,
            colors = colors,
            visualizerBandsProvider = visualizerBandsProvider,
            selectedVisualizer = selectedVisualizer,
            visualizerColors = playerColors,
            actions = actions,
            displaySettings = displaySettings,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
fun NaviampSettingsContent(
    colors: NaviampColors,
    modifier: Modifier = Modifier,
    desktopShortcutPlatform: app.naviamp.domain.settings.DesktopShortcutPlatform? = null,
    connectionSettings: NaviampConnectionSettingsUi,
    general: NaviampGeneralSettingsUi,
    playback: NaviampPlaybackSettingsUi,
    cache: NaviampCacheSettingsUi,
    settingsSync: NaviampSettingsSyncUi,
    connectionActions: NaviampConnectionSettingsActions,
    syncActions: NaviampSettingsSyncActions,
    valueActions: NaviampSettingsValueActions,
    maintenanceActions: NaviampSettingsMaintenanceActions,
    connect: NaviampConnectSettingsUi = NaviampConnectSettingsUi(),
    connectActions: NaviampConnectSettingsActions? = null,
    debugLog: NaviampDebugLogSummaryUi = NaviampDebugLogSummaryUi(),
    shortcutsContent: (@Composable () -> Unit)? = null,
) {
    val connection = connectionSettings.connection
    NaviampSharedSettingsContent(
        colors = colors,
        modifier = modifier,
        shortcutsContent = shortcutsContent,
        interfaceSettings = general.interfaceSettings,
        playbackSettings = playback.settings,
        cacheSettings = cache.settings,
        diagnostics = cache.diagnostics,
        downloadsDiagnostics = cache.downloadsDiagnostics,
        audioCacheDiagnostics = cache.audioCacheDiagnostics,
        about = general.about,
        savedConnections = connection.savedConnections,
        isConnectionFormOpen = connection.editingConnection,
        editingSavedConnection = connection.editingSavedConnection,
        isConnecting = connection.isConnecting,
        connectionStatus = connection.status?.text(),
        connectionStatusIsError = connection.statusIsError,
        connectionErrorOccurrence = connection.errorOccurrence,
        settingsSyncStatus = settingsSync.statusText(),
        availableMusicFolders = connection.availableMusicFolders,
        musicFoldersStatus = if (connection.musicFoldersLoadFailed) stringResource(Res.string.connection_music_folders_failed) else null,
        connectionForm = connection.form,
        saveWithoutReconnect = connection.saveWithoutReconnect,
        hasSavedConnection = connection.hasSavedConnection,
        supportsReplayGain = playback.replayGainAvailable,
        supportsGapless = playback.gaplessAvailable,
        supportsCrossfade = playback.crossfadeAvailable,
        supportsStereoDownmix = playback.stereoDownmixAvailable,
        supportsEqualizer = playback.equalizerAvailable,
        supportsAudioOutputDeviceSelection = playback.audioOutputDeviceSelectionAvailable,
        audioOutputDevices = playback.audioOutputDevices,
        supportsSonicSimilarity = playback.sonicSimilarityAvailable,
        similarityTest = playback.similarityTest.takeIf { it.sourceId == connectionSettings.currentSourceId }
            ?: NaviampSimilarityTestUi(),
        radioDiagnostics = playback.radioDiagnostics,
        categoryRequest = general.categoryRequest,
        onCategoryRequestShown = maintenanceActions.onCategoryRequestShown,
        onTestSimilarity = maintenanceActions.onTestSimilarity.takeIf {
            connectionSettings.currentSourceId != null && playback.similarityDiagnosticsAvailable
        },
        connectionCapabilities = connectionSettings.capabilities,
        showMobileNetworkQuality = playback.showMobileNetworkQuality,
        downloadBytes = playback.downloadBytes,
        downloadLocations = cache.downloadLocations,
        audioCacheLocations = cache.audioCacheLocations,
        selectedDownloadLocationId = cache.selectedDownloadLocationId,
        selectedAudioCacheLocationId = cache.selectedAudioCacheLocationId,
        onEditConnection = connectionActions.onEditCurrentConnection,
        onNewConnection = connectionActions.onNewConnection,
        onEditSavedConnection = connectionActions.onEditConnection,
        onConnectSavedConnection = connectionActions.onConnectSavedConnection,
        onDeleteSavedConnection = connectionActions.onDeleteConnection,
        onImportSettingsSyncFile = syncActions.onImportFile.takeIf { settingsSync.available },
        onChooseSettingsSyncFolder = syncActions.onChooseFolder.takeIf { settingsSync.available },
        onSyncSettingsNow = syncActions.onExport.takeIf { settingsSync.available },
        onExportSettingsSyncFolder = syncActions.onExportFolder.takeIf { settingsSync.available },
        settingsSyncAutoExportEnabled = settingsSync.autoExportEnabled,
        onSettingsSyncAutoExportChanged = syncActions.onAutoExportChanged.takeIf { settingsSync.available },
        onConnectionFormChanged = connectionActions.onFormChanged,
        onChooseServerCertificate = connectionActions.onChooseServerCertificate,
                            onChooseCompanionServerCertificate = connectionActions.onChooseCompanionServerCertificate,
                            onChooseCompanionClientCertificate = connectionActions.onChooseCompanionClientCertificate,
        onChooseClientCertificate = connectionActions.onChooseClientCertificate,
        onConnect = connectionActions.onConnect,
        onCancelConnectionForm = connectionActions.onCancelConnectionForm,
        onInterfaceSettingsChanged = valueActions.onInterfaceSettingsChanged,
        onPlaybackSettingsChanged = valueActions.onPlaybackSettingsChanged,
        onPlaybackSettingsChangedAndRedownload = valueActions.onPlaybackSettingsChangedAndRedownload,
        onCacheSettingsChanged = valueActions.onCacheSettingsChanged,
        onDownloadLocationChanged = valueActions.onDownloadLocationChanged,
        onAudioCacheLocationChanged = valueActions.onAudioCacheLocationChanged,
        onClearCache = maintenanceActions.onClearCache,
        onClearLibrary = maintenanceActions.onClearLibrary,
        onRefreshLibrary = maintenanceActions.onRefreshLibrary,
        onResetDatabase = maintenanceActions.onResetDatabase,
        onOpenStatsForNerds = maintenanceActions.onOpenStatsForNerds,
        debugLog = debugLog,
        onOpenDebugReport = maintenanceActions.onOpenDebugReport,
        onClearDebugLog = maintenanceActions.onClearDebugLog,
        showSoftwareVolumePreference = playback.softwareVolumeControlAvailable,
        supportsResumeOnOutputReconnect = playback.resumeOnOutputReconnectAvailable,
        showTooltipPreference = playback.hoverTooltipsAvailable,
        desktopShortcutPlatform = desktopShortcutPlatform,
        globalShortcutStatuses = general.globalShortcutStatuses,
        connect = connect,
        connectActions = connectActions,
    )
}

@Composable
private fun PlaceholderRoute(colors: NaviampColors, route: SharedRoute) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(route.label), color = colors.primaryText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        PlaceholderTile("This screen is wired into the shared shell and ready for the desktop panel extraction.", colors)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NaviampMiniNowPlaying(
    nowPlaying: NowPlayingUi,
    colors: NaviampColors,
    onOpen: () -> Unit,
    actions: NaviampNowPlayingActions,
    modifier: Modifier = Modifier,
) {
    // Fork: mini reproductor flotante estilo Spotify, con el color de la carátula.
    var forkTint by remember { mutableStateOf(Color(0xFF2A2A2A)) }
    LaunchedEffect(nowPlaying.coverArtUrl) {
        val url = nowPlaying.coverArtUrl ?: return@LaunchedEffect
        runCatching { naviampCoverArtPlayerColors(url, colors) }.getOrNull()?.let { palette ->
            forkTint = palette.backgroundMid.mix(Color.Black, 0.28f)
        }
    }
    // v47: el color cambia con suavidad entre canciones, y el fondo lleva un degradado con brillo (estilo Spotify).
    val forkTintAnim by androidx.compose.animation.animateColorAsState(forkTint, androidx.compose.animation.core.tween(600))
    val forkA = ForkUi.miniOpacity
    // Tamaño fijo, como la burbuja de Spotify: no crece con el tamaño de letra del sistema.
    val forkFontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(
                        forkTintAnim.mix(Color.White, 0.10f).copy(alpha = forkA),
                        forkTintAnim.copy(alpha = forkA),
                        forkTintAnim.mix(Color.Black, 0.25f).copy(alpha = forkA),
                    ),
                    start = androidx.compose.ui.geometry.Offset.Zero,
                    end = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f * forkA), RoundedCornerShape(8.dp))
            .padding(start = 7.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen),
        ) {
            NaviampCoverArt(nowPlaying.coverArtUrl, colors, 50.dp, 5.dp, mediaKind = if (nowPlaying.isLive) SharedMediaItemKind.RadioStation else SharedMediaItemKind.Track)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Text(
                    naviampMediaText(nowPlaying.displayTitle()).ifBlank { stringResource(Res.string.misc2_queue_is_empty) },
                    color = colors.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold,
                    fontSize = (15.5f / forkFontScale).sp,
                    lineHeight = (19f / forkFontScale).sp,
                )
                Text(
                    naviampMediaText(nowPlaying.displaySubtitle()).ifBlank { stringResource(Res.string.misc2_nothing_playing) },
                    color = colors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = (14f / forkFontScale).sp,
                    lineHeight = (17f / forkFontScale).sp,
                )
                ForkElsewhereNote(colors, size = (13f / forkFontScale).sp)
            }
        }
        NaviampPlaybackDirection { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        // Fork (Nazmo): toque = me gusta; mantener pulsado = añadir a playlist.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(46.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .combinedClickable(
                    enabled = nowPlaying.canFavorite,
                    onLongClick = { actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist) },
                    onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                ),
        ) {
            Icon(
                if (nowPlaying.favoriteActive) NaviampTransportIcons.HeartFilled else NaviampTransportIcons.Heart,
                contentDescription = "Me gusta",
                tint = if (nowPlaying.favoriteActive) colors.favorite else colors.primaryText,
                modifier = Modifier.size(24.dp),
            )
        }
        MiniPlayerIconButton(
            colors = colors,
            enabled = nowPlaying.canPlayPause,
            icon = if (nowPlaying.isPlaying) NaviampTransportIcons.Pause else NaviampTransportIcons.Play,
            contentDescription = stringResource(if (nowPlaying.isPlaying) Res.string.transport_pause else Res.string.transport_play),
            onClick = {
                if (nowPlaying.isPlaying) {
                    actions.playback(NowPlayingPlaybackAction.Pause)
                } else if (nowPlaying.isPaused) {
                    actions.playback(NowPlayingPlaybackAction.Resume)
                } else {
                    actions.playback(NowPlayingPlaybackAction.PlayCurrent)
                }
            },
            size = 46.dp,
        )
        MiniPlayerIconButton(
            colors = colors,
            enabled = nowPlaying.hasNext,
            icon = NaviampTransportIcons.Next,
            contentDescription = stringResource(Res.string.transport_next),
            onClick = { actions.playback(NowPlayingPlaybackAction.Next) },
            size = 46.dp,
        )
        } }
    }
}


// Fork: accesos a las pantallas quitadas de la barra inferior, arriba del todo en Ajustes.
// Decisión 1A: con Aurral activo, sustituir Descargas por Solicitudes (Solicitudes · Biblioteca · Radio).
@Composable
private fun ForkSettingsShortcuts(
    colors: NaviampColors,
    hasAurral: Boolean,
    onOpenRequests: () -> Unit,
    review: ForkReviewUi,
    onRefreshReview: () -> Unit,
    onRouteSelected: (SharedRoute) -> Unit,
) {
    // Al entrar en Ajustes se vuelve a mirar cuántas quedan por revisar.
    LaunchedEffect(Unit) { onRefreshReview() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
    ) {
        if (hasAurral || review.visible) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.controlSurface)
                    .forkSoftClick { onOpenRequests() }
                    .padding(vertical = 12.dp),
            ) {
                Icon(NaviampIcons.Queue, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
                Text(if (review.pending > 0) "Solicitudes (${review.pending})" else "Solicitudes", color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        } else {
            val downloads = SharedRoute.Downloads
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.controlSurface)
                    .forkSoftClick { onRouteSelected(downloads) }
                    .padding(vertical = 12.dp),
            ) {
                Icon(downloads.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
                Text(stringResource(downloads.label), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        listOf(SharedRoute.Library, SharedRoute.Radio).forEach { route ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.controlSurface)
                    .forkSoftClick { onRouteSelected(route) }
                    .padding(vertical = 12.dp),
            ) {
                Icon(route.icon, contentDescription = null, tint = colors.accent, modifier = Modifier.size(24.dp))
                Text(stringResource(route.label), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

private sealed interface ForkRouteDest {
    data object DiscoveryRequests : ForkRouteDest
    data class DiscoveryArtist(val key: String) : ForkRouteDest
    data class DiscoveryBrowser(val page: app.naviamp.domain.provider.DiscoveryBrowsePage) : ForkRouteDest
    data class Album(val id: String) : ForkRouteDest
    data class Artist(val id: String) : ForkRouteDest
    data class Playlist(val id: String) : ForkRouteDest
    data class AurralPlaylist(val id: String) : ForkRouteDest
    data class Tab(val route: SharedRoute) : ForkRouteDest

    fun depth(): Int = when (this) {
        DiscoveryRequests -> 3
        is DiscoveryArtist, is DiscoveryBrowser, is Album, is Artist, is Playlist, is AurralPlaylist -> 2
        is Tab -> when (route) {
            SharedRoute.Home, SharedRoute.Search, SharedRoute.Playlists, SharedRoute.Settings -> 0
            else -> 1
        }
    }
}
