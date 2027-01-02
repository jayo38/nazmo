package app.naviamp.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.naviamp.ui.generated.resources.Res
import app.naviamp.ui.generated.resources.connection_restoring_connection
import org.jetbrains.compose.resources.stringResource

/** Nazmo (v84): al entrar, el logo y una carga debajo. El texto solo lo oyen los lectores de pantalla. */
@Composable
fun ForkSplash() {
    val label = stringResource(Res.string.connection_restoring_connection)
    Box(Modifier.fillMaxSize().semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        // Centrado y del tamaño del que pone Android al arrancar, para que no salte al pasar de uno a otro.
        // El icono es un cuadrado negro con el disco dentro: se recorta para que quede solo el disco.
        Box(Modifier.size(184.dp).clip(CircleShape)) {
            Image(naviampAppIconPainter(), contentDescription = null, modifier = Modifier.fillMaxSize().scale(1.15f))
        }
        CircularProgressIndicator(Modifier.offset(y = 144.dp).size(30.dp), color = ForkUi.accent, strokeWidth = 3.dp, strokeCap = StrokeCap.Round)
    }
}
