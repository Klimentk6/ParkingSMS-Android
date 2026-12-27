package bg.parking.sms

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.MonthDay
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

/** Bulgarian official public holidays. Paid parking zones are free on these days. */
object Holidays {
    private val FIXED = setOf(
        MonthDay.of(1, 1), MonthDay.of(3, 3), MonthDay.of(5, 1), MonthDay.of(5, 6), MonthDay.of(5, 24),
        MonthDay.of(9, 6), MonthDay.of(9, 22), MonthDay.of(12, 24), MonthDay.of(12, 25), MonthDay.of(12, 26),
    )

    /** Orthodox Easter Sunday (Meeus Julian algorithm, converted to the Gregorian calendar). */
    fun orthodoxEaster(year: Int): LocalDate {
        val a = year % 4
        val b = year % 7
        val c = year % 19
        val d = (19 * c + 15) % 30
        val e = (2 * a + 4 * b - d + 34) % 7
        val month = (d + e + 114) / 31
        val day = (d + e + 114) % 31 + 1
        return LocalDate.of(year, month, day).plusDays(13)
    }

    /** Fixed holidays plus Good Friday, Holy Saturday, Easter Sunday and Easter Monday. */
    fun isHoliday(date: LocalDate): Boolean {
        if (MonthDay.from(date) in FIXED) return true
        val easter = orthodoxEaster(date.year)
        return date >= easter.minusDays(2) && date <= easter.plusDays(1)
    }
}

/** Sofia parking zones, the SMS short number that pays for one hour, and when payment is required. */
enum class Zone(
    val number: String,
    val label: String,
    val maxHours: Int,
    val priceEur: Double,
    val paidHours: List<PaidWindow>,
) {
    GREEN(
        "1303", "Green zone", 11, 0.51,
        listOf(
            PaidWindow(MON_FRI, LocalTime.of(8, 30), LocalTime.of(19, 30)),
            PaidWindow(EnumSet.of(DayOfWeek.SATURDAY), LocalTime.of(10, 0), LocalTime.of(18, 0)),
        ),
    ),
    BLUE(
        "1302", "Blue zone", 2, 1.02,
        listOf(PaidWindow(MON_SAT, LocalTime.of(8, 30), LocalTime.of(20, 0))),
    );

    val price: String get() = "${formatEur(priceEur)}/h"

    /** End of the paid window that contains [at], or null if parking is free at that moment. */
    fun paidUntil(at: Long): Long? {
        if (!Plan.ENFORCE_PAID_HOURS) return at + maxHours * Plan.INTERVAL_MS
        val t = local(at)
        if (Holidays.isHoliday(t.toLocalDate())) return null
        return paidHours.firstOrNull { t.dayOfWeek in it.days && !t.toLocalTime().isBefore(it.from) && t.toLocalTime().isBefore(it.to) }
            ?.let { t.with(it.to).toInstant().toEpochMilli() }
    }

    fun isPaid(at: Long) = paidUntil(at) != null

    /** Start of the next paid window after [at], skipping public holidays. */
    fun nextPaidStart(at: Long): Long {
        val t = local(at)
        for (dayOffset in 0..21) {
            val day = t.toLocalDate().plusDays(dayOffset.toLong())
            if (Holidays.isHoliday(day)) continue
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

/** Total cost of a schedule: one hour of each zone per SMS. */
fun List<Zone>.totalPrice(): String = formatEur(sumOf { it.priceEur })
