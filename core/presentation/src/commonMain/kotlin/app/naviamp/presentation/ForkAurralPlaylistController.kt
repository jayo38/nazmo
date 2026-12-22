package app.naviamp.presentation

import app.naviamp.domain.Track
import app.naviamp.domain.provider.ForkAurralPlaylist
import app.naviamp.domain.provider.ForkAurralPlaylistDetail
import app.naviamp.domain.provider.ForkAurralPlaylistTrack
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.ProviderDiscoveryOperationStatus
import app.naviamp.domain.provider.ProviderDiscoverySample
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.ui.ForkAurralPlaylistPageUi
import app.naviamp.ui.ForkAurralRequestVisualState
import app.naviamp.ui.ForkAurralSaveState
import app.naviamp.ui.ForkSearchTrackEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** Página de una playlist de Aurral: qué canciones ya tienes, escucharla, pedir las que faltan o añadirla entera. */
class ForkAurralPlaylistController(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val bridge: ForkCatalogDiscoveryBridge,
    private val playTracks: (List<Track>, Int, Boolean) -> Unit,
    private val playSample: suspend (Track) -> Unit,
    private val stopSample: () -> Unit,
) : NaviampCoreCommandController {
    private var generation = 0L
    private var library = emptyMap<String, Track>()

    private fun page(): ForkAurralPlaylistPageUi? = stateStore.state.value.shell.home.aurralPlaylist

    private fun update(transform: (ForkAurralPlaylistPageUi) -> ForkAurralPlaylistPageUi) = stateStore.updateShell { shell ->
        shell.copy(home = shell.home.copy(aurralPlaylist = shell.home.aurralPlaylist?.let(transform)))
    }

    override fun dispatch(command: NaviampCoreCommand): NaviampCoreImmediateCommandResult {
        val fork = command as? NaviampCoreCommand.ForkPlaylist ?: return NaviampCoreImmediateCommandResult.Unhandled
        return when (fork) {
            is NaviampCoreCommand.ForkPlaylist.Open -> {
                generation++
                library = emptyMap()
                stateStore.updateShell { it.copy(home = it.home.copy(aurralPlaylist = ForkAurralPlaylistPageUi(fork.playlist))) }
                NaviampCoreImmediateCommandResult.Deferred
            }
            NaviampCoreCommand.ForkPlaylist.Close -> {
                generation++
                library = emptyMap()
                stopSample()
                stateStore.updateShell { it.copy(home = it.home.copy(aurralPlaylist = null)) }
                NaviampCoreImmediateCommandResult.Handled()
            }
            is NaviampCoreCommand.ForkPlaylist.Play -> {
                val tracks = page()?.tracks.orEmpty().mapNotNull { row -> library[row.key]?.let { row.key to it } }
                if (tracks.isNotEmpty()) {
                    val index = tracks.indexOfFirst { it.first == fork.trackKey }.coerceAtLeast(0)
                    playTracks(tracks.map { it.second }, index, fork.shuffle)
                }
                NaviampCoreImmediateCommandResult.Handled()
            }
            is NaviampCoreCommand.ForkPlaylist.RequestTrack -> {
                val state = page()?.requestStates?.get(fork.trackKey) ?: ForkAurralRequestVisualState.Idle
                if (page()?.canRequest != true || !state.canRequestAgain) NaviampCoreImmediateCommandResult.Handled()
                else {
                    setRequestState(fork.trackKey, ForkAurralRequestVisualState.Requesting)
                    NaviampCoreImmediateCommandResult.Deferred
                }
            }
            NaviampCoreCommand.ForkPlaylist.Save -> {
                val current = page()
                if (current == null || !current.canSave || current.saveState in setOf(ForkAurralSaveState.Saving, ForkAurralSaveState.Saved))
                    NaviampCoreImmediateCommandResult.Handled()
                else {
                    update { it.copy(saveState = ForkAurralSaveState.Saving) }
                    NaviampCoreImmediateCommandResult.Deferred
                }
            }
            is NaviampCoreCommand.ForkPlaylist.RequestAction -> {
                val home = stateStore.state.value.shell.home
                if (fork.jobIds.isEmpty() || fork.rowId in home.forkRequestBusy) NaviampCoreImmediateCommandResult.Handled()
                else {
                    stopSample()
                    stateStore.updateShell { it.copy(home = it.home.copy(forkRequestNotice = null,
                        forkRequestBusy = it.home.forkRequestBusy + fork.rowId)) }
                    NaviampCoreImmediateCommandResult.Deferred
                }
            }
            is NaviampCoreCommand.ForkPlaylist.Preview,
            is NaviampCoreCommand.ForkPlaylist.PreviewSample,
            is NaviampCoreCommand.ForkPlaylist.PlayRequested,
            -> NaviampCoreImmediateCommandResult.Deferred
        }
    }

    override suspend fun execute(command: NaviampCoreCommand): NaviampCoreCommandResult? {
        when (command) {
            is NaviampCoreCommand.ForkPlaylist.Open -> load(command.playlist)
            is NaviampCoreCommand.ForkPlaylist.RequestTrack -> request(command.trackKey)
            NaviampCoreCommand.ForkPlaylist.Save -> save()
            is NaviampCoreCommand.ForkPlaylist.Preview -> page()?.tracks?.firstOrNull { it.key == command.trackKey }?.let { track ->
                track.previewId?.let {
                    playSample(ProviderDiscoverySample(it, track.title, track.albumTitle, track.imageUrl).playbackTrack(track.artistName))
                }
            }
            is NaviampCoreCommand.ForkPlaylist.PreviewSample ->
                playSample(ProviderDiscoverySample(command.previewId, command.title, null, command.imageUrl).playbackTrack(command.artistName))
            is NaviampCoreCommand.ForkPlaylist.RequestAction -> requestAction(command)
            is NaviampCoreCommand.ForkPlaylist.PlayRequested -> playRequested(command.title, command.artistName)
            else -> return null
        }
        return NaviampCoreCommandResult.Completed
    }

    private suspend fun load(playlist: ForkAurralPlaylist) {
        val active = generation
        val provider = providerSource.current()
        val discovery = provider?.discovery
        val detail = if (discovery == null) ForkAurralPlaylistDetail(ProviderDiscoveryStatus.Unavailable) else try {
            discovery.forkPlaylistDetail(playlist)
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            ForkAurralPlaylistDetail(ProviderDiscoveryStatus.Unavailable)
        }
        if (active != generation) return
        // Aurral ha dejado de responder: la sección de Inicio se quita hasta la próxima recarga.
        if (detail.status == ProviderDiscoveryStatus.Unavailable && discovery != null) {
            val alive = try { discovery.forkPlaylistsForYou().status == ProviderDiscoveryStatus.Ready } catch (error: Throwable) {
                if (error is CancellationException) throw error
                false
            }
            if (active != generation) return
            if (!alive) stateStore.updateShell { shell -> shell.copy(home = shell.home.copy(
                providerDiscovery = shell.home.providerDiscovery?.copy(forYouPlaylists = emptyList()))) }
        }
        update {
            ForkUnifiedSearch.applyAcquisitions(it.copy(
                playlist = detail.playlist ?: playlist,
                loading = false,
                status = detail.status,
                tracks = detail.tracks,
                matching = detail.tracks.isNotEmpty(),
                canSave = detail.canSave,
                canRequest = detail.canRequest,
                saveState = if (detail.savedPlaylistId != null) ForkAurralSaveState.Saved else it.saveState,
            ), bridge.currentAcquisitions())
        }
        if (provider == null) return
        // De pocas en pocas para no cargar el servidor; las filas se van activando según aparecen.
        detail.tracks.chunked(5).forEach { batch ->
            val found = coroutineScope {
                batch.map { track -> async { find(provider, track.title, track.artistName)?.let { track.key to it } } }.awaitAll()
            }.filterNotNull()
            if (active != generation || !providerSource.isCurrent(provider)) return
            library = library + found
            update { it.copy(availableKeys = library.keys) }
        }
        update { it.copy(matching = false) }
    }

    /** Busca en tu biblioteca la misma canción (título y artista), sin fiarse solo del título. */
    private suspend fun find(provider: MediaProvider, title: String, artistName: String): Track? {
        val clean = title.replace(Parentheses, " ").substringBefore(" - ").trim().ifBlank { title }
        return listOf("$clean ${mainArtist(artistName)}", clean).firstNotNullOfOrNull { query ->
            val results = try { provider.search(query, SearchLimit).tracks } catch (error: Throwable) {
                if (error is CancellationException) throw error
                emptyList()
            }
            results.firstOrNull { matches(it, title, artistName) }
        }
    }

    private suspend fun request(key: String) {
        val active = generation
        val track = page()?.tracks?.firstOrNull { it.key == key } ?: return
        val status = try { bridge.requestSearchTrack(track.toSearchEntry()).status } catch (error: Throwable) {
            if (error is CancellationException) throw error
            ProviderDiscoveryOperationStatus.Unavailable
        }
        if (active == generation) setRequestState(key, ForkUnifiedSearch.visualStateFor(status))
    }

    private suspend fun save() {
        val active = generation
        val playlist = page()?.playlist ?: return
        val status = try {
            providerSource.current()?.discovery?.forkSavePlaylist(playlist) ?: ProviderDiscoveryOperationStatus.Unavailable
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            ProviderDiscoveryOperationStatus.Unavailable
        }
        if (active == generation) update { it.copy(saveState = when (status) {
            ProviderDiscoveryOperationStatus.Saved -> ForkAurralSaveState.Saved
            ProviderDiscoveryOperationStatus.Forbidden -> ForkAurralSaveState.Forbidden
            else -> ForkAurralSaveState.Failed
        }) }
    }

    private suspend fun requestAction(command: NaviampCoreCommand.ForkPlaylist.RequestAction) {
        val provider = providerSource.current()
        try {
            val status = try {
                provider?.discovery?.forkRequestAction(command.jobIds, command.action) ?: ProviderDiscoveryOperationStatus.Unavailable
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                ProviderDiscoveryOperationStatus.Unavailable
            }
            if (provider == null || !providerSource.isCurrent(provider)) return
            stateStore.updateShell { it.copy(home = it.home.copy(forkRequestNotice = when (status) {
                ProviderDiscoveryOperationStatus.Queued -> null
                ProviderDiscoveryOperationStatus.Forbidden -> "Tu usuario de Aurral no tiene permiso para esto"
                else -> "Aurral no ha podido hacerlo. Prueba en su web"
            })) }
            bridge.forkRefreshRequests()
        } finally {
            stateStore.updateShell { it.copy(home = it.home.copy(forkRequestBusy = it.home.forkRequestBusy - command.rowId)) }
        }
        // El servidor tarda en moverla de estado: mirar un par de veces más mientras sigues en la pantalla.
        repeat(3) {
            delay(RequestRecheckMillis)
            if (stateStore.state.value.shell.home.providerDiscovery?.requestsOpen != true || !providerSource.isCurrent(provider)) return
            bridge.forkRefreshRequests()
        }
    }

    private suspend fun playRequested(title: String, artistName: String) {
        val provider = providerSource.current() ?: return
        val track = find(provider, title, artistName)
        if (!providerSource.isCurrent(provider)) return
        if (track != null) playTracks(listOf(track), 0, false)
        stateStore.updateShell { it.copy(home = it.home.copy(forkRequestNotice =
            if (track == null) "\"$title\" aún no aparece en tu biblioteca" else null)) }
    }

    private fun setRequestState(key: String, state: ForkAurralRequestVisualState) =
        update { it.copy(requestStates = it.requestStates + (key to state)) }

    internal companion object {
        private const val SearchLimit = 10
        private const val RequestRecheckMillis = 8_000L
        private val Parentheses = Regex("""\s*[\(\[].*?[\)\]]""")
        private val ArtistSeparators = Regex("""\s*(?:,|;|&|/| feat\.? | ft\.? | con | x )\s*""", RegexOption.IGNORE_CASE)

        private fun mainArtist(name: String): String = name.split(ArtistSeparators, 2).first().ifBlank { name }.trim()

        private fun titleKey(title: String): String =
            ForkUnifiedSearch.normalizeForDedupe(title.substringBefore(" - ")).ifEmpty { title.trim().lowercase() }

        internal fun sameTitle(first: String, second: String): Boolean = titleKey(first) == titleKey(second)

        internal fun matches(track: Track, title: String, artistName: String): Boolean =
            matches(track.title, track.artistName, title, artistName)

        internal fun matches(ownTitle: String, ownArtist: String, title: String, artistName: String): Boolean {
            if (!sameTitle(ownTitle, title)) return false
            val mine = ForkUnifiedSearch.normalizeForScore(ownArtist).ifEmpty { ownArtist.trim().lowercase() }
            val theirs = ForkUnifiedSearch.normalizeForScore(mainArtist(artistName)).ifEmpty { artistName.trim().lowercase() }
            return " $mine ".contains(" $theirs ") || " $theirs ".contains(" $mine ")
        }

        internal fun ForkAurralPlaylistTrack.toSearchEntry() = ForkSearchTrackEntry.Remote(
            key = key,
            recordingMbid = trackMbid ?: "aurral-playlist:${ForkUnifiedSearch.trackDedupeKey(title, artistName)}",
            title = title,
            artistName = artistName,
            artistMbid = artistMbid,
            albumTitle = albumTitle,
            releaseGroupMbid = albumMbid,
            durationMillis = durationMillis,
            coverArtUrl = imageUrl,
            canRequest = true,
        )
    }
}
