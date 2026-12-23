package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.naviamp.domain.provider.ForkReviewAuto
import app.naviamp.domain.provider.ForkReviewService
import app.naviamp.domain.provider.ForkReviewSong

/** Estado de «Para revisar». [visible] es falso sin dirección puesta o sin permiso: no se enseña nada. */
data class ForkReviewUi(
    val open: Boolean = false,
    val visible: Boolean = false,
    val loading: Boolean = false,
    val pending: Int = 0,
    val songs: List<ForkReviewSong> = emptyList(),
    val covers: Map<String, String> = emptyMap(),
    val busy: Set<String> = emptySet(),
    val error: String? = null,
    /** Null: no se enseña el interruptor. */
    val auto: ForkReviewAuto? = null,
    val autoBusy: Boolean = false,
    /** La dirección del revisor que se está usando; vacía si falta. */
    val url: String = "",
)

data class ForkReviewActions(
    val onRefresh: () -> Unit = {},
    val onKeep: (String) -> Unit = {},
    val onSearchAgain: (String) -> Unit = {},
    val onSetAutomatic: (Boolean) -> Unit = {},
    val onSetUrl: (String) -> Unit = {},
    val onListen: (navidromeId: String, title: String, artistName: String) -> Unit = { _, _, _ -> },
)

/** Botón en forma de píldora, sin ripple. */
@Composable
internal fun ForkPillButton(
    label: String,
    colors: NaviampColors,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.accent else colors.controlSurface)
            .forkSoftClick(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            color = when {
                selected -> Color.Black
                enabled -> colors.primaryText
                else -> colors.secondaryText
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Casilla para escribir o corregir la dirección del revisor sin salir de la pantalla. */
@Composable
internal fun ForkReviewUrlField(url: String, colors: NaviampColors, actions: ForkReviewActions) {
    var value by remember(url) { mutableStateOf(url) }
    var manual by remember { mutableStateOf(false) }
    if (!manual) {
        ForkPillButton("Ponerla a mano", colors) { manual = true }
        return
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NaviampTextField(
            value = value,
            onValueChange = { value = it },
            label = "Dirección del revisor",
            colors = colors,
            inputKind = NaviampTextInputKind.Technical,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Https o de casa. Déjala vacía para que sea automática.", color = colors.secondaryText, fontSize = 14.sp)
        ForkPillButton("Guardar dirección", colors, selected = true) { actions.onSetUrl(value) }
    }
}

/** «Modo automático». Encenderlo pide confirmación; apagarlo no. */
@Composable
internal fun ForkReviewAutoSwitch(
    auto: ForkReviewAuto,
    busy: Boolean,
    colors: NaviampColors,
    actions: ForkReviewActions,
) {
    var confirming by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Modo automático", color = colors.primaryText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f))
            ForkPillButton(if (auto.active) "Encendido" else "Apagado", colors, selected = auto.active, enabled = !busy) {
                if (auto.active) actions.onSetAutomatic(false) else confirming = true
            }
        }
        Text(
            if (auto.active) "Cambia solo las canciones claramente malas. Hoy: ${auto.changedToday} de ${auto.dailyMax}"
            else "Te preguntará por todas",
            color = colors.secondaryText,
            fontSize = 14.sp,
        )
        if (confirming && !auto.active) {
            Text("Las canciones claramente malas se cambiarán solas y se borrará la versión vieja.",
                color = colors.primaryText, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForkPillButton("Cancelar", colors) { confirming = false }
                ForkPillButton("Sí, encender", colors, selected = true, enabled = !busy) {
                    confirming = false
                    actions.onSetAutomatic(true)
                }
            }
        }
    }
}

/** Una canción dudosa: escuchar, guardar o rebuscar (con confirmación). Nunca solo borrar. */
@Composable
internal fun ForkReviewRow(
    song: ForkReviewSong,
    coverUrl: String?,
    busy: Boolean,
    colors: NaviampColors,
    actions: ForkReviewActions,
) {
    var confirming by remember(song.id) { mutableStateOf(false) }
    val playback = LocalForkSamplePlayback.current
    val playing = song.navidromeId != null &&
        playback.forkSampleState(ForkReviewService.PreviewPrefix + song.navidromeId) == ForkSampleState.Playing
    val enabled = !busy && !song.searching
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ForkPlaylistStyleRow(
            title = song.title,
            subtitle = song.artistName,
            imageUrl = coverUrl,
            mediaKind = SharedMediaItemKind.Album,
            colors = colors,
            onClick = null,
            trailing = {
                ForkHeaderIcon(
                    if (playing) NaviampTransportIcons.Pause else NaviampTransportIcons.Play,
                    if (playing) "Parar" else "Escuchar",
                    colors,
                    enabled = song.navidromeId != null,
                ) { song.navidromeId?.let { actions.onListen(it, song.title, song.artistName) } }
            },
        )
        val detail = if (song.damaged) "Archivo dañado" else "Suena a: ${song.soundsLike ?: "otra canción"}"
        Text(
            if (song.notFound) "$detail • No encontrada" else detail,
            color = ForkStateYellow,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (confirming && enabled) {
            Text(
                "¿Buscar otra versión? La de ahora se borra solo cuando la nueva esté lista.",
                color = colors.primaryText,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForkPillButton("Cancelar", colors) { confirming = false }
                ForkPillButton("Sí, rebuscar", colors, selected = true) {
                    confirming = false
                    actions.onSearchAgain(song.id)
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ForkPillButton("Guardar", colors, enabled = enabled) { actions.onKeep(song.id) }
                ForkPillButton(if (song.searching) "Buscando…" else "Rebuscar", colors, enabled = enabled) { confirming = true }
            }
        }
    }
}
