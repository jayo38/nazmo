package app.naviamp.presentation

import app.naviamp.app.NaviampConnectionPhase
import app.naviamp.app.NaviampConnectionRuntimeState
import app.naviamp.domain.AlbumDetails
import app.naviamp.domain.AlbumId
import app.naviamp.domain.Track
import app.naviamp.domain.TrackId
import app.naviamp.domain.Playlist
import app.naviamp.domain.home.HomeAlbumYear
import app.naviamp.domain.home.HomeLibraryRepository
import app.naviamp.domain.playback.PlaybackState
import app.naviamp.domain.provider.MediaProvider
import app.naviamp.domain.provider.MediaSearchResults
import app.naviamp.domain.provider.SonicSimilarTrack
import app.naviamp.domain.playback.PlaybackQueueNavigationCommand
import app.naviamp.domain.settings.ForkCloud
import app.naviamp.domain.settings.ForkRadioSessions
import app.naviamp.ui.NaviampQueueUndoAction
import app.naviamp.ui.NaviampQueueUndoActionRequest
import app.naviamp.ui.NaviampArtistAlbumCommand
import app.naviamp.ui.NaviampMediaItemActionRequest
import app.naviamp.ui.NaviampMediaItemCommand
import app.naviamp.ui.NaviampPlaylistMediaCommand
import app.naviamp.ui.NowPlayingPlaybackAction
import app.naviamp.ui.NowPlayingPlaybackActionRequest
import app.naviamp.ui.SharedMediaItemUi
import app.naviamp.ui.SharedTrackRowAction
import app.naviamp.ui.SharedTrackRowActionRequest
import app.naviamp.ui.SharedTrackRowUi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest as coroutineRunTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Fork (Nazmo 64): tocar en recientes o en el buscador pone solo esa canción. */
@OptIn(ExperimentalCoroutinesApi::class)
class ForkLooseSongTest {
    private val cores = mutableListOf<NaviampCore>()

    private fun runTest(body: suspend TestScope.() -> Unit) = coroutineRunTest {
        try { body() } finally { cores.forEach { it.close() } }
    }

    @AfterTest fun cleanUp() {
        app.naviamp.domain.sonicautoplay.ForkTaste.enabled = false
        app.naviamp.domain.sonicautoplay.ForkTaste.reset()
        cores.clear()
        ForkRadioSessions.activePlaylistId = null
        ForkRadioSessions.currentPlaylist.value = null
        ForkCloud.radios = emptySet()
        ForkCloud.deleted = emptySet()
    }

    @Test fun recentTrackQueuesOnlyTheTappedSongThenItsSimilarOnes() = runTest {
        val setup = setup()
        setup.tapRecent("song-3")
        assertEquals(listOf("song-3"), setup.queue())
        setup.startPlaying()
        assertEquals(listOf("song-3", "like-song-3-a", "like-song-3-b"), setup.queue())
        assertEquals(listOf("song-3"), setup.provider.similarRequests)
    }

    @Test fun searchResultQueuesOnlyTheTappedSongThenItsSimilarOnes() = runTest {
        val setup = setup()
        setup.tapSearch("song-4")
        assertEquals(listOf("song-4"), setup.queue())
        setup.startPlaying()
        assertEquals(listOf("song-4", "like-song-4-a", "like-song-4-b"), setup.queue())
    }

    @Test fun previousRadioIsForgottenAndItsPlaylistUntouched() = runTest {
        val setup = setup()
        ForkRadioSessions.activePlaylistId = "radio"
        ForkRadioSessions.currentPlaylist.value = "radio"
        setup.tapRecent("song-2")
        assertNull(ForkRadioSessions.activePlaylistId)
        assertNull(ForkRadioSessions.currentPlaylist.value)
        setup.startPlaying()
        assertEquals(listOf("song-2", "like-song-2-a", "like-song-2-b"), setup.queue())
        assertEquals(emptyList(), setup.provider.playlistCalls)
        assertEquals(listOf("song-2"), setup.provider.similarRequests)
    }

    @Test fun tappingTheSameSongAgainAsksForSimilarOnesAgain() = runTest {
        val setup = setup()
        setup.tapRecent("song-3")
        setup.startPlaying()
        setup.tapRecent("song-3")
        assertEquals(listOf("song-3"), setup.queue())
        setup.startPlaying()
        assertEquals(listOf("song-3", "song-3"), setup.provider.similarRequests)
        assertEquals(3, setup.queue().size)
    }

    @Test fun nextWaitsForTheSimilarSongsAndThenAdvances() = runTest {
        val setup = setup()
        val gate = CompletableDeferred<Unit>()
        setup.provider.beforeSimilar = { gate.await() }
        setup.tapRecent("song-1")
        setup.startPlaying()
        // Disponible desde fuera (coche, notificación) mientras se piden.
        assertTrue(setup.core.state.value.shell.nowPlaying?.hasNext == true)
        setup.next()
        setup.next()
        assertEquals(emptyList(), setup.effects.navigationCommands)
        gate.complete(Unit)
        runCurrent()
        assertEquals("like-song-1-a", setup.current())
        assertEquals(listOf<PlaybackQueueNavigationCommand>(PlaybackQueueNavigationCommand.Next),
            setup.effects.navigationCommands)
    }

    @Test fun skippingAndFinishingTeachTheRadio() = runTest {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        val setup = setup(smartQueue = false)
        taste.reset()
        taste.enabled = true
        setup.playAlbumFrom("song-1")
        setup.startPlaying()
        fun listen(from: Int, to: Int) = (from..to).forEach {
            setup.effects.observer?.onProgressChanged(app.naviamp.domain.playback.PlaybackProgress(it.toDouble(), 100.0))
        }
        listen(0, 10)
        setup.next()
        setup.startPlaying()
        listen(0, 95)
        setup.next()
        setup.startPlaying()
        listen(0, 5)
        val (skipped, finished, current) = setup.provider.songs
        assertTrue(taste.taste(skipped) < taste.taste(current), "saltada")
        assertTrue(taste.taste(finished) > taste.taste(current), "entera")
    }

    /** Con un aviso por segundo, como en Android, y el primero aún con la posición de la canción anterior. */
    @Test fun fiveAndTenSecondsAreToldApart() = runTest {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        fun index(id: TrackId) = taste.affinity(id.value, null, "x", "x")
        val setup = setup(smartQueue = false)
        taste.reset()
        taste.enabled = true
        setup.playAlbumFrom("song-1")
        listOf(5, 10, 30).forEach { seconds ->
            setup.startPlaying()
            (listOf(77.0) + (1..seconds).map { it + 0.4 }).forEach {
                setup.effects.observer?.onProgressChanged(app.naviamp.domain.playback.PlaybackProgress(it, 180.0))
            }
            setup.next()
        }
        setup.startPlaying()
        val (five, ten, thirty) = setup.provider.songs.map { index(it.id) }
        assertEquals(0.765, five, 0.005)
        assertEquals(0.779, ten, 0.005)
        assertEquals(0.828, thirty, 0.005)
    }

    @Test fun aSavedRadioChangesWhenPlayedAgainButNotWhilePlaying() = runTest {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        val setup = setup(smartQueue = false)
        taste.reset()
        taste.enabled = true
        setup.provider.similarCount = 40
        ForkCloud.radios = setOf("core-playlist")
        suspend fun play() {
            setup.core.execute(NaviampCoreCommand.Media.ItemAction(NaviampMediaItemActionRequest(
                SharedMediaItemUi("core-playlist", "Core Playlist", ""),
                NaviampMediaItemCommand.Playlist(NaviampPlaylistMediaCommand.Detail(app.naviamp.ui.NaviampPlaylistDetailCommand.Play(false))))))
            advanceUntilIdle()
        }
        play()
        val queue = setup.effects.selections.last().tracks.map { it.id }
        assertEquals(20, queue.size)
        assertEquals("song-1", queue.first().value)
        val (id, stored) = setup.provider.replaced.single()
        assertEquals("core-playlist", id)
        assertEquals(queue, stored.take(20))
        assertTrue(stored.containsAll(setup.provider.songs.map { it.id }), "no se pierde ninguna")
        play()
        assertEquals(1, setup.provider.replaced.size)
        // Si el servidor no da parecidas, suena la de siempre.
        ForkRadioSessions.activePlaylistId = null
        setup.provider.similarCount = 2
        play()
        assertEquals(setup.provider.songs.map { it.id }, setup.effects.selections.last().tracks.map { it.id })
    }

    @Test fun aSavedRadioChangesFromAndroidAutoWhenPlayedWhole() = runTest {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        val setup = setup(smartQueue = false)
        taste.reset()
        taste.enabled = true
        setup.provider.similarCount = 40
        ForkCloud.radios = setOf("core-playlist")
        val loaded = setup.core.vehicleCollections.load(
            NaviampVehicleCollectionReference(NaviampVehicleCollectionKind.Playlist, "core-playlist", "Core Playlist"),
        )
        // Tocar una canción concreta no cambia la radio.
        assertTrue(loaded.play(index = 1, whole = false))
        advanceUntilIdle()
        assertEquals(setup.provider.songs.map { it.id }, setup.effects.selections.last().tracks.map { it.id })
        assertTrue(setup.provider.replaced.isEmpty())
        // Dar a Play entero desde el coche sí la varía y la guarda.
        ForkRadioSessions.activePlaylistId = null
        assertTrue(loaded.play(whole = true))
        advanceUntilIdle()
        val queue = setup.effects.selections.last().tracks.map { it.id }
        assertEquals(20, queue.size)
        assertEquals("song-1", queue.first().value)
        assertEquals(1, setup.provider.replaced.size)
        // Si ya está sonando hace menos de 3 h, no vuelve a cambiar.
        assertTrue(loaded.play(whole = true))
        advanceUntilIdle()
        assertEquals(1, setup.provider.replaced.size)
    }

    @Test fun aSavedRadioChangesFromConnectWhenPlayedWhole() = runTest {
        val taste = app.naviamp.domain.sonicautoplay.ForkTaste
        val setup = setup(smartQueue = false)
        taste.reset()
        taste.enabled = true
        setup.provider.similarCount = 40
        ForkCloud.radios = setOf("core-playlist")
        val identity = app.naviamp.domain.connect.NaviampConnectSourceIdentity("navidrome", "https://music.example", "listener")
        val playPlaylist = app.naviamp.domain.connect.NaviampConnectStartMedia(
            app.naviamp.domain.connect.NaviampConnectMediaType.Playlist,
            "core-playlist",
            sourceIdentity = identity,
        )
        assertTrue(setup.core.connectCatalog.start(playPlaylist))
        advanceUntilIdle()
        val queue = setup.effects.selections.last().tracks.map { it.id }
        assertEquals(20, queue.size)
        assertEquals("song-1", queue.first().value)
        assertEquals(1, setup.provider.replaced.size)
        // Si ya está sonando hace menos de 3 h, no vuelve a cambiar.
        assertTrue(setup.core.connectCatalog.start(playPlaylist))
        advanceUntilIdle()
        assertEquals(1, setup.provider.replaced.size)
        // Tocar una canción concreta desde otro aparato no cambia la radio.
        ForkRadioSessions.activePlaylistId = null
        assertTrue(setup.core.connectCatalog.start(app.naviamp.domain.connect.NaviampConnectStartMedia(
            app.naviamp.domain.connect.NaviampConnectMediaType.Track,
            "song-2",
            sourceIdentity = identity,
            context = app.naviamp.domain.connect.NaviampConnectPlaybackContext(
                app.naviamp.domain.connect.NaviampConnectMediaType.Playlist,
                "core-playlist",
            ),
        )))
        advanceUntilIdle()
        assertEquals(setup.provider.songs.map { it.id }, setup.effects.selections.last().tracks.map { it.id })
        assertEquals(1, setup.provider.replaced.size)
    }

    @Test fun withSmartQueueOffTheSongPlaysAlone() = runTest {
        val setup = setup(smartQueue = false)
        setup.tapRecent("song-3")
        setup.startPlaying()
        setup.next()
        advanceUntilIdle()
        assertEquals(listOf("song-3"), setup.queue())
        assertEquals(emptyList(), setup.provider.similarRequests)
        setup.effects.observer?.onStateChanged(PlaybackState.Finished)
        advanceUntilIdle()
        assertEquals(listOf("song-3"), setup.queue())
    }

    @Test fun offlineTheSongPlaysAloneWithoutRequests() = runTest {
        val setup = setup(offline = true)
        setup.tapRecent("song-3")
        setup.startPlaying()
        setup.next()
        advanceUntilIdle()
        assertEquals(listOf("song-3"), setup.queue())
        assertEquals(emptyList(), setup.provider.similarRequests)
    }

    @Test fun similarButtonReplacesWhatComesNextAndKeepsTheSong() = runTest {
        val setup = setup(smartQueue = false)
        setup.playAlbumFrom("song-2")
        setup.startPlaying()
        app.naviamp.domain.ForkSimilar.play("song-2")
        advanceUntilIdle()
        assertEquals(listOf("song-1", "song-2", "like-song-2-a", "like-song-2-b"), setup.queue())
        assertEquals("song-2", setup.current())
    }

    @Test fun similarButtonOnAnotherSongStartsItFirst() = runTest {
        val setup = setup(smartQueue = false)
        setup.playAlbumFrom("song-1")
        setup.startPlaying()
        app.naviamp.domain.ForkSimilar.play("song-4")
        advanceUntilIdle()
        assertEquals(listOf("song-4", "like-song-4-a", "like-song-4-b"), setup.queue())
    }

    @Test fun albumStillQueuesItsWholeList() = runTest {
        val setup = setup()
        setup.core.dispatch(NaviampCoreCommand.Search.ChangeQuery("song"))
        setup.core.execute(NaviampCoreCommand.Search.Submit)
        val album = setup.core.state.value.shell.search.results.albums.first()
        setup.core.execute(NaviampCoreCommand.Media.ItemAction(NaviampMediaItemActionRequest(
            album, NaviampMediaItemCommand.Album(NaviampArtistAlbumCommand.Select))))
        advanceUntilIdle()
        setup.core.execute(NaviampCoreCommand.Detail.AlbumTrack(select("song-2")))
        advanceUntilIdle()
        assertEquals((1..5).map { "song-$it" }, setup.queue())
    }

    @Test fun playlistStillQueuesItsWholeList() = runTest {
        val setup = setup()
        setup.core.execute(NaviampCoreCommand.Media.ItemAction(NaviampMediaItemActionRequest(
            SharedMediaItemUi("core-playlist", "Core Playlist", ""),
            NaviampMediaItemCommand.Playlist(NaviampPlaylistMediaCommand.Select))))
        advanceUntilIdle()
        setup.core.execute(NaviampCoreCommand.Detail.PlaylistTrack(select("song-2")))
        advanceUntilIdle()
        assertEquals((1..5).map { "song-$it" }, setup.queue())
    }

    @Test fun albumAfterARadioForgetsItAndNextDoesNotExtendIt() = runTest {
        val setup = setup()
        ForkCloud.radios = setOf("radio")
        ForkRadioSessions.activePlaylistId = "radio"
        ForkRadioSessions.currentPlaylist.value = "radio"
        setup.playAlbumFrom("song-5")
        assertNull(ForkRadioSessions.activePlaylistId)
        assertNull(ForkRadioSessions.currentPlaylist.value)
        setup.startPlaying()
        setup.next()
        advanceUntilIdle()
        assertEquals(emptyList(), setup.provider.playlistCalls)
    }

    @Test fun aRadioPlaylistStaysActiveAndAnotherPlaylistDoesNot() = runTest {
        val setup = setup()
        ForkCloud.radios = setOf("core-playlist")
        setup.playPlaylistFrom("song-2")
        assertEquals("core-playlist", ForkRadioSessions.activePlaylistId)
        assertEquals("core-playlist", ForkRadioSessions.currentPlaylist.value)
        ForkCloud.radios = emptySet()
        setup.playPlaylistFrom("song-3")
        assertNull(ForkRadioSessions.activePlaylistId)
        assertEquals("core-playlist", ForkRadioSessions.currentPlaylist.value)
    }

    @Test fun undoBringsTheRadioBackAndReplayingItDoesNotDuplicateIt() = runTest {
        val setup = setup()
        setup.startRadio("song-1")
        assertEquals("radio-1", ForkRadioSessions.activePlaylistId)

        setup.playAlbumFrom("song-2")
        assertNull(ForkRadioSessions.activePlaylistId)
        val undo = setup.core.state.value.overlays.queueUndo!!
        setup.core.dispatch(NaviampCoreCommand.NowPlaying.QueueUndo(
            NaviampQueueUndoActionRequest(undo.id, NaviampQueueUndoAction.Undo)))
        runCurrent()
        assertEquals("radio-1", ForkRadioSessions.activePlaylistId)

        setup.playAlbumFrom("song-2")
        val stream = setup.radioRecents().single()
        val recent = SharedMediaItemUi(stream.id, stream.label, "")
        setup.core.execute(NaviampCoreCommand.Home.SelectRecentRadio(recent))
        advanceUntilIdle()
        assertEquals("radio-1", ForkRadioSessions.activePlaylistId)
        assertEquals(1, setup.provider.createdRadios.size)
    }

    private class Setup(
        val scope: TestScope,
        val core: NaviampCore,
        val provider: LooseSongProvider,
        val effects: FakeCorePlaybackEffects,
        val radioRecents: () -> List<app.naviamp.domain.settings.RecentRadioStream>,
    ) {
        fun queue() = effects.appliedQueues.lastOrNull()?.takeIf { it.tracks.size > 1 }
            ?.tracks?.map { it.id.value }
            ?: effects.selections.last().tracks.map { it.id.value }
        fun current() = core.state.value.shell.nowPlaying?.id

        suspend fun tapRecent(id: String) {
            effects.appliedQueues.clear()
            core.execute(NaviampCoreCommand.Home.RecentTrackAction(select(id)))
        }

        suspend fun tapSearch(id: String) {
            core.dispatch(NaviampCoreCommand.Search.ChangeQuery("song"))
            core.execute(NaviampCoreCommand.Search.Submit)
            effects.appliedQueues.clear()
            core.execute(NaviampCoreCommand.Media.TrackAction(select(id)))
        }

        suspend fun playAlbumFrom(id: String) {
            core.dispatch(NaviampCoreCommand.Search.ChangeQuery("song"))
            core.execute(NaviampCoreCommand.Search.Submit)
            val album = core.state.value.shell.search.results.albums.first()
            core.execute(NaviampCoreCommand.Media.ItemAction(NaviampMediaItemActionRequest(
                album, NaviampMediaItemCommand.Album(NaviampArtistAlbumCommand.Select))))
            scope.advanceUntilIdle()
            core.execute(NaviampCoreCommand.Detail.AlbumTrack(select(id)))
            scope.runCurrent() // sin avanzar el reloj: «Deshacer» caduca solo
        }

        suspend fun playPlaylistFrom(id: String) {
            core.execute(NaviampCoreCommand.Media.ItemAction(NaviampMediaItemActionRequest(
                SharedMediaItemUi("core-playlist", "Core Playlist", ""),
                NaviampMediaItemCommand.Playlist(NaviampPlaylistMediaCommand.Select))))
            scope.advanceUntilIdle()
            core.execute(NaviampCoreCommand.Detail.PlaylistTrack(select(id)))
            scope.advanceUntilIdle()
        }

        suspend fun startRadio(id: String) {
            core.dispatch(NaviampCoreCommand.Search.ChangeQuery("song"))
            core.execute(NaviampCoreCommand.Search.Submit)
            core.execute(NaviampCoreCommand.Media.TrackAction(SharedTrackRowActionRequest(
                SharedTrackRowUi(id, id, "Artist"), SharedTrackRowAction.StartRadio)))
            scope.advanceUntilIdle()
        }

        fun startPlaying() {
            effects.observer?.onStateChanged(PlaybackState.Loading)
            effects.observer?.onStateChanged(PlaybackState.Playing)
            scope.runCurrent()
        }

        fun next() {
            core.dispatch(NaviampCoreCommand.NowPlaying.Playback(
                NowPlayingPlaybackActionRequest(NowPlayingPlaybackAction.Next)))
            scope.runCurrent()
        }
    }

    private suspend fun TestScope.setup(smartQueue: Boolean = true, offline: Boolean = false): Setup {
        val provider = LooseSongProvider()
        val effects = FakeCorePlaybackEffects()
        val recents = object : HomeLibraryRepository {
            override fun albumYears(sourceId: String) = emptyList<HomeAlbumYear>()
            override fun recentlyPlayedTracks(sourceId: String, limit: Long) = provider.songs
        }
        val services = fakeCoreServices(provider, effects)
        var radioRecents = emptyList<app.naviamp.domain.settings.RecentRadioStream>()
        val radio = services.radio.copy(generatedRecents = NaviampCoreGeneratedRadioRecentsPort(
            load = { radioRecents }, save = { radioRecents = it }))
        val core = NaviampCore.create(this, services.copy(radio = radio, content = services.content.copy(
                homeLibrary = recents,
                homeSupplement = NaviampCoreHomeSupplementSource { NaviampCoreHomeSupplement(sourceId = "source") },
            )),
            NaviampCoreInitialState(
                connection = NaviampConnectionRuntimeState(
                    phase = NaviampConnectionPhase.Connected, sourceId = "source"),
            ),
            onAsyncFailure = { command, cause -> throw IllegalStateException("$command", cause) },
        ).also(cores::add)
        core.execute(NaviampCoreCommand.Home.Refresh)
        advanceUntilIdle()
        core.forkTestSettings(smartQueue, offline)
        // Aquí se mira la cola, no los gustos: orden fijo.
        app.naviamp.domain.sonicautoplay.ForkTaste.enabled = false
        return Setup(this, core, provider, effects) { radioRecents }
    }
}

private fun select(id: String) = SharedTrackRowActionRequest(SharedTrackRowUi(id, id, "Artist"), SharedTrackRowAction.Select)

private class LooseSongProvider(
    private val base: FakeCoreMediaProvider = FakeCoreMediaProvider(supportsSonicSimilarity = true),
) : MediaProvider by base {
    val songs: List<Track> = (1..5).map { base.track.copy(id = TrackId("song-$it"), title = "song-$it") }
    val similarRequests = mutableListOf<String>()
    val playlistCalls = mutableListOf<String>()
    var beforeSimilar: suspend () -> Unit = {}
    val createdRadios = mutableListOf<Playlist>()
    val replaced = mutableListOf<Pair<String, List<TrackId>>>()
    var similarCount = 2

    override suspend fun playlists(limit: Int) = base.playlists(limit) + createdRadios

    override suspend fun createPlaylist(name: String, trackIds: List<TrackId>): Playlist =
        base.playlists(1).first().copy(id = "radio-${createdRadios.count { it.name != ForkCloud.PlaylistName } + 1}", name = name)
            .also { if (name != ForkCloud.PlaylistName) createdRadios += it }

    override suspend fun replacePlaylistTracks(playlistId: String, currentTrackIds: List<TrackId>, trackIds: List<TrackId>) {
        replaced += playlistId to trackIds
    }

    override suspend fun search(query: String, limit: Int) =
        MediaSearchResults(albums = listOf(base.album), tracks = songs)

    override suspend fun album(albumId: AlbumId) = AlbumDetails(base.album, songs)

    override suspend fun playlistTracks(playlistId: String): List<Track> {
        playlistCalls += playlistId
        return if (playlistId == "core-playlist") songs else emptyList()
    }

    override suspend fun sonicSimilarTrackMatches(trackId: TrackId, count: Int): List<SonicSimilarTrack> {
        similarRequests += trackId.value
        beforeSimilar()
        return (0 until similarCount).map { 'a' + it }.map {
            SonicSimilarTrack(base.track.copy(id = TrackId("like-${trackId.value}-$it")), 0.9)
        }
    }
}

private fun NaviampCore.forkTestSettings(smartQueue: Boolean, offline: Boolean) {
    stateStore.updateShell { shell ->
        shell.copy(
            playback = shell.playback.copy(settings = shell.playback.settings.copy(
                sonicAutoplayEnabled = smartQueue,
                sonicSimilarityEnabled = true,
                sonicSimilarityPreferenceConfigured = true,
            )),
            connectionSettings = shell.connectionSettings.copy(
                currentSourceId = "source",
                connection = shell.connectionSettings.connection.copy(connected = !offline, offline = offline),
            ),
        )
    }
}
