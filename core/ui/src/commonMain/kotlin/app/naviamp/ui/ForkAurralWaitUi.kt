package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.naviamp.domain.provider.ForkAurralBlock
import app.naviamp.domain.source.AurralCompanion
import kotlinx.coroutines.delay

/** Segundos que faltan para poder volver a entrar en Aurral; 0 si no hay bloqueo o no se usa Aurral. */
@Composable
internal fun forkAurralSecondsLeft(companion: AurralCompanion?): Long {
    val block by ForkAurralBlock.current.collectAsState()
    var left by remember(block) { mutableLongStateOf(block?.secondsLeft ?: 0L) }
    LaunchedEffect(block) {
        val active = block ?: return@LaunchedEffect
        while (left > 0) {
            delay(500)
            left = active.secondsLeft
        }
    }
    return if (companion?.enabled == true && companion.baseUrl == block?.url) left else 0L
}

internal fun forkCountdown(seconds: Long): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
