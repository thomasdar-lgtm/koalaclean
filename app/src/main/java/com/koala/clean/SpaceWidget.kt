package com.koala.clean

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget d'accueil : espace libre, barre de remplissage ; un appui ouvre Koalaclean. */
class SpaceWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val v = views(ctx, runCatching { Sys.space() }.getOrNull())
        ids.forEach { mgr.updateAppWidget(it, v) }
    }

    companion object {
        fun views(ctx: Context, sp: Space?): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget)
            if (sp != null && sp.total > 0) {
                v.setTextViewText(R.id.w_free, "${fmtSize(sp.free)} libres")
                v.setProgressBar(R.id.w_bar, 1000, (sp.used * 1000 / sp.total).toInt(), false)
                v.setTextViewText(R.id.w_used, "${fmtSize(sp.used)} utilisés sur ${fmtSize(sp.total)}")
            }
            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        /** Met à jour les widgets posés sur l'accueil (après un nettoyage, par exemple). */
        fun refresh(ctx: Context, sp: Space? = runCatching { Sys.space() }.getOrNull()) {
            val mgr = AppWidgetManager.getInstance(ctx) ?: return
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, SpaceWidget::class.java))
            if (ids.isEmpty()) return
            val v = views(ctx, sp)
            ids.forEach { mgr.updateAppWidget(it, v) }
        }
    }
}
