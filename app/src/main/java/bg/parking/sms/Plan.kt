package bg.parking.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.telephony.SmsManager

enum class SmsStatus { SENDING, SENT, CONFIRMED, FAILED, SKIPPED }

private val PAID_STATUSES = setOf(SmsStatus.SENDING, SmsStatus.SENT, SmsStatus.CONFIRMED)

/** One scheduled SMS: which zone it pays for, plus its send time and result once it has gone out. */
data class Slot(val zone: Zone, val time: Long?, val status: SmsStatus?, val error: String?)

/** Snapshot of the persisted schedule. */
data class PlanState(
    /** True while SMS are still to be sent (including a schedule that has not started yet). */
    val active: Boolean,
    val plate: String,
    val baseZone: Zone?,
    val slots: List<Slot>,
    val nextIndex: Int,
    val nextAt: Long,
) {
    /** Actual send time of a slot, or its planned time if it is still pending. */
    fun slotTime(i: Int): Long =
        slots[i].time ?: if (active && i >= nextIndex) nextAt + (i - nextIndex) * Plan.INTERVAL_MS else 0L

    /** Waiting for a scheduled start: nothing has been sent yet. */
    val scheduled: Boolean get() = active && nextIndex == 0

    /** End of the time already paid for. */
    val paidEnd: Long
        get() = slots.indices.filter { slots[it].status in PAID_STATUSES }.maxOfOrNull { slotTime(it) + Plan.INTERVAL_MS } ?: 0L

    /** End of the whole session, including SMS that are still pending. */
    val endsAt: Long
        get() = if (active && slots.isNotEmpty()) slotTime(slots.lastIndex) + Plan.INTERVAL_MS else paidEnd

    /** Parking is running: SMS are pending or paid time has not run out yet. */
    fun isOngoing(now: Long) = active || now < paidEnd

    /** Zone of the hour that "+1 hour" would add, or null if the session cannot be extended. */
    fun nextExtension(now: Long): Zone? {
        val base = baseZone ?: return null
        if (!isOngoing(now) || slots.size + 1 > base.maxHours) return null
        val at = if (active) endsAt else paidEnd
        return Plan.sequence(base, slots.size + 1).last().takeIf { it.isPaid(at) }
    }
}

/**
 * Sends one SMS per hour for the chosen duration.
 *
 * The green zone allows at most 4 consecutive hours, so longer stays insert one blue-zone
 * hour after every 4 green hours (e.g. 9 h = 4 green, 1 blue, 4 green).
 * An SMS that falls outside its zone's paid hours is skipped.
 */
object Plan {
    /** Set to false to ignore paid hours, e.g. to test the app in the evening or on Sunday. */
    const val ENFORCE_PAID_HOURS = true

    const val INTERVAL_MS = 60 * 60_000L
    const val REMINDER_BEFORE_MS = 10 * 60_000L
    private const val GREEN_MAX_CONSECUTIVE = 4

    /** How long after sending an SMS a reply from the same number counts as its confirmation. */
    private const val CONFIRM_WINDOW_MS = 15 * 60_000L

    private const val ACTION_STEP = "bg.parking.sms.STEP"
    const val ACTION_REMINDER = "bg.parking.sms.REMINDER"
    const val ACTION_END = "bg.parking.sms.END"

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
            baseZone = p.getString("baseZone", null)?.let(Zone::valueOf),
            slots = slots,
            nextIndex = p.getInt("step", 0),
            nextAt = p.getLong("nextAt", 0),
        )
    }

    /** Starts a session now, or at [startAt] if that is in the future. */
    fun start(c: Context, plate: String, base: Zone, zones: List<Zone>, startAt: Long? = null) {
        prefs(c).edit().clear()
            .putString("plate", plate)
            .putString("baseZone", base.name)
            .putString("sequence", zones.joinToString(",") { it.number })
            .putInt("step", 0)
            .putBoolean("active", true)
            .putLong("nextAt", startAt ?: 0)
            .commit()
        if (startAt != null && startAt > System.currentTimeMillis()) {
            scheduleStep(c, startAt)
            refresh(c)
        } else {
            sendStep(c)
        }
    }

    fun stop(c: Context) {
        alarmManager(c).cancel(alarmIntent(c, ACTION_STEP, 0))
        prefs(c).edit().putBoolean("active", false).putLong("nextAt", 0).commit()
        refresh(c)
    }

    /** Adds one more hour to a running session. Returns false if that is not possible. */
    @Synchronized
    fun extend(c: Context): Boolean {
        val now = System.currentTimeMillis()
        val s = state(c)
        val zone = s.nextExtension(now) ?: return false
        val p = prefs(c)
        val sequence = (s.slots.map { it.zone } + zone).joinToString(",") { it.number }
        if (s.active) {
            p.edit().putString("sequence", sequence).commit()
        } else {
            // The last SMS has already gone out: send the new one when its paid hour runs out.
            val at = s.paidEnd
            p.edit().putString("sequence", sequence).putBoolean("active", true).putLong("nextAt", at).commit()
            scheduleStep(c, at)
        }
        refresh(c)
        return true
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
            markResult(c, i, ok = false, error = e.message)
        }

        if (i + 1 < zones.size) {
            val next = now + INTERVAL_MS
            p.edit().putLong("nextAt", next).commit()
            scheduleStep(c, next)
        } else {
            p.edit().putBoolean("active", false).putLong("nextAt", 0).commit()
        }
        refresh(c)
    }

    /** Called when the phone reports whether SMS [i] left successfully. */
    fun markResult(c: Context, i: Int, ok: Boolean, error: String? = null) {
        val p = prefs(c)
        if (ok) {
            p.edit().putString("status$i", SmsStatus.SENT.name).remove("error$i").commit()
            val s = state(c)
            s.slots.getOrNull(i)?.let { History.add(c, HistoryEntry(s.slotTime(i), s.plate, it.zone)) }
        } else {
            p.edit().putString("status$i", SmsStatus.FAILED.name).putString("error$i", error).commit()
            state(c).slots.getOrNull(i)?.let { Notifications.failure(c, it.zone, error) }
        }
        refresh(c)
    }

    /** A reply arrived from [sender]: mark the matching recently sent SMS as confirmed. */
    fun confirm(c: Context, sender: String) {
        val now = System.currentTimeMillis()
        val s = state(c)
        val i = s.slots.indices.lastOrNull {
            val slot = s.slots[it]
            slot.status == SmsStatus.SENT && sender.endsWith(slot.zone.number) && now - s.slotTime(it) < CONFIRM_WINDOW_MS
        } ?: return
        prefs(c).edit().putString("status$i", SmsStatus.CONFIRMED.name).commit()
        refresh(c)
    }

    /** Re-creates alarms after a reboot. */
    fun restore(c: Context) {
        val s = state(c)
        if (s.active) {
            if (s.nextAt <= System.currentTimeMillis()) sendStep(c) else scheduleStep(c, s.nextAt)
        }
        refresh(c)
    }

    /** Brings reminders, the status notification, the widget and the quick settings tile up to date. */
    fun refresh(c: Context) {
        val s = state(c)
        val now = System.currentTimeMillis()
        val am = alarmManager(c)
        val reminder = alarmIntent(c, ACTION_REMINDER, 2)
        val end = alarmIntent(c, ACTION_END, 3)
        am.cancel(reminder)
        am.cancel(end)
        if (s.isOngoing(now) && !s.scheduled) {
            val endsAt = s.endsAt
            if (endsAt - REMINDER_BEFORE_MS > now) setExact(c, endsAt - REMINDER_BEFORE_MS, reminder)
            if (endsAt > now) setExact(c, endsAt, end)
        }
        Notifications.update(c)
        StatusWidget.updateAll(c)
        ParkingTile.requestUpdate(c)
    }

    private fun scheduleStep(c: Context, at: Long) {
        val am = alarmManager(c)
        val pi = alarmIntent(c, ACTION_STEP, 0)
        if (canExact(am)) {
            val show = PendingIntent.getActivity(
                c, 1, Intent(c, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    private fun setExact(c: Context, at: Long, pi: PendingIntent) {
        val am = alarmManager(c)
        if (canExact(am)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun canExact(am: AlarmManager) = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()

    fun isStepAction(action: String?) = action == null || action == ACTION_STEP

    private fun alarmIntent(c: Context, action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        c, requestCode, Intent(c, AlarmReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun alarmManager(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    @Suppress("DEPRECATION")
    private fun smsManager(c: Context): SmsManager {
        val simId = Settings.simId(c)
        return when {
            Build.VERSION.SDK_INT >= 31 -> c.getSystemService(SmsManager::class.java).let {
                if (simId >= 0) it.createForSubscriptionId(simId) else it
            }
            simId >= 0 -> SmsManager.getSmsManagerForSubscriptionId(simId)
            else -> SmsManager.getDefault()
        }
    }
}
