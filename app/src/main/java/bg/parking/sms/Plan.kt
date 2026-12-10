package bg.parking.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.telephony.SmsManager

/** Графикът: 4 x 1303 (зелена), 1 x 1302 (синя), 4 x 1303 (зелена). Едно SMS на всеки интервал. */
object Plan {
    val NUMBERS = listOf("1303", "1303", "1303", "1303", "1302", "1303", "1303", "1303", "1303")
    const val ST_SENDING = "изпраща се…"
    const val ST_OK = "✓ изпратен"
    const val ST_FAIL = "✗ грешка"
    const val DEFAULT_INTERVAL = 58

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("plan", Context.MODE_PRIVATE)

    fun start(c: Context, plate: String, intervalMin: Int) {
        prefs(c).edit().apply {
            NUMBERS.indices.forEach { remove("status$it"); remove("time$it") }
            putString("plate", plate)
            putInt("interval", intervalMin)
            putInt("step", 0)
            putBoolean("active", true)
            putLong("nextAt", 0)
        }.commit()
        sendStep(c)
    }

    fun stop(c: Context) {
        alarmManager(c).cancel(alarmIntent(c))
        prefs(c).edit().putBoolean("active", false).putLong("nextAt", 0).commit()
    }

    /** Праща текущото SMS и насрочва следващото. */
    @Synchronized
    fun sendStep(c: Context) {
        val p = prefs(c)
        if (!p.getBoolean("active", false)) return
        val i = p.getInt("step", 0)
        if (i >= NUMBERS.size) { stop(c); return }
        val now = System.currentTimeMillis()

        p.edit().putString("status$i", ST_SENDING).putLong("time$i", now).putInt("step", i + 1).commit()

        try {
            val sentPi = PendingIntent.getBroadcast(
                c, 100 + i, Intent(c, SentReceiver::class.java).putExtra("i", i),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            smsManager(c).sendTextMessage(NUMBERS[i], null, p.getString("plate", ""), sentPi, null)
        } catch (e: Exception) {
            p.edit().putString("status$i", "$ST_FAIL (${e.message})").commit()
        }

        if (i + 1 < NUMBERS.size) {
            val next = now + p.getInt("interval", DEFAULT_INTERVAL) * 60_000L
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
