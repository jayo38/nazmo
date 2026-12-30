package app.naviamp.ui

import kotlinx.coroutines.launch

import app.naviamp.ui.generated.resources.Res
import app.naviamp.ui.generated.resources.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.smartplaylist.SmartPlaylistDefinition
import app.naviamp.domain.smartplaylist.SmartPlaylistEditingResult
import app.naviamp.domain.settings.ConnectionFormMusicFolder
import org.jetbrains.compose.resources.stringResource

@Composable
fun NaviampPlaylistsContent(
    colors: NaviampColors,
    screen: NaviampPlaylistsScreenUi,
    actions: NaviampPlaylistsActions,
    mediaActions: NaviampMediaActions,
    playlistChoices: List<NaviampPlaylistChoiceUi>,
) {
    PlaylistsContent(
        colors = colors,
        // Fork: orden por último uso (también desde otros dispositivos), con las fijadas arriba.
        playlists = screen.playlists,
        recentPlaylistIds = ForkUi.recentIds(screen.recentPlaylistIds),
        sortMode = screen.sortMode,
        status = screen.status?.resolve(),
        refreshing = screen.refreshing,
        onRefresh = actions.onRefresh,
        onSortModeChanged = actions.onSortModeChanged,
        onPlaylistAction = mediaActions.onMediaItemAction,
        onSmartPlaylistReferences = actions.smartPlaylist.onReferences,
        onSmartPlaylistPreview = actions.smartPlaylist.onPreview,
        onSmartPlaylistSyncLibrary = actions.smartPlaylist.onSyncLibrary,
        onSmartPlaylistSave = actions.smartPlaylist.onSave,
        onSmartPlaylistUpdate = actions.smartPlaylist.onUpdate,
        onSmartPlaylistSaveWithPassword = actions.smartPlaylist.onSaveWithPassword,
        onSmartPlaylistUpdateWithPassword = actions.smartPlaylist.onUpdateWithPassword,
        onSmartPlaylistLoad = actions.smartPlaylist.onInspect,
        onSmartPlaylistLoadWithPassword = actions.smartPlaylist.onInspectWithPassword,
        capabilities = NaviampSharedMediaCapabilities.playlist,
        playlistChoices = playlistChoices,
        availableLibraries = screen.availableLibraries,
        selectedConnectionLibraryIds = screen.selectedConnectionLibraryIds,
        genreCatalog = screen.genreCatalog,
    )
}

@Composable
private fun PlaylistsContent(
    colors: NaviampColors,
    playlists: List<SharedMediaItemUi>,
    recentPlaylistIds: List<String>,
    sortMode: SharedPlaylistSortMode,
    status: String?,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onSortModeChanged: (SharedPlaylistSortMode) -> Unit,
    onPlaylistAction: (NaviampMediaItemActionRequest) -> Unit,
    onSmartPlaylistSyncLibrary: NaviampSmartPlaylistSync?,
    onSmartPlaylistReferences: suspend () -> List<app.naviamp.domain.smartplaylist.SmartPlaylistReference> = { emptyList() },
    onSmartPlaylistPreview: suspend (SmartPlaylistDefinition) -> app.naviamp.domain.smartplaylist.SmartPlaylistPreview,
    onSmartPlaylistSave: suspend (SmartPlaylistDefinition) -> Unit,
    onSmartPlaylistUpdate: suspend (SharedMediaItemUi, SmartPlaylistDefinition) -> Unit,
    onSmartPlaylistSaveWithPassword: suspend (SmartPlaylistDefinition, String) -> Unit,
    onSmartPlaylistUpdateWithPassword: suspend (SharedMediaItemUi, SmartPlaylistDefinition, String) -> Unit,
    onSmartPlaylistLoad: suspend (SharedMediaItemUi) -> SmartPlaylistEditingResult,
    onSmartPlaylistLoadWithPassword: suspend (SharedMediaItemUi, String) -> SmartPlaylistEditingResult,
    capabilities: NaviampPlaylistMediaCapabilities,
    playlistChoices: List<NaviampPlaylistChoiceUi>,
    availableLibraries: List<ConnectionFormMusicFolder> = emptyList(),
    selectedConnectionLibraryIds: List<String> = emptyList(),
    genreCatalog: List<app.naviamp.domain.smartplaylist.SmartPlaylistGenreOption> = emptyList(),
) {
    var playlistToRename by remember { mutableStateOf<SharedMediaItemUi?>(null) }
    var playlistToDelete by remember { mutableStateOf<SharedMediaItemUi?>(null) }
    var playlistToAddToPlaylist by remember { mutableStateOf<SharedMediaItemUi?>(null) }
    val smartPlaylistEditor = rememberSmartPlaylistEditorLauncher(onSmartPlaylistLoad, playlists.map { it.title })
    val handlePlaylistAction: (NaviampMediaItemActionRequest) -> Unit = { request ->
        val command = (request.command as? NaviampMediaItemCommand.Playlist)?.command
        if (command == NaviampPlaylistMediaCommand.EditSmartPlaylist) {
            smartPlaylistEditor.request(request.item, SmartPlaylistEditorMode.Edit)
        } else {
            onPlaylistAction(request)
        }
    }
    ForkUi.pinsVersion
    // Fork: buscador de playlists bajo "Tu biblioteca".
    var forkQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val sortedPlaylists = playlists.sortedForPlaylistScreen(sortMode, recentPlaylistIds).let { all ->
        val q = forkQuery.trim().lowercase()
        // Las radios solo salen en Tu biblioteca si las has guardado ("Guardar en Tu biblioteca").
        val visible = all.filter { app.naviamp.domain.settings.ForkCloud.showInLibrary(it.id) }
        if (q.isEmpty()) visible else visible.filter { it.title.lowercase().contains(q) }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            NaviampPageTitle(stringResource(Res.string.playlists_title), colors)
            val isDesktop = LocalNaviampWindowController.current != null
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isDesktop) {
                    NaviampTooltip(stringResource(Res.string.library_refresh), colors) {
                        LibraryHeaderCircleButton(
                            icon = NaviampIcons.Refresh,
                            contentDescription = stringResource(Res.string.library_refresh),
                            selected = false,
                            enabled = !refreshing,
                            colors = colors,
                            onClick = onRefresh,
                        )
                    }
                }
                NaviampTooltip(stringResource(Res.string.playlists_create_smart), colors) {
                    LibraryHeaderCircleButton(
                        icon = NaviampIcons.Brain,
                        contentDescription = stringResource(Res.string.playlists_create_smart),
                        selected = false,
                        colors = colors,
                        onClick = smartPlaylistEditor::create,
                    )
                }
                SharedPlaylistSortMode.entries.forEach { mode ->
                    NaviampTooltip(stringResource(mode.labelResource), colors) {
                        PlaylistSortIconButton(
                            mode = mode,
                            selected = sortMode == mode,
                            colors = colors,
                            onClick = { onSortModeChanged(mode) },
                        )
                    }
                }
                if (!isDesktop) {
                    NaviampRowOverflowMenu(
                        colors = colors,
                        items = listOf(
                            NaviampRowMenuItem(stringResource(Res.string.library_refresh), NaviampIcons.Refresh, onRefresh, enabled = !refreshing),
                        ),
                    )
                }
            }
        }
        ForkLibrarySearchField(forkQuery, colors) { forkQuery = it }
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = ForkUi.bottomOverlay),
        ) {
            // A status (loading, offline, a failure) already says why the list is empty.
            if (sortedPlaylists.isEmpty() && status == null) {
                Text(stringResource(Res.string.playlists_empty), color = colors.secondaryText, fontSize = 12.sp)
            }
            status?.let {
                Text(it, color = colors.secondaryText, fontSize = 12.sp)
            }
            SmartPlaylistEditorLoadFailureText(smartPlaylistEditor.failure, colors)
            sortedPlaylists.forEach { playlist ->
                PlaylistListRow(
                    playlist = playlist,
                    colors = colors,
                    onAction = handlePlaylistAction,
                    capabilities = capabilities,
                    onRename = { playlistToRename = playlist },
                    onDelete = { playlistToDelete = playlist },
                    onAddToPlaylist = { playlistToAddToPlaylist = playlist },
                    onDuplicateSmartPlaylist = { smartPlaylistEditor.request(playlist, SmartPlaylistEditorMode.Duplicate) },
                )
            }
        }
    }

    playlistToRename?.let { playlist ->
        RenamePlaylistDialog(
            playlist = playlist,
            colors = colors,
            onDismiss = { playlistToRename = null },
            onConfirm = { name ->
                playlistToRename = null
                handlePlaylistAction(
                    playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.Rename(name)),
                )
            },
        )
    }
    playlistToDelete?.let { playlist ->
        DeletePlaylistDialog(
            playlist = playlist,
            colors = colors,
            onDismiss = { playlistToDelete = null },
            onConfirm = {
                playlistToDelete = null
                handlePlaylistAction(
                    playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.Delete),
                )
            },
        )
    }
    playlistToAddToPlaylist?.let { playlist ->
        AddToPlaylistDialog(
            title = playlist.title,
            colors = colors,
            playlists = playlistChoices,
            status = status,
            onDismissRequest = { playlistToAddToPlaylist = null },
            onAddToExisting = { choice ->
                playlistToAddToPlaylist = null
                handlePlaylistAction(
                    playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.AddToPlaylist(choice)),
                )
            },
            onCreateAndAdd = { name ->
                playlistToAddToPlaylist = null
                handlePlaylistAction(
                    playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.CreatePlaylistAndAdd(name)),
                )
            },
        )
    }
    SmartPlaylistEditorHost(
        launcher = smartPlaylistEditor,
        colors = colors,
        availableLibraries = availableLibraries,
        selectedConnectionLibraryIds = selectedConnectionLibraryIds,
        genreCatalog = genreCatalog,
        onReferences = onSmartPlaylistReferences,
        onPreview = onSmartPlaylistPreview,
        onSyncLibrary = onSmartPlaylistSyncLibrary,
        onInspectWithPassword = onSmartPlaylistLoadWithPassword,
        onCreate = { definition, password ->
            if (password == null) onSmartPlaylistSave(definition) else onSmartPlaylistSaveWithPassword(definition, password)
        },
        onUpdate = { playlist, definition, password ->
            if (password == null) onSmartPlaylistUpdate(playlist, definition)
            else onSmartPlaylistUpdateWithPassword(playlist, definition, password)
        },
    )
}

internal fun List<SharedMediaItemUi>.sortedForPlaylistScreen(
    sortMode: SharedPlaylistSortMode,
    recentPlaylistIds: List<String>,
): List<SharedMediaItemUi> {
    val pins = app.naviamp.domain.settings.ForkCloud.pinned
    // Las semanales del servidor solo salen en Tu biblioteca si las has guardado.
    return filterNot {
        app.naviamp.domain.settings.ForkHomeMixes.isHomeMix(it.title) && !app.naviamp.domain.settings.ForkCloud.isKept(it.id)
    }
        .forkSortedForPlaylistScreen(sortMode, recentPlaylistIds)
        .sortedBy { pins.indexOf(it.id).let { index -> if (index == -1) Int.MAX_VALUE else index } }
        .sortedBy { if (it.title == app.naviamp.domain.settings.ForkCloud.LikedName) 0 else 1 }
}

private fun List<SharedMediaItemUi>.forkSortedForPlaylistScreen(
    sortMode: SharedPlaylistSortMode,
    recentPlaylistIds: List<String>,
): List<SharedMediaItemUi> = when (sortMode) {
    SharedPlaylistSortMode.Alphabetical -> sortedBy { it.title.lowercase() }
    SharedPlaylistSortMode.RecentlyPlayed -> sortedWith(
        compareBy<SharedMediaItemUi> {
            val index = recentPlaylistIds.indexOf(it.id)
            if (index == -1) Int.MAX_VALUE else index
        }.thenBy { it.title.lowercase() },
    )
}

@Composable
private fun LibraryHeaderCircleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    selected: Boolean,
    colors: NaviampColors,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) colors.accent
                else colors.controlSurface.copy(alpha = 0.90f),
            )
            .then(
                if (selected) Modifier
                else Modifier.border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp)),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = when {
                selected -> colors.onAccent
                enabled -> colors.primaryText
                else -> colors.secondaryText.copy(alpha = 0.45f)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun PlaylistSortIconButton(
    mode: SharedPlaylistSortMode,
    selected: Boolean,
    colors: NaviampColors,
    onClick: () -> Unit,
) {
    val icon = when (mode) {
        SharedPlaylistSortMode.Alphabetical -> NaviampIcons.Alphabetical
        SharedPlaylistSortMode.RecentlyPlayed -> NaviampIcons.Clock
    }
    LibraryHeaderCircleButton(
        icon = icon,
        contentDescription = stringResource(mode.labelResource),
        selected = selected,
        colors = colors,
        onClick = onClick,
    )
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PlaylistListRow(
    playlist: SharedMediaItemUi,
    colors: NaviampColors,
    onAction: (NaviampMediaItemActionRequest) -> Unit,
    capabilities: NaviampPlaylistMediaCapabilities,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDuplicateSmartPlaylist: () -> Unit,
) {
    val duplicateSmartPlaylistLabel = stringResource(Res.string.playlists_duplicate_smart)
    // Fork: fila estilo Spotify (portada más grande, sin caja); mantener pulsado = menú (v31).
    val forkPinned = playlist.id in app.naviamp.domain.settings.ForkCloud.pinned
    // Tamaño fijo y compacto, como Spotify: no crece con la letra grande del sistema.
    val forkFs = androidx.compose.ui.platform.LocalDensity.current.fontScale
    // Al pulsar se aclara bien la fila; al fijar/desfijar, la fila se ilumina un momento en verde.
    val forkPress = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val forkPressed by forkPress.collectIsPressedAsState()
    val forkHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val forkFlash = ForkUi.flashId == playlist.id
    androidx.compose.runtime.LaunchedEffect(forkFlash, ForkUi.pinsVersion) {
        if (forkFlash) { kotlinx.coroutines.delay(1200); if (ForkUi.flashId == playlist.id) ForkUi.flashId = null }
    }
    var forkMenu by remember { mutableStateOf(false) }
    // v31: mantener pulsado abre el menú ⋮ (con "Fijar arriba"); la fila queda resaltada mientras.
    val forkRowMenuKey = remember { ForkUi.newMenuKey() }
    val forkRowColor by androidx.compose.animation.animateColorAsState(
        when {
            forkPressed || ForkUi.menuOpenKey == forkRowMenuKey -> Color.White.copy(alpha = 0.18f)
            forkFlash -> colors.accent.copy(alpha = 0.22f)
            else -> Color.Transparent
        },
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(forkRowColor)
            .forkSecondaryClick { forkMenu = true }
            .combinedClickable(
                interactionSource = forkPress,
                indication = null,
                onClick = { onAction(playlist.playlistRequest(NaviampPlaylistMediaCommand.Select)) },
                onLongClick = {
                    forkHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    ForkUi.requestLongPressMenu(forkRowMenuKey)
                },
            )
            .padding(horizontal = 2.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (playlist.title == app.naviamp.domain.settings.ForkCloud.LikedName) {
            ForkLikedArt(64.dp)
        } else MultiCoverArt(
            colors = colors,
            covers = listOfNotNull(playlist.coverArtUrl).ifEmpty { playlist.coverArtUrls },
            size = 64.dp,
            mediaKind = SharedMediaItemKind.Playlist,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (playlist.isSmartPlaylist) {
                    Icon(
                        NaviampIcons.Brain,
                        contentDescription = stringResource(Res.string.playlists_smart),
                        tint = colors.secondaryText,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    naviampMediaText(playlist.title),
                    color = colors.primaryText,
                    fontSize = (17.5f / forkFs).sp,
                    lineHeight = (21f / forkFs).sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                val offline = playlist.offlineAvailability
                if (forkPinned || playlist.title == app.naviamp.domain.settings.ForkCloud.LikedName) {
                    Icon(ForkUi.PinIcon, contentDescription = "Fijada", tint = colors.accent, modifier = Modifier.size(17.dp).padding(end = 3.dp))
                }
                Text(
                    offline?.let { offlineAvailabilityLabel(it) } ?: (playlist.trackCount?.let { "Lista • $it canciones" } ?: playlist.subtitle),
                    color = colors.secondaryText,
                    fontSize = (14.5f / forkFs).sp,
                    lineHeight = (18f / forkFs).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        NaviampRowOverflowMenu(
            colors = colors,
            buttonSize = 44.dp,
            iconSize = 24.dp,
            openForTrackId = forkRowMenuKey,
            items = listOf(
                NaviampRowMenuItem(
                    if (forkPinned) "Quitar de fijadas" else "Fijar arriba",
                    ForkUi.PinIcon,
                    { ForkUi.togglePin(playlist.id); ForkUi.flashId = playlist.id },
                ),
            ) + listOfNotNull(forkWeeklyKeepItem(playlist.id, playlist.title)) +
                (if (playlist.id in app.naviamp.domain.settings.ForkCloud.radios) listOf(
                NaviampRowMenuItem("Quitar de Tu biblioteca", ForkUi.LibraryIcon, {
                    @OptIn(kotlin.time.ExperimentalTime::class)
                    val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
                    app.naviamp.domain.settings.ForkCloud.setKept(playlist.id, false, now)
                    ForkUi.pinsVersion += 1
                    ForkUi.refreshPlaylists()
                }),
            ) else emptyList()) + (playlist.offlineAvailability?.let { offline ->
                playlistRowActions(canAddToQueue = capabilities.canAddToQueue && offline.availableCount > 0)
            } ?: playlistRowActions(
                // Fork (Nazmo): un solo botón. "Descargar" (que se mantiene al día) ↔ "Borrar descarga".
                canDownload = capabilities.canDownload && !capabilities.canKeepDownloaded,
                canKeepDownloaded = capabilities.canKeepDownloaded,
                keepDownloadedActive = playlist.keepDownloadedActive,
                canAddToQueue = capabilities.canAddToQueue,
                canAddToPlaylist = capabilities.canAddToPlaylist,
                canRename = capabilities.canRename && playlist.canEditPlaylist,
                canEditSmartPlaylist = capabilities.canEditSmartPlaylist && playlist.isSmartPlaylist && playlist.canManagePlaylist,
                canDuplicateSmartPlaylist = capabilities.canEditSmartPlaylist && playlist.isSmartPlaylist,
                duplicateSmartPlaylistLabel = duplicateSmartPlaylistLabel,
                // v51 (Nazmo): radios/mixes propios también se pueden eliminar de verdad.
                canDelete = capabilities.canDelete && (playlist.canManagePlaylist || playlist.id in app.naviamp.domain.settings.ForkCloud.radios),
            )).mapNotNull { action ->
                when (action.action) {
                    NaviampAction.DownloadPlaylist -> NaviampRowMenuItem(
                        action.label.resolve(),
                        action.icon,
                        { onAction(playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.Download(null))) },
                        action.enabled,
                    )
                    NaviampAction.KeepPlaylistDownloaded -> NaviampRowMenuItem(
                        action.label.resolve(),
                        action.icon,
                        {
                            onAction(playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.Download(KeepDownloadedActionValue)))
                        },
                        action.enabled,
                    )
                    NaviampAction.AddToQueue -> NaviampRowMenuItem(
                        action.label.resolve(),
                        action.icon,
                        { onAction(playlist.playlistDetailRequest(NaviampPlaylistDetailCommand.AddToQueue)) },
                        action.enabled,
                    )
                    NaviampAction.AddPlaylistToPlaylist -> NaviampRowMenuItem(
                        action.label.resolve(),
                        action.icon,
                        { onAddToPlaylist() },
                        action.enabled,
                    )
                    NaviampAction.RenamePlaylist -> NaviampRowMenuItem(action.label.resolve(), action.icon, onRename, action.enabled)
                    NaviampAction.EditSmartPlaylist -> NaviampRowMenuItem(
                        action.label.resolve(),
                        action.icon,
                        {
                            onAction(playlist.playlistRequest(NaviampPlaylistMediaCommand.EditSmartPlaylist))
                        },
                        action.enabled,
                    )
                    NaviampAction.DuplicateSmartPlaylist ->
                        NaviampRowMenuItem(action.label.resolve(), action.icon, onDuplicateSmartPlaylist, action.enabled)
                    NaviampAction.DeletePlaylist -> NaviampRowMenuItem(action.label.resolve(), action.icon, onDelete, action.enabled)
                    else -> null
                }
            },
        )
        ForkPlaylistContextMenu(playlist, colors, forkMenu, recent = false) { forkMenu = false }
    }
}

const val KeepDownloadedActionValue = "keep-downloaded"

private fun SharedMediaItemUi.playlistRequest(command: NaviampPlaylistMediaCommand) =
    NaviampMediaItemActionRequest(this, NaviampMediaItemCommand.Playlist(command))

private fun SharedMediaItemUi.playlistDetailRequest(command: NaviampPlaylistDetailCommand) =
    playlistRequest(NaviampPlaylistMediaCommand.Detail(command))

@Composable
fun NaviampPlaylistDetailContent(
    colors: NaviampColors,
    screen: NaviampPlaylistDetailScreenUi,
    actions: NaviampPlaylistDetailActions,
    playlistsActions: NaviampPlaylistsActions,
    playlistChoices: List<NaviampPlaylistChoiceUi>,
    scrollState: ScrollState = rememberScrollState(),
) {
    val detail = screen.detail
    if (detail == null) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
            IconButton(onClick = actions.onBack, modifier = Modifier.size(36.dp)) {
                Icon(NaviampIcons.Back, contentDescription = stringResource(Res.string.common_back), tint = colors.primaryText)
            }
            Text(
                screen.selectedPlaylist?.title ?: stringResource(Res.string.tv_playlist),
                color = colors.primaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            screen.status?.let { Text(it.resolve(), color = colors.secondaryText) }
        }
        return
    }
    PlaylistDetailContent(
        colors = colors,
        detail = detail,
        status = screen.status?.resolve(),
        onBack = actions.onBack,
        onPlayPlaylist = {
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.Play(shuffle = false),
                ),
            )
        },
        onShufflePlaylist = {
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.Play(shuffle = true),
                ),
            )
        },
        onAddPlaylistToQueue = {
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.AddToQueue,
                ),
            )
        },
        onDownloadPlaylist = {
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.Download(),
                ),
            )
        },
        onAddPlaylistToPlaylist = { choice ->
            choice?.let {
                actions.onPlaylistAction(
                    NaviampPlaylistDetailActionRequest(
                        detail.playlist,
                        NaviampPlaylistDetailCommand.AddToPlaylist(it),
                    ),
                )
            }
        },
        onCreatePlaylistAndAddPlaylist = { name ->
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.CreatePlaylistAndAdd(name),
                ),
            )
        },
        onCopyPlaylist = { name, deduplicate ->
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.Copy(name, deduplicate),
                ),
            )
        },
        onRenamePlaylist = { playlist, name ->
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    playlist,
                    NaviampPlaylistDetailCommand.Rename(name),
                ),
            )
        },
        onDeletePlaylist = { playlist ->
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(playlist, NaviampPlaylistDetailCommand.Delete),
            )
        },
        playbackProfile = screen.playbackProfile,
        playbackProfileStatus = screen.playbackProfileStatus?.resolve(),
        onPlaybackProfileSaved = { profile ->
            actions.onPlaylistAction(
                NaviampPlaylistDetailActionRequest(
                    detail.playlist,
                    NaviampPlaylistDetailCommand.SavePlaybackProfile(profile),
                ),
            )
        },
        onUpdateStandardPlaylist = actions.onUpdateStandardPlaylist,
        onTrackAction = actions.onTrackAction,
        trackCapabilities = screen.trackCapabilities,
        onSmartPlaylistReferences = playlistsActions.smartPlaylist.onReferences,
        onSmartPlaylistPreview = playlistsActions.smartPlaylist.onPreview,
        onSmartPlaylistSyncLibrary = playlistsActions.smartPlaylist.onSyncLibrary,
        onSmartPlaylistSave = playlistsActions.smartPlaylist.onSave,
        onSmartPlaylistSaveWithPassword = playlistsActions.smartPlaylist.onSaveWithPassword,
        onSmartPlaylistUpdate = playlistsActions.smartPlaylist.onUpdate,
        onSmartPlaylistUpdateWithPassword = playlistsActions.smartPlaylist.onUpdateWithPassword,
        onSmartPlaylistLoad = playlistsActions.smartPlaylist.onInspect,
        onSmartPlaylistLoadWithPassword = playlistsActions.smartPlaylist.onInspectWithPassword,
        onReconnectSmartPlaylists = playlistsActions.smartPlaylist.onReconnect,
        onTrackSelected = { track ->
            actions.onTrackAction(SharedTrackRowActionRequest(track, SharedTrackRowAction.Select))
        },
        playlistChoices = playlistChoices,
        availableLibraries = screen.availableLibraries,
        selectedConnectionLibraryIds = screen.selectedConnectionLibraryIds,
        genreCatalog = screen.genreCatalog,
        detailScrollState = scrollState,
    )
}

@Composable
private fun PlaylistDetailContent(
    colors: NaviampColors,
    detail: SharedPlaylistDetailUi,
    status: String?,
    onBack: () -> Unit,
    onPlayPlaylist: () -> Unit,
    onShufflePlaylist: () -> Unit,
    onAddPlaylistToQueue: () -> Unit,
    onDownloadPlaylist: () -> Unit,
    onAddPlaylistToPlaylist: (NaviampPlaylistChoiceUi?) -> Unit,
    onCreatePlaylistAndAddPlaylist: (String) -> Unit,
    onCopyPlaylist: (String, Boolean) -> Unit,
    onRenamePlaylist: (SharedMediaItemUi, String) -> Unit,
    onDeletePlaylist: (SharedMediaItemUi) -> Unit,
    playbackProfile: app.naviamp.domain.playback.PlaybackProfile,
    playbackProfileStatus: String?,
    onPlaybackProfileSaved: (app.naviamp.domain.playback.PlaybackProfile) -> Unit,
    onUpdateStandardPlaylist: suspend (SharedMediaItemUi, List<SharedTrackRowUi>, List<SharedTrackRowUi>) -> Unit,
    onSmartPlaylistSyncLibrary: NaviampSmartPlaylistSync?,
    onSmartPlaylistReferences: suspend () -> List<app.naviamp.domain.smartplaylist.SmartPlaylistReference> = { emptyList() },
    onSmartPlaylistPreview: suspend (SmartPlaylistDefinition) -> app.naviamp.domain.smartplaylist.SmartPlaylistPreview,
    onSmartPlaylistSave: suspend (SmartPlaylistDefinition) -> Unit,
    onSmartPlaylistSaveWithPassword: suspend (SmartPlaylistDefinition, String) -> Unit,
    onSmartPlaylistUpdate: suspend (SharedMediaItemUi, SmartPlaylistDefinition) -> Unit,
    onSmartPlaylistUpdateWithPassword: suspend (SharedMediaItemUi, SmartPlaylistDefinition, String) -> Unit,
    onSmartPlaylistLoad: suspend (SharedMediaItemUi) -> SmartPlaylistEditingResult,
    onSmartPlaylistLoadWithPassword: suspend (SharedMediaItemUi, String) -> SmartPlaylistEditingResult,
    onTrackSelected: (SharedTrackRowUi) -> Unit,
    playlistChoices: List<NaviampPlaylistChoiceUi>,
    onReconnectSmartPlaylists: suspend (String) -> Unit = {},
    availableLibraries: List<ConnectionFormMusicFolder> = emptyList(),
    selectedConnectionLibraryIds: List<String> = emptyList(),
    genreCatalog: List<app.naviamp.domain.smartplaylist.SmartPlaylistGenreOption> = emptyList(),
    detailScrollState: ScrollState,
    onTrackAction: (SharedTrackRowActionRequest) -> Unit = {},
    trackCapabilities: PlaylistTrackCapabilities = PlaylistTrackCapabilities(),
) {
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var reconnectOpen by remember(detail.playlist.id) { mutableStateOf(false) }
    var addToPlaylistOpen by remember { mutableStateOf(false) }
    var bulkToolsOpen by remember { mutableStateOf(false) }
    var playbackProfileOpen by remember(detail.playlist.id) { mutableStateOf(false) }
    var detailViewportBounds by remember { mutableStateOf(Rect.Zero) }
    val editSmartPlaylistLabel = stringResource(Res.string.playlists_edit_smart)
    val smartPlaylistEditor = rememberSmartPlaylistEditorLauncher(
        onSmartPlaylistLoad,
        playlistChoices.map { it.name } + detail.playlist.title,
    )
    val smartPlaylistLoading = smartPlaylistEditor.loading
    val requestSmartPlaylistEdit: () -> Unit = {
        smartPlaylistEditor.request(detail.playlist, SmartPlaylistEditorMode.Edit)
    }
    val duplicateSmartPlaylistLabel = stringResource(Res.string.playlists_duplicate_smart)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coordinates ->
                detailViewportBounds = coordinates.boundsInWindow()
            },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(32.dp)) {
                Icon(
                    NaviampIcons.Back,
                    contentDescription = stringResource(Res.string.common_back),
                    tint = colors.primaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (detail.playlist.isSmartPlaylist) {
                if (detail.playlist.canManagePlaylist) {
                    IconButton(
                        onClick = requestSmartPlaylistEdit,
                        enabled = !smartPlaylistLoading,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            NaviampIcons.Brain,
                            contentDescription = editSmartPlaylistLabel,
                            tint = colors.secondaryText,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Icon(
                        NaviampIcons.Brain,
                        contentDescription = stringResource(Res.string.playlists_smart),
                        tint = colors.secondaryText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Icon(
                    NaviampIcons.Playlist,
                    contentDescription = stringResource(Res.string.playlists_title),
                    tint = colors.secondaryText,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                naviampMediaText(detail.playlist.title),
                color = colors.primaryText,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
            MultiCoverArt(
                colors = colors,
                covers = listOfNotNull(detail.playlist.coverArtUrl).ifEmpty {
                    detail.tracks.mapNotNull { it.coverArtUrl }.distinct().take(4)
                },
                size = 96.dp,
                mediaKind = SharedMediaItemKind.Playlist,
            )
                ForkUi.downloadProgressFor(detail.playlist.title)?.let { ForkDownloadRing(it, 96.dp) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                val offline = detail.playlist.offlineAvailability
                val baseMeta = offline?.let { offlineAvailabilityLabel(it) }
                    ?: detail.playlist.trackCount?.let { if (it == 1) "1 canción" else "$it canciones" }
                    ?: detail.playlist.subtitle
                val cleanStatus = status?.trim()?.trimEnd('.')?.takeIf {
                    it.isNotBlank() && !it.equals("Conectado", ignoreCase = true) && !it.equals("Connected", ignoreCase = true)
                }
                val metaLine = listOfNotNull(
                    baseMeta.takeIf { it.isNotBlank() },
                    cleanStatus,
                ).joinToString(" • ")
                Text(
                    metaLine,
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (offline == null && detail.playlist.playlistKindUnresolved) {
                    Text(stringResource(Res.string.playlists_kind_unresolved), color = colors.secondaryText, fontSize = 11.sp)
                }
                if (offline != null) Text(offlinePlaylistSavedCopyNote(), color = colors.secondaryText, fontSize = 11.sp)
                // Fork (Nazmo): Play grande (verde, icono negro) y Aleatorio a la derecha; el resto en el ⋮.
                val forkCanPlay = if (offline != null) offline.availableCount > 0 else detail.tracks.isNotEmpty()
                val forkCanShuffle = if (offline != null) offline.availableCount > 1 else detail.tracks.size > 1
                // v44: "Me gusta" a todas las canciones de la playlist (o quitarlo), desde el ⋮.
                val forkAllLiked = detail.tracks.isNotEmpty() && detail.tracks.all { it.favoriteActive }
                var forkLikeOverride by remember(detail.playlist.id, forkAllLiked) { mutableStateOf<Boolean?>(null) }
                val forkLikedNow = forkLikeOverride ?: forkAllLiked
                val forkLikeScope = androidx.compose.runtime.rememberCoroutineScope()
                val forkLikeItem = NaviampRowMenuItem(
                    if (forkLikedNow) "Quitar de Me gusta (todas)" else "Me gusta a todas las canciones",
                    if (forkLikedNow) NaviampTransportIcons.Heart else NaviampTransportIcons.HeartFilled,
                    {
                        val target = !forkLikedNow
                        forkLikeOverride = target
                        val ids = detail.tracks.filter { it.canToggleFavorite && it.favoriteActive != target }.map { it.id }
                        forkLikeScope.launch {
                            val provider = app.naviamp.domain.settings.ForkCloud.provider ?: return@launch
                            ids.forEach { id -> runCatching { provider.setTrackFavorite(app.naviamp.domain.TrackId(id), target) } }
                        }
                    },
                    forkCanPlay,
                )
                val forkMenuItems = if (offline != null) listOf(
                    NaviampRowMenuItem(stringResource(Res.string.playlists_add_to_queue), NaviampIcons.Queue, onAddPlaylistToQueue, forkCanPlay),
                ) else buildList {
                    add(NaviampRowMenuItem(stringResource(Res.string.playlists_add_to_queue), NaviampIcons.Queue, onAddPlaylistToQueue, forkCanPlay))
                    add(NaviampRowMenuItem(stringResource(Res.string.playlists_download), NaviampIcons.Downloads, onDownloadPlaylist, forkCanPlay))
                    add(forkLikeItem)
                    forkWeeklyKeepItem(detail.playlist.id, detail.playlist.title)?.let(::add)
                    if (!detail.playlist.isSmartPlaylist) {
                        add(NaviampRowMenuItem(stringResource(Res.string.playlists_add_to_playlist), NaviampIcons.Playlist, { addToPlaylistOpen = true }, forkCanPlay))
                    }
                    if (detail.playlist.isSmartPlaylist && detail.playlist.canManagePlaylist) {
                        add(NaviampRowMenuItem(editSmartPlaylistLabel, NaviampIcons.Brain, requestSmartPlaylistEdit, !smartPlaylistLoading))
                    } else if (detail.playlist.canEditPlaylist) {
                        add(NaviampRowMenuItem(stringResource(Res.string.playlists_rename_title), NaviampIcons.Edit, { renameOpen = true }))
                    }
                    if (detail.playlist.isSmartPlaylist) {
                        add(NaviampRowMenuItem(duplicateSmartPlaylistLabel, NaviampIcons.Duplicate, { smartPlaylistEditor.request(detail.playlist, SmartPlaylistEditorMode.Duplicate) }, !smartPlaylistLoading))
                    }
                    if (detail.playlist.canManagePlaylist) add(NaviampRowMenuItem(stringResource(Res.string.playlists_delete_title), NaviampIcons.Trash, { deleteOpen = true }))
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    NaviampRowOverflowMenu(colors = colors, items = forkMenuItems, buttonSize = 44.dp, iconSize = 26.dp)
                    Box(Modifier.weight(1f))
                    androidx.compose.material3.IconButton(
                        onClick = { ForkUi.playingFrom = detail.playlist.title to detail.tracks.map { it.id }.toSet(); onShufflePlaylist() },
                        enabled = forkCanShuffle,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            NaviampTransportIcons.Shuffle,
                            contentDescription = stringResource(Res.string.playlists_shuffle),
                            tint = colors.primaryText,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(56.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(if (forkCanPlay) NaviampColors.Dark.accent else colors.mutedText)
                            .clickable(enabled = forkCanPlay) { ForkUi.playingFrom = detail.playlist.title to detail.tracks.map { it.id }.toSet(); onPlayPlaylist() },
                    ) {
                        Icon(
                            NaviampTransportIcons.Play,
                            contentDescription = stringResource(Res.string.playlists_play),
                            tint = androidx.compose.ui.graphics.Color.Black,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                SmartPlaylistEditorLoadFailureText(smartPlaylistEditor.failure, colors)
                playbackProfileStatus?.let { message ->
                    Text(message, color = colors.secondaryText, fontSize = 11.sp)
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(detailScrollState).padding(bottom = ForkUi.bottomOverlay),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
        val forkSortVersion by app.naviamp.domain.settings.ForkCloud.sortsVersion.collectAsState()
        val forkSort = remember(detail.playlist.id, forkSortVersion) { app.naviamp.domain.settings.ForkCloud.sortOf(detail.playlist.id) }
        val forkTracks = remember(detail.tracks, forkSort) { forkSortedTracks(detail.tracks, forkSort) }
        ForkPlaylistSortBar(colors, forkSort) { mode ->
            app.naviamp.domain.settings.ForkCloud.setSort(detail.playlist.id, mode, kotlin.time.Clock.System.now().toEpochMilliseconds())
        }
        androidx.compose.runtime.key(detail.playlist.id, forkSort) {
            if (detail.playlist.offlineAvailability != null) {
                OfflinePlaylistTrackList(
                    colors = colors,
                    tracks = forkTracks,
                    onTrackSelected = { track -> ForkUi.playingFrom = detail.playlist.title to detail.tracks.map { it.id }.toSet(); onTrackSelected(track) },
                    onTrackAction = onTrackAction,
                    capabilities = trackCapabilities,
                )
            } else if (detail.playlist.isSmartPlaylist || !detail.playlist.canEditPlaylist) {
                SmartPlaylistTrackList(
                    colors = colors,
                    tracks = forkTracks,
                    onTrackSelected = { track -> ForkUi.playingFrom = detail.playlist.title to detail.tracks.map { it.id }.toSet(); onTrackSelected(track) },
                    onTrackAction = onTrackAction,
                    capabilities = trackCapabilities,
                    playlistChoices = playlistChoices.filterNot { it.id == detail.playlist.id },
                    isSmartPlaylist = detail.playlist.isSmartPlaylist,
                )
            } else {
                StandardPlaylistManagementList(
                    colors = colors,
                    initialTracks = forkTracks,
                    onTrackSelected = { track -> ForkUi.playingFrom = detail.playlist.title to detail.tracks.map { it.id }.toSet(); onTrackSelected(track) },
                    onSave = { tracks -> onUpdateStandardPlaylist(detail.playlist, detail.tracks, tracks) },
                    onSaveWithBaseline = { baseline, tracks -> onUpdateStandardPlaylist(detail.playlist, baseline, tracks) },
                    onTrackAction = onTrackAction,
                    capabilities = trackCapabilities,
                    playlistChoices = playlistChoices.filterNot { it.id == detail.playlist.id },
                    forkOnSwipeRemoved = { id ->
                        // Solo las radios aprenden; ordenar una lista propia no dice nada de los gustos.
                        if (detail.playlist.id in app.naviamp.domain.settings.ForkCloud.radios ||
                            detail.playlist.id == app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId)
                            app.naviamp.domain.sonicautoplay.ForkTaste.removedFromRadio(id, detail.playlist.id)
                    },
                    externallyDisplayedStatus = status,
                    scrollState = detailScrollState,
                    dragViewportTop = detailViewportBounds.top,
                    dragViewportBottom = detailViewportBounds.bottom,
                )
            }
        }
        // v54 (Nazmo): en las radios, botón abajo del todo para generar otras 10 canciones sin tener que pulsar siguiente.
        val forkIsRadio = detail.playlist.offlineAvailability == null &&
            (detail.playlist.id in app.naviamp.domain.settings.ForkCloud.radios ||
                detail.playlist.id == app.naviamp.domain.settings.ForkRadioSessions.activePlaylistId)
        if (forkIsRadio && detail.tracks.isNotEmpty()) {
            var forkGeneratingMore by remember(detail.playlist.id) { mutableStateOf(false) }
            val forkMoreScope = androidx.compose.runtime.rememberCoroutineScope()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 20.dp),
            ) {
                Text(
                    text = if (forkGeneratingMore) "Generando…" else "Generar otras 10",
                    color = colors.primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(androidx.compose.ui.graphics.Color.White.copy(alpha = if (forkGeneratingMore) 0.08f else 0.14f))
                        .border(1.dp, androidx.compose.ui.graphics.Color.White.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .clickable(enabled = !forkGeneratingMore) {
                            forkGeneratingMore = true
                            forkMoreScope.launch {
                                runCatching {
                                    val provider = app.naviamp.domain.settings.ForkCloud.provider ?: return@runCatching
                                    val currentIds = provider.playlistTracks(detail.playlist.id).map { it.id }
                                    val seedIds = (listOfNotNull(currentIds.firstOrNull()) + currentIds.takeLast(3)).distinct()
                                    val extra = app.naviamp.domain.sonicautoplay.ForkRadioGrowth.candidates(
                                        provider = provider,
                                        seedIds = seedIds,
                                        excluded = currentIds.toSet(),
                                        count = app.naviamp.domain.sonicautoplay.ForkRadioGrowth.Batch,
                                        preferSonic = true,
                                    )
                                    if (extra.isNotEmpty()) {
                                        app.naviamp.domain.sonicautoplay.ForkRadioGrowth.grow(provider, detail.playlist.id, extra, true)
                                    }
                                }
                                forkGeneratingMore = false
                            }
                        }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                )
            }
        }
        }
    }

    if (renameOpen) {
        RenamePlaylistDialog(
            playlist = detail.playlist,
            colors = colors,
            onDismiss = { renameOpen = false },
            onConfirm = { name ->
                renameOpen = false
                onRenamePlaylist(detail.playlist, name)
            },
        )
    }
    if (reconnectOpen) {
        SmartPlaylistReconnectPasswordDialog(
            colors = colors,
            onDismissRequest = { reconnectOpen = false },
            onReconnect = onReconnectSmartPlaylists,
            onReconnected = { reconnectOpen = false },
        )
    }
    if (deleteOpen) {
        DeletePlaylistDialog(
            playlist = detail.playlist,
            colors = colors,
            onDismiss = { deleteOpen = false },
            onConfirm = {
                deleteOpen = false
                onDeletePlaylist(detail.playlist)
            },
        )
    }
    if (addToPlaylistOpen) {
        AddToPlaylistDialog(
            title = detail.playlist.title,
            colors = colors,
            playlists = playlistChoices,
            status = status,
            onDismissRequest = { addToPlaylistOpen = false },
            onAddToExisting = { choice ->
                addToPlaylistOpen = false
                onAddPlaylistToPlaylist(choice)
            },
            onCreateAndAdd = { name ->
                addToPlaylistOpen = false
                onCreatePlaylistAndAddPlaylist(name)
            },
        )
    }
    if (bulkToolsOpen) {
        PlaylistBulkToolsDialog(
            detail = detail,
            colors = colors,
            playlists = playlistChoices,
            onDismissRequest = { bulkToolsOpen = false },
            onCopyPlaylist = { name, deduplicate ->
                bulkToolsOpen = false
                onCopyPlaylist(name, deduplicate)
            },
            onAddToExisting = { choice ->
                bulkToolsOpen = false
                onAddPlaylistToPlaylist(choice)
            },
            onCreateAndAdd = { name ->
                bulkToolsOpen = false
                onCreatePlaylistAndAddPlaylist(name)
            },
        )
    }
    SmartPlaylistEditorHost(
        launcher = smartPlaylistEditor,
        colors = colors,
        availableLibraries = availableLibraries,
        selectedConnectionLibraryIds = selectedConnectionLibraryIds,
        genreCatalog = genreCatalog,
        onReferences = onSmartPlaylistReferences,
        onPreview = onSmartPlaylistPreview,
        onSyncLibrary = onSmartPlaylistSyncLibrary,
        onInspectWithPassword = onSmartPlaylistLoadWithPassword,
        onCreate = { definition, password ->
            if (password == null) onSmartPlaylistSave(definition) else onSmartPlaylistSaveWithPassword(definition, password)
        },
        onUpdate = { playlist, definition, password ->
            if (password == null) onSmartPlaylistUpdate(playlist, definition)
            else onSmartPlaylistUpdateWithPassword(playlist, definition, password)
        },
    )
    if (playbackProfileOpen) {
        PlaybackProfileDialog(
            title = stringResource(Res.string.misc2_playlist_playback_profile_title, detail.playlist.title),
            initialProfile = playbackProfile,
            colors = colors,
            onDismissRequest = { playbackProfileOpen = false },
            onSave = onPlaybackProfileSaved,
        )
    }
}

@Composable
private fun PlaylistBulkToolsDialog(
    detail: SharedPlaylistDetailUi,
    colors: NaviampColors,
    playlists: List<NaviampPlaylistChoiceUi>,
    onDismissRequest: () -> Unit,
    onCopyPlaylist: (String, Boolean) -> Unit,
    onAddToExisting: (NaviampPlaylistChoiceUi) -> Unit,
    onCreateAndAdd: (String) -> Unit,
) {
    val defaultCopyName = stringResource(Res.string.playlists_copy_suffix, detail.playlist.title)
    var copyName by remember(detail.playlist.title) {
        mutableStateOf(defaultCopyName)
    }
    val deduplicatedCount = remember(detail.tracks) { detail.tracks.distinctBy { it.id }.size }
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(Res.string.playlists_bulk_tools_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(Res.string.playlists_bulk_count, detail.tracks.size, deduplicatedCount),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                )
                OutlinedTextField(
                    colors = naviampOutlinedTextFieldColors(colors),
                    value = copyName,
                    onValueChange = { copyName = it },
                    label = { Text(stringResource(Res.string.playlists_new_name)) },
                    singleLine = true,
                    modifier = Modifier.naviampTextInputFocus(),
                )
                TextButton(
                    enabled = detail.tracks.isNotEmpty() && copyName.isNotBlank(),
                    onClick = { onCopyPlaylist(copyName.trim(), false) },
                ) {
                    Text(stringResource(Res.string.playlists_copy))
                }
                TextButton(
                    enabled = detail.tracks.isNotEmpty() && copyName.isNotBlank(),
                    onClick = { onCopyPlaylist(copyName.trim(), true) },
                ) {
                    Text(stringResource(Res.string.playlists_copy_deduplicated))
                }
                Text(stringResource(Res.string.playlists_merge_copy), color = colors.secondaryText, fontSize = 12.sp)
                playlists.take(6).forEach { playlist ->
                    TextButton(onClick = { onAddToExisting(playlist) }) {
                        Text(naviampMediaText(playlist.name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(
                    enabled = copyName.isNotBlank(),
                    onClick = { onCreateAndAdd(copyName.trim()) },
                ) {
                    Text(stringResource(Res.string.playlists_create_and_add))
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
fun MultiCoverArt(
    colors: NaviampColors,
    covers: List<String>,
    size: Dp,
    cornerRadius: Dp = 4.dp,
    mediaKind: SharedMediaItemKind,
    diagnosticLabel: String? = null,
) {
    val resolvedRadius = resolvedMediaArtworkCornerRadius(mediaKind, size, cornerRadius)
    val visibleCovers = covers.distinct().take(4)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(resolvedRadius)),
    ) {
        when (visibleCovers.size) {
            0 -> NaviampCoverArt(null, colors, size, resolvedRadius, mediaKind = mediaKind)
            1 -> NaviampCoverArt(visibleCovers[0], colors, size, resolvedRadius, mediaKind = mediaKind, diagnosticLabel = diagnosticLabel)
            else -> {
                val cell = size / 2
                Column {
                    Row {
                        NaviampCoverArt(visibleCovers[0], colors, cell, 0.dp, mediaKind = SharedMediaItemKind.Album)
                        NaviampCoverArt(visibleCovers[1], colors, cell, 0.dp, mediaKind = SharedMediaItemKind.Album)
                    }
                    Row {
                        NaviampCoverArt(visibleCovers.getOrElse(2) { visibleCovers[0] }, colors, cell, 0.dp, mediaKind = SharedMediaItemKind.Album)
                        NaviampCoverArt(
                            visibleCovers.getOrElse(3) { visibleCovers.getOrElse(2) { visibleCovers[1] } },
                            colors,
                            cell,
                            0.dp,
                            mediaKind = SharedMediaItemKind.Album,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RenamePlaylistDialog(
    playlist: SharedMediaItemUi,
    colors: NaviampColors,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(playlist.id) { mutableStateOf(playlist.title) }
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.playlists_rename_title)) },
        text = {
            OutlinedTextField(
                colors = naviampOutlinedTextFieldColors(colors),
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(Res.string.playlists_name)) },
                singleLine = true,
                modifier = Modifier.naviampTextInputFocus(),
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name) }) {
                Text(stringResource(Res.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
        containerColor = colors.controlSurface,
        titleContentColor = colors.primaryText,
        textContentColor = colors.secondaryText,
    )
}

@Composable
fun DeletePlaylistDialog(
    playlist: SharedMediaItemUi,
    colors: NaviampColors,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    NaviampPopupPresence()
    NaviampAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.playlists_delete_title)) },
        text = { Text(stringResource(Res.string.playlists_delete_message, playlist.title)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(Res.string.common_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.common_cancel))
            }
        },
        containerColor = colors.controlSurface,
        titleContentColor = colors.primaryText,
        textContentColor = colors.secondaryText,
    )
}


/** Fork: caja de búsqueda compacta para filtrar playlists de "Tu biblioteca". */
@Composable
private fun ForkLibrarySearchField(query: String, colors: NaviampColors, onChange: (String) -> Unit) {
    val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color.White.copy(alpha = 0.09f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Icon(ForkUi.SearchOutline, contentDescription = null, tint = colors.secondaryText, modifier = Modifier.size(18.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("Buscar en Tu biblioteca", color = colors.secondaryText, fontSize = (14f / fs).sp, maxLines = 1)
            }
            androidx.compose.foundation.text.BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = colors.primaryText, fontSize = (14f / fs).sp),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                NaviampIcons.Close, contentDescription = "Borrar", tint = colors.secondaryText,
                modifier = Modifier.size(18.dp).clickable { onChange("") },
            )
        }
    }
}


/** Fork (Nazmo): orden para ver la playlist. "" = el de la playlist. */
internal fun forkSortedTracks(tracks: List<SharedTrackRowUi>, mode: String): List<SharedTrackRowUi> = when (mode) {
    "name+" -> tracks.sortedBy { it.title.lowercase() }
    "name-" -> tracks.sortedByDescending { it.title.lowercase() }
    "date-" -> tracks.asReversed().toList()
    else -> tracks
}

/** Fork (Nazmo): dos botones, Nombre y Fecha. Pulsar = ↑; volver a pulsar = ↓. */
@Composable
private fun ForkPlaylistSortBar(colors: NaviampColors, mode: String, onModeChanged: (String) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 8.dp),
    ) {
        listOf("name" to "Nombre", "date" to "Fecha").forEach { (key, label) ->
            val active = mode.startsWith(key) || (key == "date" && mode.isEmpty())
            val descending = mode == "$key-"
            Text(
                label + if (active) (if (descending) "  ↓" else "  ↑") else "",
                color = if (active) colors.primaryText else colors.secondaryText,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(androidx.compose.ui.graphics.Color.White.copy(alpha = if (active) 0.14f else 0.06f))
                    .border(
                        1.dp,
                        androidx.compose.ui.graphics.Color.White.copy(alpha = if (active) 0.30f else 0.12f),
                        RoundedCornerShape(50),
                    )
                    .clickable { onModeChanged(if (active && !descending) "$key-" else "$key+") }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}
