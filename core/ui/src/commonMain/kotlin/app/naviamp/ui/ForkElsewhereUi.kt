package app.naviamp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ForkElsewhereUi(
    val title: String,
    val artist: String,
    val coverArtUrl: String?,
    val where: String,
    val paused: Boolean,
    val connecting: Boolean = false,
)

/** Fork: «Sonando en otro iPhone · Continuar aquí», arriba en Inicio y solo si aquí no suena nada. */
@Composable
internal fun ForkElsewhereCard(colors: NaviampColors) {
    val other = ForkUi.elsewhere ?: return
    if (ForkUi.playingHere) return
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Continuar aquí",
            ) { ForkUi.continueElsewhere() }
            .padding(10.dp),
    ) {
        Text(
            (if (other.paused) "En pausa en " else "Sonando en ") + other.where,
            color = colors.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NaviampCoverArt(other.coverArtUrl, colors, 48.dp, 4.dp, mediaKind = SharedMediaItemKind.Track)
            Column(Modifier.weight(1f)) {
                Text(other.title, color = colors.primaryText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(other.artist, color = colors.secondaryText, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (other.connecting) "Conectando…" else "Continuar aquí",
                color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(colors.accent).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
