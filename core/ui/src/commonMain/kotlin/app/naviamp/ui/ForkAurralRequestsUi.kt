package app.naviamp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.ProviderDiscoveryStatus

internal val ForkStateGreen = Color(0xFF1ED760)
internal val ForkStateRed = Color(0xFFFF5C5C)
internal val ForkStateYellow = Color(0xFFFFC83D)

/** Estado de una solicitud solo con icono: cargando, tick verde, X roja o aviso amarillo. */
@Composable
internal fun ForkRequestStateIcon(state: ForkAurralRequestVisualState, colors: NaviampColors, size: Dp = 26.dp) {
    val icon: Triple<ImageVector, Color, String>? = when (state) {
        ForkAurralRequestVisualState.Available -> Triple(NaviampIcons.Check, ForkStateGreen, "Completada")
        ForkAurralRequestVisualState.Failed -> Triple(NaviampIcons.Close, ForkStateRed, "Fallida")
        ForkAurralRequestVisualState.Review -> Triple(NaviampIcons.Info, ForkStateYellow, "Requiere revisión")
        else -> null
    }
    if (icon != null) {
        Icon(icon.first, contentDescription = icon.third, tint = icon.second, modifier = Modifier.size(size))
    } else {
        CircularProgressIndicator(
            color = colors.accent,
            strokeWidth = 2.5.dp,
            modifier = Modifier.size(size - 4.dp).semantics { contentDescription = "En curso" },
        )
    }
}

/** Botón redondo de cabecera, sin ripple. */
@Composable
internal fun ForkHeaderIcon(icon: ImageVector, description: String, colors: NaviampColors, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(48.dp).forkSoftClick(enabled = enabled, onClick = onClick),
    ) {
        Icon(icon, contentDescription = description, tint = colors.primaryText, modifier = Modifier.size(24.dp))
    }
}

/** Fila con las medidas de las de Tu biblioteca. */
@Composable
internal fun ForkPlaylistStyleRow(
    title: String,
    subtitle: String,
    imageUrl: String?,
    mediaKind: SharedMediaItemKind,
    colors: NaviampColors,
    onClick: (() -> Unit)?,
    coverSize: Dp = 64.dp,
    titleColor: Color = colors.primaryText,
    badge: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val fontScale = LocalDensity.current.fontScale
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.forkSoftClick(onClick = onClick) else Modifier)
            .padding(horizontal = 2.dp, vertical = 3.dp),
    ) {
        Box(Modifier.size(coverSize)) {
            NaviampCoverArt(
                url = imageUrl,
                colors = colors,
                size = coverSize,
                cornerRadius = 4.dp,
                mediaKind = mediaKind,
                diagnosticLabel = title,
            )
            if (badge) ForkAurralCornerBadge(colors, Modifier.align(Alignment.BottomEnd).padding(3.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                naviampMediaText(title),
                color = titleColor,
                fontSize = (17.5f / fontScale).sp,
                lineHeight = (21f / fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) Text(
                naviampMediaText(subtitle),
                color = colors.secondaryText,
                fontSize = (14.5f / fontScale).sp,
                lineHeight = (18f / fontScale).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) { trailing() }
    }
}

/** Solicitudes de Nazmo: una lista como la de playlists, con el estado en un icono. */
@Composable
internal fun ForkAurralRequestsPage(
    discovery: SharedProviderDiscoveryUi,
    notice: String?,
    colors: NaviampColors,
    actions: NaviampHomeActions,
) {
    val rows = remember(discovery.acquisitions, discovery.requestActivity) {
        forkRequestRows(discovery.acquisitions, discovery.requestActivity.items)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            ForkHeaderIcon(NaviampIcons.Back, "Atrás", colors, onClick = actions.onDiscoveryRequestsDismiss)
            NaviampPageTitle("Solicitudes", colors, Modifier.weight(1f))
            if (discovery.requestsLoading) Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                CircularProgressIndicator(color = colors.secondaryText, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else ForkHeaderIcon(NaviampIcons.Refresh, "Actualizar", colors, onClick = actions.onDiscoveryRequestsRefresh)
        }
        val message = when {
            notice != null -> notice
            discovery.requestsStatus != null && discovery.requestsStatus != ProviderDiscoveryStatus.Ready ->
                "No se ha podido actualizar desde Aurral"
            rows.isEmpty() && !discovery.requestsLoading -> "Aún no has pedido nada"
            else -> null
        }
        message?.let { Text(it, color = colors.secondaryText, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp)) }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = ForkUi.bottomOverlay + 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(rows, key = { it.id }) { row ->
                val playable = row.isTrack && row.state == ForkAurralRequestVisualState.Available
                ForkPlaylistStyleRow(
                    title = row.title,
                    subtitle = row.subtitle,
                    imageUrl = row.imageUrl,
                    mediaKind = SharedMediaItemKind.Album,
                    colors = colors,
                    onClick = if (playable) ({ actions.forkPlaylist.onPlayRequested(row.title, row.artistName) }) else null,
                    trailing = { ForkRequestStateIcon(row.state, colors) },
                )
            }
        }
    }
}
