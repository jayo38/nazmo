package app.naviamp.presentation

import app.naviamp.domain.Artist
import app.naviamp.domain.home.FavoriteArtistsStatus
import app.naviamp.domain.home.withAlbumFavorites
import app.naviamp.domain.home.withFavoritesFrom

import app.naviamp.domain.home.sortedFavoriteArtists

import app.naviamp.domain.InternetRadioStation
import app.naviamp.domain.Track
import app.naviamp.domain.cache.ProviderResponseService
import app.naviamp.domain.cache.LocalLibraryIndexRepository
import app.naviamp.domain.home.HomeAlbumYear
import app.naviamp.domain.home.HomeContentLoadRequest
import app.naviamp.domain.home.HomeDate
import app.naviamp.domain.home.HomeLibraryRepository
import app.naviamp.ui.NaviampStatusMessage
import app.naviamp.domain.home.loadHomeContent
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.radio.sessionSubtitle
import app.naviamp.ui.sessionSubtitleLabel
import app.naviamp.domain.settings.RecentRadioStream
import app.naviamp.domain.settings.InterfaceSettings
import app.naviamp.domain.settings.homeSectionPresentation
import app.naviamp.domain.settings.effectiveSonicSimilarityEnabled
import app.naviamp.domain.settings.resolvedHomeSectionOrder
import app.naviamp.domain.sonichome.SonicHomeDiscoveryService
import app.naviamp.domain.sonichome.SonicHomeDiscoveryRows
import app.naviamp.ui.SharedRoute
import app.naviamp.ui.SharedMediaItemUi
import app.naviamp.ui.toSharedHomeUi
import app.naviamp.ui.SharedHomeCollectionPageUi
import app.naviamp.ui.withRecentRadioStreams
import app.naviamp.domain.provider.*
import app.naviamp.domain.provider.ProviderDiscoveryFeed
import app.naviamp.domain.provider.ProviderDiscoveryStatus
import app.naviamp.ui.SharedProviderDiscoveryUi
import app.naviamp.ui.SharedProviderDiscoveryArtistUi
import app.naviamp.domain.provider.ProviderDiscoveryArtist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.naviamp.ui.withRecentlyPlayedTracks

fun interface NaviampCoreHomeDateSource {
    fun current(): HomeDate
}

data class NaviampCoreHomeSupplement(
    val sourceId: String? = null,
    val recentRadioStreams: List<RecentRadioStream> = emptyList(),
    val recentInternetRadioStations: List<InternetRadioStation> = emptyList(),
    val playlistTracksById: Map<String, List<Track>> = emptyMap(),
    val keepDownloadedPlaylistIds: Set<String> = emptySet(),
    val sonicDiscoveryRows: SonicHomeDiscoveryRows = SonicHomeDiscoveryRows(),
)

fun interface NaviampCoreHomeSupplementSource {
    fun current(): NaviampCoreHomeSupplement
}

fun interface NaviampCoreSonicHomeDiscoverySource {
    suspend fun load(provider: MediaProvider, sourceId: String): SonicHomeDiscoveryRows
}

/** Builds Sonic Home discovery from portable provider and library-index contracts. */
fun naviampCoreSonicHomeDiscoverySource(
    libraryIndex: LocalLibraryIndexRepository,
): NaviampCoreSonicHomeDiscoverySource = NaviampCoreSonicHomeDiscoverySource { provider, sourceId ->
    runCatching {
        SonicHomeDiscoveryService(provider).loadRows(
            libraryTracks = libraryIndex.librarySnapshot(
                sourceId = sourceId,
                limit = SonicHomeDiscoveryLibrarySampleLimit,
            ).tracks,
            recentTracks = libraryIndex.recentlyPlayedLibraryTracks(
                sourceId = sourceId,
                limit = SonicHomeDiscoveryRecentTrackLimit,
            ),
            starredTracks = runCatching {
                provider.favoriteTracks(limit = SonicHomeDiscoveryFavoriteTrackLimit)
            }.getOrDefault(emptyList()),
        )
    }.getOrDefault(SonicHomeDiscoveryRows())
}

/** Adapts the portable library index to Home without host-owned repository mapping. */
fun localLibraryHomeRepository(
    libraryIndex: LocalLibraryIndexRepository,
): HomeLibraryRepository = object : HomeLibraryRepository {
    override fun albumYears(sourceId: String): List<HomeAlbumYear> =
        libraryIndex.libraryAlbumYears(sourceId).map { year ->
            HomeAlbumYear(year = year.year, albumCount = year.albumCount)
        }

    override fun recentlyPlayedTracks(sourceId: String, limit: Long): List<Track> =
        libraryIndex.recentlyPlayedLibraryTracks(sourceId, limit)

    override fun recordPlayedTrack(sourceId: String, track: Track, playedAtEpochMillis: Long) =
        libraryIndex.recordLibraryTrackPlayed(sourceId, track, playedAtEpochMillis)

    override fun reconcileFavoriteArtists(
        sourceId: String,
        artists: List<app.naviamp.domain.Artist>,
        observedAtIso8601: String,
        complete: Boolean,
    ) = libraryIndex.reconcileFavoriteArtists(sourceId, artists, observedAtIso8601, complete)

    override fun locallyKnownFavoriteArtists(sourceId: String, limit: Long) =
        libraryIndex.locallyKnownFavoriteArtists(sourceId, limit)

    override fun favoriteArtistRadioLastPlayed(sourceId: String) =
        libraryIndex.favoriteArtistRadioLastPlayed(sourceId)

    override fun setArtistFavoriteActivity(
        sourceId: String,
        artist: app.naviamp.domain.Artist,
        favorite: Boolean,
        changedAtIso8601: String,
    ) = libraryIndex.setArtistFavoriteActivity(sourceId, artist, favorite, changedAtIso8601)

    override fun recordArtistRadioPlayed(
        sourceId: String,
        artist: app.naviamp.domain.Artist,
        playedAtIso8601: String,
    ) = libraryIndex.recordArtistRadioPlayed(sourceId, artist, playedAtIso8601)

    override fun recordTrackArtistRadioPlayedIfFavorite(
        sourceId: String,
        artistId: app.naviamp.domain.ArtistId,
        artistName: String,
        playedAtIso8601: String,
    ) = libraryIndex.recordTrackArtistRadioPlayedIfFavorite(sourceId, artistId, artistName, playedAtIso8601)
}

/** Owns Home loading, stale refresh rejection, mapping, status, and builder navigation. */
class NaviampCoreHomeController(
    private val stateStore: NaviampCoreStateStore,
    private val providerSource: NaviampCoreMediaProviderSource,
    private val navigationController: NaviampCoreNavigationController,
    private val dateSource: NaviampCoreHomeDateSource,
    private val supplementSource: NaviampCoreHomeSupplementSource =
        NaviampCoreHomeSupplementSource { NaviampCoreHomeSupplement() },
    private val providerResponseService: ProviderResponseService? = null,
    private val libraryRepository: HomeLibraryRepository? = null,
    private val sonicDiscoverySource: NaviampCoreSonicHomeDiscoverySource? = null,
    private val artistLimit: Int = 50,
    private val mediaRegistry: NaviampCoreMediaRegistry = NaviampCoreMediaRegistry(),
    private val observedAtIso8601: () -> String = { "" },
    private val externalUri: NaviampCoreExternalUriPort = NaviampCoreExternalUriPort {},
    private val playDiscoverySample: suspend (Track) -> Unit = {},
    private val stopDiscoverySample: () -> Unit = {},
    private val openLibraryArtist: suspend (app.naviamp.domain.Artist) -> Unit = {},
    private val openLibraryAlbum: suspend (app.naviamp.domain.Album) -> Unit = {},
    acquisitionRepository: app.naviamp.domain.provider.DiscoveryAcquisitionRepository = app.naviamp.domain.provider.MemoryDiscoveryAcquisitionRepository(),
    nowMillis: () -> Long = { 0L },
) : NaviampCoreCommandController {
    private val recentHistoryMutex = Mutex()
    private var recentHistoryRevision = 0L

    /** A real local play refreshes Home and external browsing without a provider/catalog reload. */
    suspend fun recordPlayedTrack(sourceId: String, track: Track, playedAtEpochMillis: Long) =
        recordPlayedTracks(sourceId, listOf(track to playedAtEpochMillis))

    private var forkHistorySeen: Pair<String, Long>? = null

    /** Fork: mete en «Reproducido recientemente» lo escuchado con esta cuenta en otros aparatos. */
    internal suspend fun forkMergeServerHistory() {
        val provider = providerSource.current() ?: return
        val sourceId = stateStore.state.value.shell.connectionSettings.currentSourceId ?: return
        val seen = forkHistorySeen?.takeIf { it.first == sourceId }?.second ?: 0L
        val played = provider.forkLastPlayed(12).mapNotNull { track ->
            val at = runCatching { kotlin.time.Instant.parse(track.lastPlayedAtIso8601.orEmpty()).toEpochMilliseconds() }.getOrNull()
            at?.takeIf { it > seen }?.let { track to it }
        }
        if (played.isEmpty() || !providerSource.isCurrent(provider)) return
        recordPlayedTracks(sourceId, played)
        forkHistorySeen = sourceId to played.maxOf { it.second }
    }

    private suspend fun recordPlayedTracks(sourceId: String, played: List<Pair<Track, Long>>): Unit = recentHistoryMutex.withLock {
        val repository = libraryRepository ?: return@withLock
        val provider = providerSource.current() ?: return@withLock
        if (stateStore.state.value.shell.connectionSettings.currentSourceId != sourceId) return@withLock
        val tracks = try {
            withContext(Dispatchers.Default) {
                played.forEach { (track, at) -> repository.recordPlayedTrack(sourceId, track, at) }
                repository.recentlyPlayedTracks(sourceId, 12)
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return@withLock }
        if (!providerSource.isCurrent(provider) ||
            stateStore.state.value.shell.connectionSettings.currentSourceId != sourceId) return@withLock
        recentHistoryRevision++
        mediaRegistry.updateHome(mediaRegistry.home.copy(recentlyPlayedTracks = tracks), mediaRegistry.sonicRows)
        stateStore.updateShell { shell ->
            val content = shell.home.content.withRecentlyPlayedTracks(tracks,
                coverArtUrl = { id -> id?.let(provider::coverArtUrl) },
                interfaceSettings = shell.general.interfaceSettings)
            val page = shell.home.collectionPage?.let { page ->
                if (page.section.id != app.naviamp.domain.settings.HomeSectionIds.RecentlyPlayed) page else
                    content.collectionSections.firstOrNull { it.id == page.section.id }?.let { page.copy(section = it) }
            }
            shell.copy(home = shell.home.copy(content = content, collectionPage = page))
        }
    }

    private var refreshGeneration = 0L
    private var discoveryFeedGeneration = 0L
    private val discoveryController = NaviampCoreDiscoveryController(
        stateStore, providerSource, { supplementSource.current().sourceId }, externalUri,
        playDiscoverySample, stopDiscoverySample, openLibraryArtist,
        refreshFeed = { provider -> refreshProviderDiscovery(provider, refreshGeneration) },
        showPage = navigationController::openDiscoveryPage,
        restoreRoute = navigationController::returnFromDiscoveryPage,
        openLibraryAlbum = openLibraryAlbum,
        acquisitionRepository = acquisitionRepository,
        nowMillis = nowMillis,
    )

    val discoveryBridge: ForkCatalogDiscoveryBridge get() = discoveryController

    suspend fun maintainDiscoveryAcquisitions() = discoveryController.maintainAcquisitions()

    override fun dispatch(command: NaviampCoreCommand): NaviampCoreImmediateCommandResult {
        val discoveryResult = discoveryController.dispatch(command)
        if (discoveryResult != NaviampCoreImmediateCommandResult.Unhandled) return discoveryResult
        val home = command as? NaviampCoreCommand.Home
            ?: return NaviampCoreImmediateCommandResult.Unhandled
        return when (home) {
            NaviampCoreCommand.Home.Refresh -> NaviampCoreImmediateCommandResult.Deferred
            is NaviampCoreCommand.Home.SelectMixBuilder -> {
                selectMixBuilder(home.item.id)
                NaviampCoreImmediateCommandResult.Handled()
            }
            is NaviampCoreCommand.Home.OpenCollection -> {
                openCollection(home.sectionId)
                NaviampCoreImmediateCommandResult.Handled()
            }
            NaviampCoreCommand.Home.CloseCollection -> {
                closeCollection()
                NaviampCoreImmediateCommandResult.Handled()
            }
            is NaviampCoreCommand.Home.SelectRecentRadio,
            is NaviampCoreCommand.Home.SelectInternetRadio,
            is NaviampCoreCommand.Home.SelectStation,
            is NaviampCoreCommand.Home.SonicTrackAction,
            is NaviampCoreCommand.Home.RecentTrackAction,
            -> NaviampCoreImmediateCommandResult.Unhandled
            else -> NaviampCoreImmediateCommandResult.Unhandled
        }
    }

    override suspend fun execute(command: NaviampCoreCommand): NaviampCoreCommandResult? {
        discoveryController.execute(command)?.let { return it }
        when (command) {
            NaviampCoreCommand.Home.Refresh -> refresh(forceRefreshRecentlyAdded = true)
            else -> return null
        }
        return NaviampCoreCommandResult.Completed
    }

    private suspend fun refresh(forceRefreshRecentlyAdded: Boolean = false) = coroutineScope {
        val generation = ++refreshGeneration
        val historyRevision = recentHistoryRevision
        val albumFavoriteRevision = mediaRegistry.albumFavoriteRevision
        val provider = providerSource.current()
        if (provider == null) {
            stateStore.updateShell { it.copy(home = it.home.copy(providerDiscovery = null)) }
            publish(refreshing = false)
            return@coroutineScope
        }
        val supplement = supplementSource.current()
        publish(refreshing = true)
        // Fork (Nazmo 77): primero Navidrome. Aurral espera a que Inicio esté pintado (como mucho 6 s).
        val shown = kotlinx.coroutines.CompletableDeferred<Unit>()
        launch {
            kotlinx.coroutines.withTimeoutOrNull(6_000) { shown.await() }
            refreshProviderDiscovery(provider, generation)
        }
        runCatching {
            val content = loadHomeContent(
                HomeContentLoadRequest(
                    provider = provider,
                    providerResponseService = providerResponseService,
                    libraryRepository = libraryRepository,
                    sourceId = supplement.sourceId,
                    date = dateSource.current(),
                    recentRadioStreams = supplement.recentRadioStreams,
                    recentInternetRadioStations = supplement.recentInternetRadioStations,
                    artistLimit = artistLimit,
                    forceRefreshRecentlyAdded = forceRefreshRecentlyAdded,
                    observedAtIso8601 = observedAtIso8601,
                ),
            )
            val sonicEnabled = stateStore.state.value.shell.playback.settings.effectiveSonicSimilarityEnabled() &&
                provider.capabilities.supportsSonicSimilarity
            val sonicSource = sonicDiscoverySource?.takeIf { sonicEnabled && supplement.sourceId != null }
            forkShowHome(provider, supplement, generation, historyRevision, albumFavoriteRevision, content,
                if (sonicSource != null) forkSonicRows else SonicHomeDiscoveryRows())
            shown.complete(Unit)
            // AudioMuse puede tardar: sus filas se añaden después.
            if (sonicSource != null) {
                val rows = try {
                    sonicSource.load(provider, checkNotNull(supplement.sourceId))
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    return@runCatching // Inicio ya está pintado: sin AudioMuse solo faltan sus filas.
                }
                if (generation == refreshGeneration && providerSource.isCurrent(provider)) forkSonicRows = rows
                forkShowHome(provider, supplement, generation, historyRevision, albumFavoriteRevision, content, rows)
            }
        }.onFailure { cause ->
            shown.complete(Unit)
            if (cause is CancellationException) throw cause
            if (generation == refreshGeneration && providerSource.isCurrent(provider)) {
                publish(refreshing = false, status = NaviampStatusMessage.HomeFailed)
            }
        }
    }

    /** Fork (Nazmo 77): lo último de AudioMuse, para pintar Inicio sin esperar a que responda otra vez. */
    private var forkSonicRows = SonicHomeDiscoveryRows()

    private fun forkShowHome(
        provider: MediaProvider,
        supplement: NaviampCoreHomeSupplement,
        generation: Long,
        historyRevision: Long,
        albumFavoriteRevision: Long,
        loadedContent: app.naviamp.domain.home.HomeContent,
        sonicRows: SonicHomeDiscoveryRows,
    ) {
        if (generation != refreshGeneration || !providerSource.isCurrent(provider)) return
        // A network/sidecar refresh started before a play must not restore older history.
        // Nor may it restore the heart an album had before a favorite made meanwhile.
        val content = (if (recentHistoryRevision == historyRevision) loadedContent else
            loadedContent.copy(recentlyPlayedTracks = mediaRegistry.home.recentlyPlayedTracks))
            .withAlbumFavorites(mediaRegistry.albumFavoritesSince(albumFavoriteRevision))
        mediaRegistry.updateHome(content, sonicRows)
        if (content.favoriteArtistsStatus == FavoriteArtistsStatus.Ready) {
            content.allFavoriteArtists?.let(::updateLibraryArtistFavorites)
        }
        val sonicEnabled = stateStore.state.value.shell.playback.settings.effectiveSonicSimilarityEnabled() &&
            provider.capabilities.supportsSonicSimilarity
        stateStore.update { state ->
            val mappedContent = content.toSharedHomeUi(
                coverArtUrl = { id -> id?.let(provider::coverArtUrl) },
                playlistTracksById = supplement.playlistTracksById,
                keepDownloadedPlaylistIds = supplement.keepDownloadedPlaylistIds,
                sonicDiscoveryRows = sonicRows,
                canFavoriteAlbums = provider.capabilities.supportsAlbumFavorites,
                showSonicPathBuilder = sonicEnabled,
                showSonicMixBuilder = sonicEnabled,
                interfaceSettings = state.shell.general.interfaceSettings,
            )
            val refreshedPage = state.shell.home.collectionPage?.let { currentPage ->
                mappedContent.collectionSections
                    .firstOrNull { it.id == currentPage.section.id }
                    ?.let { section -> currentPage.copy(section = section) }
            }
            state.copy(
                shell = state.shell.copy(
                    home = state.shell.home.copy(
                        content = mappedContent,
                        refreshing = false,
                        collectionPage = refreshedPage,
                    ),
                ),
                overlays = state.overlays.withoutStatus(NaviampStatusMessage.HomeFailed),
            )
        }
    }

    /** The Library may have opened its saved artists before the server's favorites arrived. */
    private fun updateLibraryArtistFavorites(favorites: List<Artist>) {
        mediaRegistry.updateLibraryArtists(mediaRegistry.libraryArtists.withFavoritesFrom(favorites), replace = true)
        val favoriteIds = favorites.mapTo(mutableSetOf()) { it.id.value }
        stateStore.updateShell { shell ->
            val artists = shell.library.artists
            shell.copy(library = shell.library.copy(artists = artists.copy(
                items = artists.items.map { it.copy(favoriteActive = it.id in favoriteIds) },
            )))
        }
    }

    private suspend fun refreshProviderDiscovery(provider: MediaProvider, generation: Long) {
        if (generation != refreshGeneration || !providerSource.isCurrentDiscovery(provider)) return
        val feedGeneration = ++discoveryFeedGeneration
        val discovery = provider.discovery
        if (discovery == null) {
            stateStore.updateShell { it.copy(home = it.home.copy(providerDiscovery = null)) }
            return
        }
        stateStore.updateShell { shell -> shell.copy(home = shell.home.copy(
            providerDiscovery = shell.home.providerDiscovery?.takeIf { it.providerId == provider.effectiveDiscoveryProviderId.value }?.copy(loading = true)
                ?: SharedProviderDiscoveryUi(provider.effectiveDiscoveryProviderId.value, loading = true, isCompanion = provider.effectiveDiscoveryProviderId != provider.id),
        )) }
        val feed = try {
            discovery.load()
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            ProviderDiscoveryFeed(ProviderDiscoveryStatus.Unavailable)
        }
        if (generation != refreshGeneration || feedGeneration != discoveryFeedGeneration || !providerSource.isCurrentDiscovery(provider)) return
        stateStore.updateShell { shell -> shell.copy(home = shell.home.copy(
            providerDiscovery = (shell.home.providerDiscovery ?: SharedProviderDiscoveryUi(provider.effectiveDiscoveryProviderId.value, isCompanion = provider.effectiveDiscoveryProviderId != provider.id)).copy(feed = feed, loading = false),
        )) }
        // Fork: nada de tendencias ni artistas; solo playlists hechas a tu gusto.
        if (feed.status in setOf(ProviderDiscoveryStatus.Ready, ProviderDiscoveryStatus.Building)) {
            val forYou = try {
                discovery.forkPlaylistsForYou()
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                null
            }
            if (forYou != null &&
                generation == refreshGeneration && feedGeneration == discoveryFeedGeneration &&
                providerSource.isCurrentDiscovery(provider)
            ) {
                stateStore.updateShell { shell -> shell.copy(home = shell.home.copy(
                    providerDiscovery = shell.home.providerDiscovery?.copy(
                        forYouPlaylists = if (forYou.status == ProviderDiscoveryStatus.Ready) forYou.playlists else emptyList()),
                )) }
            }
        } else {
            // Sin conexión con Aurral la sección desaparece: sus playlists no se podrían abrir.
            stateStore.updateShell { shell -> shell.copy(home = shell.home.copy(
                providerDiscovery = shell.home.providerDiscovery?.copy(forYouPlaylists = emptyList()),
            )) }
        }
    }


    suspend fun refreshAfterCompanionChange() {
        discoveryController.resetForSourceChange()
        stateStore.updateShell { it.copy(home = it.home.copy(providerDiscovery = null, aurralPlaylist = null)) }
        providerSource.current()?.let { refreshProviderDiscovery(it, refreshGeneration) }
    }

    suspend fun refreshAfterConnection() = refresh()

    fun restoreRecentRadioStreams(streams: List<RecentRadioStream>) {
        val provider = providerSource.current()
        stateStore.updateShell { shell ->
            val recentItems = streams.map { recent ->
                val coverArtUrls = recent.coverArtIds
                    .mapNotNull { id -> provider?.coverArtUrl(id) }
                    .distinct()
                    .take(4)
                SharedMediaItemUi(
                    id = recent.id,
                    title = recent.label,
                    subtitle = recent.sessionSubtitle(),
                    subtitleLabel = recent.sessionSubtitleLabel(),
                    coverArtUrl = coverArtUrls.firstOrNull(),
                    coverArtUrls = coverArtUrls,
                )
            }
            shell.copy(
                home = shell.home.copy(
                    content = shell.home.content.withRecentRadioStreams(
                        streams = recentItems,
                        interfaceSettings = shell.general.interfaceSettings,
                    ),
                ),
            )
        }
    }

    internal fun interfaceSettingsChanged(settings: InterfaceSettings) {
        val favoriteOrder = mediaRegistry.home.favoriteArtists
            .sortedFavoriteArtists(settings.favoriteArtistSort, mediaRegistry.home.favoriteArtistLastPlayed)
            .withIndex().associate { it.value.id.value to it.index }
        stateStore.updateShell { shell ->
            val updatedSections = shell.home.content.collectionSections.map { section ->
                val presentation = settings.homeSectionPresentation(section.id)
                section.copy(
                    items = if (section.favoriteArtistSort != null) section.items.sortedBy {
                        favoriteOrder[it.mediaItem.id] ?: Int.MAX_VALUE
                    } else section.items,
                    favoriteArtistSort = section.favoriteArtistSort?.let { settings.favoriteArtistSort },
                    visible = presentation.visible,
                    homeLayout = presentation.homeLayout,
                    homeItemLimit = presentation.homeItemLimit,
                    defaultPageLayout = presentation.pageLayout,
                )
            }
            val orderIndex = settings.resolvedHomeSectionOrder(updatedSections.map { it.id })
                .withIndex()
                .associate { it.value to it.index }
            val sections = updatedSections.sortedBy { orderIndex[it.id] ?: Int.MAX_VALUE }
            val currentPage = shell.home.collectionPage?.let { page ->
                val section = sections.firstOrNull { it.id == page.section.id && it.visible }
                    ?: return@let null
                page.copy(
                    section = section,
                    layout = settings.homeSectionPresentation(section.id).pageLayout,
                )
            }
            shell.copy(
                home = shell.home.copy(
                    content = shell.home.content.copy(
                        collectionSections = sections,
                        homeSectionOrder = settings.resolvedHomeSectionOrder(),
                        aurralHomeVisible = settings.homeSectionPresentation(app.naviamp.domain.settings.HomeSectionIds.Aurral).visible,
                    ),
                    collectionPage = currentPage,
                ),
            )
        }
    }

    fun resetForSourceChange() {
        forkSonicRows = SonicHomeDiscoveryRows()
        discoveryController.resetForSourceChange()
        refreshGeneration += 1
        discoveryFeedGeneration++
        mediaRegistry.updateHome(
            app.naviamp.domain.home.HomeContent(),
            SonicHomeDiscoveryRows(),
        )
        stateStore.updateShell { shell ->
            shell.copy(
                home = shell.home.copy(
                    content = app.naviamp.ui.SharedHomeUi(),
                    refreshing = false,
                    collectionPage = null,
                    providerDiscovery = null,
                ),
            )
        }
    }

    private fun openCollection(sectionId: String) {
        val section = stateStore.state.value.shell.home.content.collectionSections
            .firstOrNull { it.id == sectionId && it.visible }
        if (section == null) {
            publish(
                refreshing = stateStore.state.value.shell.home.refreshing,
                status = NaviampStatusMessage.HomeSectionUnavailable,
            )
            return
        }
        stateStore.updateShell { shell ->
            shell.copy(home = shell.home.copy(collectionPage = SharedHomeCollectionPageUi(section)))
        }
    }

    private fun closeCollection() {
        stateStore.updateShell { shell ->
            shell.copy(home = shell.home.copy(collectionPage = null))
        }
    }

    private fun selectMixBuilder(id: String) {
        val route = when (id) {
            "artist" -> SharedRoute.ArtistMix
            "album" -> SharedRoute.AlbumMix
            "genre" -> SharedRoute.GenreMix
            "sonic-path" -> SharedRoute.SonicPath
            "sonic-mix" -> SharedRoute.SonicMix
            else -> return
        }
        navigationController.dispatch(NaviampCoreCommand.Navigation.SelectRoute(route))
    }

    private fun publish(refreshing: Boolean, status: NaviampStatusMessage? = null) {
        stateStore.update { state ->
            val updated = state.copy(shell = state.shell.copy(home = state.shell.home.copy(refreshing = refreshing)))
            if (status == null) updated else updated.withStatus(status)
        }
    }
}

private const val SonicHomeDiscoveryLibrarySampleLimit = 5_000L
private const val SonicHomeDiscoveryRecentTrackLimit = 20L
private const val SonicHomeDiscoveryFavoriteTrackLimit = 5_000
