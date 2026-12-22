package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.naviamp.domain.provider.DiscoveryPreviewTrackPrefix

/** Muestra de 30 segundos que suena ahora, para que cualquier fila sepa si es la suya. */
internal val LocalForkSamplePlayback = compositionLocalOf { DiscoverySamplePlaybackUi() }

internal enum class ForkSampleState { Idle, Loading, Playing, Failed }

internal fun DiscoverySamplePlaybackUi.forkSampleState(previewId: String?): ForkSampleState = when {
    previewId == null || trackId != DiscoveryPreviewTrackPrefix + previewId -> ForkSampleState.Idle
    failed -> ForkSampleState.Failed
    !canToggle -> ForkSampleState.Loading
    playing -> ForkSampleState.Playing
    else -> ForkSampleState.Idle
}

/** Encima de la carátula mientras se carga o suena la muestra. */
@Composable
internal fun ForkSampleOverlay(state: ForkSampleState, size: Dp, cornerRadius: Dp) {
    if (state != ForkSampleState.Loading && state != ForkSampleState.Playing) return
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius)).background(Color.Black.copy(alpha = 0.55f)),
    ) {
        if (state == ForkSampleState.Loading) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(size / 2))
        else Icon(NaviampTransportIcons.Pause, "Parar la prueba", Modifier.size(size / 2), tint = Color.White)
    }
}
