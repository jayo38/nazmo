package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/** «Similares» si esta canción la ha puesto la cola inteligente. */
@Composable
internal fun forkSimilarLabel(trackId: String): String? {
    val ids by app.naviamp.domain.ForkSimilar.ids.collectAsState()
    return "Similares".takeIf { trackId in ids }
}
