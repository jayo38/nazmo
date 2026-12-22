package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.ProviderIdAurral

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
        ForkAurralRequestVisualState.Review -> Quad(
            "Revisar",
            ForkStateYellow.copy(alpha = 0.18f),
            ForkStateYellow,
            NaviampIcons.Info,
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
    onPreview: () -> Unit = {},
) {
    val sample = LocalForkSamplePlayback.current.forkSampleState(item.previewId)
    val subtitle = if (sample == ForkSampleState.Failed) "No hay prueba de esta canción" else listOfNotNull(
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
            .forkSoftClick(onClick = onPreview)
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
            ForkSampleOverlay(sample, 44.dp, 5.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = naviampMediaText(item.title),
                color = if (sample == ForkSampleState.Playing) colors.accent else colors.primaryText,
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
