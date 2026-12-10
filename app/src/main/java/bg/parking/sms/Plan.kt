package bg.parking.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.telephony.SmsManager
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.EnumSet
import java.util.Locale

/** A weekly time window during which a zone is paid, e.g. Mon-Fri 08:30-19:30. */
data class PaidWindow(val days: Set<DayOfWeek>, val from: LocalTime, val to: LocalTime) {
    val daysLabel: String
        get() {
            val sorted = days.sorted()
            return if (sorted.size == 1) sorted.first().short() else "${sorted.first().short()}–${sorted.last().short()}"
        }

    val timeLabel: String get() = "${from.format(HHMM)}–${to.format(HHMM)}"
}

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private fun DayOfWeek.short() = getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
private val MON_FRI = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)
private val MON_SAT = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.SATURDAY)

/** Sofia parking zones, the SMS short number that pays for one hour, and when payment is required. */
enum class Zone(val number: String, val label: String, val maxHours: Int, val paidHours: List<PaidWindow>) {
    GREEN(
        "1303", "Green zone", 10,
        listOf(PaidWindow(MON_SAT, LocalTime.of(8, 30), LocalTime.of(20, 0))),
    ),
    BLUE(
        "1302", "Blue zone", 2,
        listOf(
            PaidWindow(MON_FRI, LocalTime.of(8, 30), LocalTime.of(19, 30)),
            PaidWindow(EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(10, 0), LocalTime.of(18, 0)),
        ),
    );

    /** End of the paid window that contains [at], or null if parking is free at that moment. */
    fun paidUntil(at: Long): Long? {
        val t = local(at)
        return paidHours.firstOrNull { t.dayOfWeek in it.days && !t.toLocalTime().isBefore(it.from) && t.toLocalTime().isBefore(it.to) }
            ?.let { t.with(it.to).toInstant().toEpochMilli() }
    }

    fun isPaid(at: Long) = paidUntil(at) != null

    /** Start of the next paid window after [at]. */
    fun nextPaidStart(at: Long): Long {
        val t = local(at)
        for (dayOffset in 0..7) {
            val day = t.toLocalDate().plusDays(dayOffset.toLong())
            paidHours.filter { day.dayOfWeek in it.days }.map { day.atTime(it.from).atZone(t.zone) }
                .filter { it.isAfter(t) }.minOrNull()?.let { return it.toInstant().toEpochMilli() }
        }
        error("Zone $name has no paid hours")
    }

    /** How many hourly SMS make sense starting at [at]: each one must start while the zone is paid. */
    fun availableHours(at: Long): Int {
        val until = paidUntil(at) ?: return 0
        val hours = ((until - at + Plan.INTERVAL_MS - 1) / Plan.INTERVAL_MS).toInt()
        return hours.coerceAtMost(maxHours)
    }

    companion object {
        fun ofNumber(number: String) = entries.first { it.number == number }
        private fun local(at: Long) = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    }
}

enum class SmsStatus { SENDING, SENT, FAILED, SKIPPED }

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
 * An SMS that falls outside its zone's paid hours is skipped.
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

        p.edit().putLong("time$i", now).putInt("step", i + 1).commit()

        if (!zones[i].isPaid(now)) {
            // Outside the zone's paid hours there is nothing to pay for.
            p.edit().putString("status$i", SmsStatus.SKIPPED.name).commit()
        } else try {
            p.edit().putString("status$i", SmsStatus.SENDING.name).commit()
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
