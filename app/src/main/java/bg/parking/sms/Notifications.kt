package bg.parking.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Ongoing status notification with a countdown, plus alerts for failures and the end of parking. */
object Notifications {
    private const val CHANNEL_STATUS = "status"
    private const val CHANNEL_ALERTS = "alerts"
    private const val ID_STATUS = 1
    private const val ID_ALERT = 2

    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun ensureChannels(c: Context) {
        manager(c).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_STATUS, "Parking status", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Remaining time while parking is running"
                },
                NotificationChannel(CHANNEL_ALERTS, "Parking alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Failed SMS and parking that is about to end"
                },
            )
        )
    }

    private fun allowed(c: Context) = Build.VERSION.SDK_INT < 33 ||
        c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun action(c: Context, action: String, label: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            c, action.hashCode(), Intent(c, ActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, label, pi).build()
    }

    /** Shows, updates or removes the ongoing status notification. */
    fun update(c: Context) {
        val s = Plan.state(c)
        val now = System.currentTimeMillis()
        if (!s.isOngoing(now) || !allowed(c)) {
            manager(c).cancel(ID_STATUS)
            return
        }
        ensureChannels(c)
        val zoneLabel = s.baseZone?.label ?: "Parking"
        val text = when {
            s.scheduled -> "Starts ${formatDayTime(s.nextAt, now)} · ${s.slots.size} h"
            s.active -> "Paid until ${formatTime(s.paidEnd)} · next SMS ${formatTime(s.nextAt)}"
            else -> "Paid until ${formatTime(s.paidEnd)}"
        }
        val builder = Notification.Builder(c, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("$zoneLabel · ${s.plate}")
            .setContentText(text)
            .setContentIntent(openApp(c))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
        if (!s.scheduled) {
            builder.setWhen(s.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        }
        if (!s.active) builder.setTimeoutAfter((s.paidEnd - now).coerceAtLeast(1))
        if (s.nextExtension(now) != null) builder.addAction(action(c, ActionReceiver.ACTION_EXTEND, "+1 hour"))
        if (s.active) builder.addAction(action(c, ActionReceiver.ACTION_STOP, if (s.scheduled) "Cancel" else "Stop"))
        manager(c).notify(ID_STATUS, builder.build())
    }

    fun failure(c: Context, zone: Zone, error: String?) {
        if (!allowed(c)) return
        ensureChannels(c)
        manager(c).notify(
            ID_ALERT,
            Notification.Builder(c, CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher_fg)
                .setContentTitle("SMS to ${zone.number} failed")
                .setContentText("This hour is not paid${error?.let { " ($it)" } ?: ""}. Open the app to check.")
                .setContentIntent(openApp(c))
                .setAutoCancel(true)
                .build()
        )
    }

    /** Sent shortly before the last paid hour runs out. */
    fun reminder(c: Context) {
        val s = Plan.state(c)
        val now = System.currentTimeMillis()
        if (s.active || now >= s.paidEnd || !allowed(c)) return
        ensureChannels(c)
        val builder = Notification.Builder(c, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle("Parking ends at ${formatTime(s.paidEnd)}")
            .setContentText("${formatDuration(s.paidEnd - now)} left for ${s.plate}")
            .setContentIntent(openApp(c))
            .setAutoCancel(true)
            .setTimeoutAfter(s.paidEnd - now)
        if (s.nextExtension(now) != null) builder.addAction(action(c, ActionReceiver.ACTION_EXTEND, "+1 hour"))
        manager(c).notify(ID_ALERT, builder.build())
    }

    fun dismissAlert(c: Context) = manager(c).cancel(ID_ALERT)
}
