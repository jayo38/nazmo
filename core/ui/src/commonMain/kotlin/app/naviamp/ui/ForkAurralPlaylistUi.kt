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
import androidx.compose.material3.IconButton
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
import app.naviamp.domain.provider.ForkAurralPlaylist
import app.naviamp.domain.provider.ForkAurralPlaylistTrack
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
                    Box {
                        NaviampCoverArt(
                            url = playlist.imageUrl,
                            colors = colors,
                            size = ForkAurralCardWidth,
                            cornerRadius = 7.dp,
                            mediaKind = SharedMediaItemKind.Playlist,
                            diagnosticLabel = playlist.name,
                        )
                        ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd).padding(6.dp), badgeSize = 28.dp, iconSize = 19.dp)
                    }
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

/** Playlist de Aurral abierta: igual que una tuya, con el logo de Aurral y "Solicitar" para pedir lo que falta. */
@Composable
internal fun ForkAurralPlaylistPage(
    page: ForkAurralPlaylistPageUi,
    playback: DiscoverySamplePlaybackUi,
    colors: NaviampColors,
    actions: ForkAurralPlaylistActions,
) {
    val name = page.playlist.spanishName()
    val owned = page.availableKeys.size
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            IconButton(onClick = actions.onClose, modifier = Modifier.size(32.dp)) {
                Icon(NaviampIcons.Back, "Atrás", Modifier.size(18.dp), tint = colors.primaryText)
            }
            Icon(NaviampIcons.Playlist, null, Modifier.size(18.dp), tint = colors.secondaryText)
            Text(naviampMediaText(name), color = colors.primaryText, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                NaviampCoverArt(url = page.playlist.imageUrl, colors = colors, size = 96.dp, cornerRadius = 4.dp,
                    mediaKind = SharedMediaItemKind.Playlist, diagnosticLabel = name)
                ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd).padding(4.dp), badgeSize = 24.dp, iconSize = 16.dp)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when {
                        page.loading -> "Cargando…"
                        page.tracks.isEmpty() -> ""
                        page.matching -> "${page.tracks.size} canciones • mirando cuáles tienes…"
                        else -> "Tienes $owned de ${page.tracks.size} canciones"
                    },
                    color = colors.secondaryText, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    if (page.canSave && page.tracks.isNotEmpty()) ForkAurralSaveButton(page.saveState, colors, actions.onSave)
                    Box(Modifier.weight(1f))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(44.dp).forkSoftClick(enabled = owned > 1) { actions.onPlay(null, true) },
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
        if (!page.loading && page.tracks.isEmpty()) {
            Text(
                if (page.status == ProviderDiscoveryStatus.Ready) "Esta playlist está vacía" else "No se ha podido abrir la playlist",
                color = colors.secondaryText, fontSize = 14.sp,
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(top = 8.dp, bottom = ForkUi.bottomOverlay + 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(page.tracks, key = { it.key }) { track -> ForkAurralTrackRow(track, page, playback, colors, actions) }
        }
    }
}

/** Mismas medidas que las filas de tus playlists. Si no la tienes, al pulsar suena la prueba. */
@Composable
private fun ForkAurralTrackRow(
    track: ForkAurralPlaylistTrack,
    page: ForkAurralPlaylistPageUi,
    playback: DiscoverySamplePlaybackUi,
    colors: NaviampColors,
    actions: ForkAurralPlaylistActions,
) {
    val available = track.key in page.availableKeys
    val state = page.requestStates[track.key] ?: ForkAurralRequestVisualState.Idle
    val sample = if (available) ForkSampleState.Idle else playback.forkSampleState(track.previewId)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .forkSoftClick { if (available) actions.onPlay(track.key, false) else actions.onPreview(track.key) }
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Box {
            NaviampCoverArt(track.imageUrl, colors, 48.dp, 4.dp, mediaKind = SharedMediaItemKind.Track)
            ForkSampleOverlay(sample, 48.dp, 4.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(
                naviampMediaText(track.title),
                color = if (sample == ForkSampleState.Playing) colors.accent else colors.primaryText,
                fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (sample == ForkSampleState.Failed) "No hay prueba de esta canción" else naviampMediaText(track.artistName),
                color = colors.secondaryText, fontSize = 13.sp, lineHeight = 16.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        track.durationMillis?.let { millis ->
            val seconds = millis / 1000
            Text("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}", color = colors.mutedText, fontSize = 12.5.sp)
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
            when {
                available -> Icon(NaviampIcons.Check, "Ya la tienes", Modifier.size(22.dp), tint = ForkStateGreen)
                state != ForkAurralRequestVisualState.Idle && !state.canRequestAgain -> ForkRequestStateIcon(state, colors)
                !page.canRequest || page.matching -> Unit
                else -> Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(44.dp).forkSoftClick { actions.onRequestTrack(track.key) },
                ) {
                    if (state == ForkAurralRequestVisualState.Failed) ForkRequestStateIcon(state, colors)
                    else Icon(NaviampIcons.Downloads, "Solicitar canción", Modifier.size(24.dp), tint = colors.secondaryText)
                }
            }
        }
    }
}

/** Pide la playlist entera, incluidas las canciones que faltan. */
@Composable
private fun ForkAurralSaveButton(state: ForkAurralSaveState, colors: NaviampColors, onSave: () -> Unit) {
    val enabled = state == ForkAurralSaveState.Idle || state == ForkAurralSaveState.Failed
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(colors.controlSurface)
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(50))
            .forkSoftClick(enabled = enabled, onClick = onSave)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        when (state) {
            ForkAurralSaveState.Saving -> CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            ForkAurralSaveState.Saved -> Icon(NaviampIcons.Check, null, Modifier.size(18.dp), tint = ForkStateGreen)
            ForkAurralSaveState.Failed, ForkAurralSaveState.Forbidden -> Icon(NaviampIcons.Close, null, Modifier.size(18.dp), tint = ForkStateRed)
            ForkAurralSaveState.Idle -> Icon(NaviampIcons.Downloads, null, Modifier.size(18.dp), tint = colors.accent)
        }
        Text(
            when (state) {
                ForkAurralSaveState.Idle -> "Solicitar"
                ForkAurralSaveState.Saving -> "Solicitando…"
                ForkAurralSaveState.Saved -> "Solicitada"
                ForkAurralSaveState.Forbidden -> "Sin permiso"
                ForkAurralSaveState.Failed -> "Reintentar"
            },
            color = colors.primaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        )
    }
}
