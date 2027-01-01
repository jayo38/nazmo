package app.naviamp.presentation

import app.naviamp.domain.Track
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.settings.ForkRadioSessions
import app.naviamp.domain.sonicautoplay.ForkRadioGrowth
import app.naviamp.domain.sonicautoplay.ForkTaste
import kotlinx.coroutines.CancellationException

/**
 * Nazmo 80+: una radio guardada varía cada vez que se lanza entera (app, Android Auto o Connect);
 * si ya es la que está sonando desde hace menos de 3 h, no se toca.
 */
internal object ForkSavedRadio {
    private const val RecentWindowMillis = 3L * 60 * 60 * 1000

    suspend fun renew(
        provider: MediaProvider,
        playlistId: String,
        saved: List<Track>,
        preferSonic: Boolean,
    ): List<Track>? {
        if (!ForkTaste.enabled || playlistId !in ForkCloud.radios || saved.isEmpty()) return null
        val recent = naviampNowEpochMillis() - (ForkCloud.lastUsed[playlistId] ?: 0L) < RecentWindowMillis
        if (recent && ForkRadioSessions.activePlaylistId == playlistId) return null
        return try {
            ForkRadioGrowth.renewed(provider, saved, preferSonic)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun persist(
        provider: MediaProvider,
        playlistId: String,
        saved: List<Track>,
        renewed: List<Track>?,
        touch: Boolean = true,
    ) {
        if (touch) ForkCloudSync.touch(provider, playlistId)
        if (renewed != null) {
            runCatching { ForkRadioGrowth.saveRenewed(provider, playlistId, saved, renewed) }
                .onFailure { if (it is CancellationException) throw it }
        }
    }
}
