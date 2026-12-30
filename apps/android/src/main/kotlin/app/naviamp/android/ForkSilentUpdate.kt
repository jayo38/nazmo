package app.naviamp.android

import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import app.naviamp.domain.settings.ForkPrefs
import java.io.File

/**
 * Nazmo (v78): se actualiza sola. Android 12 o más deja que una app se actualice a sí misma sin preguntar si ya
 * tiene el permiso de «instalar apps desconocidas». La versión descargada se instala un rato después de salir
 * de la app, porque al instalar Android la cierra; nunca mientras suena, se envía a la tele o va en el coche.
 */
internal object ForkSilentUpdate {
    private const val Prefs = "nazmo_actualizar"
    private const val KeyFile = "archivo"
    private const val KeyFailed = "fallo"
    private const val KeyByUser = "a_mano"
    const val ActionTry = "app.naviamp.android.ACTUALIZAR"
    const val ActionStatus = "app.naviamp.android.ACTUALIZACION_ESTADO"
    private const val WaitMillis = 30L * 1000
    private const val BusyWaitMillis = 30L * 60 * 1000

    private var visible = false

    private fun prefs(context: Context) = context.getSharedPreferences(Prefs, Context.MODE_PRIVATE)

    /** Android la dejaría instalar sin preguntar. */
    fun possible(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 31 && context.packageManager.canRequestPackageInstalls()

    /** Puede ir sola: ajuste encendido, permiso dado, y si hay que descargar, wifi o datos móviles permitidos. */
    fun allowed(context: Context, apkName: String, downloaded: Boolean): Boolean =
        possible(context) && ForkPrefs.read(app.naviamp.ui.ForkUpdate.AutoKey) != "0" &&
            prefs(context).getString(KeyFailed, null) != apkName &&
            (downloaded || ForkPrefs.read(app.naviamp.ui.ForkUpdate.MeteredKey) != "0" || context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false)

    /** Versión descargada: queda esperando a que se deje de usar la app. */
    fun ready(context: Context, apk: File) {
        prefs(context).edit().putString(KeyFile, apk.path).apply()
        if (!visible) schedule(context, WaitMillis)
    }

    fun onVisible(context: Context, now: Boolean) {
        visible = now
        if (now) alarms(context)?.cancel(tryIntent(context)) else if (waiting(context) != null) schedule(context, WaitMillis)
    }

    private fun waiting(context: Context): File? =
        prefs(context).getString(KeyFile, null)?.let(::File)?.takeIf { it.exists() }

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    private fun tryIntent(context: Context) = PendingIntent.getBroadcast(
        context, 7801, Intent(context, ForkUpdateReceiver::class.java).setAction(ActionTry),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun schedule(context: Context, wait: Long) {
        alarms(context)?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + wait, tryIntent(context))
    }

    /** Ha pasado el rato sin usar la app. */
    fun tryNow(context: Context) {
        val apk = waiting(context) ?: return
        if (visible || !allowed(context, apk.name, downloaded = true)) return
        if (inUse(context)) schedule(context, BusyWaitMillis) else runCatching { install(context, apk, byUser = false) }
    }

    @Suppress("DEPRECATION")
    fun inUse(context: Context): Boolean =
        // Para servicios propios sigue funcionando: sonando o enviando a la tele hay uno en primer plano.
        context.getSystemService(ActivityManager::class.java)?.getRunningServices(100).orEmpty()
            .any { it.foreground && it.service.packageName == context.packageName } || inCar(context)

    private fun inCar(context: Context): Boolean = runCatching {
        context.contentResolver.query(Uri.parse("content://androidx.car.app.connection"), arrayOf("CarConnectionState"), null, null, null)?.use {
            it.moveToNext() && it.getInt(0) != 0
        } == true
    }.getOrDefault(false)

    /** Entrega el APK a Android. Solo lo acepta si lleva la misma firma que Nazmo. */
    fun install(context: Context, apk: File, byUser: Boolean) {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("nazmo", 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                prefs(context).edit().putString(KeyFile, apk.path).putBoolean(KeyByUser, byUser).commit()
                val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(
                    context, 7802, Intent(context, ForkUpdateReceiver::class.java).setAction(ActionStatus),
                    PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                ).intentSender)
            }
        } catch (error: Throwable) {
            runCatching { installer.abandonSession(id) }
            throw error
        }
    }

    fun onStatus(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_SUCCESS) return
        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && visible && confirm != null) {
            runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        // Bloqueada por Play Protect también llega como «cancelada»: la próxima vez se pregunta como siempre,
        // para no repetir el bloqueo cada vez que se sale de la app.
        prefs(context).edit().putString(KeyFailed, waiting(context)?.name).remove(KeyFile).apply()
        if (visible)
            app.naviamp.ui.ForkUpdate.status = "No se pudo instalar. Pulsa «Actualizar» otra vez."
    }

    /** La instalación normal de Android, si la directa ha fallado con esta versión. */
    fun failedBefore(context: Context, apk: File) = prefs(context).getString(KeyFailed, null) == apk.name

    /** Primer arranque tras actualizar. Si se pidió a mano, avisa: Android ha cerrado la app. */
    fun onReplaced(context: Context) {
        val byUser = prefs(context).getBoolean(KeyByUser, false)
        waiting(context)?.delete()
        prefs(context).edit().clear().apply()
        if (!byUser) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("nazmo_actualizada", "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT))
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
            manager.notify(7803, android.app.Notification.Builder(context, "nazmo_actualizada")
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Nazmo está actualizada").setContentText("Toca para abrirla")
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(context, 7803, open, PendingIntent.FLAG_IMMUTABLE)).build())
        }
    }
}

class ForkUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> ForkSilentUpdate.onReplaced(app)
            ForkSilentUpdate.ActionStatus -> ForkSilentUpdate.onStatus(app, intent)
            ForkSilentUpdate.ActionTry -> {
                val pending = goAsync()
                Thread { try { ForkSilentUpdate.tryNow(app) } finally { pending.finish() } }.start()
            }
        }
    }
}
