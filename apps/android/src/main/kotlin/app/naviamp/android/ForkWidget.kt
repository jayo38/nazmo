package app.naviamp.android

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews

/** Nazmo (v52): widget de pantalla de inicio estilo Spotify (carátula, título, artista, anterior/play/siguiente). */
class ForkWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val last = lastState
        manager.updateAppWidget(ids, views(context, last))
    }

    data class State(
        val title: String,
        val artist: String,
        val playing: Boolean,
        val art: Uri?,
        val prev: PendingIntent?,
        val play: PendingIntent?,
        val next: PendingIntent?,
        val open: PendingIntent?,
    )

    companion object {
        const val ExtraFromWidget = "app.naviamp.android.v2.extra.FROM_WIDGET"

        /** Play/pausa que funciona aunque la app esté cerrada: arranca el servicio en primer plano. */
        fun playIntent(context: Context): PendingIntent {
            val i = Intent(context, AndroidNaviampPlaybackService::class.java)
                .setAction(AndroidNaviampPlaybackService.ActionPlayPause)
                .putExtra(AndroidNaviampPlaybackService.IntentExtraForegroundStart, true)
                .putExtra(ExtraFromWidget, true)
            return PendingIntent.getForegroundService(
                context, 62, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        @Volatile private var lastState: State? = null
        @Volatile private var loadingUntil = 0L
        private const val LoadingMaxMs = 15_000L

        private fun isLoading(state: State?): Boolean =
            state?.playing != true && System.currentTimeMillis() < loadingUntil

        /** Nazmo (v54): al pulsar play, mostrar "cargando" al momento (tope 15 s). */
        fun startLoading(context: Context) {
            if (lastState?.playing == true) return
            loadingUntil = System.currentTimeMillis() + LoadingMaxMs
            refresh(context)
            android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed({ refresh(context) }, LoadingMaxMs + 200)
        }

        private fun refresh(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, ForkWidget::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, lastState))
            }
        }

        fun push(context: Context, state: State) {
            val wasLoading = isLoading(lastState)
            if (state.playing) loadingUntil = 0L
            if (state == lastState && wasLoading == isLoading(state)) return
            lastState = state
            refresh(context)
        }

        private fun views(context: Context, state: State?): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.fork_widget)
            val open = state?.open ?: run {
                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                    ?: Intent(Intent.ACTION_MAIN).setPackage(context.packageName)
                PendingIntent.getActivity(context, 77, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            v.setTextViewText(R.id.fork_widget_title, state?.title?.takeIf(String::isNotBlank) ?: "Nazmo")
            v.setTextViewText(R.id.fork_widget_artist, state?.artist.orEmpty())
            v.setImageViewResource(
                R.id.fork_widget_play,
                if (state?.playing == true) R.drawable.fork_widget_pause else R.drawable.fork_widget_play,
            )
            val loading = isLoading(state)
            v.setViewVisibility(R.id.fork_widget_loading, if (loading) android.view.View.VISIBLE else android.view.View.GONE)
            if (loading) v.setImageViewResource(R.id.fork_widget_play, R.drawable.fork_widget_play_empty)
            if (state?.art != null) v.setImageViewUri(R.id.fork_widget_art, state.art)
            else v.setImageViewResource(R.id.fork_widget_art, R.mipmap.ic_launcher)
            v.setOnClickPendingIntent(R.id.fork_widget_root, open)
            v.setOnClickPendingIntent(R.id.fork_widget_prev, state?.prev ?: open)
            val playPi = state?.play ?: playIntent(context)
            v.setOnClickPendingIntent(R.id.fork_widget_play, playPi)
            v.setOnClickPendingIntent(R.id.fork_widget_play_box, playPi)
            v.setOnClickPendingIntent(R.id.fork_widget_loading, playPi)
            v.setOnClickPendingIntent(R.id.fork_widget_next, state?.next ?: open)
            return v
        }
    }
}
