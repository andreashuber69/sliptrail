package app.sliptrail.core.report

import app.sliptrail.core.Share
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
    pages: List<PhotoPage> = listOfNotNull(photo?.let { PhotoPage(it, ocr) }),
    share: Share = Share.ALL,
    merchant: String = "",
    category: String? = null,
    tags: List<String> = emptyList(),
) = ReportExpense(
    id, LocalDate.parse(date), time?.let(LocalTime::parse), minor, currency, rate?.let(::BigDecimal), typed, comment, pages, share,
    merchant, category, tags,
)

class ExpenseReportTest {
    private val november = ReportPeriod.Month(YearMonth.of(2026, 11))

    private fun report(vararg expenses: ReportExpense, period: ReportPeriod = november, tag: String? = null) =
        buildReport("Travel", "EUR", period, expenses.toList(), tag)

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

    @Test
    fun theCategoryTotalsAddUpToTheTotalWithConvertedAmountsSharesAndTheLineForNone() {
        val report = report(
            expense(1, "2026-11-02", 1250, "CHF", "1.0696", category = "Meals"),
            expense(2, "2026-11-03", 2000, category = "meals"),
            expense(3, "2026-11-04", 2001, share = Share.of(1, 2)!!, category = "Lodging"),
            expense(4, "2026-11-05", 777),
            expense(5, "2026-11-06", 500, "CHF", category = "Lodging"),
            expense(6, "2026-11-07", 9_000, category = "Transport", tags = listOf("trip")),
        )
        val totals = report.byCategory
        assertEquals(listOf("Lodging", "Meals", "meals", "Transport", null), totals.map { it.category })
        assertEquals(listOf(1001L, 1337L, 2000L, 9_000L, 777L), totals.map { it.totalMinor })
        assertEquals(report.totalMinor, totals.sumOf { it.totalMinor })
    }

    @Test
    fun noCategoryTotalsWhenNoExpenseHasACategory() {
        assertTrue(report(expense(1, "2026-11-02", 100, tags = listOf("trip")), expense(2, "2026-11-03", 200)).byCategory.isEmpty())
    }

    @Test
    fun aCategoryWithOnlyPendingRowsCountsZero() {
        val totals = report(expense(1, "2026-11-02", 100, "CHF", category = "Meals"), expense(2, "2026-11-03", 200)).byCategory
        assertEquals(listOf("Meals" to 0L, null to 200L), totals.map { it.category to it.totalMinor })
    }

    @Test
    fun theTagLimitsTheRowsAndTheTotalAndCountsAnExpenseWithTwoTagsUnderBoth() {
        val expenses = arrayOf(
            expense(1, "2026-11-02", 1000, tags = listOf("trip", "work")),
            expense(2, "2026-11-03", 2000, tags = listOf("Work")),
            expense(3, "2026-11-04", 4000),
            expense(4, "2026-10-04", 8000, tags = listOf("work")),
        )
        val work = report(*expenses, tag = "work")
        assertEquals(listOf(1L, 2L), work.rows.map { it.expense.id })
        assertEquals(listOf(1, 2), work.rows.map { it.number })
        assertEquals(3000L, work.totalMinor)
        assertEquals("work", work.tag)
        assertEquals(listOf(1L), report(*expenses, tag = "trip").rows.map { it.expense.id })
        assertEquals(7000L, report(*expenses).totalMinor)
        assertNull(report(*expenses).tag)
        assertTrue(report(*expenses, tag = "none").rows.isEmpty())
    }
}
