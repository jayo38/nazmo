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

        fun push(context: Context, state: State) {
            if (state == lastState) return
            lastState = state
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, ForkWidget::class.java))
                if (ids.isNotEmpty()) manager.updateAppWidget(ids, views(context, state))
            }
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
            if (state?.art != null) v.setImageViewUri(R.id.fork_widget_art, state.art)
            else v.setImageViewResource(R.id.fork_widget_art, R.mipmap.ic_launcher)
            v.setOnClickPendingIntent(R.id.fork_widget_root, open)
            v.setOnClickPendingIntent(R.id.fork_widget_prev, state?.prev ?: open)
            v.setOnClickPendingIntent(R.id.fork_widget_play, state?.play ?: playIntent(context))
            v.setOnClickPendingIntent(R.id.fork_widget_next, state?.next ?: open)
            return v
        }
    }
}
