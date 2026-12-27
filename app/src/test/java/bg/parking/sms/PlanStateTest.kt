package bg.parking.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class PlanStateTest {
    companion object {
        @JvmStatic @BeforeClass
        fun setTimeZone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Sofia"))
    }

    private val h = Plan.INTERVAL_MS

    // 2026-12-07 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.of("Europe/Sofia")).toInstant().toEpochMilli()

    private fun sent(zone: Zone, time: Long) = Slot(zone, time, SmsStatus.SENT, null)
    private fun pending(zone: Zone) = Slot(zone, null, null, null)

    @Test fun orthodoxEaster() {
        assertEquals(LocalDate.of(2026, 4, 12), Holidays.orthodoxEaster(2026))
        assertEquals(LocalDate.of(2027, 5, 2), Holidays.orthodoxEaster(2027))
        assertEquals(LocalDate.of(2025, 4, 20), Holidays.orthodoxEaster(2025))
    }

    @Test fun holidays() {
        assertTrue(Holidays.isHoliday(LocalDate.of(2026, 3, 3)))
        assertTrue(Holidays.isHoliday(LocalDate.of(2026, 12, 24)))
        assertTrue(Holidays.isHoliday(LocalDate.of(2026, 4, 10))) // Good Friday
        assertTrue(Holidays.isHoliday(LocalDate.of(2026, 4, 13))) // Easter Monday
        assertFalse(Holidays.isHoliday(LocalDate.of(2026, 4, 14)))
        assertFalse(Holidays.isHoliday(LocalDate.of(2026, 12, 7)))
    }

    @Test fun zonesAreFreeOnHolidays() {
        assertFalse(Zone.GREEN.isPaid(at(24, 12, 0))) // Christmas Eve, Thursday
        assertFalse(Zone.BLUE.isPaid(at(25, 12, 0)))
        // Thu 24 - Sat 26 are holidays, Sun 27 is free: next paid time is Monday 28.
        assertEquals(at(28, 8, 30), Zone.BLUE.nextPaidStart(at(23, 21, 0)))
    }

    @Test fun runningSessionTimes() {
        val start = at(7, 9, 0)
        val s = PlanState(
            active = true, plate = "CB1234AB", baseZone = Zone.GREEN,
            slots = listOf(sent(Zone.GREEN, start), pending(Zone.GREEN), pending(Zone.GREEN)),
            nextIndex = 1, nextAt = start + h,
        )
        assertEquals(start + 2 * h, s.slotTime(2))
        assertEquals(start + h, s.paidEnd)
        assertEquals(start + 3 * h, s.endsAt)
        assertFalse(s.scheduled)
        assertTrue(s.isOngoing(start + 10))
    }

    @Test fun extendAddsBlueHourAfterFourGreen() {
        val start = at(7, 9, 0)
        val s = PlanState(
            active = true, plate = "X", baseZone = Zone.GREEN,
            slots = List(4) { pending(Zone.GREEN) }, nextIndex = 0, nextAt = start,
        )
        assertEquals(Zone.BLUE, s.nextExtension(start))
    }

    @Test fun extendAfterLastSmsWhilePaidTimeRemains() {
        val start = at(7, 9, 0)
        val s = PlanState(
            active = false, plate = "X", baseZone = Zone.BLUE,
            slots = listOf(sent(Zone.BLUE, start)), nextIndex = 1, nextAt = 0,
        )
        assertEquals(Zone.BLUE, s.nextExtension(start + 30 * 60_000))
        assertNull(s.nextExtension(start + h + 1)) // paid time is over
    }

    @Test fun extendRespectsMaxHoursAndPaidHours() {
        val start = at(7, 9, 0)
        val blueFull = PlanState(
            active = false, plate = "X", baseZone = Zone.BLUE,
            slots = listOf(sent(Zone.BLUE, start), sent(Zone.BLUE, start + h)), nextIndex = 2, nextAt = 0,
        )
        assertNull(blueFull.nextExtension(start + h + 10)) // blue zone max is 2 hours

        val late = at(7, 18, 45)
        val greenLate = PlanState(
            active = false, plate = "X", baseZone = Zone.GREEN,
            slots = listOf(sent(Zone.GREEN, late)), nextIndex = 1, nextAt = 0,
        )
        assertNull(greenLate.nextExtension(late + 10)) // next hour would start at 19:45, after 19:30
    }

    @Test fun historyRoundTrip() {
        val e = HistoryEntry(at(7, 9, 0), "CB1234AB", Zone.BLUE)
        assertEquals(e, HistoryEntry.decode(e.encode()))
        assertNull(HistoryEntry.decode("garbage"))
        val list = listOf(e, e.copy(zone = Zone.GREEN), e.copy(time = at(1, 9, 0) - 2 * 24 * h))
        assertEquals(2, list.inMonthOf(at(20, 12, 0)).size)
        assertEquals("€1.53", list.inMonthOf(at(20, 12, 0)).total())
    }
}
