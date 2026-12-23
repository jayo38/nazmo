package app.naviamp.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.naviamp.domain.ForkDislike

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
