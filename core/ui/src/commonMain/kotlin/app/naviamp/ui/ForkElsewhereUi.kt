package app.naviamp.ui

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Fork: «Sonando en otro dispositivo», como la nota de Spotify. Con el play sigue aquí y el otro se para. */
@Composable
internal fun ForkElsewhereNote(colors: NaviampColors, modifier: Modifier = Modifier, size: TextUnit = 14.sp) {
    val where = ForkUi.elsewhere ?: return
    Text(where, color = colors.accent, fontSize = size, lineHeight = size * 1.15f, fontWeight = FontWeight.SemiBold,
        maxLines = 1, softWrap = false,
        // Si no cabe se desliza: sale por la izquierda y vuelve por la derecha.
        modifier = modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 1_500, initialDelayMillis = 1_500,
            spacing = MarqueeSpacing(32.dp), velocity = 28.dp))
}
