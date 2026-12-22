package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.DiscoveryBrowseAction
import app.naviamp.domain.provider.DiscoveryBrowsePage
import app.naviamp.domain.provider.DiscoveryChartAlbum
import app.naviamp.domain.provider.DiscoveryChartSong
import app.naviamp.domain.provider.DiscoveryPreviewTrackPrefix
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.domain.provider.ProviderIdAurral
import app.naviamp.ui.generated.resources.Res
import app.naviamp.ui.generated.resources.discovery_play_sample
import app.naviamp.ui.generated.resources.transport_pause
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Insignia discreta de Aurral en la esquina de la carátula. */
@Composable
internal fun ForkAurralCornerBadge(
    colors: NaviampColors,
    modifier: Modifier = Modifier,
    badgeSize: Dp = 17.dp,
    iconSize: Dp = 11.dp,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.78f))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape),
    ) {
        NaviampServiceIcon(ProviderIdAurral, colors.accent, iconSize)
    }
}

/** Botón compacto de solicitud con estado en vivo (Solicitar → Solicitado → Descargando → Disponible / Fallido). */
@Composable
internal fun ForkAurralRequestPill(
    state: ForkAurralRequestVisualState,
    colors: NaviampColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val clickable = state == ForkAurralRequestVisualState.Idle || state == ForkAurralRequestVisualState.Failed
    val (label, bg, fg, icon) = when (state) {
        ForkAurralRequestVisualState.Idle -> Quad(
            "Solicitar",
            colors.accent.copy(alpha = 0.22f),
            colors.accent,
            null,
        )
        ForkAurralRequestVisualState.Requesting -> Quad(
            "…",
            colors.controlSurface,
            colors.secondaryText,
            null,
        )
        ForkAurralRequestVisualState.Requested -> Quad(
            "Solicitado",
            colors.controlSurface,
            colors.secondaryText,
            NaviampIcons.Clock,
        )
        ForkAurralRequestVisualState.Downloading -> Quad(
            "Descargando",
            colors.accent.copy(alpha = 0.16f),
            colors.accent,
            NaviampIcons.Downloads,
        )
        ForkAurralRequestVisualState.Available -> Quad(
            "Disponible",
            Color(0xFF1E8E3E).copy(alpha = 0.22f),
            Color(0xFF6DD58C),
            NaviampIcons.Check,
        )
        ForkAurralRequestVisualState.Failed -> Quad(
            "Fallido",
            Color(0xFFB3261E).copy(alpha = 0.24f),
            Color(0xFFFF8A80),
            NaviampIcons.Info,
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(0.75.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .then(if (clickable) Modifier.forkSoftClick(onClick = onClick) else Modifier)
            .padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 4.dp else 5.dp,
            ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
        }
        Text(
            text = label,
            color = fg,
            fontSize = if (compact) 10.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/** Fila remota de canción en Buscar (mismo alto y estilo que TrackRow, con insignia Aurral y botón Solicitar). */
@Composable
internal fun ForkSearchRemoteTrackRow(
    item: ForkSearchTrackEntry.Remote,
    colors: NaviampColors,
    onRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle = listOfNotNull(
        item.artistName.takeIf { it.isNotBlank() },
        item.albumTitle?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.12f))
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Box(modifier = Modifier.size(44.dp)) {
            NaviampCoverArt(
                url = item.coverArtUrl,
                colors = colors,
                size = 44.dp,
                cornerRadius = 5.dp,
                mediaKind = SharedMediaItemKind.Track,
                diagnosticLabel = item.title,
            )
            ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd).padding(2.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = naviampMediaText(item.title),
                color = colors.primaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = naviampMediaText(subtitle),
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.durationLabel.isNotEmpty() && !item.canRequest) {
            Text(
                text = item.durationLabel,
                color = colors.mutedText,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
        if (item.canRequest) {
            ForkAurralRequestPill(
                state = item.requestState,
                colors = colors,
                onClick = onRequest,
            )
        }
    }
}

/** Fila remota de artista en Buscar (mismo aspecto que SharedMediaRow con insignia Aurral). */
@Composable
internal fun ForkSearchRemoteArtistRow(
    item: ForkSearchArtistEntry.Remote,
    colors: NaviampColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.12f))
            .forkSoftClick(enabled = item.artist.detailsAvailable, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Box(modifier = Modifier.size(44.dp)) {
            NaviampCoverArt(
                url = item.artist.imageUrl,
                colors = colors,
                size = 44.dp,
                cornerRadius = resolvedMediaArtworkCornerRadius(SharedMediaItemKind.Artist, 44.dp, 5.dp),
                mediaKind = SharedMediaItemKind.Artist,
                diagnosticLabel = item.artist.name,
            )
            ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = naviampMediaText(item.artist.name),
                color = colors.primaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotEmpty()) {
                Text(
                    text = naviampMediaText(item.subtitle),
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.artist.detailsAvailable) {
            Icon(
                NaviampIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedText,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** Fila remota de álbum en Buscar (mismo aspecto que SharedMediaRow, con insignia Aurral y botón Solicitar). */
@Composable
internal fun ForkSearchRemoteAlbumRow(
    item: ForkSearchAlbumEntry.Remote,
    colors: NaviampColors,
    onOpen: () -> Unit,
    onRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(Color.Black.copy(alpha = 0.12f))
            .forkSoftClick(onClick = onOpen)
            .padding(horizontal = 8.dp, vertical = 7.dp),
    ) {
        Box(modifier = Modifier.size(44.dp)) {
            NaviampCoverArt(
                url = item.album.release.imageUrl,
                colors = colors,
                size = 44.dp,
                cornerRadius = 5.dp,
                mediaKind = SharedMediaItemKind.Album,
                diagnosticLabel = item.album.release.title,
            )
            ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd).padding(2.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = naviampMediaText(item.album.release.title),
                color = colors.primaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotEmpty()) {
                Text(
                    text = naviampMediaText(item.subtitle),
                    color = colors.secondaryText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.canRequest) {
            ForkAurralRequestPill(
                state = item.requestState,
                colors = colors,
                onClick = onRequest,
            )
        } else {
            Icon(
                NaviampIcons.ChevronRight,
                contentDescription = null,
                tint = colors.mutedText,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private val ForkAurralHomeCardWidth = 128.dp
private val ForkAurralHomeSpacing = 10.dp

/**
 * Integración nativa de Aurral en Inicio (decisión 2A):
 * 1 fila compacta "Descubrir para ti" + 1 fila compacta "Tendencias" (configurables),
 * sin tarjeta gigante, con insignia discreta de Aurral y previews de 30 s.
 */
@Composable
internal fun ForkAurralHomeContent(
    discovery: SharedProviderDiscoveryUi,
    showForYou: Boolean,
    showTrending: Boolean,
    colors: NaviampColors,
    playback: DiscoverySamplePlaybackUi,
    onArtistDetails: (String) -> Unit,
    onArtistExternal: (String) -> Unit,
    onBrowse: (DiscoveryBrowseAction) -> Unit,
    onChartPreview: (DiscoveryChartSong) -> Unit,
    onChartRequestTrack: (DiscoveryChartSong) -> Unit,
    onChartOpenAlbum: (DiscoveryChartAlbum) -> Unit,
) {
    if (!showForYou && !showTrending) return

    val recommendations = discovery.feed.recommendations
    val chartSongs = discovery.homeCharts?.songs.orEmpty()
    val chartAlbums = discovery.homeCharts?.albums.orEmpty()
    val trendingArtists = discovery.feed.trending
    val hasAnyTrending = chartSongs.isNotEmpty() || chartAlbums.isNotEmpty() || trendingArtists.isNotEmpty()

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (showForYou && recommendations.isNotEmpty()) {
            ForkAurralArtistCarouselRow(
                title = "Descubrir para ti",
                artists = recommendations,
                colors = colors,
                onHeaderClick = { onBrowse(DiscoveryBrowseAction.Open(DiscoveryBrowsePage.Recommendations)) },
                onArtistClick = { artist ->
                    if (artist.detailsAvailable) onArtistDetails(artist.id)
                    else onArtistExternal(artist.id)
                },
            )
        }

        if (showTrending && hasAnyTrending) {
            when {
                chartSongs.isNotEmpty() -> ForkAurralTrendingSongsRow(
                    title = "Tendencias",
                    songs = chartSongs.take(20),
                    canRequest = discovery.feed.canRequest,
                    requestStates = discovery.homeTrackRequests,
                    playback = playback,
                    colors = colors,
                    onHeaderClick = if (discovery.feed.chartsAvailable) {
                        { onBrowse(DiscoveryBrowseAction.Open(DiscoveryBrowsePage.Trending)) }
                    } else null,
                    onPlayPreview = onChartPreview,
                    onRequestTrack = onChartRequestTrack,
                )
                chartAlbums.isNotEmpty() -> ForkAurralTrendingAlbumsRow(
                    title = "Tendencias",
                    albums = chartAlbums.take(20),
                    colors = colors,
                    onHeaderClick = if (discovery.feed.chartsAvailable) {
                        { onBrowse(DiscoveryBrowseAction.Open(DiscoveryBrowsePage.Trending)) }
                    } else null,
                    onOpenAlbum = onChartOpenAlbum,
                )
                else -> ForkAurralArtistCarouselRow(
                    title = "Tendencias",
                    artists = trendingArtists,
                    colors = colors,
                    onHeaderClick = if (discovery.feed.chartsAvailable) {
                        { onBrowse(DiscoveryBrowseAction.Open(DiscoveryBrowsePage.Trending)) }
                    } else null,
                    onArtistClick = { artist ->
                        if (artist.detailsAvailable) onArtistDetails(artist.id)
                        else onArtistExternal(artist.id)
                    },
                )
            }
        }

        if (!discovery.loading && recommendations.isEmpty() && !hasAnyTrending &&
            discovery.feed.status !in setOf(ProviderDiscoveryStatus.Ready, ProviderDiscoveryStatus.Building)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.controlSurface.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                NaviampServiceIcon(discovery.providerId, colors.accent, 16.dp)
                Text(
                    text = stringResource(discoveryStatusMessage(discovery.feed.status)),
                    color = colors.secondaryText,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ForkAurralHomeRowHeader(
    title: String,
    colors: NaviampColors,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    onScrollBackward: () -> Unit,
    onScrollForward: () -> Unit,
    onHeaderClick: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .weight(1f)
                .then(if (onHeaderClick != null) Modifier.forkSoftClick(onClick = onHeaderClick) else Modifier)
                .padding(vertical = 2.dp),
        ) {
            NaviampServiceIcon(ProviderIdAurral, colors.accent, 16.dp)
            Text(
                text = title,
                color = colors.primaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (onHeaderClick != null) {
                Icon(
                    NaviampIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.mutedText,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        HomeRailArrow(pointsRight = false, enabled = canScrollBackward, colors = colors, onClick = onScrollBackward)
        HomeRailArrow(pointsRight = true, enabled = canScrollForward, colors = colors, onClick = onScrollForward)
    }
}

@Composable
private fun ForkAurralArtistCarouselRow(
    title: String,
    artists: List<ProviderDiscoveryArtist>,
    colors: NaviampColors,
    onHeaderClick: (() -> Unit)?,
    onArtistClick: (ProviderDiscoveryArtist) -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemStride = with(density) { (ForkAurralHomeCardWidth + ForkAurralHomeSpacing).roundToPx() }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        ForkAurralHomeRowHeader(
            title = title,
            colors = colors,
            canScrollBackward = scrollState.canScrollBackward,
            canScrollForward = scrollState.canScrollForward,
            onScrollBackward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value - itemStride * 2).coerceAtLeast(0))
                }
            },
            onScrollForward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value + itemStride * 2).coerceAtMost(scrollState.maxValue))
                }
            },
            onHeaderClick = onHeaderClick,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val trailingSpace = (maxWidth - ForkAurralHomeCardWidth).coerceAtLeast(0.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(ForkAurralHomeSpacing),
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(end = trailingSpace),
            ) {
                artists.forEach { artist ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .width(ForkAurralHomeCardWidth)
                            .clip(RoundedCornerShape(6.dp))
                            .forkSoftClick(enabled = artist.detailsAvailable || artist.externalUrl != null) {
                                onArtistClick(artist)
                            },
                    ) {
                        Box(modifier = Modifier.size(ForkAurralHomeCardWidth)) {
                            NaviampCoverArt(
                                url = artist.imageUrl,
                                colors = colors,
                                size = ForkAurralHomeCardWidth,
                                cornerRadius = resolvedMediaArtworkCornerRadius(SharedMediaItemKind.Artist, ForkAurralHomeCardWidth, 7.dp),
                                mediaKind = SharedMediaItemKind.Artist,
                                diagnosticLabel = artist.name,
                            )
                            ForkAurralCornerBadge(
                                colors = colors,
                                badgeSize = 20.dp,
                                iconSize = 13.dp,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                            )
                        }
                        Text(
                            text = artist.name,
                            color = colors.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (artist.genres.isNotEmpty()) {
                            Text(
                                text = artist.genres.take(2).joinToString(", "),
                                color = colors.secondaryText,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ForkAurralTrendingSongsRow(
    title: String,
    songs: List<DiscoveryChartSong>,
    canRequest: Boolean,
    requestStates: Map<String, ForkAurralRequestVisualState>,
    playback: DiscoverySamplePlaybackUi,
    colors: NaviampColors,
    onHeaderClick: (() -> Unit)?,
    onPlayPreview: (DiscoveryChartSong) -> Unit,
    onRequestTrack: (DiscoveryChartSong) -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemStride = with(density) { (ForkAurralHomeCardWidth + ForkAurralHomeSpacing).roundToPx() }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        ForkAurralHomeRowHeader(
            title = title,
            colors = colors,
            canScrollBackward = scrollState.canScrollBackward,
            canScrollForward = scrollState.canScrollForward,
            onScrollBackward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value - itemStride * 2).coerceAtLeast(0))
                }
            },
            onScrollForward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value + itemStride * 2).coerceAtMost(scrollState.maxValue))
                }
            },
            onHeaderClick = onHeaderClick,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val trailingSpace = (maxWidth - ForkAurralHomeCardWidth).coerceAtLeast(0.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(ForkAurralHomeSpacing),
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(end = trailingSpace),
            ) {
                songs.forEach { song ->
                    val previewId = song.previewId?.value
                    val active = previewId != null && playback.trackId == DiscoveryPreviewTrackPrefix + previewId
                    val playing = active && playback.playing
                    val canTogglePreview = previewId != null && (!active || playback.canToggle)
                    val requestState = requestStates[song.key] ?: ForkAurralRequestVisualState.Idle

                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.width(ForkAurralHomeCardWidth),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(ForkAurralHomeCardWidth)
                                .clip(RoundedCornerShape(7.dp))
                                .then(
                                    if (canTogglePreview) Modifier.forkSoftClick { onPlayPreview(song) }
                                    else Modifier,
                                ),
                        ) {
                            NaviampCoverArt(
                                url = song.imageUrl,
                                colors = colors,
                                size = ForkAurralHomeCardWidth,
                                cornerRadius = 7.dp,
                                mediaKind = SharedMediaItemKind.Album,
                                diagnosticLabel = song.title,
                            )
                            ForkAurralCornerBadge(
                                colors = colors,
                                badgeSize = 20.dp,
                                iconSize = 13.dp,
                                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
                            )
                            if (previewId != null) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (playing) colors.accent else Color.Black.copy(alpha = 0.74f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                ) {
                                    Icon(
                                        imageVector = if (playing) NaviampTransportIcons.Pause else NaviampTransportIcons.Play,
                                        contentDescription = stringResource(if (playing) Res.string.transport_pause else Res.string.discovery_play_sample),
                                        tint = if (playing) colors.onAccent else Color.White,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                            if (canRequest) {
                                ForkAurralRequestPill(
                                    state = requestState,
                                    colors = colors,
                                    onClick = { onRequestTrack(song) },
                                    compact = true,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                                )
                            }
                        }
                        Text(
                            text = song.title,
                            color = if (active) colors.accent else colors.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artistName,
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ForkAurralTrendingAlbumsRow(
    title: String,
    albums: List<DiscoveryChartAlbum>,
    colors: NaviampColors,
    onHeaderClick: (() -> Unit)?,
    onOpenAlbum: (DiscoveryChartAlbum) -> Unit,
) {
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val itemStride = with(density) { (ForkAurralHomeCardWidth + ForkAurralHomeSpacing).roundToPx() }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        ForkAurralHomeRowHeader(
            title = title,
            colors = colors,
            canScrollBackward = scrollState.canScrollBackward,
            canScrollForward = scrollState.canScrollForward,
            onScrollBackward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value - itemStride * 2).coerceAtLeast(0))
                }
            },
            onScrollForward = {
                scope.launch {
                    scrollState.animateScrollTo((scrollState.value + itemStride * 2).coerceAtMost(scrollState.maxValue))
                }
            },
            onHeaderClick = onHeaderClick,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val trailingSpace = (maxWidth - ForkAurralHomeCardWidth).coerceAtLeast(0.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(ForkAurralHomeSpacing),
                modifier = Modifier
                    .horizontalScroll(scrollState)
                    .padding(end = trailingSpace),
            ) {
                albums.forEach { album ->
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .width(ForkAurralHomeCardWidth)
                            .clip(RoundedCornerShape(6.dp))
                            .forkSoftClick { onOpenAlbum(album) },
                    ) {
                        Box(modifier = Modifier.size(ForkAurralHomeCardWidth)) {
                            NaviampCoverArt(
                                url = album.imageUrl,
                                colors = colors,
                                size = ForkAurralHomeCardWidth,
                                cornerRadius = 7.dp,
                                mediaKind = SharedMediaItemKind.Album,
                                diagnosticLabel = album.title,
                            )
                            ForkAurralCornerBadge(
                                colors = colors,
                                badgeSize = 20.dp,
                                iconSize = 13.dp,
                                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                            )
                        }
                        Text(
                            text = album.title,
                            color = colors.primaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = album.artistName,
                            color = colors.secondaryText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
