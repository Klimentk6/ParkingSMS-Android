package bg.parking.sms

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Home screen widget showing the current parking status; tapping it opens the app. */
class StatusWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, manager: AppWidgetManager, ids: IntArray) = updateAll(c)

    companion object {
        fun updateAll(c: Context) {
            val manager = AppWidgetManager.getInstance(c)
            val ids = manager.getAppWidgetIds(ComponentName(c, StatusWidget::class.java))
            if (ids.isEmpty()) return

            val s = Plan.state(c)
            val now = System.currentTimeMillis()
            val zone = s.baseZone
            val (title, detail, accent) = when {
                s.scheduled && zone != null ->
                    Triple("${zone.label} · ${s.plate}", "Starts ${formatDayTime(s.nextAt, now)}", zone.argb)
                s.isOngoing(now) && zone != null ->
                    Triple(
                        "${zone.label} · ${s.plate}",
                        "Paid until ${formatTime(s.paidEnd)}" + if (s.active) " · next ${formatTime(s.nextAt)}" else "",
                        zone.argb,
                    )
                else -> Triple("Not parking", "Tap to start", 0xFF8A93A6.toInt())
            }

            val open = PendingIntent.getActivity(
                c, 10, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(c.packageName, R.layout.widget_status).apply {
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_detail, detail)
                setInt(R.id.widget_accent, "setBackgroundColor", accent)
                setOnClickPendingIntent(R.id.widget_root, open)
            }
            manager.updateAppWidget(ids, views)
        }
    }
}

val Zone.argb: Int get() = if (this == Zone.GREEN) 0xFF2E9E5B.toInt() else 0xFF1E6FD9.toInt()
