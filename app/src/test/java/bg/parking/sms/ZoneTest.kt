package bg.parking.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class ZoneTest {
    companion object {
        @JvmStatic @BeforeClass
        fun setTimeZone() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/Sofia"))
    }

    // 2026-12-07 is a Monday.
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZoneId.of("Europe/Sofia")).toInstant().toEpochMilli()

    @Test fun greenIsPaidMondayToSaturday() {
        assertTrue(Zone.GREEN.isPaid(at(7, 8, 30)))
        assertTrue(Zone.GREEN.isPaid(at(12, 19, 59)))
        assertFalse(Zone.GREEN.isPaid(at(7, 8, 29)))
        assertFalse(Zone.GREEN.isPaid(at(7, 20, 0)))
        assertFalse(Zone.GREEN.isPaid(at(13, 12, 0))) // Sunday
    }

    @Test fun blueHasShorterSaturday() {
        assertTrue(Zone.BLUE.isPaid(at(11, 19, 29)))
        assertFalse(Zone.BLUE.isPaid(at(11, 19, 30)))
        assertFalse(Zone.BLUE.isPaid(at(12, 9, 59)))
        assertTrue(Zone.BLUE.isPaid(at(12, 10, 0)))
        assertFalse(Zone.BLUE.isPaid(at(12, 18, 0)))
    }

    @Test fun availableHoursAreCappedByClosingTime() {
        assertEquals(10, Zone.GREEN.availableHours(at(7, 9, 0)))
        assertEquals(2, Zone.GREEN.availableHours(at(7, 18, 10))) // 18:10 and 19:10, zone ends 20:00
        assertEquals(1, Zone.GREEN.availableHours(at(7, 19, 0)))
        assertEquals(0, Zone.GREEN.availableHours(at(7, 20, 0)))
        assertEquals(2, Zone.BLUE.availableHours(at(7, 9, 0)))
        assertEquals(1, Zone.BLUE.availableHours(at(12, 17, 0)))
    }

    @Test fun paidUntilIsEndOfCurrentWindow() {
        assertEquals(at(7, 20, 0), Zone.GREEN.paidUntil(at(7, 12, 0)))
        assertNull(Zone.GREEN.paidUntil(at(7, 21, 0)))
    }

    @Test fun nextPaidStart() {
        assertEquals(at(8, 8, 30), Zone.GREEN.nextPaidStart(at(7, 21, 0)))  // Mon night -> Tue
        assertEquals(at(12, 10, 0), Zone.BLUE.nextPaidStart(at(11, 20, 0))) // Fri night -> Sat 10:00
        assertEquals(at(14, 8, 30), Zone.GREEN.nextPaidStart(at(12, 20, 30))) // Sat night -> Mon
        assertEquals(at(14, 8, 30), Zone.BLUE.nextPaidStart(at(13, 12, 0)))  // Sunday -> Mon
    }

    @Test fun greenSequenceInsertsBlueHour() {
        val seq = Plan.sequence(Zone.GREEN, 10).joinToString("") { if (it == Zone.GREEN) "G" else "B" }
        assertEquals("GGGGBGGGGB", seq)
        assertEquals(List(2) { Zone.BLUE }, Plan.sequence(Zone.BLUE, 2))
    }
}
