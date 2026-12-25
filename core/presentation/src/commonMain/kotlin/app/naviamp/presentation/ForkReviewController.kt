package app.naviamp.presentation

import app.naviamp.domain.Track
import app.naviamp.domain.provider.ForkAdmin
import app.naviamp.domain.provider.ForkReviewException
import app.naviamp.domain.provider.ForkReviewService
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.ProviderDiscoverySample
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.settings.ForkPrefs
import app.naviamp.domain.settings.ForkReviewAddress
import app.naviamp.ui.ForkReviewUi
import kotlinx.coroutines.CancellationException

/** «Para revisar»: pide la lista a la API y manda Guardar o Rebuscar. */
class ForkReviewController(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val playSample: suspend (Track) -> Unit,
    private val stopSample: () -> Unit,
) : NaviampCoreCommandController {
    private fun review(): ForkReviewUi = stateStore.state.value.shell.home.forkReview

    private fun update(transform: (ForkReviewUi) -> ForkReviewUi) = stateStore.updateShell { shell ->
        shell.copy(home = shell.home.copy(forkReview = transform(shell.home.forkReview)))
    }

    override fun dispatch(command: NaviampCoreCommand): NaviampCoreImmediateCommandResult {
        val review = command as? NaviampCoreCommand.ForkReview ?: return NaviampCoreImmediateCommandResult.Unhandled
        return when (review) {
            NaviampCoreCommand.ForkReview.Refresh,
            is NaviampCoreCommand.ForkReview.Listen,
            is NaviampCoreCommand.ForkReview.SetUrl,
            -> NaviampCoreImmediateCommandResult.Deferred
            is NaviampCoreCommand.ForkReview.Keep -> claim(review.id)
            is NaviampCoreCommand.ForkReview.SearchAgain -> claim(review.id)
            is NaviampCoreCommand.ForkReview.SetAutomatic ->
                if (review().autoBusy) NaviampCoreImmediateCommandResult.Handled()
                else {
                    update { it.copy(autoBusy = true, error = null) }
                    NaviampCoreImmediateCommandResult.Deferred
                }
        }
    }

    private fun claim(id: String): NaviampCoreImmediateCommandResult {
        if (id in review().busy) return NaviampCoreImmediateCommandResult.Handled()
        stopSample()
        update { it.copy(busy = it.busy + id, error = null) }
        return NaviampCoreImmediateCommandResult.Deferred
    }

    override suspend fun execute(command: NaviampCoreCommand): NaviampCoreCommandResult? {
        when (command) {
            NaviampCoreCommand.ForkReview.Refresh -> load()
            is NaviampCoreCommand.ForkReview.Listen -> playSample(
                ProviderDiscoverySample(ForkReviewService.PreviewPrefix + command.navidromeId, command.title, null, null)
                    .playbackTrack(command.artistName),
            )
            is NaviampCoreCommand.ForkReview.Keep -> act(command.id) { service, url -> service.keep(url, command.id) }
            is NaviampCoreCommand.ForkReview.SearchAgain -> act(command.id) { service, url -> service.searchAgain(url, command.id) }
            is NaviampCoreCommand.ForkReview.SetAutomatic -> setAutomatic(command.active)
            is NaviampCoreCommand.ForkReview.SetUrl -> {
                ForkPrefs.write(ForkReviewService.UrlKey, command.url.trim())
                load()
            }
            else -> return null
        }
        return NaviampCoreCommandResult.Completed
    }

    private fun manualUrl(): String = ForkPrefs.read(ForkReviewService.UrlKey)?.trim().orEmpty()
        .ifEmpty { app.naviamp.domain.settings.ForkWebDefaults.reviewUrl }

    /** La puesta a mano en este aparato manda; si no, la que apuntó Nazmo Web. */
    private suspend fun resolveUrl(provider: MediaProvider): String = manualUrl().ifEmpty {
        try {
            ForkReviewAddress.fromCloud(provider.forkOwnPlaylistComment(ForkCloud.PlaylistName)).orEmpty()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            ""
        }
    }

    private fun url(): String = review().url

    private suspend fun load(keepError: String? = null) {
        val provider: MediaProvider = providerSource.current() ?: return
        val admin = provider.forkCheckAdmin()
        if (!providerSource.isCurrent(provider)) return
        ForkAdmin.isAdmin.value = admin
        val service = provider.forkReview
        val url = if (admin) resolveUrl(provider) else ""
        if (!providerSource.isCurrent(provider)) return
        if (!admin || (service == null && url.isEmpty())) {
            update { ForkReviewUi(open = it.open) }
            return
        }
        // Al administrador se le enseña siempre: si algo falta o está mal, se dice y se puede corregir.
        fun explain(message: String) = update { ForkReviewUi(open = it.open, visible = true, url = url, error = message) }
        if (service == null) return explain("«Para revisar» necesita una conexión de tipo Navidrome")
        if (url.isEmpty()) return explain("Entra una vez en Nazmo Web como administrador")
        if (!ForkReviewAddress.isSafe(url)) return explain("La dirección tiene que ser https o de la red de casa")
        update { it.copy(loading = true) }
        try {
            val list = service.list(url)
            app.naviamp.domain.settings.ForkWebDefaults.reviewWorks = true
            // El interruptor es aparte: si falla, la lista se enseña igual.
            var autoError: String? = null
            val auto = try {
                service.automatic(url)
            } catch (error: ForkReviewException) {
                if (error.status != 403 && error.status != 404) autoError = error.message
                null
            }
            if (!providerSource.isCurrent(provider)) return
            val covers = list.songs.mapNotNull { song ->
                song.navidromeId?.let { id -> song.id to provider.coverArtUrl(id) }
            }.toMap()
            update {
                it.copy(visible = true, url = url, loading = false, pending = list.pending, songs = list.songs, covers = covers,
                    auto = auto, error = keepError ?: autoError)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ForkReviewException) {
            if (!providerSource.isCurrent(provider)) return
            // Sin permiso: no se enseña nada.
            when (error.status) {
                403 -> update { ForkReviewUi(open = it.open) }
                404 -> explain("En esa dirección no hay ningún revisor")
                else -> update { it.copy(visible = true, url = url, loading = false, error = error.message) }
            }
        }
    }

    private suspend fun setAutomatic(active: Boolean) {
        val provider = providerSource.current()
        val service = provider?.forkReview
        var failure: String? = null
        try {
            if (service != null) {
                val result = service.setAutomatic(url(), active)
                update { it.copy(auto = result) }
            }
        } catch (error: ForkReviewException) {
            failure = error.message
        } finally {
            update { it.copy(autoBusy = false) }
        }
        if (provider != null && providerSource.isCurrent(provider)) load(keepError = failure)
    }

    private suspend fun act(id: String, action: suspend (ForkReviewService, String) -> Unit) {
        val provider = providerSource.current()
        val service = provider?.forkReview
        var failure: String? = null
        try {
            if (service != null) action(service, url())
        } catch (error: ForkReviewException) {
            failure = error.message
        } finally {
            update { it.copy(busy = it.busy - id) }
        }
        if (provider != null && providerSource.isCurrent(provider)) load(keepError = failure)
    }
}
