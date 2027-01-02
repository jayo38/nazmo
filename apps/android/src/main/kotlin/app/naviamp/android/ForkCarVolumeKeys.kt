package app.naviamp.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.Uri
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.content.ContextCompat
import androidx.media.VolumeProviderCompat
import app.naviamp.domain.playback.ForkCarVolume
import app.naviamp.domain.sonicautoplay.ForkTaste
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Nazmo (v77): con Android Auto conectado, las teclas de volumen del móvil mueven el volumen de Nazmo.
 * El del coche sigue yendo aparte con sus botones. Al desconectar, todo vuelve a como estaba.
 */
internal class ForkCarVolumeKeys(
    private val context: Context,
    private val session: MediaSessionCompat,
    private val scope: CoroutineScope,
) {
    private var connected = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = check()
    }

    fun start() {
        runCatching {
            // El aviso lo manda la app Android Auto, no el sistema: tiene que ser «exported».
            ContextCompat.registerReceiver(context, receiver, IntentFilter(UpdatedAction), ContextCompat.RECEIVER_EXPORTED)
        }
        check()
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
        ForkCarVolume.release()
        ForkTaste.carScreen = false
    }

    private fun check() {
        scope.launch { apply(withContext(Dispatchers.IO) { projecting() }) }
    }

    private fun projecting(): Boolean = runCatching {
        context.contentResolver.query(Uri.parse("content://$Authority"), arrayOf(StateColumn), null, null, null)?.use {
            val column = it.getColumnIndex(StateColumn)
            column >= 0 && it.moveToNext() && it.getInt(column) == Projection
        } == true
    }.getOrDefault(false)

    private fun apply(now: Boolean) {
        if (now == connected) return
        connected = now
        ForkTaste.carScreen = now // Nazmo 83: la radio aprende qué se oye en el coche.
        ForkCarVolume.release()
        if (!now) {
            session.setPlaybackToLocal(AudioManager.STREAM_MUSIC)
            return
        }
        session.setPlaybackToRemote(object : VolumeProviderCompat(
            VOLUME_CONTROL_ABSOLUTE, ForkCarVolume.MaxLevel, ForkCarVolume.MaxLevel,
        ) {
            override fun onSetVolumeTo(volume: Int) {
                currentVolume = volume.coerceIn(0, ForkCarVolume.MaxLevel)
                ForkCarVolume.set(currentVolume)
            }
            override fun onAdjustVolume(direction: Int) = onSetVolumeTo(currentVolume + direction)
        })
    }

    private companion object {
        const val Authority = "androidx.car.app.connection"
        const val StateColumn = "CarConnectionState"
        const val UpdatedAction = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
        const val Projection = 2
    }
}
