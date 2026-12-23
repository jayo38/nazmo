package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.naviamp.domain.ForkDislike

/** «Similares» si esta canción la ha puesto la cola inteligente. */
@Composable
internal fun forkSimilarLabel(trackId: String): String? {
    val ids by app.naviamp.domain.ForkSimilar.ids.collectAsState()
    return "Similares".takeIf { trackId in ids }
}

/** Opción «Seguir con parecidas» del ⋮: activa la cola inteligente a partir de esta canción. */
internal fun forkSimilarItem(trackId: String) = NaviampRowMenuItem(
    label = "Seguir con parecidas",
    icon = NaviampIcons.Queue,
    onClick = { app.naviamp.domain.ForkSimilar.play(trackId) },
)

/** Opción «No me gusta» del ⋮ de una canción. */
@Composable
internal fun forkDislikeItem(trackId: String): NaviampRowMenuItem {
    val changes by ForkDislike.changes.collectAsState()
    val disliked = changes[trackId] ?: ForkDislike.isDisliked(trackId)
    return NaviampRowMenuItem(
        label = if (disliked) "Quitar «No me gusta»" else "No me gusta",
        icon = if (disliked) NaviampIcons.Check else NaviampIcons.Close,
        onClick = { ForkDislike.toggle(trackId) },
    )
}
