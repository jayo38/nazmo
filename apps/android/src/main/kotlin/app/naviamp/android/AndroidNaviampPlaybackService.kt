package app.naviamp.android

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.media.MediaBrowserServiceCompat
import androidx.media.MediaSessionManager
import androidx.media.utils.MediaConstants
import app.naviamp.presentation.NaviampCoreExternalPlaybackBridge
import app.naviamp.presentation.NaviampExternalMediaItem
import app.naviamp.presentation.NaviampExternalMediaRootId
import app.naviamp.presentation.NaviampExternalPlaybackSnapshot
import app.naviamp.presentation.NaviampExternalPlaybackPublicationPlanner
import app.naviamp.presentation.NaviampPlaybackServicePresentationCoordinator
import app.naviamp.presentation.NaviampExternalPlaybackState
import app.naviamp.presentation.NaviampExternalTransportAction
import app.naviamp.presentation.NaviampExternalQueueId
import app.naviamp.presentation.NaviampExternalPlaylistsId
import app.naviamp.presentation.NaviampExternalRadioId
import app.naviamp.presentation.NaviampExternalRecentAlbumsId
import app.naviamp.presentation.NaviampExternalRecentTracksId
import app.naviamp.presentation.automotiveQueue
import app.naviamp.ui.NaviampRepeatMode
import app.naviamp.ui.NaviampExternalPlaybackAction
import app.naviamp.ui.NaviampExternalPlaybackLabels
import app.naviamp.ui.NaviampExternalTransportLabel
import app.naviamp.ui.naviampExternalPlaybackLabelUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Android MediaSession, foreground notification, and Android Auto API boundary. */
class AndroidNaviampPlaybackService : MediaBrowserServiceCompat() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var session: MediaSessionCompat
    private var forkCarVolume: ForkCarVolumeKeys? = null
    private var bridge: NaviampCoreExternalPlaybackBridge? = null
    private var snapshot = NaviampExternalPlaybackSnapshot()
    private var snapshotJob: Job? = null
    private var labels: NaviampExternalPlaybackLabels? = null
    private val publicationPlanner = NaviampExternalPlaybackPublicationPlanner()
    private val presentation = NaviampPlaybackServicePresentationCoordinator(
        establish = { startForeground(NotificationId, notification(it)) },
        update = ::updateMediaNotification,
        remove = { stopForeground(STOP_FOREGROUND_REMOVE) },
    )

    override fun onCreate() {
        super.onCreate()
        AndroidNaviampApplicationRuntime.get(this)
        ensureNotificationChannel()
        session = MediaSessionCompat(this, MediaSessionTag).apply {
            setCallback(mediaSessionCallback())
        }
        sessionToken = session.sessionToken
        forkCarVolume = ForkCarVolumeKeys(this, session, scope).also { it.start() }
        ForkTravel.serviceStarted(this)
        attachBridge()
        // Nazmo (v43): "Reanudar al conectar los cascos".
        runCatching {
            forkAudioCallbackSince = android.os.SystemClock.elapsedRealtime()
            getSystemService(android.media.AudioManager::class.java)
                .registerAudioDeviceCallback(forkAudioCallback, android.os.Handler(mainLooper))
        }
        // Nazmo (v49): "Pausar al desconectar los cascos". En Android nadie avisaba de que se iban los cascos
        // (solo estaba hecho para iPhone) y la música seguía por el altavoz. Android manda AUDIO_BECOMING_NOISY.
        runCatching {
            registerReceiver(forkNoisyReceiver, android.content.IntentFilter(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        }
        scope.launch {
            naviampExternalPlaybackLabelUpdates().collect { next ->
                labels = next
                describeNotificationChannel(next)
                notifyChildrenChanged(NaviampExternalMediaRootId)
                publishSessionContent(snapshot)
                publishPlaybackState(snapshot)
                presentation.publish(snapshot, notificationChanged = true)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Nazmo (v54.1): pintar el círculo de carga del widget ANTES de attachBridge() para ganar
        // respuesta inmediata cuando la app estaba cerrada del todo.
        if (intent?.action == ActionPlayPause && intent.getBooleanExtra(ForkWidget.ExtraFromWidget, false)) {
            ForkWidget.startLoading(this)
        }
        if (intent?.getBooleanExtra(IntentExtraForegroundStart, false) == true) {
            presentation.startRequested(snapshot)
        }
        attachBridge()
        when (intent?.action) {
            ActionPlayPause -> if (intent.getBooleanExtra(ForkWidget.ExtraFromWidget, false)) {
                // Nazmo (v52): play desde el widget con la app cerrada: esperar a que se restaure la cola.
                scope.launch {
                    val b = bridge ?: return@launch
                    kotlinx.coroutines.withTimeoutOrNull(8_000) {
                        b.snapshots.first { it.current != null }
                    }
                    b.playPause()
                }
            } else {
                bridge?.playPause()
            }
            ActionPrevious -> bridge?.previous()
            ActionNext -> bridge?.next()
            ActionFavorite -> bridge?.toggleFavorite()
            ActionStop -> bridge?.stop()
            ActionReleaseForeground -> releaseForeground()
            ActionRefresh, null -> publish(snapshot)
        }
        return START_STICKY
    }

    override fun onGetRoot(
        clientPackageName: String,
        clientUid: Int,
        rootHints: Bundle?,
    ): BrowserRoot? {
        val remote = MediaSessionManager.RemoteUserInfo(clientPackageName, -1, clientUid)
        // Nazmo (v74): Android Auto se acepta por su nombre. Si no, dependía de que tuviera acceso a las
        // notificaciones, y sin él se quedaba sin listas.
        val androidAuto = clientPackageName == ForkCarPrompt.AutoPackage &&
            packageManager.getPackagesForUid(clientUid).orEmpty().contains(clientPackageName)
        val trusted = clientUid == applicationInfo.uid || androidAuto ||
            MediaSessionManager.getSessionManager(this).isTrustedForMediaControl(remote)
        if (!trusted) return null
        attachBridge()
        return BrowserRoot(
            NaviampExternalMediaRootId,
            Bundle().apply {
                putBoolean(MediaConstants.BROWSER_SERVICE_EXTRAS_KEY_SEARCH_SUPPORTED, true)
            },
        )
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
    ) {
        result.detach()
        scope.launch { result.sendResult(children(parentId)) }
    }

    override fun onLoadChildren(
        parentId: String,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
        options: Bundle,
    ) {
        result.detach()
        scope.launch { result.sendResult(children(parentId).paginated(options)) }
    }

    override fun onSearch(
        query: String,
        extras: Bundle?,
        result: Result<MutableList<MediaBrowserCompat.MediaItem>>,
    ) {
        val matches = bridge?.search(query).orEmpty().map(::playableItem).toMutableList()
        result.sendResult(matches)
    }

    /** Nazmo: al quitar la app de recientes se cierra del todo (con la pantalla apagada sigue sonando). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        // v51 (Nazmo): Motorola/Samsung quitan la tarea solos (ahorro de memoria) y esto paraba la música y vaciaba el
        // minirreproductor. Si está sonando o cargando, seguimos; solo se cierra del todo si estaba en pausa/parado.
        val sonando = snapshot.state == app.naviamp.presentation.NaviampExternalPlaybackState.Playing ||
            snapshot.state == app.naviamp.presentation.NaviampExternalPlaybackState.Loading
        // v52: si la pantalla está encendida, lo ha cerrado el usuario desde recientes: cerrar siempre.
        val pantallaEncendida = runCatching {
            getSystemService(android.os.PowerManager::class.java).isInteractive
        }.getOrDefault(true)
        if (sonando && !pantallaEncendida) {
            super.onTaskRemoved(rootIntent)
            return
        }
        runCatching { bridge?.stop() }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf() }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            android.os.Process.killProcess(android.os.Process.myPid())
        }, 600)
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(forkNoisyReceiver) }
        runCatching { getSystemService(android.media.AudioManager::class.java).unregisterAudioDeviceCallback(forkAudioCallback) }
        snapshotJob?.cancel()
        forkCarVolume?.stop()
        ForkTravel.serviceStopped(this)
        app.naviamp.domain.sonicautoplay.ForkTaste.carSound = false
        session.setCallback(null)
        session.release()
        scope.cancel()
        super.onDestroy()
    }

    private fun attachBridge() {
        val available = AndroidNaviampPlaybackRuntime.bridge() ?: return
        if (bridge === available) return
        bridge = available
        snapshotJob?.cancel()
        publicationPlanner.reset()
        snapshot = available.snapshot()
        snapshotJob = scope.launch {
            available.snapshots.collectLatest(::publish)
        }
        publish(snapshot)
    }

    private fun publish(next: NaviampExternalPlaybackSnapshot) {
        snapshot = next
        val publication = publicationPlanner.plan(next)
        if (publication.sessionContent) publishSessionContent(next)
        if (publication.playbackState) publishPlaybackState(next)
        if (publication.browseCatalog) {
            notifyChildrenChanged(NaviampExternalMediaRootId)
            notifyChildrenChanged(NaviampExternalQueueId)
            notifyChildrenChanged(NaviampExternalRecentTracksId)
            notifyChildrenChanged(NaviampExternalRecentAlbumsId)
            notifyChildrenChanged(NaviampExternalPlaylistsId)
            notifyChildrenChanged(NaviampExternalRadioId)
        }
        presentation.publish(next, publication.notification)
        // Nazmo (v52): widget de pantalla de inicio.
        runCatching {
            val cur = next.current
            ForkWidget.push(
                this,
                ForkWidget.State(
                    title = cur?.title.orEmpty(),
                    artist = cur?.subtitle.orEmpty(),
                    playing = next.state == NaviampExternalPlaybackState.Playing,
                    art = cur?.artworkUrl?.let { AndroidNaviampArtworkProvider.uriFor(this, it) },
                    prev = servicePendingIntent(ActionPrevious, 61),
                    play = ForkWidget.playIntent(this),
                    next = servicePendingIntent(ActionNext, 63),
                    open = contentIntent(),
                ),
            )
        }

        // AndroidNaviampPlaybackLifecycle applies Core's grace-period retention decision and
        // stops this service after stable idle. Stopping directly from a transient idle snapshot
        // tears down the MediaSession between tracks and makes its background restart illegal.
    }

    private fun publishSessionContent(value: NaviampExternalPlaybackSnapshot) {
        val current = value.current
        val artworkUri = current?.artworkUrl?.let { AndroidNaviampArtworkProvider.uriFor(this, it).toString() }
        session.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, current?.mediaId)
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, current?.title.orEmpty())
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, current?.subtitle.orEmpty())
                .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, current?.description.orEmpty())
                .apply {
                    value.durationMillis?.let { putLong(MediaMetadataCompat.METADATA_KEY_DURATION, it) }
                    artworkUri?.let {
                        putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, it)
                        putString(MediaMetadataCompat.METADATA_KEY_ART_URI, it)
                        putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, it)
                    }
                }
                .build(),
        )
        session.setQueue(value.automotiveQueue().mapIndexed { index, item ->
            MediaSessionCompat.QueueItem(item.description(), item.queueIndex?.toLong() ?: index.toLong())
        })
        session.setQueueTitle(labels?.queueTitle)
    }

    private fun publishPlaybackState(value: NaviampExternalPlaybackSnapshot) {
        session.setExtras(Bundle().apply {
            putBoolean(MediaConstants.SESSION_EXTRAS_KEY_SLOT_RESERVATION_SKIP_TO_PREV, value.reserveTransportSlots)
            putBoolean(MediaConstants.SESSION_EXTRAS_KEY_SLOT_RESERVATION_SKIP_TO_NEXT, value.reserveTransportSlots)
        })
        session.setPlaybackState(playbackState(value))
        session.setShuffleMode(
            if (value.shuffleActive) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE,
        )
        session.setRepeatMode(
            when (value.repeatMode) {
                NaviampRepeatMode.Off -> PlaybackStateCompat.REPEAT_MODE_NONE
                NaviampRepeatMode.Queue -> PlaybackStateCompat.REPEAT_MODE_ALL
                NaviampRepeatMode.Track -> PlaybackStateCompat.REPEAT_MODE_ONE
            },
        )
        session.isActive = value.shouldRetainPlaybackService
    }

    private fun playbackState(value: NaviampExternalPlaybackSnapshot): PlaybackStateCompat =
        PlaybackStateCompat.Builder()
            .setActions(value.androidPlaybackActions())
            .apply {
                value.customActions.forEach { action ->
                    val label = labels?.actions?.get(action) ?: return@forEach
                    addCustomAction(action.androidCustomActionId(), label, action.androidCustomActionIcon())
                }
            }
            .setState(
                when (value.state) {
                    NaviampExternalPlaybackState.Idle -> PlaybackStateCompat.STATE_STOPPED
                    NaviampExternalPlaybackState.Loading -> PlaybackStateCompat.STATE_BUFFERING
                    NaviampExternalPlaybackState.Playing -> PlaybackStateCompat.STATE_PLAYING
                    NaviampExternalPlaybackState.Paused -> PlaybackStateCompat.STATE_PAUSED
                },
                value.positionMillis ?: PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN,
                if (value.state == NaviampExternalPlaybackState.Playing) 1f else 0f,
            )
            .setActiveQueueItemId(value.currentQueueIndex.toLong())
            .build()

    private var lastHeadsetToggleAt = 0L
    private val forkNoisyReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            if (intent?.action != android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            if (app.naviamp.domain.settings.ForkPrefs.read("pause_on_disconnect") == "0") return
            attachBridge()
            val active = bridge ?: return
            val snap = active.snapshot()
            if (snap.localPlayback && snap.state != NaviampExternalPlaybackState.Idle) active.pause()
        }
    }
    private var forkAudioCallbackSince = 0L
    /** Nazmo 83: coche sin Android Auto, por el nombre de su Bluetooth; así no hace falta permiso ni GPS. */
    private fun forkCheckCarSound() {
        app.naviamp.domain.sonicautoplay.ForkTaste.carSound = runCatching {
            getSystemService(android.media.AudioManager::class.java).getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP &&
                    app.naviamp.domain.sonicautoplay.ForkTaste.soundsLikeCar(it.productName?.toString().orEmpty())
            }
        }.getOrDefault(false)
    }
    private val forkAudioCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>?) = forkCheckCarSound()
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>?) {
            forkCheckCarSound()
            // Al registrarse llegan los dispositivos que ya estaban: se ignoran los 3 primeros segundos.
            if (android.os.SystemClock.elapsedRealtime() - forkAudioCallbackSince < 3_000L) return
            if (app.naviamp.domain.settings.ForkPrefs.read("resume_on_connect") != "1") return
            val headphones = addedDevices.orEmpty().any {
                it.isSink && it.type in setOf(
                    android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
                    26, // TYPE_BLE_HEADSET (Android 12)
                )
            }
            if (!headphones) return
            attachBridge()
            val active = bridge ?: return
            // Un poco de espera: el sistema tarda en pasar el audio a los cascos.
            android.os.Handler(mainLooper).postDelayed({
                if (active.snapshot().state == NaviampExternalPlaybackState.Paused) active.play()
            }, 1_200L)
        }
    }
    private var headsetPresses = 0
    private val headsetPressHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val headsetPressRunnable = Runnable {
        val presses = headsetPresses
        headsetPresses = 0
        when {
            presses >= 3 -> bridge?.previous()
            presses == 2 -> bridge?.next()
            else -> headsetToggle()
        }
    }

    /**
     * Nazmo: play/pausa de cascos como interruptor. Si suena → pausa; si no → reanuda. Una pulsación puede
     * llegar dos veces (tecla + orden AVRCP): las repetidas en menos de 450 ms se ignoran para no deshacerla.
     * [wanted] es lo que pidió quien llama (play o pause); si ya está así, se hace lo contrario.
     */
    private fun headsetToggle(wanted: NaviampExternalPlaybackState? = null) {
        attachBridge()
        val active = bridge ?: return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastHeadsetToggleAt < 450L) return
        lastHeadsetToggleAt = now
        val playing = active.snapshot().state == NaviampExternalPlaybackState.Playing
        when {
            wanted == NaviampExternalPlaybackState.Playing && !playing -> active.play()
            wanted == NaviampExternalPlaybackState.Paused && playing -> active.pause()
            playing -> active.pause()
            else -> active.play()
        }
    }

    private fun mediaSessionCallback() = object : MediaSessionCompat.Callback() {
        // Fork (Nazmo): las teclas de play/pausa de los cascos se atienden aquí, al momento y según el
        // estado real de la app. La lógica por defecto espera un doble toque y decide con el último
        // estado publicado, que a veces se queda viejo: se podía pausar pero no volver a darle a play.
        override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
            @Suppress("DEPRECATION")
            val event = mediaButtonEvent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT)
                ?: return super.onMediaButtonEvent(mediaButtonEvent)
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY,
                KeyEvent.KEYCODE_MEDIA_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_HEADSETHOOK,
                -> {
                    // Nazmo (v38): TODAS las teclas de play/pausa funcionan como interruptor (si suena,
                    // pausa; si está parada, reanuda). Los cascos Bluetooth a veces mandan "pausa" otra vez
                    // porque creen que sigue sonando, y antes se ignoraba: pausaba pero no reanudaba.
                    if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                        attachBridge()
                        if (bridge == null) return false
                        if ((event.keyCode == KeyEvent.KEYCODE_HEADSETHOOK || event.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) &&
                            app.naviamp.domain.settings.ForkPrefs.read("headset_multi") == "1"
                        ) {
                            // v42: cascos de un botón: 1 = play/pausa, 2 = siguiente, 3 = anterior.
                            headsetPresses++
                            headsetPressHandler.removeCallbacks(headsetPressRunnable)
                            headsetPressHandler.postDelayed(headsetPressRunnable, 400L)
                        } else {
                            headsetToggle()
                        }
                    }
                    return true
                }
            }
            return super.onMediaButtonEvent(mediaButtonEvent)
        }

        // Nazmo (v38): los cascos Bluetooth (AVRCP) llaman aquí directamente; también como interruptor.
        override fun onPlay() = headsetToggle(wanted = NaviampExternalPlaybackState.Playing)
        override fun onPause() = headsetToggle(wanted = NaviampExternalPlaybackState.Paused)
        override fun onStop() = bridge?.stop() ?: Unit
        override fun onSkipToPrevious() = bridge?.previous() ?: Unit
        override fun onSkipToNext() = bridge?.next() ?: Unit
        override fun onSkipToQueueItem(id: Long) = bridge?.selectQueueItem(id.toInt()) ?: Unit
        override fun onSeekTo(pos: Long) = bridge?.seekTo(pos) ?: Unit
        override fun onRewind() = bridge?.rewind() ?: Unit
        override fun onFastForward() = bridge?.fastForward() ?: Unit
        override fun onSetShuffleMode(shuffleMode: Int) {
            bridge?.setShuffleActive(shuffleMode != PlaybackStateCompat.SHUFFLE_MODE_NONE)
        }
        override fun onSetRepeatMode(repeatMode: Int) {
            val requested = when (repeatMode) {
                PlaybackStateCompat.REPEAT_MODE_ONE -> NaviampRepeatMode.Track
                PlaybackStateCompat.REPEAT_MODE_ALL,
                PlaybackStateCompat.REPEAT_MODE_GROUP,
                -> NaviampRepeatMode.Queue
                else -> NaviampRepeatMode.Off
            }
            bridge?.setRepeatMode(requested)
        }
        override fun onCustomAction(action: String, extras: Bundle?) {
            when (action) {
                CustomActionRadio -> bridge?.startRadio()
                CustomActionFavorite -> bridge?.toggleFavorite()
                CustomActionShuffle -> bridge?.toggleShuffle()
                CustomActionRepeat -> bridge?.cycleRepeatMode()
            }
        }
        override fun onPlayFromMediaId(mediaId: String, extras: Bundle?) {
            bridge?.playMediaId(mediaId)
        }
        override fun onPlayFromSearch(query: String, extras: Bundle?) {
            bridge?.playSearch(query)
        }
    }

    private suspend fun children(parentId: String): MutableList<MediaBrowserCompat.MediaItem> =
        bridge?.browseChildren(parentId).orEmpty().map { item ->
            if (item.playable) playableItem(item) else browsableItem(item.mediaId, item.title, item.subtitle)
        }.toMutableList()

    // Every notification built below has MediaStyle and this service's MediaSession token.
    // Android exempts media-session notifications from POST_NOTIFICATIONS, including updates.
    // https://developer.android.com/develop/ui/compose/notifications/notification-permission#media-sessions
    @SuppressLint("NotificationPermission")
    private fun updateMediaNotification(value: NaviampExternalPlaybackSnapshot) {
        // Nazmo (v52): mientras suena, volver a primer plano para que la notificación no se pueda quitar.
        if (value.state == NaviampExternalPlaybackState.Playing) {
            val ok = runCatching { startForeground(NotificationId, notification(value)) }.isSuccess
            if (ok) return
        }
        getSystemService(NotificationManager::class.java).notify(NotificationId, notification(value))
    }

    private fun notification(value: NaviampExternalPlaybackSnapshot): Notification {
        val current = value.current
        val playPause = if (value.state == NaviampExternalPlaybackState.Playing) {
            notificationAction(ActionPlayPause, android.R.drawable.ic_media_pause, transportLabel(NaviampExternalTransportLabel.Pause))
        } else {
            notificationAction(ActionPlayPause, android.R.drawable.ic_media_play, transportLabel(NaviampExternalTransportLabel.Play))
        }
        return Notification.Builder(this, NotificationChannelId)
            .setContentTitle(current?.title ?: "Nazmo")
            .setContentText(current?.subtitle ?: labels?.playback.orEmpty())
            .setSubText(current?.description?.takeIf(String::isNotBlank))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(contentIntent())
            .setDeleteIntent(servicePendingIntent(ActionStop, 5))
            .addAction(notificationAction(ActionPrevious, android.R.drawable.ic_media_previous, transportLabel(NaviampExternalTransportLabel.Previous)))
            .addAction(playPause)
            .addAction(notificationAction(ActionNext, android.R.drawable.ic_media_next, transportLabel(NaviampExternalTransportLabel.Next)))
            .addAction(
                notificationAction(
                    ActionFavorite,
                    if (value.favorite) R.drawable.ic_favorite_filled_24 else R.drawable.ic_favorite_24,
                    labels?.actions?.get(
                        if (value.favorite) NaviampExternalPlaybackAction.Unfavorite else NaviampExternalPlaybackAction.Favorite,
                    ).orEmpty(),
                ),
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken.token as android.media.session.MediaSession.Token)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .setOngoing(value.state == NaviampExternalPlaybackState.Playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build().also {
                if (value.state == NaviampExternalPlaybackState.Playing) {
                    it.flags = it.flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
                }
            }
    }

    private fun transportLabel(label: NaviampExternalTransportLabel): String = labels?.transport?.get(label).orEmpty()

    private fun notificationAction(action: String, icon: Int, title: String): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(this, icon),
            title,
            servicePendingIntent(action, action.hashCode()),
        ).build()

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this,
            requestCode,
            naviampPlaybackServiceIntent(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun contentIntent(): PendingIntent {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(Intent.ACTION_MAIN).setPackage(packageName)
        launch.putExtra(IntentExtraOpenNowPlaying, true)
        return PendingIntent.getActivity(
            this,
            0,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun releaseForeground() {
        presentation.release()
    }

    // A foreground notification needs its channel before the shared labels load. On a first install
    // the app name holds its place; describeNotificationChannel renames it in the selected language.
    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(NotificationChannelId) == null) {
            createNotificationChannel(applicationInfo.loadLabel(packageManager), null)
        }
    }

    // Re-creating a channel with the same ID updates its name and description in system settings.
    private fun describeNotificationChannel(labels: NaviampExternalPlaybackLabels) {
        if (labels.playback.isNotBlank()) createNotificationChannel(labels.playback, labels.notificationChannelDescription)
    }

    private fun createNotificationChannel(name: CharSequence, description: String?) {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(NotificationChannelId, name, NotificationManager.IMPORTANCE_LOW).apply {
                this.description = description
                setShowBadge(false)
            },
        )
    }

    private fun NaviampExternalMediaItem.description(): MediaDescriptionCompat =
        MediaDescriptionCompat.Builder()
            .setMediaId(mediaId)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setDescription(this.description)
            .apply {
                artworkUrl?.let { setIconUri(AndroidNaviampArtworkProvider.uriFor(this@AndroidNaviampPlaybackService, it)) }
            }
            .build()

    private fun playableItem(item: NaviampExternalMediaItem) = MediaBrowserCompat.MediaItem(
        item.description(),
        MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
    )

    private fun browsableItem(id: String, title: String, subtitle: String) = MediaBrowserCompat.MediaItem(
        MediaDescriptionCompat.Builder().setMediaId(id).setTitle(title).setSubtitle(subtitle).build(),
        MediaBrowserCompat.MediaItem.FLAG_BROWSABLE,
    )

    private fun MutableList<MediaBrowserCompat.MediaItem>.paginated(options: Bundle): MutableList<MediaBrowserCompat.MediaItem> {
        val page = options.getInt(MediaBrowserCompat.EXTRA_PAGE, -1)
        val size = options.getInt(MediaBrowserCompat.EXTRA_PAGE_SIZE, -1)
        if (page < 0 || size <= 0) return this
        val start = page * size
        if (start !in indices) return mutableListOf()
        return subList(start, (start + size).coerceAtMost(this.size)).toMutableList()
    }

    companion object {
        internal const val ActionRefresh = "app.naviamp.android.v2.action.REFRESH_PLAYBACK"
        internal const val IntentExtraForegroundStart = "app.naviamp.android.v2.extra.FOREGROUND_START"
        internal const val ActionReleaseForeground = "app.naviamp.android.v2.action.RELEASE_FOREGROUND"
        internal const val ActionPlayPause = "app.naviamp.android.v2.action.PLAY_PAUSE"
        private const val ActionPrevious = "app.naviamp.android.v2.action.PREVIOUS"
        private const val ActionNext = "app.naviamp.android.v2.action.NEXT"
        private const val ActionFavorite = "app.naviamp.android.v2.action.FAVORITE"
        private const val ActionStop = "app.naviamp.android.v2.action.STOP"
        private const val NotificationChannelId = "naviamp-playback-v2"
        private const val NotificationId = 2001
        private const val MediaSessionTag = "NaviampCorePlayback"
        internal const val CustomActionRadio = "app.naviamp.action.START_RADIO"
        internal const val CustomActionFavorite = "app.naviamp.action.FAVORITE"
        internal const val CustomActionShuffle = "app.naviamp.action.SHUFFLE"
        internal const val CustomActionRepeat = "app.naviamp.action.REPEAT"

        fun refreshIntent(context: Context): Intent = context.naviampPlaybackServiceIntent(ActionRefresh)
        fun foregroundStartIntent(context: Context): Intent =
            refreshIntent(context).putExtra(IntentExtraForegroundStart, true)
        fun releaseForegroundIntent(context: Context): Intent =
            context.naviampPlaybackServiceIntent(ActionReleaseForeground)
    }
}

/** Only Android's MediaSession ABI constants belong here; availability/priority are in Core. */
internal fun NaviampExternalPlaybackSnapshot.androidPlaybackActions(): Long = transportActions.fold(0L) { flags, action ->
    flags or when (action) {
        NaviampExternalTransportAction.PlayFromMediaId -> PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID
        NaviampExternalTransportAction.PlayFromSearch -> PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH
        NaviampExternalTransportAction.PlayPause -> PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE
        NaviampExternalTransportAction.Stop -> PlaybackStateCompat.ACTION_STOP
        NaviampExternalTransportAction.Seek -> PlaybackStateCompat.ACTION_SEEK_TO or PlaybackStateCompat.ACTION_REWIND or PlaybackStateCompat.ACTION_FAST_FORWARD
        NaviampExternalTransportAction.Previous -> PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
        NaviampExternalTransportAction.Next -> PlaybackStateCompat.ACTION_SKIP_TO_NEXT
        NaviampExternalTransportAction.SelectQueueItem -> PlaybackStateCompat.ACTION_SKIP_TO_QUEUE_ITEM
        NaviampExternalTransportAction.Shuffle -> PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE
        NaviampExternalTransportAction.Repeat -> PlaybackStateCompat.ACTION_SET_REPEAT_MODE
    }
}

internal fun NaviampExternalPlaybackAction.androidCustomActionId(): String = when (this) {
    NaviampExternalPlaybackAction.StartRadio -> AndroidNaviampPlaybackService.CustomActionRadio
    NaviampExternalPlaybackAction.Favorite, NaviampExternalPlaybackAction.Unfavorite -> AndroidNaviampPlaybackService.CustomActionFavorite
    NaviampExternalPlaybackAction.ShuffleOn, NaviampExternalPlaybackAction.ShuffleOff -> AndroidNaviampPlaybackService.CustomActionShuffle
    NaviampExternalPlaybackAction.RepeatOff, NaviampExternalPlaybackAction.RepeatQueue, NaviampExternalPlaybackAction.RepeatTrack -> AndroidNaviampPlaybackService.CustomActionRepeat
}

internal fun NaviampExternalPlaybackAction.androidCustomActionIcon(): Int = when (this) {
    NaviampExternalPlaybackAction.StartRadio -> R.drawable.ic_radio_24
    NaviampExternalPlaybackAction.Favorite -> R.drawable.ic_favorite_24
    NaviampExternalPlaybackAction.Unfavorite -> R.drawable.ic_favorite_filled_24
    NaviampExternalPlaybackAction.ShuffleOn, NaviampExternalPlaybackAction.ShuffleOff -> R.drawable.ic_shuffle_24
    NaviampExternalPlaybackAction.RepeatOff -> R.drawable.ic_repeat_off_24
    NaviampExternalPlaybackAction.RepeatQueue -> R.drawable.ic_repeat_24
    NaviampExternalPlaybackAction.RepeatTrack -> R.drawable.ic_repeat_one_24
}
