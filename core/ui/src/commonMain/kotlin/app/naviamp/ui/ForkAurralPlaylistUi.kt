package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.DiscoveryPreviewTrackPrefix
import app.naviamp.domain.provider.ForkAurralPlaylist
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import kotlinx.coroutines.launch

/** Aurral nombra sus mezclas en inglés; las conocidas salen en español. Las demás se dejan como vienen. */
internal fun ForkAurralPlaylist.spanishName(): String {
    if (provider != "discovery" && provider != "mix") return name
    fun rest(prefix: String) = name.removePrefix(prefix).takeIf { name.startsWith(prefix) && it.isNotBlank() }
    return when (name) {
        "New to You" -> "Nuevo para ti"
        "New Releases" -> "Novedades de tus artistas"
        "Deep Cuts" -> "Joyas ocultas"
        "On Repeat" -> "Lo que más repites"
        "Rewind" -> "Vuelta atrás"
        "Rediscover" -> "Redescubre"
        "Unplayed" -> "Sin escuchar"
        else -> rest("Daily Mix ")?.let { "Mix diario $it" }
            ?: rest("Best of ")?.let { "Lo mejor de $it" }
            ?: name.removeSuffix(" Radio").takeIf { name.endsWith(" Radio") && it.isNotBlank() }?.let { "Radio de $it" }
            ?: name
    }
}

private fun ForkAurralPlaylist.countLabel(): String = trackCount?.let { if (it == 1) "1 canción" else "$it canciones" }.orEmpty()

internal fun ForkAurralPlaylist.rowSubtitle(): String =
    listOf("Lista", countLabel(), curator ?: "Aurral").filter { it.isNotBlank() }.distinct().joinToString(" • ")

private val ForkAurralCardWidth = 140.dp

/** Inicio, abajo del todo: playlists con mezclas de canciones a tu gusto. Sin nada que enseñar, no ocupa sitio. */
@Composable
internal fun ForkAurralHomeContent(discovery: SharedProviderDiscoveryUi, colors: NaviampColors, onOpen: (ForkAurralPlaylist) -> Unit) {
    val playlists = discovery.forYouPlaylists
    if (playlists.isEmpty()) return
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Playlists que te podrían gustar",
                color = colors.primaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            HomeRailArrow(pointsRight = false, enabled = list.canScrollBackward, colors = colors) {
                scope.launch { list.animateScrollToItem((list.firstVisibleItemIndex - 2).coerceAtLeast(0)) }
            }
            HomeRailArrow(pointsRight = true, enabled = list.canScrollForward, colors = colors) {
                scope.launch { list.animateScrollToItem((list.firstVisibleItemIndex + 2).coerceAtMost(playlists.lastIndex)) }
            }
        }
        LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            items(playlists, key = { it.key }) { playlist ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.width(ForkAurralCardWidth).forkSoftClick { onOpen(playlist) },
                ) {
                    NaviampCoverArt(
                        url = playlist.imageUrl,
                        colors = colors,
                        size = ForkAurralCardWidth,
                        cornerRadius = 7.dp,
                        mediaKind = SharedMediaItemKind.Playlist,
                        diagnosticLabel = playlist.name,
                    )
                    Text(
                        playlist.spanishName(),
                        color = colors.primaryText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(playlist.countLabel(), color = colors.secondaryText, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Playlist de Aurral abierta: como una playlist tuya, y además puedes pedir lo que te falte. */
@Composable
internal fun ForkAurralPlaylistPage(
    page: ForkAurralPlaylistPageUi,
    playback: DiscoverySamplePlaybackUi,
    colors: NaviampColors,
    actions: ForkAurralPlaylistActions,
) {
    val name = page.playlist.spanishName()
    val owned = page.availableKeys.size
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            ForkHeaderIcon(NaviampIcons.Back, "Atrás", colors, onClick = actions.onClose)
            Text(name, color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            NaviampCoverArt(url = page.playlist.imageUrl, colors = colors, size = 96.dp, cornerRadius = 4.dp,
                mediaKind = SharedMediaItemKind.Playlist, diagnosticLabel = name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when {
                        page.loading -> "Cargando…"
                        page.matching -> "Mirando cuáles tienes…"
                        else -> "Tienes $owned de ${page.tracks.size} canciones"
                    },
                    color = colors.secondaryText, fontSize = 13.sp, maxLines = 2,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.weight(1f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(48.dp).forkSoftClick(enabled = owned > 1) { actions.onPlay(null, true) },
                    ) {
                        Icon(NaviampTransportIcons.Shuffle, "Aleatorio", Modifier.size(26.dp),
                            tint = if (owned > 1) colors.primaryText else colors.mutedText)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(if (owned > 0) NaviampColors.Dark.accent else colors.mutedText)
                            .forkSoftClick(enabled = owned > 0) { actions.onPlay(null, false) },
                    ) {
                        Icon(NaviampTransportIcons.Play, "Reproducir", Modifier.size(30.dp), tint = Color.Black)
                    }
                }
            }
        }
        if (page.canSave && page.tracks.isNotEmpty()) ForkAurralSaveButton(page.saveState, colors, actions.onSave)
        if (!page.loading && page.tracks.isEmpty()) {
            Text(
                if (page.status == ProviderDiscoveryStatus.Ready) "Esta playlist está vacía" else "No se ha podido abrir la playlist",
                color = colors.secondaryText, fontSize = 14.sp,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = ForkUi.bottomOverlay + 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(page.tracks, key = { it.key }) { track ->
                val available = track.key in page.availableKeys
                val state = page.requestStates[track.key] ?: ForkAurralRequestVisualState.Idle
                val previewId = track.previewId?.value
                val sampling = previewId != null && playback.playing && playback.trackId == DiscoveryPreviewTrackPrefix + previewId
                ForkPlaylistStyleRow(
                    title = track.title,
                    subtitle = track.artistName,
                    imageUrl = track.imageUrl,
                    mediaKind = SharedMediaItemKind.Track,
                    colors = colors,
                    coverSize = 52.dp,
                    titleColor = when {
                        sampling -> colors.accent
                        available -> colors.primaryText
                        else -> colors.mutedText
                    },
                    onClick = when {
                        available -> ({ actions.onPlay(track.key, false) })
                        previewId != null -> ({ actions.onPreview(track.key) })
                        else -> null
                    },
                    trailing = when {
                        available -> null
                        state != ForkAurralRequestVisualState.Idle && !state.canRequestAgain -> ({ ForkRequestStateIcon(state, colors) })
                        !page.canRequest || page.matching -> null
                        else -> ({
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(48.dp).forkSoftClick { actions.onRequestTrack(track.key) },
                            ) {
                                if (state == ForkAurralRequestVisualState.Failed) ForkRequestStateIcon(state, colors)
                                else Icon(NaviampIcons.Downloads, "Pedir canción", Modifier.size(24.dp), tint = colors.secondaryText)
                            }
                        })
                    },
                )
            }
        }
    }
}

@Composable
private fun ForkAurralSaveButton(state: ForkAurralSaveState, colors: NaviampColors, onSave: () -> Unit) {
    val enabled = state == ForkAurralSaveState.Idle || state == ForkAurralSaveState.Failed
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.controlSurface)
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
            .forkSoftClick(enabled = enabled, onClick = onSave)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        when (state) {
            ForkAurralSaveState.Saving -> CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            ForkAurralSaveState.Saved -> Icon(NaviampIcons.Check, null, Modifier.size(20.dp), tint = ForkStateGreen)
            ForkAurralSaveState.Failed, ForkAurralSaveState.Forbidden -> Icon(NaviampIcons.Close, null, Modifier.size(20.dp), tint = ForkStateRed)
            ForkAurralSaveState.Idle -> Icon(NaviampIcons.Downloads, null, Modifier.size(20.dp), tint = colors.accent)
        }
        Text(
            when (state) {
                ForkAurralSaveState.Idle -> "Añadir y descargar lo que falta"
                ForkAurralSaveState.Saving -> "Añadiendo…"
                ForkAurralSaveState.Saved -> "Añadida en Aurral"
                ForkAurralSaveState.Forbidden -> "Tu usuario de Aurral no tiene permiso"
                ForkAurralSaveState.Failed -> "No se ha podido. Reintentar"
            },
            color = colors.primaryText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}
