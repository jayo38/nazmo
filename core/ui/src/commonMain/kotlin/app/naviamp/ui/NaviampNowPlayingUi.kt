package app.naviamp.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlin.math.abs
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.waveform.playbackFraction
import app.naviamp.domain.waveform.cleanWaveformAmplitudes
import app.naviamp.domain.waveform.seekSecondsForFraction
import app.naviamp.domain.lyrics.LyricsTiming
import app.naviamp.domain.playback.PlaybackProgress
import app.naviamp.domain.playback.SleepTimerRequest
import app.naviamp.domain.settings.LyricsDisplayPreference
import app.naviamp.domain.settings.NowPlayingDisplaySettings
import app.naviamp.domain.settings.TrackSwipeAction
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import app.naviamp.ui.generated.resources.Res
import app.naviamp.ui.generated.resources.*
import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.unit.IntOffset

enum class NaviampRepeatMode {
    Off,
    Queue,
    Track,
}

internal fun naviampRepeatIcon(mode: NaviampRepeatMode): ImageVector =
    if (mode == NaviampRepeatMode.Track) NaviampTransportIcons.RepeatOne else NaviampTransportIcons.Repeat

/** Off is still actionable; its visual treatment must not imply an unavailable control. */
internal fun naviampTransportIconTint(
    colors: NaviampColors,
    enabled: Boolean,
    inactive: Boolean,
    lightSurface: Boolean = false,
): Color {
    val foreground = if (lightSurface) colors.background else colors.primaryText
    return foreground.copy(alpha = when {
        !enabled -> 0.32f
        inactive -> 0.55f
        else -> 1f
    })
}

enum class NaviampNowPlayingTab {
    BackTo,
    UpNext,
    Related,
}

@Composable
internal fun NaviampQueueContent(nowPlaying: NowPlayingUi, playbackProgress: StateFlow<PlaybackProgress>?,
    colors: NaviampColors, actions: NaviampNowPlayingActions) {
    var tab by remember { mutableStateOf(NaviampNowPlayingTab.UpNext) }
    NowPlayingSidePanel(nowPlaying, playbackProgress, colors, tab, { tab = it },
        showStationList = nowPlaying.isLive, showLyrics = false, compactQueueRows = true,
        actions = actions, modifier = Modifier.fillMaxSize())
}

data class NaviampNowPlayingItemUi(
    val id: String,
    val title: String,
    val subtitle: String,
    /** The subtitle in the selected language, shown instead of [subtitle] when set. */
    val subtitleLabel: NaviampLabel? = null,
    val meta: String = "",
    /** A sonic match, worded with its percentage in the selected language in place of [meta]. */
    val matchPercent: Int? = null,
    val coverArtUrl: String? = null,
    val favoriteActive: Boolean = false,
    val hasAlbum: Boolean = false,
    val hasArtist: Boolean = false,
    val artistCredits: List<SharedArtistCreditUi> = emptyList(),
    val playNextPriority: Boolean = false,
    val actionTarget: NowPlayingItemTarget? = null,
    val mediaKind: SharedMediaItemKind = SharedMediaItemKind.Track,
)

data class NaviampNowPlayingActions(
    val onPlaybackAction: (NowPlayingPlaybackActionRequest) -> Unit,
    val onDisplayAction: (NowPlayingDisplayActionRequest) -> Unit,
    val onCurrentTrackAction: (NowPlayingCurrentTrackUiActionRequest) -> Unit,
    val onQueueAction: (NowPlayingQueueActionRequest) -> Unit,
    val onSleepTimerAction: (NowPlayingSleepTimerActionRequest) -> Unit,
    val onSelectionAction: (NowPlayingSelectionActionRequest) -> Unit,
    val onQueueItemAction: (NowPlayingItemActionRequest) -> Unit,
    val onRemoteOutputAction: () -> Unit = {},
    val onCastPicker: () -> Unit = {},
    val onPlaybackOutputSelected: (String?) -> Unit = {},
    val onPlaylistMembershipToggled: (String) -> Unit = {},
    val onMembershipPlaylistCreated: (String) -> Unit = {},
    val onPlaylistMembershipRetried: () -> Unit = {},
    val onPlaylistMembershipApplied: () -> Unit = {},
    val onPlaylistMembershipDismissed: () -> Unit = {},
    val onCreateRadioDj: () -> Unit = {},
    val onFindInAurral: (String, String, String) -> Unit = { _, _, _ -> },
    /** Null hides the action on surfaces that cannot start local discovery. */
    val onPlaySomethingNew: (() -> Unit)? = null,
) {
    fun playback(action: NowPlayingPlaybackAction) {
        onPlaybackAction(NowPlayingPlaybackActionRequest(action))
    }

    fun seek(seconds: Double) {
        onPlaybackAction(NowPlayingPlaybackActionRequest(NowPlayingPlaybackAction.Seek, seekSeconds = seconds))
    }

    fun changeVolume(volumePercent: Int) {
        onPlaybackAction(
            NowPlayingPlaybackActionRequest(
                NowPlayingPlaybackAction.ChangeVolume,
                volumePercent = volumePercent,
            ),
        )
    }

    fun display(action: NowPlayingDisplayAction) {
        onDisplayAction(NowPlayingDisplayActionRequest(action))
    }

    fun changeLyricsOffset(offsetMillis: Int) {
        onDisplayAction(
            NowPlayingDisplayActionRequest(
                NowPlayingDisplayAction.ChangeLyricsOffset,
                lyricsOffsetMillis = offsetMillis,
            ),
        )
    }

    fun selectLyricsDisplayTiming(preference: LyricsDisplayPreference) {
        onDisplayAction(
            NowPlayingDisplayActionRequest(
                NowPlayingDisplayAction.SelectLyricsDisplayTiming,
                lyricsDisplayPreference = preference,
            ),
        )
    }

    fun selectVisualizer(visualizer: NaviampVisualizer) {
        onDisplayAction(
            NowPlayingDisplayActionRequest(
                NowPlayingDisplayAction.SelectVisualizer,
                visualizer = visualizer,
            ),
        )
    }

    fun cycleVisualizer(direction: VisualizerCycleDirection) {
        onDisplayAction(
            NowPlayingDisplayActionRequest(
                NowPlayingDisplayAction.CycleVisualizer,
                visualizerDirection = direction,
            ),
        )
    }

    fun selectRadioDj(djId: String?) {
        onDisplayAction(
            NowPlayingDisplayActionRequest(
                NowPlayingDisplayAction.SelectRadioDj,
                radioDjId = djId,
            ),
        )
    }

    fun currentTrack(
        action: NowPlayingCurrentTrackAction,
        playlistChoice: NaviampPlaylistChoiceUi? = null,
        playlistName: String? = null,
        rating: Int? = null,
        artistCredit: SharedArtistCreditUi? = null,
    ) {
        onCurrentTrackAction(
            NowPlayingCurrentTrackUiActionRequest(
                action = action,
                playlistChoice = playlistChoice,
                playlistName = playlistName,
                rating = rating,
                artistId = artistCredit?.id,
                artistName = artistCredit?.name,
            ),
        )
    }

    fun saveQueueAsPlaylist(name: String) {
        onQueueAction(NowPlayingQueueActionRequest(NowPlayingQueueAction.SaveQueueAsPlaylist, playlistName = name))
    }

    fun removeFromQueue(index: Int, item: NaviampNowPlayingItemUi? = null) {
        onQueueAction(
            NowPlayingQueueActionRequest(
                NowPlayingQueueAction.RemoveFromQueue,
                queueIndex = index,
                sourceTarget = item?.actionTarget,
            ),
        )
    }

    fun moveQueueItem(
        fromIndex: Int, toIndex: Int, item: NaviampNowPlayingItemUi? = null,
        expectedQueue: app.naviamp.domain.queue.PlaybackQueue? = null,
    ) {
        onQueueAction(
            NowPlayingQueueActionRequest(
                action = NowPlayingQueueAction.MoveQueueItem,
                queueIndex = fromIndex,
                destinationQueueIndex = toIndex,
                sourceTarget = item?.actionTarget,
                expectedQueue = expectedQueue,
            ),
        )
    }

    fun emptyQueue() {
        onQueueAction(NowPlayingQueueActionRequest(NowPlayingQueueAction.EmptyQueue))
    }

    fun selectSleepTimer(request: SleepTimerRequest) {
        onSleepTimerAction(NowPlayingSleepTimerActionRequest(NowPlayingSleepTimerAction.Select, request))
    }

    fun cancelSleepTimer() {
        onSleepTimerAction(NowPlayingSleepTimerActionRequest(NowPlayingSleepTimerAction.Cancel))
    }

    fun selectItem(item: NaviampNowPlayingItemUi, action: NowPlayingSelectionAction) {
        onSelectionAction(NowPlayingSelectionActionRequest(item, action))
    }
}

@Composable
fun NaviampNowPlayingPanel(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>? = null,
    colors: NaviampColors,
    actions: NaviampNowPlayingActions,
    displaySettings: NowPlayingDisplaySettings = NowPlayingDisplaySettings(),
    modifier: Modifier = Modifier,
    visualizerBandsProvider: () -> List<Float> = { nowPlaying.visualizerFrame?.bands.orEmpty() },
    selectedVisualizer: NaviampVisualizer = NaviampVisualizer.AudioSphere,
    visualizerColors: NaviampPlayerColors = NaviampPlayerColors.fallback(colors),
    panelLayout: NaviampPlayerPanelLayout = NaviampPlayerPanelLayout.Adaptive,
    contentInsets: WindowInsets = WindowInsets(0),
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val wide = maxWidth >= 780.dp && panelLayout != NaviampPlayerPanelLayout.Standalone
        val filled = useFilledNowPlayingArtwork(displaySettings.fillArtworkArea,
            nowPlaying.visualizerVisible && nowPlaying.visualizerAvailable,
            nowPlaying.lyricsVisible && !nowPlaying.isLive && wide, wide, panelLayout)
        NaviampNowPlayingPanelContent(
            nowPlaying, playbackProgress, colors, actions, displaySettings,
            Modifier.fillMaxSize().then(if (filled) Modifier else
                Modifier.naviampContentInsets(contentInsets, WindowInsets(0))),
            visualizerBandsProvider, selectedVisualizer, visualizerColors, panelLayout,
            filled, contentInsets,
        )
    }
}

@Composable
private fun NaviampNowPlayingPanelContent(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>? = null,
    colors: NaviampColors,
    actions: NaviampNowPlayingActions,
    displaySettings: NowPlayingDisplaySettings = NowPlayingDisplaySettings(),
    modifier: Modifier = Modifier,
    visualizerBandsProvider: () -> List<Float> = { nowPlaying.visualizerFrame?.bands.orEmpty() },
    selectedVisualizer: NaviampVisualizer = NaviampVisualizer.AudioSphere,
    visualizerColors: NaviampPlayerColors = NaviampPlayerColors.fallback(colors),
    panelLayout: NaviampPlayerPanelLayout = NaviampPlayerPanelLayout.Adaptive,
    filled: Boolean,
    contentInsets: WindowInsets,
) {
    var selectedTab by remember(nowPlaying.id, nowPlaying.isLive) { mutableStateOf(NaviampNowPlayingTab.UpNext) }
    var saveQueueDialogOpen by remember { mutableStateOf(false) }
    val openPlaylistMembership: (NaviampNowPlayingItemUi) -> Unit = { item ->
        if (item.id == nowPlaying.id) {
            actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist)
        } else {
            actions.onQueueItemAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToPlaylist))
        }
    }
    val showStationList = nowPlaying.isLive
    val progressStableNowPlaying = rememberProgressStableNowPlaying(nowPlaying)
    val sidePanelHeight = 340.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .heightIn(min = 300.dp),
    ) {
        val wideLayout = maxWidth >= 780.dp && panelLayout != NaviampPlayerPanelLayout.Standalone
        val artSizeDefault = if (panelLayout == NaviampPlayerPanelLayout.Standalone) {
            (maxWidth - 48.dp).coerceIn(170.dp, 500.dp)
        } else 286.dp
        val viewportMaxWidth = maxWidth
        val viewportMaxHeight = maxHeight
        val compactStackLayout = !wideLayout && viewportMaxHeight < CompactNowPlayingStackBreakpoint
        val stackedArtSize = ((viewportMaxHeight * 0.48f) - 18.dp)
            .coerceIn(150.dp, artSizeDefault)
        val splitArtSize = ((viewportMaxHeight / 2f) - 28.dp)
            .coerceIn(170.dp, artSizeDefault)
        val artSize = when {
            wideLayout -> {
                val preferredArtSize = ((viewportMaxHeight / 2f) - 28.dp).coerceIn(170.dp, artSizeDefault)
                val maximumArtSize = (
                    viewportMaxHeight -
                        WideNowPlayingDetailsMinHeight -
                        NowPlayingArtShadowMargin * 2 -
                        WideNowPlayingDetailsTopPadding
                    ).coerceAtLeast(WideNowPlayingArtMinHeight)
                preferredArtSize.coerceAtMost(maximumArtSize)
            }
            compactStackLayout -> stackedArtSize
            maxWidth < 380.dp -> splitArtSize
            !wideLayout -> splitArtSize
            else -> artSizeDefault
        }
        val wideDetailsHeight = if (wideLayout) {
            (
                viewportMaxHeight -
                    artSize -
                    NowPlayingArtShadowMargin * 2 -
                    WideNowPlayingDetailsTopPadding
                ).coerceAtLeast(WideNowPlayingDetailsMinHeight)
        } else {
            Dp.Unspecified
        }

        if (filled) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NaviampFilledNowPlayingArtwork(
                    url = nowPlaying.coverArtUrl, colors = colors,
                    mediaKind = if (nowPlaying.isLive) SharedMediaItemKind.RadioStation else SharedMediaItemKind.Track,
                    modifier = Modifier.fillMaxWidth().height(viewportMaxHeight),
                    onArtworkClick = if (nowPlaying.visualizerAvailable) {
                        { actions.display(NowPlayingDisplayAction.ToggleVisualizer) }
                    } else null,
                ) {
                    BoxWithConstraints(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .naviampContentInsets(contentInsets, WindowInsets(0))) {
                        NowPlayingDetails(
                            nowPlaying = progressStableNowPlaying, playbackProgress = playbackProgress,
                            colors = colors, playerColors = visualizerColors, actions = actions,
                            selectedVisualizer = selectedVisualizer, displaySettings = displaySettings,
                            onOpenPlaylistDialog = openPlaylistMembership,
                            onOpenSaveQueueDialog = { saveQueueDialogOpen = true },
                            mobileLayout = true, filledArtworkLayout = true,
                            compactLayout = viewportMaxHeight < 500.dp,
                            compactSizing = maxWidth < 380.dp,
                            matchVolumeToTransportWidth = true,
                            modifier = Modifier.fillMaxWidth().heightIn(max = viewportMaxHeight)
                                .verticalScroll(rememberScrollState()).padding(16.dp),
                        )
                    }
                }
                NowPlayingSidePanel(progressStableNowPlaying, playbackProgress, colors,
                    selectedTab, { selectedTab = it }, showStationList = showStationList,
                    showLyrics = false, actions = actions,
                    modifier = Modifier.fillMaxWidth().height(sidePanelHeight).padding(horizontal = 14.dp))
            }
        } else if (wideLayout && panelLayout == NaviampPlayerPanelLayout.Full) {
            // Fork: reproductor grande estilo Spotify. En el centro solo la carátula y el título
            // (o solo la letra); abajo, una barra con todo: valoración | transporte + progreso | botones + volumen.
            val forkTint = visualizerColors.backgroundMid
            Column(
                Modifier
                    .fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(forkTint.mix(Color.Black, 0.30f), forkTint.mix(Color.Black, 0.62f), colors.background),
                        ),
                    ),
            ) {
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (nowPlaying.lyricsVisible) {
                        LyricsPanel(nowPlaying, playbackProgress, colors,
                            onSeek = actions::seek, onOffsetChanged = actions::changeLyricsOffset,
                            onDisplayTimingSelected = actions::selectLyricsDisplayTiming,
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = 920.dp)
                                .fillMaxWidth()
                                .testTag("full-lyrics"),
                            largePresentation = true)
                    } else {
                        val forkArtSize = minOf(maxHeight - 92.dp - ForkTopBarHeight, maxWidth * 0.6f).coerceAtLeast(160.dp)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            ForkPcTopName(nowPlaying, colors)
                            Box(Modifier.testTag("full-album-art")) {
                                NowPlayingArtSurface(
                                    nowPlaying = progressStableNowPlaying, playbackProgress = playbackProgress,
                                    coverArtUrl = nowPlaying.coverArtUrl, colors = colors, size = forkArtSize,
                                    cornerRadius = 10.dp, visualizerVisible = nowPlaying.visualizerVisible,
                                    visualizerAvailable = nowPlaying.visualizerAvailable,
                                    visualizerBandsProvider = visualizerBandsProvider, selectedVisualizer = selectedVisualizer,
                                    visualizerColors = visualizerColors, visualizerActive = nowPlaying.isPlaying,
                                    tempoBpm = nowPlaying.bpm,
                                    onToggleVisualizer = { actions.display(NowPlayingDisplayAction.ToggleVisualizer) },
                                    onVisualizerSelected = actions::selectVisualizer,
                                    onVisualizerSwiped = actions::cycleVisualizer,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.widthIn(max = forkArtSize + 240.dp).testTag("full-track-info"),
                            ) {
                                Text(
                                    naviampMediaText(nowPlaying.displayTitle()),
                                    color = colors.primaryText, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                )
                                Text(
                                    naviampMediaText(nowPlaying.displaySubtitle()),
                                    color = colors.secondaryText, fontSize = 16.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                                    modifier = Modifier.clickable(enabled = !nowPlaying.isLive) {
                                        actions.currentTrack(NowPlayingCurrentTrackAction.GoToArtist)
                                    },
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .testTag("full-art-controls"),
                ) {
                    NowPlayingDetails(
                        nowPlaying, playbackProgress, colors, visualizerColors, actions, selectedVisualizer,
                        displaySettings, openPlaylistMembership, { saveQueueDialogOpen = true },
                        showProgress = false, showIdentity = false, showCollapse = false,
                        forkPart = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1.6f),
                    ) {
                        NowPlayingDetails(
                            nowPlaying, playbackProgress, colors, visualizerColors, actions, selectedVisualizer,
                            displaySettings, openPlaylistMembership, { saveQueueDialogOpen = true },
                            mobileLayout = true, showProgress = false, showIdentity = false, showCollapse = false,
                            forkPart = 2,
                        )
                        Box(Modifier.widthIn(max = 720.dp)) {
                            NowPlayingProgressRow(nowPlaying, playbackProgress,
                                nowPlaying.canSeek && !nowPlaying.isLive, colors, colors,
                                12.sp, 46.dp, actions::seek, thinLine = true)
                        }
                    }
                    NowPlayingDetails(
                        nowPlaying, playbackProgress, colors, visualizerColors, actions, selectedVisualizer,
                        displaySettings, openPlaylistMembership, { saveQueueDialogOpen = true },
                        showProgress = false, showIdentity = false, showCollapse = false,
                        showWindowFullscreen = false,
                        forkPart = 3,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        } else if (wideLayout) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight(),
                ) {
                    NowPlayingArtSurface(
                        nowPlaying = if (nowPlaying.visualizerVisible) nowPlaying else progressStableNowPlaying,
                        playbackProgress = playbackProgress,
                        coverArtUrl = nowPlaying.coverArtUrl,
                        colors = colors,
                        size = artSize,
                        cornerRadius = 8.dp,
                        visualizerVisible = nowPlaying.visualizerVisible,
                        visualizerAvailable = nowPlaying.visualizerAvailable,
                        visualizerBandsProvider = visualizerBandsProvider,
                        selectedVisualizer = selectedVisualizer,
                        visualizerColors = visualizerColors,
                        visualizerActive = nowPlaying.isPlaying,
                        tempoBpm = nowPlaying.bpm,
                        onToggleVisualizer = { actions.display(NowPlayingDisplayAction.ToggleVisualizer) },
                        onVisualizerSelected = actions::selectVisualizer,
                        onVisualizerSwiped = actions::cycleVisualizer,
                    )
                    NowPlayingDetails(
                        nowPlaying = nowPlaying,
                        playbackProgress = playbackProgress,
                        colors = colors,
                        playerColors = visualizerColors,
                        actions = actions,
                        selectedVisualizer = selectedVisualizer,
                        displaySettings = displaySettings,
                        onOpenPlaylistDialog = openPlaylistMembership,
                        onOpenSaveQueueDialog = { saveQueueDialogOpen = true },
                        compactLayout = viewportMaxHeight < 640.dp,
                        showWindowFullscreen = true,
                        matchVolumeToTransportWidth = true,
                        availableHeight = (wideDetailsHeight - WideNowPlayingDetailsTopPadding)
                            .coerceAtLeast(WideNowPlayingDetailsMinHeight - WideNowPlayingDetailsTopPadding),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(wideDetailsHeight)
                            .padding(top = WideNowPlayingDetailsTopPadding),
                    )
                }
                NowPlayingSidePanel(
                    nowPlaying = if (nowPlaying.lyricsVisible) nowPlaying else progressStableNowPlaying,
                    playbackProgress = playbackProgress,
                    colors = colors,
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    showStationList = showStationList,
                    showLyrics = nowPlaying.lyricsVisible,
                    compactQueueRows = true,
                    actions = actions,
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight(),
                )
            }
        } else {
            val viewportHeight = maxHeight
            val compactWidthSizing = maxWidth < 380.dp
            val scrollState = rememberScrollState()
            val coroutineScope = rememberCoroutineScope()
            fun scrollToPlayer() {
                coroutineScope.launch { scrollState.animateScrollTo(0) }
            }
            val itemActions = actions.copy(
                onSelectionAction = {
                    actions.onSelectionAction(it)
                    scrollToPlayer()
                },
            )
            val forkTopBar = panelLayout != NaviampPlayerPanelLayout.Standalone
            val forkTopBarContent: @Composable () -> Unit = {
                ForkPlayerTopBar(
                    nowPlaying = nowPlaying,
                    colors = colors,
                    onCollapse = { actions.display(NowPlayingDisplayAction.Collapse) },
                ) {
                    NowPlayingDetails(
                        nowPlaying, playbackProgress, colors, visualizerColors, actions, selectedVisualizer,
                        displaySettings, openPlaylistMembership, { saveQueueDialogOpen = true },
                        mobileLayout = true, showProgress = false, showIdentity = false, showCollapse = false,
                        forkPart = 4,
                    )
                }
            }
            // Fork (Nazmo): en el móvil la letra se ve deslizando hacia abajo; se carga siempre.
            LaunchedEffect(nowPlaying.id, nowPlaying.lyricsVisible) {
                if (forkTopBar && !ForkUi.wideLayout && !nowPlaying.lyricsVisible && !nowPlaying.isLive && nowPlaying.id.isNotBlank()) {
                    actions.display(NowPlayingDisplayAction.ToggleLyrics)
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (compactStackLayout) Arrangement.spacedBy(3.dp) else Arrangement.Top,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                if (compactStackLayout) {
                    val compactMediaSlotHeight = artSize + NowPlayingArtShadowMargin * 2
                    val compactDetailsHeight = (viewportHeight - compactMediaSlotHeight - CompactNowPlayingStackGap)
                        .coerceAtLeast(CompactNowPlayingDetailsMinHeight)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(CompactNowPlayingStackGap),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                            .padding(horizontal = 14.dp),
                    ) {
                        if (forkTopBar) forkTopBarContent() else ForkPcTopName(nowPlaying, colors)
                        // Fork (Nazmo): en el reproductor pequeño del PC, el botón Letra cambia la carátula por la letra.
                        if (!forkTopBar && nowPlaying.lyricsVisible && !showStationList) {
                            LyricsPanel(
                                nowPlaying = nowPlaying,
                                playbackProgress = playbackProgress,
                                colors = colors,
                                onSeek = actions::seek,
                                onOffsetChanged = actions::changeLyricsOffset,
                                onDisplayTimingSelected = actions::selectLyricsDisplayTiming,
                                modifier = Modifier.fillMaxWidth().height(artSize - ForkTopBarHeight),
                            )
                        } else run {
                            NowPlayingArtSurface(
                                nowPlaying = if (nowPlaying.visualizerVisible) nowPlaying else progressStableNowPlaying,
                                playbackProgress = playbackProgress,
                                coverArtUrl = nowPlaying.coverArtUrl,
                                colors = colors,
                                size = (artSize - ForkTopBarHeight - NowPlayingArtShadowMargin).coerceAtLeast(120.dp),
                                cornerRadius = 8.dp,
                                visualizerVisible = nowPlaying.visualizerVisible,
                                visualizerAvailable = nowPlaying.visualizerAvailable,
                                visualizerBandsProvider = visualizerBandsProvider,
                                selectedVisualizer = selectedVisualizer,
                                visualizerColors = visualizerColors,
                                visualizerActive = nowPlaying.isPlaying,
                                tempoBpm = nowPlaying.bpm,
                                onToggleVisualizer = { actions.display(NowPlayingDisplayAction.ToggleVisualizer) },
                                onVisualizerSelected = actions::selectVisualizer,
                                onVisualizerSwiped = actions::cycleVisualizer,
                            )
                        }
                        NowPlayingDetails(
                            nowPlaying = nowPlaying,
                            playbackProgress = playbackProgress,
                            colors = colors,
                            playerColors = visualizerColors,
                            actions = actions,
                            selectedVisualizer = selectedVisualizer,
                            displaySettings = displaySettings,
                            onOpenPlaylistDialog = openPlaylistMembership,
                            onOpenSaveQueueDialog = { saveQueueDialogOpen = true },
                            compactLayout = true,
                            forkTopBar = forkTopBar,
                            showCollapse = panelLayout != NaviampPlayerPanelLayout.Standalone,
                            showWindowFullscreen = panelLayout != NaviampPlayerPanelLayout.Standalone,
                            matchVolumeToTransportWidth = panelLayout == NaviampPlayerPanelLayout.Standalone,
                            availableHeight = compactDetailsHeight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )
                    }
                } else if (forkTopBar) {
                    // Fork (Nazmo, v30): móvil. Barra arriba, controles abajo y la carátula centrada (y más grande)
                    // en todo el hueco que queda entre los dos.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                            .padding(horizontal = 14.dp),
                    ) {
                        forkTopBarContent()
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            NowPlayingArtSurface(
                                nowPlaying = if (nowPlaying.visualizerVisible) nowPlaying else progressStableNowPlaying,
                                playbackProgress = playbackProgress,
                                coverArtUrl = nowPlaying.coverArtUrl,
                                colors = colors,
                                size = (minOf(maxWidth * 0.92f, maxHeight) - NowPlayingArtShadowMargin).coerceAtLeast(120.dp),
                                cornerRadius = 8.dp,
                                visualizerVisible = nowPlaying.visualizerVisible,
                                visualizerAvailable = nowPlaying.visualizerAvailable,
                                visualizerBandsProvider = visualizerBandsProvider,
                                selectedVisualizer = selectedVisualizer,
                                visualizerColors = visualizerColors,
                                visualizerActive = nowPlaying.isPlaying,
                                tempoBpm = nowPlaying.bpm,
                                onToggleVisualizer = { actions.display(NowPlayingDisplayAction.ToggleVisualizer) },
                                onVisualizerSelected = actions::selectVisualizer,
                                onVisualizerSwiped = actions::cycleVisualizer,
                            )
                        }
                        NowPlayingDetails(
                            nowPlaying = nowPlaying,
                            playbackProgress = playbackProgress,
                            colors = colors,
                            playerColors = visualizerColors,
                            actions = actions,
                            selectedVisualizer = selectedVisualizer,
                            displaySettings = displaySettings,
                            onOpenPlaylistDialog = openPlaylistMembership,
                            onOpenSaveQueueDialog = { saveQueueDialogOpen = true },
                            mobileLayout = true,
                            forkTopBar = forkTopBar,
                            compactSizing = compactWidthSizing,
                            showCollapse = panelLayout != NaviampPlayerPanelLayout.Standalone,
                            showWindowFullscreen = panelLayout != NaviampPlayerPanelLayout.Standalone,
                            matchVolumeToTransportWidth = panelLayout == NaviampPlayerPanelLayout.Standalone,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    // v31: PC. Nombre arriba, controles abajo y la carátula centrada (y lo más grande posible) en el
                    // hueco que queda entre los dos, como en el móvil.
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(viewportHeight)
                            .padding(horizontal = 14.dp),
                    ) {
                        // Fork (Nazmo): barra superior estilo Spotify (⌄ · de dónde suena · ⋮); en el PC, solo el nombre.
                        if (forkTopBar) forkTopBarContent() else ForkPcTopName(nowPlaying, colors)
                        BoxWithConstraints(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                        val forkPcArt = (minOf(maxWidth * 0.92f, maxHeight) - NowPlayingArtShadowMargin).coerceAtLeast(120.dp)
                        // Fork (Nazmo): en el móvil arriba siempre la carátula (la letra está más abajo, deslizando).
                        // En el reproductor pequeño del PC, el botón Letra cambia la carátula por la letra.
                        if (!forkTopBar && nowPlaying.lyricsVisible && !showStationList) {
                            LyricsPanel(
                                nowPlaying = nowPlaying,
                                playbackProgress = playbackProgress,
                                colors = colors,
                                onSeek = actions::seek,
                                onOffsetChanged = actions::changeLyricsOffset,
                                onDisplayTimingSelected = actions::selectLyricsDisplayTiming,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            NowPlayingArtSurface(
                                nowPlaying = if (nowPlaying.visualizerVisible) nowPlaying else progressStableNowPlaying,
                                playbackProgress = playbackProgress,
                                coverArtUrl = nowPlaying.coverArtUrl,
                                colors = colors,
                                size = forkPcArt,
                                cornerRadius = 8.dp,
                                visualizerVisible = nowPlaying.visualizerVisible,
                                visualizerAvailable = nowPlaying.visualizerAvailable,
                                visualizerBandsProvider = visualizerBandsProvider,
                                selectedVisualizer = selectedVisualizer,
                                visualizerColors = visualizerColors,
                                visualizerActive = nowPlaying.isPlaying,
                                tempoBpm = nowPlaying.bpm,
                                onToggleVisualizer = { actions.display(NowPlayingDisplayAction.ToggleVisualizer) },
                                onVisualizerSelected = actions::selectVisualizer,
                                onVisualizerSwiped = actions::cycleVisualizer,
                            )
                        }
                        }
                    NowPlayingDetails(
                        nowPlaying = nowPlaying,
                        playbackProgress = playbackProgress,
                        colors = colors,
                        playerColors = visualizerColors,
                        actions = actions,
                        selectedVisualizer = selectedVisualizer,
                        displaySettings = displaySettings,
                        onOpenPlaylistDialog = openPlaylistMembership,
                        onOpenSaveQueueDialog = { saveQueueDialogOpen = true },
                        mobileLayout = true,
                        forkTopBar = forkTopBar,
                        compactSizing = compactWidthSizing,
                        showCollapse = panelLayout != NaviampPlayerPanelLayout.Standalone,
                        showWindowFullscreen = panelLayout != NaviampPlayerPanelLayout.Standalone,
                        matchVolumeToTransportWidth = panelLayout == NaviampPlayerPanelLayout.Standalone,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    }
                }
                // Fork (Nazmo): debajo del reproductor, la letra (como Spotify). La cola va en su botón.
                if (panelLayout != NaviampPlayerPanelLayout.Standalone && showStationList) NowPlayingSidePanel(
                    nowPlaying = progressStableNowPlaying,
                    playbackProgress = playbackProgress,
                    colors = colors,
                    selectedTab = selectedTab,
                    onTabSelected = { selectedTab = it },
                    showStationList = showStationList,
                    showLyrics = false,
                    actions = itemActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(sidePanelHeight)
                        .padding(horizontal = 14.dp),
                )
                if (panelLayout != NaviampPlayerPanelLayout.Standalone && !showStationList && nowPlaying.lyricsAvailable) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(visualizerColors.backgroundMid.mix(Color.Black, 0.35f))
                            .padding(14.dp),
                    ) {
                        // Fork (Nazmo): el globo del desfase va al lado del título, no encima de la letra.
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Letra", color = colors.primaryText, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (nowPlaying.lyricsLines.any { it.startMillis != null }) {
                                LyricsOffsetControls(
                                    offsetMillis = nowPlaying.lyricsOffsetMillis,
                                    enabled = true,
                                    colors = colors,
                                    onOffsetChanged = actions::changeLyricsOffset,
                                )
                            }
                        }
                        LyricsPanel(
                            nowPlaying = nowPlaying,
                            playbackProgress = playbackProgress,
                            colors = colors,
                            onSeek = actions::seek,
                            onOffsetChanged = actions::changeLyricsOffset,
                            onDisplayTimingSelected = actions::selectLyricsDisplayTiming,
                            showOffsetControls = false,
                            modifier = Modifier.fillMaxWidth().height((viewportHeight * 0.62f).coerceAtLeast(320.dp)),
                        )
                    }
                }
            }
            // Fork (Nazmo): ventana inferior con la cola (solo lo que viene después).
            if (ForkUi.queueSheetOpen) {
                ForkQueueSheet(nowPlaying, colors, itemActions, viewportHeight) { ForkUi.queueSheetOpen = false }
            }
        }
    }

    if (saveQueueDialogOpen) {
        SaveQueueAsPlaylistDialog(
            colors = colors,
            status = nowPlaying.playlistActionStatus?.resolve(),
            onDismissRequest = { saveQueueDialogOpen = false },
            onSave = { name ->
                saveQueueDialogOpen = false
                actions.saveQueueAsPlaylist(name)
            },
        )
    }

}

@Composable
private fun rememberProgressStableNowPlaying(nowPlaying: NowPlayingUi): NowPlayingUi {
    val key = nowPlaying.copy(
        positionSeconds = null,
        visualizerFrame = null,
    )
    return remember(key) { key }
}

@Composable
private fun NowPlayingArtSurface(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    coverArtUrl: String?,
    colors: NaviampColors,
    size: Dp,
    cornerRadius: Dp,
    visualizerVisible: Boolean,
    visualizerAvailable: Boolean,
    visualizerBandsProvider: () -> List<Float>,
    selectedVisualizer: NaviampVisualizer,
    visualizerColors: NaviampPlayerColors,
    visualizerActive: Boolean,
    tempoBpm: Int?,
    onToggleVisualizer: () -> Unit,
    onVisualizerSelected: (NaviampVisualizer) -> Unit,
    onVisualizerSwiped: (VisualizerCycleDirection) -> Unit,
) {
    val shape = RoundedCornerShape(resolvedMediaArtworkCornerRadius(SharedMediaItemKind.Track, size, cornerRadius))
    val toggleLabel = stringResource(Res.string.now_playing_toggle_visualizer)
    val toggleModifier = if (visualizerAvailable) {
        Modifier.clickable(role = Role.Button, onClickLabel = toggleLabel, onClick = onToggleVisualizer)
            .semantics { contentDescription = toggleLabel }
    } else Modifier
    var visualizerMenuExpanded by remember { mutableStateOf(false) }

    if (visualizerVisible && visualizerAvailable) {
        val progress = currentPlaybackProgress(nowPlaying, playbackProgress)
        val progressNowPlaying = nowPlaying.copy(
            positionSeconds = progress.positionSeconds ?: nowPlaying.positionSeconds,
            durationSeconds = nowPlaying.durationSeconds ?: progress.durationSeconds,
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(size + NowPlayingArtShadowMargin * 2)
                .visualizerContextMenu { visualizerMenuExpanded = true }
                .visualizerSwipe(onVisualizerSwiped)
                .then(toggleModifier),
        ) {
            LiveVisualizerSurface(
                coverArtUrl = coverArtUrl,
                bandsProvider = visualizerBandsProvider,
                visualizer = selectedVisualizer,
                visualizerColors = visualizerColors,
                active = visualizerActive,
                tempoBpm = tempoBpm,
                colors = colors,
                lyricStage = progressNowPlaying.currentLyricMirrorTunnelStage(),
                modifier = Modifier
                    .fillMaxSize(),
            )
            NaviampDropdownMenu(
                expanded = visualizerMenuExpanded,
                onDismissRequest = { visualizerMenuExpanded = false },
                offset = DpOffset(8.dp, 8.dp),
            ) {
                VisualizerDropdownMenuItems(
                    selectedVisualizer = selectedVisualizer,
                    onVisualizerSelected = {
                        visualizerMenuExpanded = false
                        onVisualizerSelected(it)
                    },
                )
            }
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size + NowPlayingArtShadowMargin * 2),
        ) {
            Box(
                modifier = Modifier
                    .size(size)
                    .shadow(24.dp, shape, clip = false)
                    .shadow(7.dp, shape, clip = false),
            ) {
                Box(modifier = toggleModifier) {
                    NaviampCoverArt(coverArtUrl, colors, size, cornerRadius, mediaKind = if (nowPlaying.isLive) SharedMediaItemKind.RadioStation else SharedMediaItemKind.Track)
                }
            }
        }
    }
}

@Composable
private fun VisualizerDropdownMenuItems(
    selectedVisualizer: NaviampVisualizer,
    onVisualizerSelected: (NaviampVisualizer) -> Unit,
) {
    orderedNaviampVisualizers.forEach { visualizer ->
        NaviampDropdownMenuItem(
            label = stringResource(visualizer.labelResource).let { name -> if (visualizer == selectedVisualizer) "$name ✓" else name },
            enabled = visualizer != selectedVisualizer,
            onClick = { onVisualizerSelected(visualizer) },
        )
    }
}

@Composable
private fun NowPlayingDetails(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    colors: NaviampColors,
    playerColors: NaviampPlayerColors,
    actions: NaviampNowPlayingActions,
    selectedVisualizer: NaviampVisualizer,
    displaySettings: NowPlayingDisplaySettings,
    onOpenPlaylistDialog: (NaviampNowPlayingItemUi) -> Unit,
    onOpenSaveQueueDialog: () -> Unit,
    mobileLayout: Boolean = false,
    compactLayout: Boolean = false,
    compactSizing: Boolean = compactLayout,
    availableHeight: Dp? = null,
    modifier: Modifier = Modifier,
    showProgress: Boolean = true,
    largePresentation: Boolean = false,
    largePresentationScale: Float = 1f,
    showCollapse: Boolean = true,
    showWindowFullscreen: Boolean = false,
    showIdentity: Boolean = true,
    showControls: Boolean = true,
    matchVolumeToTransportWidth: Boolean = false,
    filledArtworkLayout: Boolean = false,
    /** Fork: 0 = todo; 1 = valoración + calidad; 2 = transporte; 3 = volumen + botones; 4 = solo el ⋮. */
    forkPart: Int = 0,
    /** Fork (Nazmo): móvil con barra superior (⌄ · nombre · ⋮): abajo solo quedan Radio y Cola. */
    forkTopBar: Boolean = false,
) {
    var actionMenuExpanded by remember { mutableStateOf(false) }
    var visualizerMenuExpanded by remember { mutableStateOf(false) }
    var radioDjMenuExpanded by remember { mutableStateOf(false) }
    var trackDetailsOpen by remember(nowPlaying.id, nowPlaying.isLive) { mutableStateOf(false) }
    var sleepTimerDialogOpen by remember { mutableStateOf(false) }
    var emptyQueueDialogOpen by remember { mutableStateOf(false) }
    var volumeValue by remember { mutableFloatStateOf(nowPlaying.volumePercent.coerceIn(0, 100) / 100f) }
    var isChangingVolume by remember { mutableStateOf(false) }
    val canSeek = nowPlaying.canSeek && nowPlaying.durationSeconds != null && !nowPlaying.isLive
    val canTogglePlayback = nowPlaying.canPlayPause
    val height = availableHeight ?: Dp.Unspecified
    val pinBottomActions = !mobileLayout && height != Dp.Unspecified
    // En pantalla ancha es solo un botón de altavoz: cabe siempre.
    val showVolume = ForkUi.wideLayout || !compactLayout || height == Dp.Unspecified || height >= 250.dp
    val showRating = !compactLayout || height == Dp.Unspecified || height >= 150.dp
    // Fork (Nazmo): la etiqueta de calidad (FLAC 44.1/16…) no se enseña en el reproductor; está en ⋮ → Detalles.
    val showAudioInfo = false
    val showTrackIdentity = showIdentity && (!compactLayout || height == Dp.Unspecified || height >= 135.dp)
    val volumeVisible = displaySettings.showVolumeBar && nowPlaying.canChangeVolume && showVolume
    val compactMetadataRow = compactLayout && !mobileLayout
    val controlColors = colors // Fork: verde Spotify en vez del color de la carátula
    val useLargeSizing = mobileLayout && !compactSizing
    val effectiveLargePresentationScale = largePresentationScale.coerceIn(1f, FullNowPlayingTypographyMaxScale)
    val titleFontSize = if (largePresentation) {
        (26f * effectiveLargePresentationScale).roundToInt()
    } else if (forkTopBar) 23 else if (useLargeSizing) 19 else 15
    val titleTextHeight = if (largePresentation) {
        with(LocalDensity.current) { (36f * effectiveLargePresentationScale).sp.toDp() }
    } else if (filledArtworkLayout) {
        with(LocalDensity.current) { (titleFontSize + 4).sp.toDp() }
    } else if (forkTopBar) 29.dp else if (useLargeSizing) 23.dp else 18.dp
    val metadataFontSize = if (largePresentation) {
        (18f * effectiveLargePresentationScale).roundToInt()
    } else if (forkTopBar) 17 else if (useLargeSizing) 16 else 13
    val largeIdentitySpacing = 8.dp * effectiveLargePresentationScale
    // Leave room for descenders and honor the user's font scale. Converting the
    // font size's raw numeric value directly to dp clips glyphs such as g, p,
    // and y on Android because scaled text can be taller than its fixed box.
    val metadataTextHeight = with(LocalDensity.current) { (metadataFontSize + 3).sp.toDp() }
    val audioInfoFontSize = if (useLargeSizing) 14.sp else 11.sp
    val ratingIconSize = if (useLargeSizing) 21.dp else 17.dp
    val ratingFavoriteSlotWidth = if (useLargeSizing) 30.dp else 24.dp
    val ratingStarSlotWidth = if (useLargeSizing) 23.dp else 18.dp
    val ratingStarsWidth = if (useLargeSizing) 116.dp else 92.dp
    val scrubberTimeFontSize = if (useLargeSizing) 14.sp else 11.sp
    val scrubberTimeWidth = (if (useLargeSizing) 52.dp else 42.dp) *
        (if (filledArtworkLayout) LocalDensity.current.fontScale.coerceAtLeast(1f) else 1f)
    val secondaryTransportButtonSize = if (forkTopBar) 48.dp else if (useLargeSizing) 36.dp else 28.dp
    val secondaryTransportIconSize = if (forkTopBar) 28.dp else if (useLargeSizing) 21.dp else 16.dp
    val transportButtonSize = if (forkTopBar) 60.dp else if (useLargeSizing) 42.dp else 34.dp
    val transportIconSize = if (forkTopBar) 40.dp else if (useLargeSizing) 25.dp else 20.dp
    val prominentTransportButtonSize = if (forkTopBar) 80.dp else if (useLargeSizing) 56.dp else 44.dp
    val prominentTransportIconSize = if (forkTopBar) 44.dp else if (useLargeSizing) 30.dp else 24.dp
    // Shuffle and repeat sit next to the smaller previous/next buttons; keep their touch areas apart.
    val transportGap = maxOf(8.dp, naviampTouchTargetGap((secondaryTransportButtonSize + transportButtonSize) / 2))
    val transportClusterWidth = secondaryTransportButtonSize * 2 +
        transportButtonSize * 2 + prominentTransportButtonSize + transportGap * 4

    // Fork (Nazmo): el ⋮ del reproductor (en el móvil va arriba; en el PC, abajo a la derecha).
    val forkWindowController = LocalNaviampWindowController.current
    val forkFullscreenInMenu = showWindowFullscreen && forkWindowController != null && !naviampWindowShowsFullscreenIcon()
    val forkMenuButton: @Composable () -> Unit = {
    val windowController = forkWindowController
    val fullscreenInMenu = forkFullscreenInMenu
    val bottomActionButtonSize = if (forkPart == 4 || forkPart == 3) 44.dp else 33.dp
    val bottomActionIconSize = if (forkPart == 4 || forkPart == 3) 26.dp else 20.dp
    Box(modifier = Modifier.requiredSize(bottomActionButtonSize), contentAlignment = Alignment.Center) {
        NaviampTransportIconButton(
            enabled = nowPlayingActionMenuEnabled(nowPlaying) || fullscreenInMenu,
            icon = NaviampTransportIcons.MoreVertical,
            contentDescription = stringResource(if (nowPlaying.isLive) Res.string.stream_actions else Res.string.tv_track_actions_title),
            colors = colors,
            buttonSize = bottomActionButtonSize,
            iconSize = bottomActionIconSize,
            onClick = { actionMenuExpanded = if (actionMenuExpanded) false else !ForkUi.menuJustDismissed() },
        )
        NaviampDropdownMenu(
            expanded = actionMenuExpanded,
            onDismissRequest = { actionMenuExpanded = false },
            offset = DpOffset(0.dp, 0.dp),
        ) {
            if (fullscreenInMenu) {
                val fullscreen = windowController?.state?.placement == NaviampWindowPlacement.Fullscreen
                NaviampDropdownMenuItem(
                    label = stringResource(if (fullscreen) Res.string.window_exit_fullscreen else Res.string.window_enter_fullscreen),
                    icon = if (fullscreen) NaviampIcons.ExitFullscreen else NaviampIcons.Fullscreen,
                    onClick = {
                        actionMenuExpanded = false
                        windowController?.toggle()
                    },
                )
            }
            if (nowPlaying.outputPickerAvailable()) {
                NaviampDropdownMenuItem(
                    label = stringResource(nowPlaying.outputPickerLabel()),
                    icon = NaviampTransportIcons.Cast,
                    onClick = {
                        actionMenuExpanded = false
                        actions.onCastPicker()
                    },
                )
            }
            nowPlaying.remoteOutputDeviceName?.let { deviceName ->
                NaviampDropdownMenuItem(
                    label = stringResource(Res.string.tv_stop_controlling_named, deviceName),
                    onClick = {
                        actionMenuExpanded = false
                        actions.onRemoteOutputAction()
                    },
                )
            }
            if (nowPlaying.isLive && nowPlaying.aurralSourceId != null && nowPlaying.aurralRadioMetadata != null) {
                NaviampDropdownMenuItem(label = stringResource(Res.string.discovery_find_in_aurral),
                    icon = NaviampIcons.Search, onClick = {
                        actionMenuExpanded = false
                        actions.onFindInAurral(nowPlaying.aurralSourceId, nowPlaying.id, nowPlaying.aurralRadioMetadata)
                    })
            }
            nowPlayingTrackMenuActions(
                canStartRadio = nowPlaying.canStartRadio,
                visualizerAvailable = nowPlaying.visualizerAvailable,
                isLive = nowPlaying.isLive,
                hasDetails = nowPlaying.detailSections.isNotEmpty() || nowPlaying.streamDetailSections.isNotEmpty(),
                detailsLabel = stringResource(if (nowPlaying.isLive) Res.string.stream_details else Res.string.playlist_item_details),
                canAddToPlaylist = nowPlaying.canAddToPlaylist && nowPlaying.canEditPlaylistMembership,
                canSaveQueueAsPlaylist = nowPlaying.canSaveQueueAsPlaylist,
                canEmptyQueue = nowPlaying.upNext.isNotEmpty(),
                sleepTimerLabel = nowPlaying.sleepTimer.label.resolve(),
                canPlaySomethingNew = actions.onPlaySomethingNew != null,
            ).filterNot {
                // v54.1 (Nazmo): quitar opciones redundantes o sin uso del menú ⋮.
                it.action == NaviampAction.StartTrackRadio ||
                    it.action == NaviampAction.ChangeVisualizer ||
                    it.action == NaviampAction.SaveQueueAsPlaylist
            }.forEach { action ->
                NaviampDropdownMenuItem(
                    label = action.label.resolve(),
                    icon = action.icon,
                    enabled = action.enabled,
                    onClick = {
                        actionMenuExpanded = false
                        when (action.action) {
                            NaviampAction.StartTrackRadio ->
                                actions.currentTrack(NowPlayingCurrentTrackAction.StartRadio)
                            NaviampAction.PlaySomethingNew -> actions.onPlaySomethingNew?.invoke()
                            NaviampAction.ChangeVisualizer -> visualizerMenuExpanded = true
                            NaviampAction.DownloadTrack ->
                                actions.currentTrack(NowPlayingCurrentTrackAction.Download)
                            NaviampAction.TrackDetails -> trackDetailsOpen = true
                            NaviampAction.GoToAlbum ->
                                actions.currentTrack(NowPlayingCurrentTrackAction.GoToAlbum)
                            NaviampAction.GoToArtist ->
                                actions.currentTrack(NowPlayingCurrentTrackAction.GoToArtist)
                            NaviampAction.AddToPlaylist -> {
                                if (nowPlaying.useInlinePlaylistPicker) {
                                    onOpenPlaylistDialog(
                                        NaviampNowPlayingItemUi(
                                            id = nowPlaying.id,
                                            title = nowPlaying.title,
                                            subtitle = nowPlaying.subtitle,
                                            coverArtUrl = nowPlaying.coverArtUrl,
                                        ),
                                    )
                                } else {
                                    actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist)
                                }
                            }
                            NaviampAction.SaveQueueAsPlaylist -> onOpenSaveQueueDialog()
                            NaviampAction.EmptyQueue -> emptyQueueDialogOpen = true
                            NaviampAction.SleepTimer -> sleepTimerDialogOpen = true
                            else -> Unit
                        }
                    },
                )
            }
            if (!nowPlaying.isLive) {
                val forkSimilar = forkSimilarItem(nowPlaying.id)
                NaviampDropdownMenuItem(forkSimilar.label, forkSimilar.icon) {
                    actionMenuExpanded = false
                    forkSimilar.onClick()
                }
                val forkDislike = forkDislikeItem(nowPlaying.id)
                NaviampDropdownMenuItem(forkDislike.label, forkDislike.icon) {
                    actionMenuExpanded = false
                    forkDislike.onClick()
                }
            }
            if (!nowPlaying.isLive) NaviampDropdownMenuItem(
                label = "DJ de radio",
                icon = NaviampIcons.Turntable,
                selected = nowPlaying.activeRadioDjId != null,
                onClick = {
                    actionMenuExpanded = false
                    radioDjMenuExpanded = true
                },
            )
        }
        NaviampDropdownMenu(
            expanded = visualizerMenuExpanded,
            onDismissRequest = { visualizerMenuExpanded = false },
            offset = DpOffset(0.dp, 6.dp),
        ) {
            VisualizerDropdownMenuItems(
                selectedVisualizer = selectedVisualizer,
                onVisualizerSelected = {
                    visualizerMenuExpanded = false
                    actions.selectVisualizer(it)
                },
            )
        }
        NaviampDropdownMenu(
            expanded = radioDjMenuExpanded,
            onDismissRequest = { radioDjMenuExpanded = false },
            offset = DpOffset(0.dp, 6.dp),
        ) {
            NaviampDropdownMenuItem(
                label = stringResource(Res.string.ui2_default_radio),
                icon = NaviampIcons.Turntable,
                enabled = true,
                selected = nowPlaying.activeRadioDjId == null,
                onClick = {
                    radioDjMenuExpanded = false
                    actions.selectRadioDj(null)
                },
            )
            if (nowPlaying.radioDjs.isEmpty()) {
                NaviampDropdownMenuItem(
                    label = stringResource(Res.string.ui2_no_djs_saved),
                    icon = NaviampIcons.Turntable,
                    enabled = false,
                    onClick = {},
                )
            } else {
                nowPlaying.radioDjs.forEach { dj ->
                    val selected = dj.id == nowPlaying.activeRadioDjId
                    NaviampDropdownMenuItem(
                        label = dj.name,
                        icon = NaviampIcons.Turntable,
                        enabled = true,
                        selected = selected,
                        onClick = {
                            radioDjMenuExpanded = false
                            actions.selectRadioDj(if (selected) null else dj.id)
                        },
                    )
                }
            }
            HorizontalDivider()
            NaviampDropdownMenuItem(
                label = stringResource(Res.string.settings_radio_create_dj),
                icon = NaviampIcons.Plus,
                enabled = true,
                onClick = {
                    radioDjMenuExpanded = false
                    actions.onCreateRadioDj()
                },
            )
        }
    }
    }

    LaunchedEffect(nowPlaying.volumePercent) {
        if (!isChangingVolume) {
            volumeValue = nowPlaying.volumePercent.coerceIn(0, 100) / 100f
        }
    }

    // v31: el PC también lleva el título a la izquierda con el corazón al lado y la barra debajo (como el móvil).
    val forkSpot = forkTopBar || forkPart == 0
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        // Fork (Nazmo): en el móvil todo junto abajo (sin el hueco grande entre el play y Radio/Cola).
        verticalArrangement = if (forkTopBar) {
            Arrangement.spacedBy(14.dp, Alignment.Bottom)
        } else if (filledArtworkLayout) {
            Arrangement.spacedBy(if (compactLayout) 8.dp else 12.dp)
        } else if ((mobileLayout && !compactLayout) || pinBottomActions) {
            Arrangement.SpaceBetween
        } else {
            Arrangement.spacedBy(if (compactLayout) 5.dp else 6.dp)
        },
        modifier = modifier.naviampNowPlayingNoticeAnchor(showControls).padding(
            bottom = when {
                pinBottomActions -> 8.dp
                mobileLayout -> 4.dp
                else -> 0.dp
            },
        ),
    ) {
        if (forkPart == 4) { forkMenuButton(); return@Column }
        nowPlaying.selectedRemotePlaybackOutputName()?.takeIf { forkPart == 0 || forkPart == 2 }?.let { deviceName ->
            Text(
                text = stringResource(Res.string.now_playing_playback_device, deviceName),
                color = colors.onAccent,
                fontSize = if (useLargeSizing) 13.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(colors.accent)
                    .clickable { actionMenuExpanded = true }
                    .padding(horizontal = if (useLargeSizing) 14.dp else 11.dp, vertical = 5.dp),
            )
        }
        if (showProgress && !forkSpot) ForkElsewhereNote(colors)
        if (showProgress && !forkSpot) NowPlayingProgressRow(
            nowPlaying = nowPlaying,
            playbackProgress = playbackProgress,
            canSeek = canSeek,
            colors = colors,
            controlColors = controlColors,
            timeFontSize = scrubberTimeFontSize,
            timeWidth = scrubberTimeWidth,
            onSeek = actions::seek,
        )
        if (showTrackIdentity) Box(Modifier.fillMaxWidth()) {
                Column(
                    horizontalAlignment = if (largePresentation || forkSpot) Alignment.Start else Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(
                        if (largePresentation) largeIdentitySpacing else if (filledArtworkLayout) 6.dp else if (mobileLayout) 2.dp else 1.dp,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = if (mobileLayout) 1.dp else 0.dp, end = if (forkSpot) 56.dp else 0.dp),
                ) {
                    NowPlayingIdentityText(
                        text = nowPlaying.displayTitle(),
                        alignStart = largePresentation || forkSpot,
                        color = colors.primaryText,
                        fontSize = titleFontSize,
                        height = titleTextHeight,
                        bold = true,
                        marqueeEnabled = displaySettings.scrollTrackTitle && nowPlaying.id.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!nowPlaying.isLive && nowPlaying.artistCredits.isNotEmpty()) {
                        NowPlayingArtistCreditsLine(
                            credits = nowPlaying.artistCredits,
                            alignStart = largePresentation || forkSpot,
                            colors = colors,
                            fontSize = metadataFontSize,
                            marqueeEnabled = displaySettings.scrollArtistName,
                            onArtistSelected = { credit ->
                                actions.currentTrack(
                                    action = NowPlayingCurrentTrackAction.GoToArtist,
                                    artistCredit = credit,
                                )
                            },
                        )
                    } else {
                        NowPlayingIdentityText(
                            text = nowPlaying.displaySubtitle(),
                            alignStart = largePresentation || forkSpot,
                            color = colors.secondaryText,
                            fontSize = metadataFontSize,
                            height = metadataTextHeight,
                            marqueeEnabled = displaySettings.scrollArtistName && !nowPlaying.isLive,
                            modifier = Modifier.clickable(
                                enabled = !nowPlaying.isLive,
                                onClick = {
                                    actions.currentTrack(NowPlayingCurrentTrackAction.GoToArtist)
                                },
                            ),
                        )
                    }
                    val albumText = when {
                        nowPlaying.isLive -> stringResource(Res.string.ui2_live_stream)
                        nowPlaying.albumTitle.isNotBlank() && displaySettings.showAlbumYear && nowPlaying.albumYear != null ->
                            "${nowPlaying.albumTitle} (${nowPlaying.albumYear})"
                        nowPlaying.albumTitle.isNotBlank() -> nowPlaying.albumTitle
                        else -> nowPlaying.albumLine.ifBlank { nowPlaying.displayStateLabel() }
                    }
                    if (!forkSpot) NowPlayingIdentityText(
                        text = albumText,
                        alignStart = largePresentation || forkSpot,
                        color = colors.secondaryText.copy(alpha = 0.84f),
                        fontSize = metadataFontSize,
                        height = metadataTextHeight,
                        marqueeEnabled = displaySettings.scrollAlbumName && !nowPlaying.isLive,
                        modifier = Modifier.clickable(
                            enabled = !nowPlaying.isLive &&
                                (nowPlaying.albumTitle.isNotBlank() || nowPlaying.albumLine.isNotBlank()),
                            onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.GoToAlbum) },
                        ),
                    )
                    nowPlaying.queueContext?.takeIf { displaySettings.showPlaybackSource && !forkSpot }?.let { context ->
                        Text(
                            text = nowPlayingQueueContextLabel(context),
                            color = colors.secondaryText,
                            fontSize = (metadataFontSize - 1).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = if (largePresentation) TextAlign.Start else TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().testTag("now-playing-queue-context"),
                        )
                    }
                }
                if (forkSpot && !nowPlaying.isLive && nowPlaying.canFavorite) {
                    // Fork (Nazmo): corazón grande al lado del título (mantener pulsado = añadir a playlist).
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .size(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .combinedClickable(
                                onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                                onLongClick = { actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist) },
                            ),
                    ) {
                        Icon(
                            if (nowPlaying.favoriteActive) NaviampTransportIcons.HeartFilled else NaviampTransportIcons.Heart,
                            contentDescription = stringResource(Res.string.tv_favorite),
                            tint = if (nowPlaying.favoriteActive) colors.accent else colors.primaryText,
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
        }
        if (showProgress && forkSpot) ForkElsewhereNote(colors)
        if (showProgress && forkSpot) NowPlayingProgressRow(
            nowPlaying = nowPlaying,
            playbackProgress = playbackProgress,
            canSeek = canSeek,
            colors = colors,
            controlColors = controlColors,
            timeFontSize = scrubberTimeFontSize,
            timeWidth = scrubberTimeWidth,
            onSeek = actions::seek,
        )

        if (showControls) {
            if (forkPart == 1) {
                // Fork (Nazmo): barra del PC ampliado. Izquierda: corazón + Radio + Cola (derecha: Letra + Volumen + ⋮).
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (!nowPlaying.isLive && nowPlaying.canFavorite) Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .combinedClickable(
                                onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                                onLongClick = { actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist) },
                            ),
                    ) {
                        Icon(
                            if (nowPlaying.favoriteActive) NaviampTransportIcons.HeartFilled else NaviampTransportIcons.Heart,
                            contentDescription = stringResource(Res.string.tv_favorite),
                            tint = if (nowPlaying.favoriteActive) colors.accent else colors.primaryText,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    ForkRadioButton(
                        enabled = nowPlaying.canStartRadio,
                        contentDescription = stringResource(Res.string.tv_start_radio),
                        colors = colors,
                        buttonSize = 44.dp,
                        iconSize = 26.dp,
                        onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.StartRadio) },
                    )
                    val forkPcToggleQueue = ForkUi.toggleQueue
                    if (forkPcToggleQueue != null) NaviampTransportIconButton(
                        enabled = true,
                        icon = NaviampIcons.Queue,
                        contentDescription = stringResource(Res.string.player_queue),
                        colors = colors,
                        selected = ForkUi.queueOpen,
                        buttonSize = 44.dp,
                        iconSize = 26.dp,
                        onClick = forkPcToggleQueue,
                    )
                }
            } else if ((forkPart != 0 && forkPart != 1) || forkSpot) {
                // Fork: esta parte va en otro hueco de la barra.
            } else if (filledArtworkLayout && (showRating || showAudioInfo)) {
                FilledArtworkMetadataRow(
                    nowPlaying = nowPlaying, colors = colors,
                    showRating = showRating, showAudioInfo = showAudioInfo,
                    largeSizing = useLargeSizing,
                    onToggleFavorite = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                    onRatingSelected = { rating -> actions.currentTrack(NowPlayingCurrentTrackAction.SetRating, rating = rating) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else if (compactMetadataRow && (showRating || showAudioInfo)) {
                    CompactMetadataRow(
                        nowPlaying = nowPlaying,
                        colors = colors,
                        showRating = showRating,
                        showAudioInfo = showAudioInfo,
                        onToggleFavorite = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                        onRatingSelected = { rating ->
                            actions.currentTrack(NowPlayingCurrentTrackAction.SetRating, rating = rating)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
            } else if (showRating || showAudioInfo) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (filledArtworkLayout) 4.dp else 1.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (showRating && !nowPlaying.isLive && (nowPlaying.canFavorite || nowPlaying.canRate)) {
                            RatingRow(
                                favoriteActive = nowPlaying.favoriteActive,
                                canFavorite = nowPlaying.canFavorite,
                                rating = nowPlaying.userRating,
                                canRate = nowPlaying.canRate,
                                colors = colors,
                                onToggleFavorite = { actions.currentTrack(NowPlayingCurrentTrackAction.ToggleFavorite) },
                                onRatingSelected = { rating ->
                                    actions.currentTrack(NowPlayingCurrentTrackAction.SetRating, rating = rating)
                                },
                                iconSize = ratingIconSize,
                                favoriteSlotWidth = ratingFavoriteSlotWidth,
                                starSlotWidth = ratingStarSlotWidth,
                                starsWidth = ratingStarsWidth,
                                modifier = Modifier.fillMaxWidth(),
                                onFavoriteLongPress = { actions.currentTrack(NowPlayingCurrentTrackAction.AddToPlaylist) },
                            )
                        }

                        if (showAudioInfo && nowPlaying.audioInfo.isNotBlank()) {
                            Text(
                                nowPlaying.audioInfo,
                                color = colors.secondaryText,
                                fontSize = audioInfoFontSize,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
            }

            if (forkPart == 0 || forkPart == 2) NaviampPlaybackDirection { Row(
                horizontalArrangement = Arrangement.spacedBy(transportGap),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .testTag("now-playing-transport-row")
                    .padding(
                        top = if (mobileLayout) 0.dp else 6.dp,
                        bottom = if (mobileLayout) 0.dp else 4.dp,
                    ),
            ) {
                NaviampTransportIconButton(
                    enabled = nowPlaying.shuffleEnabled,
                    icon = NaviampTransportIcons.Shuffle,
                    contentDescription = stringResource(if (nowPlaying.shuffleActive) Res.string.ui2_turn_shuffle_off else Res.string.ui2_shuffle_up_next),
                    colors = controlColors,
                    selected = nowPlaying.shuffleActive,
                    buttonSize = secondaryTransportButtonSize,
                    iconSize = secondaryTransportIconSize,
                    onClick = { actions.playback(NowPlayingPlaybackAction.ToggleShuffle) },
                )
                NaviampTransportIconButton(
                    enabled = nowPlaying.hasPrevious,
                    icon = NaviampTransportIcons.Previous,
                    contentDescription = stringResource(Res.string.transport_previous),
                    colors = controlColors,
                    buttonSize = transportButtonSize,
                    iconSize = transportIconSize,
                    onClick = { actions.playback(NowPlayingPlaybackAction.Previous) },
                )
                NaviampTransportIconButton(
                    enabled = canTogglePlayback,
                    icon = if (nowPlaying.isPlaying) NaviampTransportIcons.Pause else NaviampTransportIcons.Play,
                    contentDescription = stringResource(if (nowPlaying.isPlaying) Res.string.transport_pause else Res.string.transport_play),
                    colors = controlColors,
                    prominent = true,
                    buttonSize = prominentTransportButtonSize,
                    iconSize = prominentTransportIconSize,
                    onClick = {
                        when {
                            nowPlaying.isPlaying -> actions.playback(NowPlayingPlaybackAction.Pause)
                            nowPlaying.isPaused -> actions.playback(NowPlayingPlaybackAction.Resume)
                            else -> actions.playback(NowPlayingPlaybackAction.PlayCurrent)
                        }
                    },
                )
                NaviampTransportIconButton(
                    enabled = nowPlaying.hasNext,
                    icon = NaviampTransportIcons.Next,
                    contentDescription = stringResource(Res.string.transport_next),
                    colors = controlColors,
                    buttonSize = transportButtonSize,
                    iconSize = transportIconSize,
                    onClick = { actions.playback(NowPlayingPlaybackAction.Next) },
                )
                NaviampTransportIconButton(
                    enabled = nowPlaying.canRepeat,
                    icon = naviampRepeatIcon(nowPlaying.repeatMode),
                    contentDescription = stringResource(
                        when (nowPlaying.repeatMode) {
                            NaviampRepeatMode.Off -> Res.string.tv_repeat_off
                            NaviampRepeatMode.Queue -> Res.string.ui2_repeat_queue
                            NaviampRepeatMode.Track -> Res.string.ui2_repeat_current_track
                        },
                    ),
                    colors = controlColors,
                    selected = nowPlaying.repeatMode != NaviampRepeatMode.Off,
                    buttonSize = secondaryTransportButtonSize,
                    iconSize = secondaryTransportIconSize,
                    inactive = nowPlaying.repeatMode == NaviampRepeatMode.Off,
                    onClick = { actions.playback(NowPlayingPlaybackAction.CycleRepeatMode) },
                )
            } }

            // Fork (Nazmo): en la barra del PC el volumen es un botón de altavoz que despliega la barra.
            if (volumeVisible && forkPart == 0 && !ForkUi.wideLayout) {
                VolumeRow(
                    value = volumeValue,
                    isChangingVolume = { isChangingVolume = it },
                    onValueChanged = {
                        volumeValue = it
                        actions.changeVolume((it * 100).toInt().coerceIn(0, 100))
                    },
                    colors = controlColors,
                    trackWidth = transportClusterWidth.takeIf { matchVolumeToTransportWidth },
                )
            }

            if (compactLayout && mobileLayout && forkPart == 0) {
                Box(modifier = Modifier.weight(1f))
            }

            if (forkPart == 0 || forkPart == 3) Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .requiredHeight(if (forkTopBar) 60.dp else if (mobileLayout) NaviampNowPlayingBottomActionsHeight else 44.dp)
                    .testTag("now-playing-bottom-actions")
                    .padding(horizontal = if (pinBottomActions) 8.dp else 0.dp),
            ) {
                val windowController = LocalNaviampWindowController.current
                val fullscreenInMenu = showWindowFullscreen && windowController != null && !naviampWindowShowsFullscreenIcon()
                val bottomActionButtonSize = if (forkPart == 3) 44.dp else 33.dp
                val bottomActionIconSize = if (forkPart == 3) 26.dp else 20.dp
                if (forkTopBar) Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center).width(transportClusterWidth),
                ) {
                    // v49: Radio y Cola un pelín más grandes (iguales entre sí).
                    ForkRadioButton(
                        enabled = nowPlaying.canStartRadio,
                        contentDescription = stringResource(Res.string.tv_start_radio),
                        colors = colors,
                        buttonSize = secondaryTransportButtonSize + 2.dp,
                        iconSize = secondaryTransportIconSize + 2.dp,
                        onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.StartRadio) },
                    )
                    NaviampTransportIconButton(
                        enabled = true,
                        icon = NaviampIcons.Queue,
                        contentDescription = stringResource(Res.string.player_queue),
                        colors = colors,
                        selected = ForkUi.queueSheetOpen,
                        buttonSize = secondaryTransportButtonSize + 2.dp,
                        iconSize = secondaryTransportIconSize + 2.dp,
                        onClick = { ForkUi.queueSheetOpen = !ForkUi.queueSheetOpen },
                    )
                }
                // En la barra del PC ampliado (parte 3) Radio y Cola van a la izquierda, junto al corazón (parte 1).
                if (!forkTopBar && forkPart != 3) Row(
                    horizontalArrangement = Arrangement.spacedBy(naviampTouchTargetGap(bottomActionButtonSize)),
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    ForkRadioButton(
                        enabled = nowPlaying.canStartRadio,
                        contentDescription = stringResource(Res.string.tv_start_radio),
                        colors = colors,
                        buttonSize = bottomActionButtonSize,
                        iconSize = bottomActionIconSize,
                        onClick = { actions.currentTrack(NowPlayingCurrentTrackAction.StartRadio) },
                    )
                    // Fork (Nazmo): sin botón de DJ (va en ⋮). Cola: en el móvil abre la ventana inferior; en el PC, el panel.
                    val forkToggleQueueLeft = ForkUi.toggleQueue
                    if (!ForkUi.wideLayout || forkToggleQueueLeft != null) NaviampTransportIconButton(
                        enabled = true,
                        icon = NaviampIcons.Queue,
                        contentDescription = stringResource(Res.string.player_queue),
                        colors = colors,
                        selected = if (ForkUi.wideLayout) ForkUi.queueOpen else ForkUi.queueSheetOpen,
                        buttonSize = bottomActionButtonSize,
                        iconSize = bottomActionIconSize,
                        onClick = {
                            if (ForkUi.wideLayout && forkToggleQueueLeft != null) forkToggleQueueLeft()
                            else ForkUi.queueSheetOpen = !ForkUi.queueSheetOpen
                        },
                    )
                }
                if (showCollapse && !forkTopBar) Box(modifier = Modifier.align(Alignment.Center)) {
                    NaviampTooltip(stringResource(Res.string.now_playing_collapse_player), colors) {
                        IconButton(
                            onClick = { actions.display(NowPlayingDisplayAction.Collapse) },
                            modifier = Modifier.requiredSize(bottomActionButtonSize),
                        ) {
                            Icon(
                                imageVector = NaviampIcons.ChevronDown,
                                contentDescription = stringResource(Res.string.now_playing_collapse_player),
                                tint = colors.secondaryText,
                                modifier = Modifier.requiredSize(bottomActionIconSize),
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(naviampTouchTargetGap(bottomActionButtonSize)),
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    if (showWindowFullscreen && !fullscreenInMenu) {
                        NaviampWindowFullscreenButton(colors, bottomActionButtonSize, bottomActionIconSize)
                    }
                    if (!forkTopBar) NaviampTransportIconButton(
                        enabled = nowPlaying.lyricsAvailable,
                        icon = NaviampTransportIcons.Lyrics,
                        contentDescription = stringResource(if (nowPlaying.lyricsVisible) Res.string.action_hide_lyrics else Res.string.action_show_lyrics),
                        colors = colors,
                        selected = nowPlaying.lyricsVisible,
                        buttonSize = bottomActionButtonSize,
                        iconSize = bottomActionIconSize,
                        onClick = { actions.display(NowPlayingDisplayAction.ToggleLyrics) },
                    )
                    // Fork (Nazmo): en el PC (grande y pequeño) el volumen es un altavoz con barra vertical.
                    if ((forkPart == 3 || (forkPart == 0 && ForkUi.wideLayout)) && volumeVisible) {
                        ForkVolumeButton(
                            value = volumeValue,
                            colors = colors,
                            buttonSize = bottomActionButtonSize,
                            iconSize = bottomActionIconSize,
                            onChanging = { isChangingVolume = it },
                            onValueChanged = {
                                volumeValue = it
                                actions.changeVolume((it * 100).toInt().coerceIn(0, 100))
                            },
                        )
                    }
                    if (!forkTopBar) forkMenuButton()
                }
            }
        }
    }

    if (trackDetailsOpen) {
        TrackDetailsDialog(
            sections = if (nowPlaying.isLive) nowPlaying.streamDetailSections.localizedStreamDetailSections() else nowPlaying.detailSections,
            colors = colors,
            onDismissRequest = { trackDetailsOpen = false },
            title = stringResource(if (nowPlaying.isLive) Res.string.stream_details else Res.string.playlist_item_details),
        )
    }
    if (sleepTimerDialogOpen) {
        SleepTimerDialog(
            colors = colors,
            timer = nowPlaying.sleepTimer,
            onDismissRequest = { sleepTimerDialogOpen = false },
            onTimerSelected = { request ->
                sleepTimerDialogOpen = false
                actions.selectSleepTimer(request)
            },
            onCancelTimer = {
                sleepTimerDialogOpen = false
                actions.cancelSleepTimer()
            },
        )
    }
    if (emptyQueueDialogOpen) {
        ConfirmActionDialog(
            title = stringResource(Res.string.ui2_empty_queue_title),
            message = stringResource(Res.string.ui2_empty_queue_message),
            confirmLabel = stringResource(Res.string.action_empty_queue),
            colors = colors,
            onDismissRequest = { emptyQueueDialogOpen = false },
            onConfirm = {
                emptyQueueDialogOpen = false
                actions.emptyQueue()
            },
        )
    }
}

internal fun NowPlayingUi.selectedRemotePlaybackOutputName(): String? =
    remoteOutputDeviceName ?: playbackOutputs
        .firstOrNull { output -> output.selected && output.deviceId != null }
        ?.displayName

internal fun nowPlayingActionMenuEnabled(nowPlaying: NowPlayingUi): Boolean =
    nowPlaying.menuEnabled || nowPlaying.remoteOutputDeviceName != null ||
        nowPlaying.playbackOutputs.isNotEmpty() || nowPlaying.outputPickerAvailable()

/** The cast button opens the "Play on" picker, or the Cast chooser when Cast is the only output. */
internal fun NowPlayingUi.outputPickerAvailable(): Boolean = castAvailable || connectOutputsAvailable

internal fun NowPlayingUi.outputPickerLabel(): org.jetbrains.compose.resources.StringResource =
    if (connectOutputsAvailable) Res.string.output_picker_title else Res.string.now_playing_cast_to_device

/** Keep ratings centered between audio fields, falling back to two lines when text cannot fit. */
@Composable
private fun FilledArtworkMetadataRow(
    nowPlaying: NowPlayingUi,
    colors: NaviampColors,
    showRating: Boolean,
    showAudioInfo: Boolean,
    largeSizing: Boolean,
    onToggleFavorite: () -> Unit,
    onRatingSelected: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ratingVisible = showRating && !nowPlaying.isLive &&
        (nowPlaying.canFavorite || nowPlaying.canRate)
    val audioVisible = showAudioInfo && nowPlaying.audioInfo.isNotBlank()
    if (!ratingVisible && !audioVisible) return
    val (format, quality) = nowPlaying.audioInfo.compactAudioInfoParts()
    val textStyle = TextStyle(fontSize = if (largeSizing) 14.sp else 11.sp).withNaviampFont()
    val measurer = rememberTextMeasurer()
    val favoriteWidth = if (largeSizing) 30.dp else 24.dp
    val starsWidth = if (largeSizing) 116.dp else 92.dp
    val ratingWidth = (if (nowPlaying.canFavorite) favoriteWidth else 0.dp) +
        (if (nowPlaying.canRate) starsWidth else 0.dp) +
        (if (nowPlaying.canFavorite && nowPlaying.canRate) 3.dp else 0.dp)
    val gap = 8.dp

    @Composable fun ratings() {
        RatingRow(nowPlaying.favoriteActive, nowPlaying.canFavorite, nowPlaying.userRating, nowPlaying.canRate,
            colors, onToggleFavorite, onRatingSelected,
            iconSize = if (largeSizing) 21.dp else 17.dp,
            favoriteSlotWidth = favoriteWidth, starSlotWidth = if (largeSizing) 23.dp else 18.dp,
            starsWidth = starsWidth, modifier = Modifier.testTag("now-playing-filled-rating"))
    }

    BoxWithConstraints(modifier.testTag("now-playing-filled-metadata")) {
        val sideWidth = (maxWidth - ratingWidth - gap * 2) / 2
        val requiredAudioWidth = with(LocalDensity.current) {
            maxOf(measurer.measure(format, textStyle).size.width,
                measurer.measure(quality, textStyle).size.width).toDp()
        }
        when {
            ratingVisible && audioVisible && sideWidth >= requiredAudioWidth -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(gap),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(format, color = colors.secondaryText, style = textStyle,
                    textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                ratings()
                Text(quality, color = colors.secondaryText, style = textStyle,
                    textAlign = TextAlign.Start, maxLines = 1, modifier = Modifier.weight(1f))
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                if (ratingVisible) ratings()
                if (audioVisible) Text(nowPlaying.audioInfo, color = colors.secondaryText,
                    style = textStyle, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CompactMetadataRow(
    nowPlaying: NowPlayingUi,
    colors: NaviampColors,
    showRating: Boolean,
    showAudioInfo: Boolean,
    onToggleFavorite: () -> Unit,
    onRatingSelected: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val showRatingControls = showRating && !nowPlaying.isLive &&
        (nowPlaying.canFavorite || nowPlaying.canRate)
    val showAudioText = showAudioInfo && nowPlaying.audioInfo.isNotBlank()
    if (!showRatingControls && !showAudioText) return
    val (audioType, audioQuality) = nowPlaying.audioInfo.compactAudioInfoParts()

    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier,
    ) {
        if (showAudioText) {
            Text(
                audioType,
                color = colors.secondaryText,
                fontSize = 11.sp,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(36.dp),
            )
        }
        if (showRatingControls) {
            RatingRow(
                favoriteActive = nowPlaying.favoriteActive,
                canFavorite = nowPlaying.canFavorite,
                rating = nowPlaying.userRating,
                canRate = nowPlaying.canRate,
                colors = colors,
                onToggleFavorite = onToggleFavorite,
                onRatingSelected = onRatingSelected,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        } else if (showAudioText && audioQuality.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
        }
        if (showAudioText) {
            Text(
                audioQuality,
                color = colors.secondaryText,
                fontSize = 11.sp,
                textAlign = TextAlign.Start,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(58.dp),
            )
        }
    }
}

private fun String.compactAudioInfoParts(): Pair<String, String> {
    val parts = trim().split(Regex("\\s{2,}"), limit = 2)
    if (parts.size == 2) return parts[0] to parts[1]
    val firstSpace = indexOf(' ')
    return if (firstSpace > 0) {
        substring(0, firstSpace) to substring(firstSpace + 1).trim()
    } else {
        this to ""
    }
}

private fun NowPlayingUi.currentLyricMirrorTunnelStage(): LyricMirrorTunnelStage {
    val positionMillis = positionSeconds?.times(1000)?.toLong() ?: return EmptyLyricMirrorTunnelStage
    if (lyricsLines.isEmpty()) return EmptyLyricMirrorTunnelStage
    val activeIndex = lyricsLines.indexOfLast { line ->
        val startMillis = line.startMillis?.plus(lyricsOffsetMillis)
        startMillis != null && startMillis <= positionMillis + LyricsAutoScrollLeadMillis
    }
    if (activeIndex < 0) return EmptyLyricMirrorTunnelStage
    val activeLine = lyricsLines.getOrNull(activeIndex)?.takeIf { it.text.isNotBlank() }
        ?: return EmptyLyricMirrorTunnelStage
    val activeStart = activeLine.startMillis?.plus(lyricsOffsetMillis)
    val nextIndex = lyricsLines.indexOfFirstAfter(activeIndex) { it.startMillis != null && it.text.isNotBlank() }
    val nextStart = lyricsLines.getOrNull(nextIndex)?.startMillis?.plus(lyricsOffsetMillis)
    val progress = if (activeStart != null && nextStart != null && nextStart > activeStart) {
        ((positionMillis - activeStart).toFloat() / (nextStart - activeStart).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    if (activeStart != null &&
        positionMillis - activeStart > LyricMirrorTunnelLineHoldMillis &&
        (nextStart == null || nextStart - positionMillis > LyricMirrorTunnelUpcomingLeadMillis)
    ) {
        return EmptyLyricMirrorTunnelStage
    }
    val lines = mutableListOf<LyricMirrorTunnelLine>()
    val previousIndex = lyricsLines.indexOfLastBefore(activeIndex) { it.startMillis != null && it.text.isNotBlank() }
    if (previousIndex >= 0 && activeStart != null) {
        val previous = lyricsLines[previousIndex]
        val exitProgress = ((positionMillis - activeStart).toFloat() / LyricMirrorTunnelFallMillis).coerceIn(0f, 1f)
        if (exitProgress < 1f) {
            lines += LyricMirrorTunnelLine(
                key = previous.lyricMirrorTunnelKey(),
                text = previous.text,
                progressToNext = 1f,
                enterProgress = 1f,
                exitProgress = exitProgress,
                verticalSlot = lyricMirrorTunnelSlot(previousIndex),
                role = LyricMirrorTunnelLineRole.Previous,
            )
        }
    }
    lines += LyricMirrorTunnelLine(
        key = activeLine.lyricMirrorTunnelKey(),
        text = activeLine.text,
        progressToNext = progress,
        enterProgress = if (activeStart != null) {
            ((positionMillis - activeStart).toFloat() / LyricMirrorTunnelEnterMillis).coerceIn(0f, 1f)
        } else {
            1f
        },
        exitProgress = 0f,
        verticalSlot = lyricMirrorTunnelSlot(activeIndex),
        role = LyricMirrorTunnelLineRole.Active,
    )
    return LyricMirrorTunnelStage(lines)
}

private inline fun <T> List<T>.indexOfFirstAfter(index: Int, predicate: (T) -> Boolean): Int {
    for (candidate in index + 1 until size) {
        if (predicate(this[candidate])) return candidate
    }
    return -1
}

private inline fun <T> List<T>.indexOfLastBefore(index: Int, predicate: (T) -> Boolean): Int {
    for (candidate in index - 1 downTo 0) {
        if (predicate(this[candidate])) return candidate
    }
    return -1
}

private fun lyricMirrorTunnelSlot(index: Int): Float {
    val slots = floatArrayOf(-0.36f, 0.18f, -0.08f, 0.42f, -0.58f, 0.02f)
    return slots[index.floorMod(slots.size)]
}

private fun NaviampLyricLineUi.lyricMirrorTunnelKey(): String =
    "lyric-$startMillis-$text"

private fun Int.floorMod(modulus: Int): Int =
    ((this % modulus) + modulus) % modulus

private const val LyricMirrorTunnelEnterMillis = 820f
private const val LyricMirrorTunnelFallMillis = 3800f
private const val LyricMirrorTunnelUpcomingLeadMillis = 1320L
private const val LyricMirrorTunnelLineHoldMillis = 5000L

@Composable
private fun LiveVisualizerSurface(
    coverArtUrl: String?,
    bandsProvider: () -> List<Float>,
    visualizer: NaviampVisualizer,
    visualizerColors: NaviampPlayerColors,
    active: Boolean,
    tempoBpm: Int?,
    colors: NaviampColors,
    lyricStage: LyricMirrorTunnelStage,
    modifier: Modifier = Modifier,
) {
    PlatformLiveVisualizerSurface(
        coverArtUrl = coverArtUrl,
        bandsProvider = bandsProvider,
        visualizer = visualizer,
        visualizerColors = visualizerColors,
        active = active,
        tempoBpm = tempoBpm,
        colors = colors,
        lyricStage = lyricStage,
        modifier = modifier,
    )
}

@Composable
internal expect fun PlatformLiveVisualizerSurface(
    coverArtUrl: String?,
    bandsProvider: () -> List<Float>,
    visualizer: NaviampVisualizer,
    visualizerColors: NaviampPlayerColors,
    active: Boolean,
    tempoBpm: Int?,
    colors: NaviampColors,
    lyricStage: LyricMirrorTunnelStage,
    modifier: Modifier = Modifier,
)

private fun Modifier.visualizerContextMenu(onOpen: () -> Unit): Modifier =
    pointerInput(onOpen) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                    onOpen()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

internal fun Modifier.visualizerSwipe(onSwiped: (VisualizerCycleDirection) -> Unit): Modifier =
    pointerInput(onSwiped) {
        val thresholdPx = maxOf(64.dp.toPx(), size.width * 0.15f)
        val edgeExclusionPx = 24.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.type != PointerType.Touch && down.type != PointerType.Stylus) return@awaitEachGesture
            if (down.position.x < edgeExclusionPx || down.position.x > size.width - edgeExclusionPx) {
                return@awaitEachGesture
            }
            val intent = SwipeGestureIntentLock(viewConfiguration.touchSlop)
            var horizontal = 0f
            var vertical = 0f
            var released = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed } > 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val movement = change.positionChange()
                horizontal += movement.x
                vertical += movement.y
                if (!change.pressed) {
                    released = true
                    break
                }
                when (intent.update(horizontal, vertical)) {
                    SwipeGestureIntent.Horizontal -> change.consume()
                    SwipeGestureIntent.Vertical -> break
                    SwipeGestureIntent.Pending -> Unit
                }
            }
            if (released && intent.intent == SwipeGestureIntent.Horizontal && kotlin.math.abs(horizontal) >= thresholdPx) {
                onSwiped(if (horizontal < 0f) VisualizerCycleDirection.Next else VisualizerCycleDirection.Previous)
            }
        }
    }

@Composable
private fun NowPlayingProgressRow(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    canSeek: Boolean,
    colors: NaviampColors,
    controlColors: NaviampColors,
    timeFontSize: TextUnit,
    timeWidth: Dp,
    onSeek: (Double) -> Unit,
    // Fork (Nazmo): barra de progreso siempre plana, nunca con ondas.
    thinLine: Boolean = true,
) {
    // Layout tracks structure and active scrubbing. Shared cached rendering and live semantics
    // consume playback ticks without recomposing or repainting this row.
    val progressState = playbackProgress?.collectAsState()
    val durationSeconds = remember(nowPlaying.id, nowPlaying.durationSeconds) {
        nowPlaying.durationSeconds ?: playbackProgress?.value?.durationSeconds
    }
    val structuralProgressFraction = playbackFraction(nowPlaying.positionSeconds, durationSeconds)
    var scrubberOverride by remember(nowPlaying.id) { mutableStateOf<Float?>(null) }
    val scrubberValue = scrubberOverride ?: structuralProgressFraction.toFloat()

    NaviampPlaybackDirection { Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        NowPlayingPositionLabel(
            nowPlaying = nowPlaying,
            progressState = progressState,
            colors = colors,
            fontSize = timeFontSize,
            width = timeWidth,
        )
        if (nowPlaying.isLive) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(22.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(controlColors.accent.copy(alpha = 0.7f)),
                )
            }
        } else {
            WaveformScrubber(
                amplitudes = if (thinLine) emptyList() else nowPlaying.waveform?.amplitudes.orEmpty(),
                value = scrubberValue.coerceIn(0f, 1f),
                drawValue = {
                    scrubberOverride ?: playbackFraction(
                        progressState?.value?.positionSeconds ?: nowPlaying.positionSeconds,
                        durationSeconds,
                    ).toFloat()
                },
                enabled = canSeek && durationSeconds != null,
                smoothProgress = nowPlaying.isPlaying && scrubberOverride == null,
                durationSeconds = durationSeconds,
                progressIdentity = nowPlaying.id,
                colors = controlColors,
                onValueChange = {
                    scrubberOverride = it
                },
                onValueChangeFinished = { seekFraction ->
                    seekSecondsForFraction(seekFraction, durationSeconds)?.let(onSeek)
                    scrubberOverride = null
                },
                modifier = Modifier
                    .weight(1f)
                    .height(if (thinLine) 18.dp else 28.dp),
            )
        }
        Text(
            if (nowPlaying.isLive) stringResource(Res.string.settings_experience_related_tracks_title) else secondsLabel(durationSeconds),
            color = colors.primaryText,
            textAlign = TextAlign.Center,
            fontSize = timeFontSize,
            modifier = Modifier.width(timeWidth),
        )
    } }
}

@Composable
internal fun NowPlayingPositionLabel(
    nowPlaying: NowPlayingUi,
    progressState: State<PlaybackProgress>?,
    colors: NaviampColors,
    fontSize: TextUnit,
    width: Dp,
) {
    val liveLabel = stringResource(Res.string.ui2_live)
    NaviampRasterValueText(text = {
        val positionSeconds = progressState?.value?.positionSeconds ?: nowPlaying.positionSeconds
        AnnotatedString(if (nowPlaying.isLive) liveLabel else secondsLabel(positionSeconds))
    }, style = TextStyle(color = colors.primaryText, fontSize = fontSize, textAlign = TextAlign.Center), width = width)
}

@Composable
private fun currentPlaybackProgress(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
): PlaybackProgress {
    if (playbackProgress == null) {
        return PlaybackProgress(nowPlaying.positionSeconds, nowPlaying.durationSeconds)
    }
    val progress by playbackProgress.collectAsState()
    return progress
}

internal fun waveformPlayedColor(colors: NaviampColors, enabled: Boolean): Color =
    colors.accent.mix(colors.primaryText, 0.52f).copy(alpha = if (enabled) 0.98f else 0.92f)

@Composable
internal fun WaveformScrubber(
    amplitudes: List<Float>,
    value: Float,
    drawValue: () -> Float = { value },
    enabled: Boolean,
    smoothProgress: Boolean = false,
    durationSeconds: Double? = null,
    continuousWaveform: Boolean = true,
    progressIdentity: String? = null,
    colors: NaviampColors,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayAmplitudes = remember(amplitudes) { cleanWaveformAmplitudes(amplitudes) }
    val accessibilityLabel = stringResource(Res.string.now_playing_playback_position)
    val playedColor = waveformPlayedColor(colors, enabled)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // This waveform's visual and pointer timeline runs left to right in every locale.
                val target = when (event.key) {
                    Key.DirectionLeft -> drawValue() - .01f
                    Key.DirectionRight -> drawValue() + .01f
                    Key.DirectionDown -> drawValue() - .01f
                    Key.DirectionUp -> drawValue() + .01f
                    Key.MoveHome -> 0f
                    Key.MoveEnd -> 1f
                    Key.PageDown -> drawValue() - .1f
                    Key.PageUp -> drawValue() + .1f
                    else -> return@onPreviewKeyEvent false
                }.coerceIn(0f, 1f)
                currentOnValueChange(target)
                currentOnValueChangeFinished(target)
                true
            }
            .onFocusChanged { focused = it.isFocused }
            .focusable(enabled)
            .naviampLiveSemantics({ drawValue().coerceIn(0f, 1f) }) { progress ->
                contentDescription = accessibilityLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = progress,
                    range = 0f..1f,
                )
                if (enabled) {
                    setProgress { targetValue ->
                        val boundedValue = targetValue.coerceIn(0f, 1f)
                        onValueChange(boundedValue)
                        onValueChangeFinished(boundedValue)
                        true
                    }
                }
            }
            .pointerInput(enabled, progressIdentity) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun fractionForX(x: Float): Float =
                        waveformSeekFraction(
                            x = x,
                            width = size.width,
                        )

                    var latestValue = fractionForX(down.position.x)
                    currentOnValueChange(latestValue)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        latestValue = fractionForX(change.position.x)
                        change.consume()
                        if (!change.pressed) break
                        currentOnValueChange(latestValue)
                    }
                    currentOnValueChangeFinished(latestValue)
                }
            },
    ) {
        NaviampRasterWaveform({ drawValue().coerceIn(0f, 1f) }, smoothProgress, durationSeconds, progressIdentity,
            listOf(displayAmplitudes, enabled, colors, continuousWaveform, focused)) { progress ->
            drawWaveformScrubberContent(displayAmplitudes, progress, enabled, colors, continuousWaveform, playedColor)
            if (focused) drawRoundRect(colors.primaryText, cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

internal fun DrawScope.drawWaveformScrubberContent(
    displayAmplitudes: List<Float>, currentDrawValue: Float, enabled: Boolean,
    colors: NaviampColors, continuousWaveform: Boolean, playedColor: Color,
) {
    if (displayAmplitudes.isEmpty()) {
        drawFallbackScrubLine(currentDrawValue, enabled, colors)
        return
    }

    val centerY = size.height / 2f
    val visibleBars = waveformVisibleBarCount(displayAmplitudes.size)
    val step = size.width / visibleBars.toFloat()
    val strokeWidth = (step * 0.72f).coerceIn(0.75f, 2.4f)
    val minBarHeight = 2.5f
    val maxBarHeight = size.height * 0.92f

    val drawBars: DrawScope.(Color) -> Unit = drawWaveform@ { color ->
        if (continuousWaveform) {
            drawContinuousWaveform(displayAmplitudes, color)
            return@drawWaveform
        }
        repeat(visibleBars) { index ->
            val sourceIndex = if (visibleBars == 1) {
                0
            } else {
                ((index / (visibleBars - 1f)) * (displayAmplitudes.size - 1)).toInt()
            }
            val amplitude = displayAmplitudes[sourceIndex].coerceIn(0f, 1f)
            val barHeight = (minBarHeight + amplitude * (maxBarHeight - minBarHeight))
                .coerceAtMost(size.height)
            val x = index * step + step / 2f
            drawLine(
                color = color,
                start = Offset(x, centerY - barHeight / 2f),
                end = Offset(x, centerY + barHeight / 2f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
    drawBars(colors.primaryText.copy(alpha = if (enabled) 0.34f else 0.16f))
    clipRect(right = waveformPlayedClipWidth(size.width, currentDrawValue)) {
        drawBars(playedColor)
    }
}

private fun DrawScope.drawContinuousWaveform(amplitudes: List<Float>, color: Color) {
    if (amplitudes.isEmpty() || size.width <= 0f || size.height <= 0f) return
    val centerY = size.height / 2f
    val minHalfHeight = 1.25f
    val maxHalfHeight = size.height * 0.46f
    val lastIndex = amplitudes.lastIndex
    val xFor: (Int) -> Float = { index ->
        if (lastIndex == 0) size.width / 2f else size.width * index / lastIndex.toFloat()
    }
    val halfHeightFor: (Int) -> Float = { index ->
        minHalfHeight + amplitudes[index].coerceIn(0f, 1f) * (maxHalfHeight - minHalfHeight)
    }
    val path = Path().apply {
        moveTo(0f, centerY)
        amplitudes.indices.forEach { index ->
            lineTo(xFor(index), centerY - halfHeightFor(index))
        }
        amplitudes.indices.reversed().forEach { index ->
            lineTo(xFor(index), centerY + halfHeightFor(index))
        }
        close()
    }
    drawPath(path = path, color = color)
}

internal fun waveformSeekFraction(x: Float, width: Int): Float =
    waveformSeekFraction(x, width.toFloat())

internal fun waveformSeekFraction(x: Float, width: Float): Float =
    (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)

internal fun waveformPlayedClipWidth(width: Float, value: Float): Float =
    width.coerceAtLeast(0f) * value.coerceIn(0f, 1f)

private fun DrawScope.drawFallbackScrubLine(
    value: Float,
    enabled: Boolean,
    colors: NaviampColors,
) {
    val centerY = size.height / 2f
    val endX = size.width * value.coerceIn(0f, 1f)
    drawLine(
        color = colors.primaryText.copy(alpha = if (enabled) 0.34f else 0.16f),
        start = Offset.Zero.copy(y = centerY),
        end = Offset(size.width, centerY),
        strokeWidth = 5f,
        cap = StrokeCap.Round,
    )
    drawLine(
        color = colors.accent.copy(alpha = if (enabled) 1f else 0.7f),
        start = Offset.Zero.copy(y = centerY),
        end = Offset(endX, centerY),
        strokeWidth = 5f,
        cap = StrokeCap.Round,
    )
    // Fork: punto blanco al final de lo reproducido, como Spotify.
    if (enabled) drawCircle(color = colors.primaryText, radius = 7f, center = Offset(endX, centerY))
}
/** The heart and rating stars are drawn a little larger than their slot sizes suggest, so they read well and are easy to hit. */
private const val RatingIconScale = 1.18f


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun RatingRow(
    favoriteActive: Boolean,
    canFavorite: Boolean,
    rating: Int?,
    canRate: Boolean,
    colors: NaviampColors,
    onToggleFavorite: () -> Unit,
    onRatingSelected: (Int?) -> Unit,
    iconSize: Dp = 17.dp,
    favoriteSlotWidth: Dp = 24.dp,
    starSlotWidth: Dp = 18.dp,
    starsWidth: Dp = 92.dp,
    modifier: Modifier = Modifier,
    onFavoriteLongPress: (() -> Unit)? = null,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(0.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(vertical = 1.dp),
    ) {
        val inactiveColor = colors.primaryText.copy(alpha = 0.72f)
        // The heart and stars stay close together, so each gets a compact-width, full-height touch target.
        val ratingIconSize = iconSize * RatingIconScale
        val compactSlot = maxOf(NaviampCompactTouchTargetWidth, ratingIconSize + 4.dp)
        val favoriteSlot = favoriteSlotWidth.coerceAtLeast(compactSlot)
        val starSlot = starSlotWidth.coerceAtLeast(compactSlot)
        if (canFavorite) Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(favoriteSlot, NaviampMinimumTouchTarget)
                // Fork (Nazmo): mantener pulsado el corazón = añadir a playlist.
                .combinedClickable(
                    enabled = canFavorite,
                    role = Role.Button,
                    onLongClick = onFavoriteLongPress,
                    onClick = onToggleFavorite,
                ),
        ) {
            Icon(
                imageVector = if (favoriteActive) NaviampTransportIcons.HeartFilled else NaviampTransportIcons.Heart,
                contentDescription = stringResource(if (favoriteActive) Res.string.action_remove_favorite else Res.string.tv_favorite),
                tint = if (favoriteActive) colors.favorite else inactiveColor,
                modifier = Modifier.size(ratingIconSize),
            )
        }
        // Fork (Nazmo): sin estrellas, solo el corazón.
        if (canRate && false) Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.width(starsWidth.coerceAtLeast(starSlot * 5))) {
            (1..5).forEach { value ->
                val selected = (rating ?: 0) >= value
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(starSlot, NaviampMinimumTouchTarget)
                        .clickable(enabled = canRate, role = Role.Button) {
                            onRatingSelected(if (rating == value) null else value)
                        },
                ) {
                    Icon(
                        imageVector = if (selected) NaviampTransportIcons.StarFilled else NaviampTransportIcons.Star,
                        contentDescription = stringResource(Res.string.ui2_star_rating, value),
                        tint = if (selected) colors.primaryText else inactiveColor,
                        modifier = Modifier.size(ratingIconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun VolumeRow(
    value: Float,
    isChangingVolume: (Boolean) -> Unit,
    onValueChanged: (Float) -> Unit,
    colors: NaviampColors,
    trackWidth: Dp? = null,
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var focused by remember { mutableStateOf(false) }
    val accessibilityLabel = stringResource(Res.string.now_playing_volume)
    val currentOnValueChanged by rememberUpdatedState(onValueChanged)
    val currentIsChangingVolume by rememberUpdatedState(isChangingVolume)
    val density = LocalDensity.current
    val thumbRadiusPx = with(density) { VolumeThumbRadius.toPx() }

    fun updateFromX(x: Float) {
        val trackWidth = (widthPx - thumbRadiusPx * 2f).coerceAtLeast(1f)
        currentOnValueChanged(((x - thumbRadiusPx) / trackWidth).coerceIn(0f, 1f))
    }

    fun commitVolume(target: Float) {
        currentIsChangingVolume(true)
        try { currentOnValueChanged(target.coerceIn(0f, 1f)) }
        finally { currentIsChangingVolume(false) }
    }

    val rowModifier = if (trackWidth == null) {
        Modifier.fillMaxWidth().padding(horizontal = 14.dp)
    } else {
        Modifier.width(trackWidth + 25.dp)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = rowModifier,
    ) {
        Icon(
            imageVector = NaviampTransportIcons.Volume,
            contentDescription = null,
            tint = colors.primaryText.copy(alpha = 0.86f),
            modifier = Modifier.size(17.dp),
        )
        Canvas(
            modifier = (if (trackWidth == null) Modifier.weight(1f) else Modifier.width(trackWidth))
                .height(24.dp)
                .testTag("now-playing-volume-slider")
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    // The custom volume track, like the waveform, is drawn left to right in every locale.
                    val target = when (event.key) {
                        Key.DirectionLeft, Key.DirectionDown -> value - .05f
                        Key.DirectionRight, Key.DirectionUp -> value + .05f
                        Key.PageDown -> value - .1f
                        Key.PageUp -> value + .1f
                        Key.MoveHome -> 0f
                        Key.MoveEnd -> 1f
                        else -> return@onPreviewKeyEvent false
                    }
                    commitVolume(target)
                    true
                }
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .semantics {
                    contentDescription = accessibilityLabel
                    progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f)
                    setProgress { target ->
                        if (!target.isFinite()) false else {
                            commitVolume(target)
                            true
                        }
                    }
                }
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(widthPx, thumbRadiusPx) {
                    detectTapGestures { offset ->
                        currentIsChangingVolume(true)
                        updateFromX(offset.x)
                        currentIsChangingVolume(false)
                    }
                }
                .pointerInput(widthPx, thumbRadiusPx) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            currentIsChangingVolume(true)
                            updateFromX(offset.x)
                        },
                        onDrag = { change, _ -> updateFromX(change.position.x) },
                        onDragEnd = { currentIsChangingVolume(false) },
                        onDragCancel = { currentIsChangingVolume(false) },
                    )
                },
        ) {
            val centerY = size.height / 2f
            val thumbRadius = VolumeThumbRadius.toPx()
            val startX = thumbRadius
            val trackEndX = (size.width - thumbRadius).coerceAtLeast(startX)
            val endX = startX + (trackEndX - startX) * value.coerceIn(0f, 1f)
            val volumeColor = colors.accent.copy(alpha = 0.92f)
            drawLine(
                color = colors.primaryText.copy(alpha = 0.24f),
                start = Offset(startX, centerY),
                end = Offset(trackEndX, centerY),
                strokeWidth = 5f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = volumeColor,
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = 5f,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.32f),
                radius = thumbRadius + 2f,
                center = Offset(endX, centerY),
            )
            drawCircle(
                color = volumeColor,
                radius = thumbRadius,
                center = Offset(endX, centerY),
            )
            drawCircle(
                color = colors.primaryText.copy(alpha = 0.86f),
                radius = thumbRadius * 0.42f,
                center = Offset(endX, centerY),
            )
            if (focused) drawRoundRect(colors.primaryText,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

private val NowPlayingArtShadowMargin = 12.dp
private val FullNowPlayingControlsReserve = 480.dp // Fork: que quepan todos los controles sin desplazar
private const val FullNowPlayingTypographyMaxScale = 1.35f
private val CompactNowPlayingStackBreakpoint = 640.dp
private val CompactNowPlayingStackGap = 3.dp
private val CompactNowPlayingDetailsMinHeight = 132.dp
private val WideNowPlayingArtMinHeight = 112.dp
private val WideNowPlayingDetailsMinHeight = 232.dp
private val WideNowPlayingDetailsTopPadding = 8.dp
private val VolumeThumbRadius = 6.dp

internal fun fullNowPlayingTypographyScale(artSize: Dp): Float =
    (
        1f +
            ((artSize.value - 330f).coerceAtLeast(0f) / 420f) *
            (FullNowPlayingTypographyMaxScale - 1f)
        ).coerceIn(1f, FullNowPlayingTypographyMaxScale)

internal fun waveformVisibleBarCount(amplitudeCount: Int): Int = amplitudeCount.coerceAtLeast(0)

@Composable
private fun NowPlayingSidePanel(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    colors: NaviampColors,
    selectedTab: NaviampNowPlayingTab,
    onTabSelected: (NaviampNowPlayingTab) -> Unit,
    showStationList: Boolean,
    showLyrics: Boolean,
    compactQueueRows: Boolean = false,
    actions: NaviampNowPlayingActions,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.12f))
            .padding(8.dp),
    ) {
        if (showStationList) {
            Text(stringResource(Res.string.tv_home_stations).uppercase(), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            NowPlayingItemList(
                items = nowPlaying.radioStations,
                colors = colors,
                currentId = nowPlaying.id,
                showActions = false,
                onClick = { item ->
                    actions.selectItem(item, NowPlayingSelectionAction.SelectRadioStation)
                },
                onAction = actions.onQueueItemAction,
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        val backToListState = remember(nowPlaying.id, nowPlaying.isLive) { LazyListState() }
        val upNextListState = remember(nowPlaying.id, nowPlaying.isLive) { LazyListState() }
        val relatedListState = remember(nowPlaying.id, nowPlaying.isLive) { LazyListState() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                NowPlayingTabButton(stringResource(Res.string.ui2_tab_back_to), selectedTab == NaviampNowPlayingTab.BackTo, colors) {
                    onTabSelected(NaviampNowPlayingTab.BackTo)
                }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                NowPlayingTabButton(stringResource(Res.string.ui2_tab_up_next), selectedTab == NaviampNowPlayingTab.UpNext, colors) {
                    onTabSelected(NaviampNowPlayingTab.UpNext)
                }
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                NowPlayingTabButton(nowPlaying.relatedTabLabel.resolve(), selectedTab == NaviampNowPlayingTab.Related, colors) {
                    onTabSelected(NaviampNowPlayingTab.Related)
                }
            }
        }

        val items = when (selectedTab) {
            NaviampNowPlayingTab.BackTo -> nowPlaying.backTo
            NaviampNowPlayingTab.UpNext -> nowPlaying.upNext
            NaviampNowPlayingTab.Related -> nowPlaying.related
        }
        val onClick = when (selectedTab) {
            NaviampNowPlayingTab.Related -> { item: NaviampNowPlayingItemUi ->
                actions.selectItem(item, NowPlayingSelectionAction.SelectRelatedItem)
            }
            else -> { item: NaviampNowPlayingItemUi ->
                actions.selectItem(item, NowPlayingSelectionAction.SelectQueueItem)
            }
        }
        val playAfterCurrentGroupLabel = stringResource(Res.string.action_play_after_current_group)
        val playImmediatelyNextLabel = stringResource(Res.string.action_play_immediately_next)
        val rowActions = when (selectedTab) {
            NaviampNowPlayingTab.Related -> relatedTrackRowActions(playAfterCurrentGroupLabel, playImmediatelyNextLabel)
            NaviampNowPlayingTab.UpNext -> if (nowPlaying.queueManagementActionsOnly) {
                listOf(
                    NaviampAction.RemoveFromQueue.toSpec(),
                    NaviampAction.PlayNext.toSpec(),
                    NaviampAction.PlayNextTrack.toSpec(),
                )
            } else {
                upNextQueueRowActions(playAfterCurrentGroupLabel, playImmediatelyNextLabel)
            }
            else -> if (nowPlaying.queueManagementActionsOnly) emptyList() else queueRowActions(playAfterCurrentGroupLabel, playImmediatelyNextLabel)
        }
        val listState = when (selectedTab) {
            NaviampNowPlayingTab.BackTo -> backToListState
            NaviampNowPlayingTab.UpNext -> upNextListState
            NaviampNowPlayingTab.Related -> relatedListState
        }
        val swipeSettings = LocalTrackSwipeSettings.current
        NowPlayingItemList(
            items = items,
            colors = colors,
            listState = listState,
            emptyLabel = when (selectedTab) {
                NaviampNowPlayingTab.BackTo -> stringResource(Res.string.ui2_back_to_empty)
                NaviampNowPlayingTab.UpNext -> stringResource(Res.string.ui2_up_next_empty)
                NaviampNowPlayingTab.Related -> nowPlaying.relatedEmptyLabel.resolve()
            },
            playlistChoices = nowPlaying.playlistChoices,
            useInlinePlaylistPicker = false,
            canAddToPlaylist = nowPlaying.canAddToPlaylist && nowPlaying.canEditPlaylistMembership,
            onClick = onClick,
            rowActions = rowActions,
            onAction = actions.onQueueItemAction,
            canToggleFavorite = nowPlaying.canFavorite,
            swipeRightAction = if (selectedTab == NaviampNowPlayingTab.Related) {
                swipeSettings.relatedRight
            } else {
                swipeSettings.queueRight
            },
            swipeLeftAction = if (selectedTab == NaviampNowPlayingTab.Related) {
                swipeSettings.relatedLeft
            } else {
                swipeSettings.queueLeft
            },
            queueContext = selectedTab != NaviampNowPlayingTab.Related,
            compactRows = compactQueueRows,
            modifier = Modifier.weight(if (showLyrics) 0.62f else 1f),
        )
        if (showLyrics) {
            LyricsPanel(
                nowPlaying = nowPlaying,
                playbackProgress = playbackProgress,
                colors = colors,
                onSeek = actions::seek,
                onOffsetChanged = actions::changeLyricsOffset,
                onDisplayTimingSelected = actions::selectLyricsDisplayTiming,
                modifier = Modifier.weight(0.38f),
            )
        }
    }
}

@Composable
private fun LyricsPanel(
    nowPlaying: NowPlayingUi,
    playbackProgress: StateFlow<PlaybackProgress>?,
    colors: NaviampColors,
    onSeek: (Double) -> Unit,
    onOffsetChanged: (Int) -> Unit,
    onDisplayTimingSelected: (LyricsDisplayPreference) -> Unit,
    modifier: Modifier = Modifier,
    largePresentation: Boolean = false,
    showOffsetControls: Boolean = true,
) {
    val listState = remember(nowPlaying.id) { LazyListState() }
    val progress = currentPlaybackProgress(nowPlaying, playbackProgress)
    val basePositionMillis = (progress.positionSeconds ?: nowPlaying.positionSeconds)?.times(1000)?.toLong()
    var localPositionAnchor by remember(nowPlaying.id) { mutableStateOf<LyricPositionAnchor?>(null) }
    var localNowMillis by remember { mutableStateOf(currentTimeMillis()) }

    LaunchedEffect(basePositionMillis, nowPlaying.isPlaying, nowPlaying.lyricsLines) {
        localPositionAnchor = basePositionMillis?.let { positionMillis ->
            LyricPositionAnchor(
                positionMillis = positionMillis,
                capturedAtMillis = currentTimeMillis(),
            )
        }
        localNowMillis = currentTimeMillis()
    }

    LaunchedEffect(nowPlaying.isPlaying, nowPlaying.lyricsLines, basePositionMillis) {
        if (!nowPlaying.isPlaying || basePositionMillis == null || nowPlaying.lyricsLines.none { it.startMillis != null }) {
            return@LaunchedEffect
        }
        while (true) {
            localNowMillis = currentTimeMillis()
            kotlinx.coroutines.delay(LyricsPositionTickMillis)
        }
    }

    val positionMillis = remember(localPositionAnchor, localNowMillis, nowPlaying.isPlaying) {
        localPositionAnchor?.currentPositionMillis(
            nowMillis = localNowMillis,
            playing = nowPlaying.isPlaying,
        )
    }
    val activeLineIndex = remember(nowPlaying.lyricsLines, positionMillis, nowPlaying.lyricsOffsetMillis) {
        nowPlaying.lyricsLines.indexOfLast { line ->
            val startMillis = line.startMillis?.plus(nowPlaying.lyricsOffsetMillis)
            startMillis != null && positionMillis != null && startMillis <= positionMillis + LyricsAutoScrollLeadMillis
        }
    }

    // Fork (Nazmo): siempre línea a línea si la letra lo permite (sin elegir Texto/Líneas/Palabras).
    val forkAvailableTiming = nowPlaying.lyricsAvailableTiming
    val forkSelectedTiming = nowPlaying.lyricsDisplayTiming
    LaunchedEffect(forkAvailableTiming, forkSelectedTiming) {
        val lineSyncedAvailable = forkAvailableTiming == LyricsTiming.LineSynced ||
            forkAvailableTiming == LyricsTiming.WordSynced
        if (lineSyncedAvailable && forkSelectedTiming != LyricsTiming.LineSynced) {
            onDisplayTimingSelected(LyricsDisplayPreference.LineSynced)
        }
    }

    // Fork (Nazmo): sin recuadro gris; la letra flota centrada y el desfase va en una burbuja en la esquina.
    Box(modifier = modifier.fillMaxWidth()) {
        when {
            nowPlaying.lyricsStatus != null -> Text(
                nowPlaying.lyricsStatus.resolve(),
                color = colors.mutedText,
                fontSize = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp),
            )
            nowPlaying.lyricsLines.isEmpty() -> Spacer(Modifier.fillMaxSize())
            else -> CenteredLyricsList(
                lines = nowPlaying.lyricsLines,
                activeLineIndex = activeLineIndex,
                positionMillis = positionMillis,
                offsetMillis = nowPlaying.lyricsOffsetMillis,
                colors = colors,
                listState = listState,
                largePresentation = largePresentation,
                onSeek = onSeek,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
            )
        }
        if (showOffsetControls && nowPlaying.lyricsLines.any { it.startMillis != null }) {
            LyricsOffsetControls(
                offsetMillis = nowPlaying.lyricsOffsetMillis,
                enabled = true,
                colors = colors,
                onOffsetChanged = onOffsetChanged,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp),
            )
        }
    }
}

@Composable
internal fun CenteredLyricsList(
    lines: List<NaviampLyricLineUi>,
    activeLineIndex: Int,
    positionMillis: Long?,
    offsetMillis: Int,
    colors: NaviampColors,
    listState: LazyListState,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
    largePresentation: Boolean = false,
) {
    LaunchedEffect(listState, activeLineIndex, lines, offsetMillis) {
        if (activeLineIndex < 0) return@LaunchedEffect
        listState.animateToActiveLyricLine(activeLineIndex)
    }

    BoxWithConstraints(modifier) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = maxHeight / 2),
            verticalArrangement = Arrangement.spacedBy(if (largePresentation) 20.dp else 14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(lines.size) { index ->
                CenteredLyricLine(
                    line = lines[index],
                    active = index == activeLineIndex,
                    positionMillis = positionMillis,
                    offsetMillis = offsetMillis,
                    colors = colors,
                    largePresentation = largePresentation,
                    onSeek = onSeek,
                    modifier = Modifier.testTag("lyrics-line-$index"),
                )
            }
        }
    }
}

@Composable
private fun CenteredLyricLine(
    line: NaviampLyricLineUi,
    active: Boolean,
    positionMillis: Long?,
    offsetMillis: Int,
    colors: NaviampColors,
    largePresentation: Boolean,
    onSeek: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val inactiveColor = colors.secondaryText.copy(alpha = 0.72f)
    val emphasis by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = LyricsLineTransitionMillis,
            easing = FastOutSlowInEasing,
        ),
        label = "Lyric line emphasis",
    )
    val karaokeRevision = if (active && line.cues.isNotEmpty()) {
        line.karaokeHighlightRevision(
            positionMillis = positionMillis,
            offsetMillis = offsetMillis,
        )
    } else {
        0
    }
    val activeText = if (active && line.cues.isNotEmpty()) {
        remember(line, karaokeRevision, offsetMillis, inactiveColor, colors.primaryText) {
            line.karaokeAnnotatedString(
                positionMillis = positionMillis,
                offsetMillis = offsetMillis,
                pendingColor = inactiveColor,
                completedColor = colors.primaryText,
            )
        }
    } else {
        remember(line.text) { AnnotatedString(line.text) }
    }
    // Fork (Nazmo): líneas centradas y grandes, como en Spotify.
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = line.startMillis != null) {
                line.startMillis
                    ?.plus(offsetMillis)
                    ?.coerceAtLeast(0L)
                    ?.let { onSeek(it / 1000.0) }
            },
    ) {
        Text(
            text = line.text,
            color = inactiveColor,
            fontSize = (if (largePresentation) 36f else 21f).sp,
            lineHeight = (if (largePresentation) 48f else 28f).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = 1f - emphasis }
                .then(if (active) Modifier.clearAndSetSemantics { } else Modifier),
        )
        Text(
            text = activeText,
            color = colors.primaryText,
            fontSize = (if (largePresentation) 40f else 24f).sp,
            lineHeight = (if (largePresentation) 52f else 31f).sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = emphasis }
                .then(if (active) Modifier else Modifier.clearAndSetSemantics { }),
        )
    }
}

@Composable
internal fun LyricsDisplayTimingControls(
    availableTiming: LyricsTiming?,
    selectedTiming: LyricsTiming?,
    colors: NaviampColors,
    onSelected: (LyricsDisplayPreference) -> Unit,
) {
    val options = listOf(
        LyricsTiming.Plain to LyricsDisplayPreference.Plain,
        LyricsTiming.LineSynced to LyricsDisplayPreference.LineSynced,
        LyricsTiming.WordSynced to LyricsDisplayPreference.WordSynced,
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEach { (timing, preference) ->
            val available = lyricsDisplayTimingAvailable(timing, availableTiming)
            val selected = timing == selectedTiming
            val label = when (timing) {
                LyricsTiming.Plain -> stringResource(Res.string.lyrics_display_text)
                LyricsTiming.LineSynced -> stringResource(Res.string.lyrics_display_lines)
                LyricsTiming.WordSynced -> stringResource(Res.string.lyrics_display_words)
            }
            Text(
                text = label,
                color = when {
                    selected -> colors.primaryText
                    available -> colors.secondaryText
                    else -> colors.mutedText.copy(alpha = 0.48f)
                },
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (selected) colors.accent.copy(alpha = 0.28f) else Color.Transparent)
                    .selectable(
                        selected = selected,
                        enabled = available,
                        role = Role.RadioButton,
                    ) {
                        if (!selected) onSelected(preference)
                    }
                    .padding(vertical = 5.dp),
            )
        }
    }
}

internal fun lyricsDisplayTimingAvailable(
    timing: LyricsTiming,
    availableTiming: LyricsTiming?,
): Boolean = when (timing) {
    LyricsTiming.Plain -> availableTiming != null
    LyricsTiming.LineSynced -> availableTiming == LyricsTiming.LineSynced || availableTiming == LyricsTiming.WordSynced
    LyricsTiming.WordSynced -> availableTiming == LyricsTiming.WordSynced
}

private fun NaviampLyricLineUi.karaokeAnnotatedString(
    positionMillis: Long?,
    offsetMillis: Int,
    pendingColor: Color,
    completedColor: Color,
): AnnotatedString = buildAnnotatedString {
    karaokeHighlightSegments(positionMillis, offsetMillis).forEach { segment ->
        val color = if (segment.progress > 0f) completedColor else pendingColor
        withStyle(SpanStyle(color = color)) {
            append(segment.text)
        }
    }
}

@Composable
private fun LyricsOffsetControls(
    offsetMillis: Int,
    enabled: Boolean,
    colors: NaviampColors,
    onOffsetChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Fork (Nazmo): burbuja pequeña "− +0.3s +" en la esquina, que no tapa la letra.
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        NaviampTransportIconButton(
            enabled = enabled,
            icon = NaviampIcons.Minus,
            contentDescription = stringResource(Res.string.ui2_decrease_lyrics_offset),
            colors = colors,
            buttonSize = 28.dp,
            iconSize = 16.dp,
            onClick = { onOffsetChanged(offsetMillis - LyricsOffsetStepMillis) },
        )
        Text(
            text = offsetMillis.offsetSecondsLabel(),
            color = colors.secondaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        NaviampTransportIconButton(
            enabled = enabled,
            icon = NaviampIcons.Plus,
            contentDescription = stringResource(Res.string.ui2_increase_lyrics_offset),
            colors = colors,
            buttonSize = 28.dp,
            iconSize = 16.dp,
            onClick = { onOffsetChanged(offsetMillis + LyricsOffsetStepMillis) },
        )
    }
}

private fun Int.offsetSecondsLabel(): String {
    if (this == 0) return "0.0s"
    val sign = if (this > 0) "+" else "-"
    val absoluteTenths = kotlin.math.abs(this) / 100
    return "$sign${absoluteTenths / 10}.${absoluteTenths % 10}s"
}

private const val LyricsAutoScrollLeadMillis = 100L
private const val LyricsPositionTickMillis = 100L
private const val LyricsOffsetStepMillis = 100
internal const val LyricsLineTransitionMillis = 420
private const val LyricsScrollTransitionMillis = 520

internal fun centeredLyricScrollDelta(
    viewportStartOffset: Int,
    viewportEndOffset: Int,
    itemOffset: Int,
    itemSize: Int,
): Float {
    val viewportCenter = (viewportStartOffset + viewportEndOffset) / 2f
    val itemCenter = itemOffset + itemSize / 2f
    return itemCenter - viewportCenter
}

internal suspend fun LazyListState.animateToActiveLyricLine(activeLineIndex: Int) {
    if (activeLineIndex < 0) return
    if (layoutInfo.visibleItemsInfo.none { it.index == activeLineIndex }) {
        animateScrollToItem(activeLineIndex)
    }
    val layout = layoutInfo
    val activeItem = layout.visibleItemsInfo.firstOrNull { it.index == activeLineIndex }
        ?: return
    val delta = centeredLyricScrollDelta(
        viewportStartOffset = layout.viewportStartOffset,
        viewportEndOffset = layout.viewportEndOffset,
        itemOffset = activeItem.offset,
        itemSize = activeItem.size,
    )
    if (abs(delta) <= 0.5f) return
    animateScrollBy(
        value = delta,
        animationSpec = tween(
            durationMillis = LyricsScrollTransitionMillis,
            easing = FastOutSlowInEasing,
        ),
    )
}

private data class LyricPositionAnchor(
    val positionMillis: Long,
    val capturedAtMillis: Long,
) {
    fun currentPositionMillis(nowMillis: Long, playing: Boolean): Long =
        if (playing) positionMillis + (nowMillis - capturedAtMillis).coerceAtLeast(0L) else positionMillis
}

@Composable
fun TrackDetailsDialog(
    sections: List<NaviampDetailSectionUi>,
    colors: NaviampColors,
    onDismissRequest: () -> Unit,
    title: String = stringResource(Res.string.playlist_item_details),
) {
    val localizedSections = sections.localizedTrackDetailSections()
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            SelectionContainer {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .testTag("now-playing-details")
                        .width(420.dp)
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    localizedSections.forEach { section ->
                        if (section.rows.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(section.title, color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                section.rows.forEach { (label, value) ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.Top,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(label, color = colors.secondaryText, fontSize = 12.sp, modifier = Modifier.width(96.dp))
                                        Text(
                                            value,
                                            color = colors.primaryText.copy(alpha = 0.9f),
                                            fontSize = 12.sp,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_close))
            }
        },
    )
}

@Composable
fun ConfirmActionDialog(
    title: String,
    message: String,
    confirmLabel: String,
    colors: NaviampColors,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = colors.secondaryText, fontSize = 12.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Composable
fun AddToPlaylistDialog(
    title: String,
    colors: NaviampColors,
    playlists: List<NaviampPlaylistChoiceUi>,
    status: String?,
    onDismissRequest: () -> Unit,
    onAddToExisting: (NaviampPlaylistChoiceUi) -> Unit,
    onCreateAndAdd: (String) -> Unit,
) {
    var createNew by remember(playlists) { mutableStateOf(playlists.isEmpty()) }
    var playlistName by remember { mutableStateOf("") }
    val playlistListState = rememberLazyListState()

    NaviampPopupPresence()

    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.action_add_to_playlist), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.ui2_add_to_server_playlist, title), color = colors.secondaryText, fontSize = 12.sp)
                status?.let { Text(it, color = colors.secondaryText, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NowPlayingTabButton(stringResource(Res.string.ui2_playlist_tab_existing), !createNew, colors) { createNew = false }
                    NowPlayingTabButton(stringResource(Res.string.ui2_playlist_tab_new), createNew, colors) { createNew = true }
                }
                if (createNew) {
                    OutlinedTextField(
                        colors = naviampOutlinedTextFieldColors(colors),
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        label = { Text(stringResource(Res.string.playlists_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().naviampTextInputFocus(),
                    )
                } else {
                    if (playlists.isEmpty()) {
                        Text(
                            stringResource(Res.string.ui2_no_existing_playlists),
                            color = colors.secondaryText,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    } else Box(
                        modifier = Modifier.fillMaxWidth().height(220.dp),
                    ) {
                        LazyColumn(
                            state = playlistListState,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(playlists.sortedBy { it.name.lowercase() }, key = { it.id }) { playlist ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(5.dp))
                                        .clickable { onAddToExisting(playlist) }
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                ) {
                                    Icon(NaviampIcons.Playlist, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(17.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(naviampMediaText(playlist.name), color = colors.primaryText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (playlist.displaySubtitle().isNotBlank()) {
                                            Text(naviampMediaText(playlist.displaySubtitle()), color = colors.mutedText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                        if (playlistListState.canScrollBackward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            0f to colors.primaryText.copy(alpha = 0.10f),
                                            1f to Color.Transparent,
                                        ),
                                    ),
                            )
                        }
                        if (playlistListState.canScrollForward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            1f to colors.primaryText.copy(alpha = 0.10f),
                                        ),
                                    ),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (createNew) {
                TextButton(
                    enabled = playlistName.isNotBlank(),
                    onClick = { onCreateAndAdd(playlistName.trim()) },
                ) {
                    Text(stringResource(Res.string.ui2_create_and_add))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Composable
fun TrackPlaylistMembershipDialog(
    membership: NaviampTrackPlaylistMembershipUi,
    colors: NaviampColors,
    onToggle: (String) -> Unit,
    onApply: () -> Unit,
    onRetry: () -> Unit = {},
    onCreate: (String) -> Unit = {},
    onDismissRequest: () -> Unit,
) {
    var playlistName by remember(membership.trackId) { mutableStateOf("") }
    var creatingPlaylist by remember(membership.trackId) { mutableStateOf(false) }
    val changed = membership.rows.any { !it.ruleBased && it.selected != it.originallySelected }
    val listState = rememberLazyListState()
    // v55.1 (Nazmo): mostrar solo las listas reales de Tu biblioteca (sin radios, sin "Nazmo Datos", sin listas de otros).
    val libraryIds = remember(ForkUi.allPlaylists) { ForkUi.allPlaylists.map { it.id }.toSet() }
    val orderedRows = remember(membership.rows, libraryIds) {
        membership.rows.filter { row ->
            val id = row.playlist.id
            val isRadio = id in app.naviamp.domain.settings.ForkCloud.radios ||
                row.playlist.name.startsWith("Radio ", ignoreCase = true)
            val isData = row.playlist.name.equals("Nazmo Datos", ignoreCase = true)
            val inLibrary = libraryIds.isEmpty() || id in libraryIds
            !isRadio && !isData && inLibrary && !app.naviamp.domain.settings.ForkCloud.isDeleted(id)
        }.sortedByDescending { it.originallySelected }
    }
    var creationPending by remember(membership.trackId) { mutableStateOf(false) }
    var rowsBeforeCreate by remember(membership.trackId) { mutableStateOf(0) }
    var playlistIdsBeforeCreate by remember(membership.trackId) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(creationPending, membership.rows.size, membership.saving, membership.creationFailed) {
        if (creationPending && !membership.saving) {
            if (membership.creationFailed) {
                creationPending = false
            } else if (membership.rows.size > rowsBeforeCreate) {
                val createdIndex = orderedRows.indexOfFirst { it.playlist.id !in playlistIdsBeforeCreate }
                if (createdIndex >= 0) listState.requestScrollToItem(createdIndex)
                creationPending = false
                creatingPlaylist = false
                playlistName = ""
            }
        }
    }
    if (creatingPlaylist) {
        val nameFocusRequester = remember { FocusRequester() }
        val busy = creationPending || membership.saving
        LaunchedEffect(Unit) {
            androidx.compose.runtime.withFrameNanos { }
            nameFocusRequester.requestFocus()
        }
        NaviampPopupPresence()
        NaviampAlertDialog(
            onDismissRequest = { if (!busy) creatingPlaylist = false },
            title = { Text(stringResource(Res.string.playlist_membership_new_playlist)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(Res.string.playlist_membership_create_description, membership.trackTitle),
                        color = colors.secondaryText, fontSize = 12.sp)
                    OutlinedTextField(
                        colors = naviampOutlinedTextFieldColors(colors),
                        value = playlistName,
                        onValueChange = { playlistName = it },
                        label = { Text(stringResource(Res.string.playlists_name)) },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().focusRequester(nameFocusRequester),
                    )
                    when {
                        busy -> Text(stringResource(Res.string.playlist_membership_saving))
                        membership.creationFailed -> Text(stringResource(Res.string.playlist_membership_create_failed))
                        membership.unavailable -> Text(stringResource(membership.unavailableMessage()))
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = playlistName.isNotBlank() && !busy && !membership.unavailable,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    onClick = {
                        rowsBeforeCreate = membership.rows.size
                        playlistIdsBeforeCreate = membership.rows.map { it.playlist.id }.toSet()
                        creationPending = true
                        onCreate(playlistName.trim())
                    },
                ) { Text(stringResource(Res.string.playlist_membership_create_and_add)) }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { creatingPlaylist = false }) {
                    Text(stringResource(Res.string.common_cancel))
                }
            },
        )
        return
    }
    NaviampPopupPresence()
    // v54.1 (Nazmo): al abrir manteniendo pulsado el corazón, no cerrar al soltar el dedo ni mientras carga.
    var forkCanDismiss by remember(membership.trackId) { mutableStateOf(false) }
    LaunchedEffect(membership.trackId) {
        kotlinx.coroutines.delay(500L)
        forkCanDismiss = true
    }
    NaviampAlertDialog(
        onDismissRequest = { if (forkCanDismiss && !membership.loading && !membership.saving) onDismissRequest() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnClickOutside = forkCanDismiss && !membership.loading && !membership.saving,
        ),
        title = { Text(stringResource(Res.string.playlist_membership_title), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(Res.string.playlist_membership_description, membership.trackTitle),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                )
                when {
                    membership.loading -> Text(stringResource(Res.string.playlist_membership_loading), color = colors.secondaryText)
                    membership.saving -> Text(stringResource(Res.string.playlist_membership_saving), color = colors.secondaryText)
                    membership.loadingFailed -> Text(stringResource(Res.string.playlist_membership_load_failed), color = colors.secondaryText)
                    membership.unavailable -> Text(stringResource(membership.unavailableMessage()), color = colors.secondaryText)
                    membership.saved -> Text(stringResource(Res.string.playlist_membership_saved), color = colors.secondaryText)
                    membership.rows.isEmpty() -> Text(stringResource(Res.string.playlist_membership_empty), color = colors.secondaryText)
                }
                if (membership.loadingFailed || membership.rows.any { it.failed }) {
                    TextButton(enabled = !membership.loading && !membership.saving, onClick = onRetry) {
                        Text(stringResource(Res.string.playlist_membership_retry))
                    }
                }
                if (membership.truncated) {
                    Text(stringResource(Res.string.playlist_membership_truncated), color = colors.secondaryText, fontSize = 11.sp)
                }
                if (membership.rows.isNotEmpty()) {
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(0.dp),
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 300.dp),
                    ) {
                        items(orderedRows, key = { it.playlist.id }) { row ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(5.dp))
                                    .toggleable(
                                        value = row.selected,
                                        role = Role.Checkbox,
                                        enabled = !membership.loading && !membership.saving && !row.failed && !row.ruleBased,
                                        onValueChange = { onToggle(row.playlist.id) },
                                    )
                                    .heightIn(min = 40.dp)
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            ) {
                                Checkbox(
                                    checked = row.selected,
                                    enabled = !membership.loading && !membership.saving && !row.failed && !row.ruleBased,
                                    onCheckedChange = null,
                                    modifier = Modifier.size(28.dp),
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(naviampMediaText(row.playlist.name), color = colors.primaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (row.ruleBased) {
                                        Text(stringResource(Res.string.playlist_membership_rule_based),
                                            color = colors.secondaryText, fontSize = 11.sp)
                                    }
                                    if (row.failed) {
                                        Text(
                                            stringResource(Res.string.playlist_membership_row_failed),
                                            color = colors.secondaryText,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!membership.unavailable) {
                    Button(
                        enabled = !membership.loading && !membership.saving,
                        onClick = { creatingPlaylist = true },
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = colors.onAccent),
                    ) {
                        Text(stringResource(Res.string.playlist_membership_new_playlist))
                    }

                }

            }
        },
        confirmButton = {
            TextButton(
                enabled = changed && !membership.loading && !membership.saving && !membership.unavailable,
                onClick = onApply,
            ) {
                Text(stringResource(Res.string.playlist_membership_apply))
            }
        },
        dismissButton = {
            TextButton(enabled = !membership.saving, onClick = onDismissRequest) {
                Text(stringResource(if (membership.saved && !changed) Res.string.playlist_membership_done else Res.string.common_cancel))
            }
        },
    )
}

@Composable
fun SaveQueueAsPlaylistDialog(
    colors: NaviampColors,
    status: String?,
    title: String = stringResource(Res.string.action_save_queue_as_playlist),
    description: String = stringResource(Res.string.ui2_save_queue_description),
    onDismissRequest: () -> Unit,
    onSave: (String) -> Unit,
) {
    var playlistName by remember { mutableStateOf("") }

    NaviampPopupPresence()

    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(description, color = colors.secondaryText, fontSize = 12.sp)
                status?.let { Text(it, color = colors.secondaryText, fontSize = 12.sp) }
                OutlinedTextField(
                    colors = naviampOutlinedTextFieldColors(colors),
                    value = playlistName,
                    onValueChange = { playlistName = it },
                    label = { Text(stringResource(Res.string.playlists_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().naviampTextInputFocus(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = playlistName.isNotBlank(),
                onClick = { onSave(playlistName.trim()) },
            ) {
                Text(stringResource(Res.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
    )
}

@Composable
fun SleepTimerDialog(
    colors: NaviampColors,
    timer: NaviampSleepTimerUi,
    onDismissRequest: () -> Unit,
    onTimerSelected: (SleepTimerRequest) -> Unit,
    onCancelTimer: () -> Unit,
) {
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.action_sleep_timer), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (timer.active) {
                    Text(timer.label.resolve(), color = colors.secondaryText, fontSize = 12.sp)
                }
                SleepTimerOptionRow(
                    options = listOf(15, 30, 45, 60).map { minutes ->
                        stringResource(Res.string.settings_minutes_short, minutes) to SleepTimerRequest.DurationMinutes(minutes)
                    },
                    onClick = onTimerSelected,
                )
                SleepTimerOptionRow(
                    options = listOf(
                        stringResource(Res.string.ui2_sleep_track_end) to SleepTimerRequest.TrackEnd,
                        stringResource(Res.string.ui2_sleep_album_end) to SleepTimerRequest.AlbumEnd,
                        stringResource(Res.string.ui2_sleep_queue_end) to SleepTimerRequest.QueueEnd,
                    ),
                    onClick = onTimerSelected,
                )
            }
        },
        confirmButton = {
            if (timer.active) {
                TextButton(onClick = onCancelTimer) {
                    Text(stringResource(Res.string.ui2_cancel_timer))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(Res.string.common_close))
            }
        },
    )
}

@Composable
private fun SleepTimerOptionRow(
    options: List<Pair<String, SleepTimerRequest>>,
    onClick: (SleepTimerRequest) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        options.forEach { (label, request) ->
            TextButton(
                onClick = { onClick(request) },
                modifier = Modifier.weight(1f),
            ) {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun NowPlayingTabButton(label: String, selected: Boolean, colors: NaviampColors, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) colors.primaryText else colors.secondaryText,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun NowPlayingItemList(
    items: List<NaviampNowPlayingItemUi>,
    colors: NaviampColors,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    currentId: String? = null,
    emptyLabel: String = stringResource(Res.string.ui2_nothing_here_yet),
    playlistChoices: List<NaviampPlaylistChoiceUi> = emptyList(),
    useInlinePlaylistPicker: Boolean = true,
    canAddToPlaylist: Boolean = true,
    showActions: Boolean = true,
    onClick: (NaviampNowPlayingItemUi) -> Unit,
    rowActions: List<NaviampActionSpec> = queueRowActions(),
    onAction: (NowPlayingItemActionRequest) -> Unit,
    swipeRightAction: TrackSwipeAction = TrackSwipeAction.None,
    swipeLeftAction: TrackSwipeAction = TrackSwipeAction.None,
    queueContext: Boolean = false,
    canToggleFavorite: Boolean = false,
    compactRows: Boolean = false,
) {
    if (items.isEmpty()) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(emptyLabel, color = colors.secondaryText, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        return
    }
    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(if (compactRows) 2.dp else 5.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(items, key = ::nowPlayingListItemKey) { index, item ->
            if (item.playNextPriority && index == 0) {
                QueueSectionHeader(stringResource(Res.string.tv_play_next_uppercase), colors)
            } else if (!item.playNextPriority && index > 0 && items[index - 1].playNextPriority) {
                QueueSectionHeader(stringResource(Res.string.tv_queue), colors)
            }
            val selected = item.id == currentId
            var menuExpanded by remember { mutableStateOf(false) }
            var playlistDialogOpen by remember { mutableStateOf(false) }
            val visibleRowActions = rowActions.filter { action ->
                when (action.action) {
                    NaviampAction.AddToPlaylist -> canAddToPlaylist
                    NaviampAction.GoToAlbum -> item.hasAlbum
                    NaviampAction.GoToArtist -> item.hasArtist
                    else -> true
                }
            } + listOfNotNull(
                NaviampAction.ToggleFavorite.takeIf {
                    canToggleFavorite && rowActions.none { action -> action.action == NaviampAction.ToggleFavorite }
                }?.let { action ->
                    NaviampActionSpec(
                        action = action,
                        label = NaviampLabel.Resource(if (item.favoriteActive) Res.string.playlist_item_unfavorite else Res.string.tv_favorite),
                    )
                },
            )
            SwipeActionContainer(
                swipeRight = nowPlayingSwipeActionVisual(
                    if (!canAddToPlaylist && swipeRightAction == TrackSwipeAction.AddToPlaylist) TrackSwipeAction.None else swipeRightAction,
                    item,
                    queueContext,
                    canToggleFavorite,
                    onAddToPlaylist = {
                        if (useInlinePlaylistPicker) playlistDialogOpen = true
                        else onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToPlaylist))
                    },
                    onAction = onAction,
                    onPlay = { onClick(item) },
                ),
                swipeLeft = nowPlayingSwipeActionVisual(
                    if (!canAddToPlaylist && swipeLeftAction == TrackSwipeAction.AddToPlaylist) TrackSwipeAction.None else swipeLeftAction,
                    item,
                    queueContext,
                    canToggleFavorite,
                    onAddToPlaylist = {
                        if (useInlinePlaylistPicker) playlistDialogOpen = true
                        else onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToPlaylist))
                    },
                    onAction = onAction,
                    onPlay = { onClick(item) },
                ),
            ) { swipeModifier ->
                val artworkSize = if (compactRows) 28.dp else 32.dp
                val rowSpacing = if (compactRows) 6.dp else 8.dp
                val rowVerticalPadding = if (compactRows) 3.dp else 5.dp
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(rowSpacing),
                    modifier = swipeModifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f))
                        .clickable { onClick(item) }
                        .padding(horizontal = 6.dp, vertical = rowVerticalPadding),
                ) {
                    NaviampCoverArt(item.coverArtUrl, colors, artworkSize, 4.dp, mediaKind = item.mediaKind)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(naviampMediaText(item.title), color = colors.primaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(naviampMediaText(item.displaySubtitle()), color = colors.secondaryText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (item.displayMeta().isNotBlank()) {
                        Text(item.displayMeta(), color = colors.mutedText, fontSize = 10.sp)
                    }
                    if (showActions) {
                        Box {
                            NaviampTooltip(stringResource(Res.string.playlist_item_more_actions), colors) {
                                IconButton(
                                    onClick = { menuExpanded = !menuExpanded },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = NaviampTransportIcons.MoreVertical,
                                        contentDescription = stringResource(Res.string.playlist_item_more_actions),
                                        tint = colors.secondaryText,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                            NaviampDropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                visibleRowActions.forEach { action ->
                                    NaviampDropdownMenuItem(
                                        label = action.label.resolve(),
                                        icon = if (action.action == NaviampAction.ToggleFavorite && item.favoriteActive) NaviampTransportIcons.HeartFilled else action.icon,
                                        enabled = action.enabled,
                                        onClick = {
                                            menuExpanded = false
                                            when (action.action) {
                                                NaviampAction.PlayNext ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.PlayNext))
                                                NaviampAction.PlayNextTrack ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.PlayNextTrack))
                                                NaviampAction.AddToQueue ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToQueue))
                                                NaviampAction.StartTrackRadio ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.StartRadio))
                                                NaviampAction.PlayTrackRadioNext ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.PlayTrackRadioNext))
                                                NaviampAction.AddTrackRadioToQueue ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddTrackRadioToQueue))
                                                NaviampAction.RemoveFromQueue ->
                                                    nowPlayingQueueIndex(item)?.let { index ->
                                                        onAction(
                                                            NowPlayingItemActionRequest(
                                                                item = item,
                                                                target = NowPlayingItemTarget.QueueIndex(index),
                                                                action = NowPlayingItemAction.RemoveFromQueue,
                                                            ),
                                                        )
                                                    }
                                                NaviampAction.DownloadTrack ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.Download))
                                                NaviampAction.GoToAlbum ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.GoToAlbum))
                                                NaviampAction.GoToArtist ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.GoToArtist))
                                                NaviampAction.ToggleFavorite ->
                                                    onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.ToggleFavorite))
                                                NaviampAction.AddToPlaylist -> {
                                                    if (useInlinePlaylistPicker) {
                                                        playlistDialogOpen = true
                                                    } else {
                                                        onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToPlaylist))
                                                    }
                                                }
                                                else -> Unit
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (playlistDialogOpen) {
                AddToPlaylistDialog(
                    title = item.title,
                    colors = colors,
                    playlists = playlistChoices,
                    status = null,
                    onDismissRequest = { playlistDialogOpen = false },
                    onAddToExisting = { playlist ->
                        playlistDialogOpen = false
                        onAction(
                            nowPlayingItemActionRequest(
                                item = item,
                                action = NowPlayingItemAction.AddToPlaylist,
                                playlistChoice = playlist,
                            ),
                        )
                    },
                    onCreateAndAdd = { name ->
                        playlistDialogOpen = false
                        onAction(
                            nowPlayingItemActionRequest(
                                item = item,
                                action = NowPlayingItemAction.CreatePlaylistAndAdd,
                                playlistName = name,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun QueueSectionHeader(label: String, colors: NaviampColors) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            color = colors.primaryText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(colors.primaryText.copy(alpha = 0.32f)),
        )
    }
}

internal fun nowPlayingSwipeActionVisual(
    action: TrackSwipeAction,
    item: NaviampNowPlayingItemUi,
    queueContext: Boolean,
    canToggleFavorite: Boolean,
    onAddToPlaylist: () -> Unit,
    onAction: (NowPlayingItemActionRequest) -> Unit,
    onPlay: (() -> Unit)? = null,
): TrackSwipeActionVisual? = when (action) {
    TrackSwipeAction.None -> null
    // Nazmo (v49): "Reproducir" también enseña su fondo verde al deslizar.
    TrackSwipeAction.Play -> onPlay?.let { play -> swipeVisual(Res.string.transport_play, NaviampTransportIcons.Play, onTriggered = play) }
    TrackSwipeAction.PlayNext -> swipeVisual(Res.string.tv_play_next, NaviampIcons.Queue) {
        onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.PlayNext))
    }
    TrackSwipeAction.AddToQueue -> swipeVisual(Res.string.playlist_item_add_queue, NaviampIcons.Queue) {
        onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.AddToQueue))
    }
    TrackSwipeAction.AddToPlaylist -> swipeVisual(Res.string.action_add_to_playlist, NaviampIcons.Playlist, onTriggered = onAddToPlaylist)
    TrackSwipeAction.Download -> swipeVisual(Res.string.ui2_download, NaviampIcons.Downloads) {
        onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.Download))
    }
    TrackSwipeAction.StartRadio -> swipeVisual(Res.string.tv_start_radio, NaviampTransportIcons.Radio) {
        onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.StartRadio))
    }
    TrackSwipeAction.ToggleFavorite -> if (canToggleFavorite) {
        swipeVisual(
            if (item.favoriteActive) Res.string.playlist_item_unfavorite else Res.string.tv_favorite,
            if (item.favoriteActive) NaviampTransportIcons.HeartFilled else NaviampTransportIcons.Heart,
        ) {
            onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.ToggleFavorite))
        }
    } else null
    TrackSwipeAction.GoToAlbum -> if (item.hasAlbum) {
        swipeVisual(Res.string.playlist_item_go_album, NaviampIcons.Album) {
            onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.GoToAlbum))
        }
    } else null
    TrackSwipeAction.GoToArtist -> if (item.hasArtist) {
        swipeVisual(Res.string.playlist_item_go_artist, NaviampIcons.Artist) {
            onAction(nowPlayingItemActionRequest(item, NowPlayingItemAction.GoToArtist))
        }
    } else null
    TrackSwipeAction.Remove -> {
        val index = nowPlayingQueueIndex(item)
        if (!queueContext || index == null) {
            null
        } else {
            swipeVisual(Res.string.mix_remove, NaviampIcons.Trash, destructive = true) {
                onAction(
                    NowPlayingItemActionRequest(
                        item = item,
                        target = nowPlayingItemTarget(item),
                        action = NowPlayingItemAction.RemoveFromQueue,
                    ),
                )
            }
        }
    }
    TrackSwipeAction.MoveUp,
    TrackSwipeAction.MoveDown,
    TrackSwipeAction.MoveToTop,
    TrackSwipeAction.MoveToBottom,
    -> null
}

private fun swipeVisual(
    label: StringResource,
    icon: ImageVector,
    destructive: Boolean = false,
    onTriggered: () -> Unit,
): TrackSwipeActionVisual = TrackSwipeActionVisual(
    label = NaviampLabel.Resource(label),
    icon = icon,
    background = if (destructive) Color(0xFFC62828) else Color(0xFF2E7D32),
    onTriggered = onTriggered,
)

@Composable
fun NaviampTransportIconButton(
    enabled: Boolean,
    icon: ImageVector,
    contentDescription: String,
    colors: NaviampColors,
    prominent: Boolean = false,
    selected: Boolean = false,
    buttonSize: Dp = if (prominent) 44.dp else 34.dp,
    iconSize: Dp = if (prominent) 24.dp else 20.dp,
    inactive: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    NaviampTooltip(contentDescription, colors) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .requiredSize(buttonSize)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    when {
                        prominent -> if (enabled) colors.accent else colors.accent.copy(alpha = 0.10f)
                        selected -> colors.accent.copy(alpha = 0.18f)
                        else -> Color.Transparent
                    },
                )
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (inactive) naviampTransportIconTint(colors, enabled, inactive = true)
                    else if (prominent && enabled) colors.onAccent
                    else if (selected && enabled) colors.accent
                    else if (enabled) colors.primaryText else colors.mutedText.copy(alpha = 0.55f),
                modifier = Modifier.requiredSize(iconSize),
            )
        }
    }
}

/**
 * Nazmo (v49): botón de radio del reproductor. Al pulsarlo sale un circulito que gira (color de acento)
 * mientras se crea la radio y no admite más pulsaciones; si falla, una ✕ roja 2 s. Nunca se queda
 * atascado: a los 30 s vuelve solo. Estado en ForkRadioPlaylists.status.
 */
@Composable
internal fun ForkRadioButton(
    enabled: Boolean,
    contentDescription: String,
    colors: NaviampColors,
    buttonSize: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    val status by app.naviamp.domain.settings.ForkRadioPlaylists.status.collectAsState()
    androidx.compose.runtime.LaunchedEffect(status) {
        when (status) {
            1 -> { kotlinx.coroutines.delay(30_000L); if (app.naviamp.domain.settings.ForkRadioPlaylists.status.value == 1) app.naviamp.domain.settings.ForkRadioPlaylists.status.value = 0 }
            2 -> { kotlinx.coroutines.delay(2_000L); if (app.naviamp.domain.settings.ForkRadioPlaylists.status.value == 2) app.naviamp.domain.settings.ForkRadioPlaylists.status.value = 0 }
            else -> Unit
        }
    }
    // v50: los cambios (icono → circulito → ✕ → icono) se funden y crecen suave, sin aparecer de golpe.
    androidx.compose.animation.Crossfade(
        targetState = status,
        animationSpec = androidx.compose.animation.core.tween(280),
        label = "radioButton",
    ) { shown ->
        val appear = remember { androidx.compose.animation.core.Animatable(if (shown == 0) 1f else 0.6f) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            appear.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 380f))
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.requiredSize(buttonSize).graphicsLayer { scaleX = appear.value; scaleY = appear.value },
        ) {
            when (shown) {
                1 -> ForkSmoothSpinner(colors.accent, iconSize)
                2 -> Icon(NaviampIcons.Close, contentDescription = contentDescription, tint = Color(0xFFE53935), modifier = Modifier.requiredSize(iconSize))
                else -> NaviampTransportIconButton(
                    enabled = enabled,
                    icon = NaviampTransportIcons.Radio,
                    contentDescription = contentDescription,
                    colors = colors,
                    buttonSize = buttonSize,
                    iconSize = iconSize,
                    onClick = {
                        app.naviamp.domain.settings.ForkRadioPlaylists.status.value = 1
                        onClick()
                    },
                )
            }
        }
    }
}

/** v50: circulito de carga que gira a velocidad constante (el de Material cambia de tamaño y parece ir a trompicones). */
@Composable
private fun ForkSmoothSpinner(color: Color, size: Dp) {
    val spin = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
    val angle by spin.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "angle",
    )
    androidx.compose.foundation.Canvas(Modifier.requiredSize(size).graphicsLayer { rotationZ = angle }) {
        val stroke = 2.6.dp.toPx()
        val inset = stroke / 2
        drawArc(
            color = color.copy(alpha = 0.22f),
            startAngle = 0f, sweepAngle = 360f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
        drawArc(
            color = color,
            startAngle = -90f, sweepAngle = 100f, useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
        )
    }
}

@Composable
internal fun BouncingTitleText(
    text: String,
    color: Color,
    fontSize: Int,
    height: Dp = 18.dp,
    marqueeEnabled: Boolean,
    modifier: Modifier = Modifier,
    bold: Boolean = true,
    alignStart: Boolean = false,
) {
    NaviampRasterText(
        text = androidx.compose.ui.text.AnnotatedString(text),
        style = androidx.compose.ui.text.TextStyle(color = color, fontSize = fontSize.sp,
            lineHeight = (fontSize + 1).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
        height = height, enabled = marqueeEnabled, alignStart = alignStart, modifier = modifier,
    )
}

@Composable
private fun NowPlayingArtistCreditsLine(
    credits: List<SharedArtistCreditUi>,
    colors: NaviampColors,
    fontSize: Int,
    marqueeEnabled: Boolean,
    onArtistSelected: (SharedArtistCreditUi) -> Unit,
    alignStart: Boolean = false,
) {
    if (marqueeEnabled) {
        val currentOnArtistSelected by rememberUpdatedState(onArtistSelected)
        val annotated = remember(credits, colors) {
            androidx.compose.ui.text.buildAnnotatedString {
                credits.forEachIndexed { index, credit ->
                    if (index > 0) {
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = colors.mutedText))
                        append("  •  ")
                        pop()
                    }
                    append(credit.name)
                }
            }
        }
        val links = remember(credits) {
            var offset = 0
            credits.mapIndexed { index, credit ->
                if (index > 0) offset += 5
                val start = offset
                offset += credit.name.length
                NaviampTextLink(start, offset, credit.name) { currentOnArtistSelected(credit) }
            }.filter { it.end > it.start }
        }
        NaviampRasterText(annotated,
            androidx.compose.ui.text.TextStyle(color = colors.secondaryText, fontSize = fontSize.sp),
            height = with(LocalDensity.current) { (fontSize + 3).sp.toDp() }, enabled = true,
            alignStart = alignStart, modifier = Modifier.fillMaxWidth(), links = links)
        return
    }
    val content: @Composable () -> Unit = {
        NaviampCreditsDirection(credits.map { it.name }) { Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (alignStart) Arrangement.Start else Arrangement.Center,
        ) {
            credits.forEachIndexed { index, credit ->
                if (index > 0) {
                    Text("  •  ", color = colors.mutedText, fontSize = fontSize.sp)
                }
                Text(
                    text = naviampMediaText(credit.name),
                    color = colors.secondaryText,
                    fontSize = fontSize.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.clickable { onArtistSelected(credit) },
                )
            }
        } }
    }

    if (!marqueeEnabled) {
        Row(
            horizontalArrangement = if (alignStart) Arrangement.Start else Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            content()
        }
        return
    }

}

@Composable
private fun NowPlayingIdentityText(
    text: String,
    color: Color,
    fontSize: Int,
    height: Dp,
    marqueeEnabled: Boolean,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    alignStart: Boolean = false,
) {
    if (marqueeEnabled) {
        BouncingTitleText(
            text = text,
            color = color,
            fontSize = fontSize,
            height = height,
            marqueeEnabled = true,
            modifier = modifier.fillMaxWidth(),
            bold = bold,
            alignStart = alignStart,
        )
    } else {
        Box(
            contentAlignment = if (alignStart) Alignment.CenterStart else Alignment.Center,
            modifier = modifier
                .fillMaxWidth()
                .height(height),
        ) {
            Text(
                text = text,
                color = color,
                fontSize = fontSize.sp,
                lineHeight = (fontSize + 1).sp,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = if (alignStart) TextAlign.Start else TextAlign.Center,
            )
        }
    }
}

private fun secondsLabel(seconds: Double?): String {
    val total = seconds?.roundToInt() ?: return "--:--"
    val minutes = total / 60
    val remainder = total % 60
    return "$minutes:${remainder.toString().padStart(2, '0')}"
}

/** Offline, the membership editor asks the user to reconnect rather than calling the source unsupported. */
internal fun NaviampTrackPlaylistMembershipUi.unavailableMessage() =
    if (offline) Res.string.offline_playlist_action_unavailable else Res.string.playlist_membership_unavailable

// ---------- Fork (Nazmo): piezas del reproductor estilo Spotify ----------

internal val ForkTopBarHeight = 48.dp

/** Barra superior del reproductor en el móvil: ⌄ (cerrar) · nombre de la playlist · ⋮. */
@Composable
private fun ForkPlayerTopBar(
    nowPlaying: NowPlayingUi,
    colors: NaviampColors,
    onCollapse: () -> Unit,
    menu: @Composable () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(ForkTopBarHeight).zIndex(2f),
    ) {
        IconButton(onClick = onCollapse, modifier = Modifier.requiredSize(48.dp)) {
            Icon(
                imageVector = NaviampIcons.ChevronDown,
                contentDescription = stringResource(Res.string.now_playing_collapse_player),
                tint = colors.primaryText,
                modifier = Modifier.requiredSize(30.dp),
            )
        }
        // Solo el nombre de la playlist (o álbum / radio), en una línea y con "…" si no cabe.
        Text(
            forkSimilarLabel(nowPlaying.id)
                ?: ForkUi.playingFrom?.takeIf { nowPlaying.id in it.second }?.first
                ?: nowPlaying.queueContext?.name?.takeIf { it.isNotBlank() }
                ?: nowPlaying.albumTitle.ifBlank { "Nazmo" },
            color = colors.primaryText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
        )
        Box(Modifier.requiredSize(48.dp), contentAlignment = Alignment.Center) { menu() }
    }
}

/**
 * Ventana inferior (algo más de media pantalla) con lo que viene después en la cola.
 * Va en un diálogo propio: así queda por delante de todo y la lista se puede desplazar
 * sin que se mueva el reproductor. La rayita de arriba se arrastra hacia abajo para cerrar.
 */
@Composable
private fun ForkQueueSheet(
    nowPlaying: NowPlayingUi,
    colors: NaviampColors,
    actions: NaviampNowPlayingActions,
    viewportHeight: Dp,
    onDismiss: () -> Unit,
) {
    // v49: la cola nueva desliza igual que la de antes (acciones de Ajustes → Deslizar → Cola).
    val forkSwipe = LocalTrackSwipeSettings.current
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        var dragY by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(viewportHeight * 0.62f)
                    .offset { IntOffset(0, dragY.roundToInt().coerceAtLeast(0)) }
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                    .background(Color(0xFF242424))
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 12.dp),
            ) {
                // Zona de arrastre: rayita + título + ⌄.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dragY > with(density) { 90.dp.toPx() }) onDismiss() else dragY = 0f
                                },
                                onDragCancel = { dragY = 0f },
                            ) { change, amount ->
                                change.consume()
                                dragY = (dragY + amount).coerceAtLeast(0f)
                            }
                        },
                ) {
                    Box(
                        Modifier
                            .padding(top = 10.dp)
                            .align(Alignment.CenterHorizontally)
                            .size(width = 44.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.4f)),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Cola",
                            color = colors.primaryText,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onDismiss, modifier = Modifier.requiredSize(48.dp)) {
                            Icon(
                                imageVector = NaviampIcons.ChevronDown,
                                contentDescription = stringResource(Res.string.common_close),
                                tint = colors.primaryText,
                                modifier = Modifier.requiredSize(28.dp),
                            )
                        }
                    }
                }
                NowPlayingItemList(
                    items = nowPlaying.upNext,
                    colors = colors,
                    emptyLabel = stringResource(Res.string.ui2_up_next_empty),
                    playlistChoices = nowPlaying.playlistChoices,
                    useInlinePlaylistPicker = false,
                    canAddToPlaylist = nowPlaying.canAddToPlaylist && nowPlaying.canEditPlaylistMembership,
                    onClick = { item -> actions.selectItem(item, NowPlayingSelectionAction.SelectQueueItem) },
                    rowActions = upNextQueueRowActions(
                        stringResource(Res.string.action_play_after_current_group),
                        stringResource(Res.string.action_play_immediately_next),
                    ),
                    onAction = actions.onQueueItemAction,
                    canToggleFavorite = nowPlaying.canFavorite,
                    swipeRightAction = forkSwipe.queueRight,
                    swipeLeftAction = forkSwipe.queueLeft,
                    queueContext = true,
                    modifier = Modifier.weight(1f).padding(bottom = 8.dp),
                )
            }
        }
    }
}

/** Botón de altavoz que despliega una barra de volumen vertical, pegada encima del botón. */
@Composable
private fun ForkVolumeButton(
    value: Float,
    colors: NaviampColors,
    buttonSize: Dp,
    iconSize: Dp,
    onChanging: (Boolean) -> Unit,
    onValueChanged: (Float) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    Box(modifier = Modifier.requiredSize(buttonSize), contentAlignment = Alignment.Center) {
        NaviampTransportIconButton(
            enabled = true,
            icon = NaviampTransportIcons.Volume,
            contentDescription = stringResource(Res.string.now_playing_volume),
            colors = colors,
            selected = open,
            buttonSize = buttonSize,
            iconSize = iconSize,
            onClick = { open = if (open) false else !ForkUi.menuJustDismissed() },
        )
        // v27/v54.1: centrado exacto encima del altavoz (ancho 52 dp = ~botón 44 dp * 1.15 en PC).
        NaviampDropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            offset = androidx.compose.ui.unit.DpOffset(0.dp, (-6).dp),
            modifier = Modifier.width(52.dp),
        ) {
            run {
                val trackHeight = 150.dp
                val trackPx = with(density) { trackHeight.toPx() }
                val clamped = value.coerceIn(0f, 1f)
                fun valueAt(y: Float) = (1f - y / trackPx).coerceIn(0f, 1f)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF242424))
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                ) {
                    Text("${(clamped * 100).roundToInt()}", color = colors.primaryText, fontSize = 12.sp)
                    Box(
                        Modifier
                            .padding(top = 8.dp)
                            .width(28.dp)
                            .height(trackHeight)
                            .pointerInput(Unit) {
                                detectTapGestures { onValueChanged(valueAt(it.y)) }
                            }
                            .pointerInput(Unit) {
                                detectVerticalDragGestures(
                                    onDragStart = { onChanging(true); onValueChanged(valueAt(it.y)) },
                                    onDragEnd = { onChanging(false) },
                                    onDragCancel = { onChanging(false) },
                                ) { change, _ ->
                                    change.consume()
                                    onValueChanged(valueAt(change.position.y))
                                }
                            },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(Modifier.width(6.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f)))
                        Box(Modifier.width(6.dp).fillMaxHeight(clamped).clip(RoundedCornerShape(3.dp)).background(colors.accent))
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = -((trackHeight - 14.dp) * clamped))
                                .size(14.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(colors.accent),
                        )
                    }
                }
            }
        }
    }
}

/** Fork (Nazmo): arriba del reproductor del PC, el nombre de la playlist/radio (o un hueco si no hay). */
@Composable
private fun ForkPcTopName(nowPlaying: NowPlayingUi, colors: NaviampColors) {
    val name = forkSimilarLabel(nowPlaying.id)
        ?: ForkUi.playingFrom?.takeIf { nowPlaying.id in it.second }?.first
        ?: nowPlaying.queueContext?.name?.takeIf { it.isNotBlank() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxWidth().height(ForkTopBarHeight).padding(horizontal = 52.dp),
    ) {
        if (name != null) Text(
            name,
            color = colors.primaryText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}