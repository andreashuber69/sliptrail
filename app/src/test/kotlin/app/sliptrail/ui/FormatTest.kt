package app.sliptrail.ui

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test
    fun datesAndMonthsFollowTheLocaleThatIsPassedIn() {
        val date = LocalDate.of(2026, 11, 5)
        assertEquals("Nov 5, 2026", formatDate(date, Locale.US))
        assertEquals("05.11.2026", formatDate(date, Locale.GERMANY))
        assertEquals("November 2026", formatMonth(YearMonth.of(2026, 11), Locale.US))
        assertEquals("März 2026", formatMonth(YearMonth.of(2026, 3), Locale.GERMANY))
    }
}
