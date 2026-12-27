package app.sliptrail.core.rates

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class EcbFixingTest {
    private fun frankfurt(day: Int, hour: Int, minute: Int = 0, month: Int = 12): Instant =
        ZonedDateTime.of(2026, month, day, hour, minute, 0, 0, ZoneId.of("Europe/Berlin")).toInstant()

    @Test
    fun anEarlierDayIsSettled() {
        assertEquals(true, isRateSettled(LocalDate.of(2026, 12, 8), frankfurt(9, 0)))
        assertEquals(true, isRateSettled(LocalDate.of(2026, 1, 1), frankfurt(9, 0)))
    }

    @Test
    fun todayIsSettledFromFiveInTheAfternoon() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals(false, isRateSettled(today, frankfurt(9, 8)))
        assertEquals(false, isRateSettled(today, frankfurt(9, 16, 59)))
        assertEquals(true, isRateSettled(today, frankfurt(9, 17)))
    }

    @Test
    fun aLaterDayIsNotSettled() {
        assertEquals(false, isRateSettled(LocalDate.of(2026, 12, 10), frankfurt(9, 23, 59)))
    }

    @Test
    fun itFollowsFrankfurtsClockInSummerToo() {
        val today = LocalDate.of(2026, 7, 1)
        assertEquals(false, isRateSettled(today, frankfurt(1, 16, 59, month = 7)))
        assertEquals(true, isRateSettled(today, frankfurt(1, 17, month = 7)))
    }

    @Test
    fun aDayIsSettledAtFiveInFrankfurt() {
        assertEquals(frankfurt(9, 17), rateSettledAt(LocalDate.of(2026, 12, 9)))
        assertEquals(frankfurt(1, 17, month = 7), rateSettledAt(LocalDate.of(2026, 7, 1)))
    }

    @Test
    fun theDayIsFrankfurtsNotTheCallersTimeZone() {
        // 2026-12-09 23:30 in Los Angeles is already 2026-12-10 08:30 in Frankfurt.
        val now = ZonedDateTime.of(2026, 12, 9, 23, 30, 0, 0, ZoneId.of("America/Los_Angeles")).toInstant()
        assertEquals(true, isRateSettled(LocalDate.of(2026, 12, 9), now))
        assertEquals(false, isRateSettled(LocalDate.of(2026, 12, 10), now))
    }
}
