package ledger.receipt.core.report

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import ledger.receipt.core.Share

internal fun expense(
    id: Long,
    date: String,
    minor: Long,
    currency: String = "EUR",
    rate: String? = null,
    time: String? = null,
    typed: Boolean = false,
    comment: String = "",
    photo: String? = null,
    ocr: String? = null,
    share: Share = Share.ALL,
) = ReportExpense(
    id, LocalDate.parse(date), time?.let(LocalTime::parse), minor, currency, rate?.let(::BigDecimal), typed, comment, photo, ocr, share,
)

class ExpenseReportTest {
    private val november = ReportPeriod.Month(YearMonth.of(2026, 11))

    private fun report(vararg expenses: ReportExpense, period: ReportPeriod = november) =
        buildReport("Travel", "EUR", period, expenses.toList())

    @Test
    fun periodsCoverBothEnds() {
        assertEquals(LocalDate.of(2026, 11, 30), november.to)
        assertEquals(LocalDate.of(2028, 2, 29), ReportPeriod.Month(YearMonth.of(2028, 2)).to)
        val year = ReportPeriod.Year(2026)
        assertTrue(LocalDate.of(2026, 1, 1) in year && LocalDate.of(2026, 12, 31) in year)
        assertFalse(LocalDate.of(2027, 1, 1) in year)
        val custom = ReportPeriod.Custom(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 20))
        assertTrue(LocalDate.of(2026, 11, 3) in custom && LocalDate.of(2026, 11, 20) in custom)
        assertFalse(LocalDate.of(2026, 11, 21) in custom)
        assertFailsWith<IllegalArgumentException> { ReportPeriod.Custom(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 2)) }
    }

    @Test
    fun namesTheFileAfterThePeriod() {
        assertEquals("2026-11", november.fileName)
        assertEquals("2026", ReportPeriod.Year(2026).fileName)
        assertEquals("2026-11-03_2026-11-20", ReportPeriod.Custom(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 20)).fileName)
        assertEquals("November 2026", november.label(Locale.US))
        assertEquals("2026-11-03 – 2026-11-20", ReportPeriod.Custom(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 20)).label(Locale.US))
    }

    @Test
    fun keepsTheExpensesOfThePeriodOldestFirst() {
        val report = report(
            expense(1, "2026-11-20", 100),
            expense(2, "2026-10-31", 100),
            expense(3, "2026-11-01", 100, time = "18:30"),
            expense(4, "2026-12-01", 100),
            expense(5, "2026-11-01", 100, time = "08:15"),
            expense(6, "2026-11-01", 100),
            expense(7, "2026-11-30", 100),
        )
        assertEquals(listOf(6L, 5L, 3L, 1L, 7L), report.rows.map { it.expense.id })
        assertEquals(listOf(1, 2, 3, 4, 5), report.rows.map { it.number })
    }

    @Test
    fun breaksTiesByIdSoTheOrderIsStable() {
        val report = report(expense(9, "2026-11-05", 100, time = "12:00"), expense(4, "2026-11-05", 100, time = "12:00"))
        assertEquals(listOf(4L, 9L), report.rows.map { it.expense.id })
    }

    @Test
    fun convertsForeignExpensesAndAddsUpTheTotal() {
        val report = report(
            expense(1, "2026-11-02", 1250, "CHF", "1.0696"),
            expense(2, "2026-11-03", 12_500, "ISK", "0.0072"),
            expense(3, "2026-11-04", 2000),
        )
        assertEquals(listOf(1337L, 9_000L, 2000L), report.rows.map { it.convertedMinor })
        assertEquals(1337L + 9_000L + 2000L, report.totalMinor)
        assertEquals(0, report.pendingCount)
    }

    @Test
    fun leavesAnExpenseWithoutARateOutOfTheTotal() {
        val report = report(expense(1, "2026-11-02", 1250, "CHF"), expense(2, "2026-11-03", 2000))
        assertNull(report.rows[0].convertedMinor)
        assertEquals(2000L, report.totalMinor)
        assertEquals(1, report.pendingCount)
    }

    @Test
    fun anExpenseInTheAccountsCurrencyNeedsNoRate() {
        val report = report(expense(1, "2026-11-02", 2000, "EUR", "1.5"))
        assertEquals(2000L, report.rows.single().convertedMinor)
    }

    @Test
    fun countsOnlyTheShareOfAReceiptInTheTotalAndKeepsTheWholeAmount() {
        val half = Share.of(1, 2)!!
        val report = report(
            expense(1, "2026-11-02", 1250, "CHF", "1.0696", share = Share.of(1, 3)!!),
            expense(2, "2026-11-03", 2001, share = half),
            expense(3, "2026-11-04", 3000),
            expense(4, "2026-11-05", 1000, "CHF", share = half),
        )
        assertEquals(listOf(446L, 1001L, 3000L, null), report.rows.map { it.convertedMinor })
        assertEquals(446L + 1001L + 3000L, report.totalMinor)
        assertEquals(listOf(1250L, 2001L, 3000L, 1000L), report.rows.map { it.expense.amountMinor })
        assertEquals(1, report.pendingCount)
    }

    @Test
    fun anEmptyPeriodHasNoRowsAndATotalOfZero() {
        val report = report(expense(1, "2026-10-02", 2000))
        assertTrue(report.rows.isEmpty())
        assertEquals(0L, report.totalMinor)
    }
}
