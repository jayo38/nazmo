package app.naviamp.presentation

import app.naviamp.domain.Track
import app.naviamp.domain.provider.ForkAdmin
import app.naviamp.domain.provider.ForkReviewException
import app.naviamp.domain.provider.ForkReviewService
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.ProviderDiscoverySample
import app.naviamp.domain.settings.ForkPrefs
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
            else -> return null
        }
        return NaviampCoreCommandResult.Completed
    }

    private fun url(): String = ForkPrefs.read(ForkReviewService.UrlKey)?.trim().orEmpty()

    private suspend fun load(keepError: String? = null) {
        val provider: MediaProvider = providerSource.current() ?: return
        val admin = provider.forkCheckAdmin()
        if (!providerSource.isCurrent(provider)) return
        ForkAdmin.isAdmin.value = admin
        val service = provider.forkReview
        val url = url()
        if (service == null || url.isEmpty() || !admin) {
            update { ForkReviewUi(open = it.open) }
            return
        }
        update { it.copy(loading = true) }
        try {
            val list = service.list(url)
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
                it.copy(visible = true, loading = false, pending = list.pending, songs = list.songs, covers = covers,
                    auto = auto, error = keepError ?: autoError)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: ForkReviewException) {
            if (!providerSource.isCurrent(provider)) return
            // Sin permiso o sin revisor en esa dirección: no se enseña nada.
            if (error.status == 403 || error.status == 404) update { ForkReviewUi(open = it.open) }
            else update { it.copy(visible = true, loading = false, error = error.message) }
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
