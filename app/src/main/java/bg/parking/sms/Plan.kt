package bg.parking.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.telephony.SmsManager

/** Sofia parking zones and the SMS short number used to pay for one hour in each. */
enum class Zone(val number: String, val label: String, val maxHours: Int) {
    GREEN("1303", "Green zone", 10),
    BLUE("1302", "Blue zone", 2);

    companion object {
        fun ofNumber(number: String) = entries.first { it.number == number }
    }
}

enum class SmsStatus { SENDING, SENT, FAILED }

/** One scheduled SMS: which zone it pays for, plus its send time and result once it has gone out. */
data class Slot(val zone: Zone, val time: Long?, val status: SmsStatus?, val error: String?)

/** Snapshot of the persisted schedule, read by the UI. */
data class PlanState(
    val active: Boolean,
    val plate: String,
    val slots: List<Slot>,
    val nextIndex: Int,
    val nextAt: Long,
)

/**
 * Sends one SMS per hour for the chosen duration.
 *
 * The green zone allows at most 4 consecutive hours, so longer stays insert one blue-zone
 * hour after every 4 green hours (e.g. 9 h = 4 green, 1 blue, 4 green).
 */
object Plan {
    const val INTERVAL_MS = 60 * 60_000L
    private const val GREEN_MAX_CONSECUTIVE = 4

    fun sequence(zone: Zone, hours: Int): List<Zone> = List(hours) { i ->
        if (zone == Zone.GREEN && i % (GREEN_MAX_CONSECUTIVE + 1) == GREEN_MAX_CONSECUTIVE) Zone.BLUE else zone
    }

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("plan", Context.MODE_PRIVATE)

    fun state(c: Context): PlanState {
        val p = prefs(c)
        val zones = p.getString("sequence", "").orEmpty().split(',').filter { it.isNotBlank() }.map(Zone::ofNumber)
        val slots = zones.mapIndexed { i, z ->
            Slot(
                zone = z,
                time = p.getLong("time$i", 0).takeIf { it > 0 },
                status = p.getString("status$i", null)?.let(SmsStatus::valueOf),
                error = p.getString("error$i", null),
            )
        }
        return PlanState(
            active = p.getBoolean("active", false),
            plate = p.getString("plate", "").orEmpty(),
            slots = slots,
            nextIndex = p.getInt("step", 0),
            nextAt = p.getLong("nextAt", 0),
        )
    }

    fun start(c: Context, plate: String, zones: List<Zone>) {
        prefs(c).edit().clear()
            .putString("plate", plate)
            .putString("sequence", zones.joinToString(",") { it.number })
            .putInt("step", 0)
            .putBoolean("active", true)
            .commit()
        sendStep(c)
    }

    fun stop(c: Context) {
        alarmManager(c).cancel(alarmIntent(c))
        prefs(c).edit().putBoolean("active", false).putLong("nextAt", 0).commit()
    }

    /** Sends the current SMS and schedules the next one. */
    @Synchronized
    fun sendStep(c: Context) {
        val p = prefs(c)
        if (!p.getBoolean("active", false)) return
        val zones = state(c).slots.map { it.zone }
        val i = p.getInt("step", 0)
        if (i >= zones.size) { stop(c); return }
        val now = System.currentTimeMillis()

        p.edit().putString("status$i", SmsStatus.SENDING.name).putLong("time$i", now).putInt("step", i + 1).commit()

        try {
            val sentPi = PendingIntent.getBroadcast(
                c, 100 + i, Intent(c, SentReceiver::class.java).putExtra("i", i),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            smsManager(c).sendTextMessage(zones[i].number, null, p.getString("plate", ""), sentPi, null)
        } catch (e: Exception) {
            p.edit().putString("status$i", SmsStatus.FAILED.name).putString("error$i", e.message).commit()
        }

        if (i + 1 < zones.size) {
            val next = now + INTERVAL_MS
            p.edit().putLong("nextAt", next).commit()
            schedule(c, next)
        } else {
            p.edit().putBoolean("active", false).putLong("nextAt", 0).commit()
        }
    }

    fun schedule(c: Context, at: Long) {
        val am = alarmManager(c)
        val pi = alarmIntent(c)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            val show = PendingIntent.getActivity(
                c, 1, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun alarmIntent(c: Context): PendingIntent = PendingIntent.getBroadcast(
        c, 0, Intent(c, AlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun alarmManager(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Suppress("DEPRECATION")
    private fun smsManager(c: Context): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
}
