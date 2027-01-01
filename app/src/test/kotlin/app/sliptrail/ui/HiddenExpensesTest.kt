package app.sliptrail.ui

import app.sliptrail.data.Account
import app.sliptrail.data.Expense
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.Payback
import app.sliptrail.data.ReportState
import app.sliptrail.data.SubmittedReport
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What can be hidden, and where hidden expenses show. */
class HiddenExpensesTest {
    private val date = LocalDate.of(2026, 12, 17)
    private val work = Account(1, "Work", "CHF", Tracking.USER_PAYS)

    private fun expense(
        id: Long,
        currency: String = "CHF",
        rate: String? = null,
        paidById: Long? = USER_ID,
        paidBack: Boolean = false,
        report: Long? = null,
        hidden: Boolean = false,
    ) = ExpenseDetails(
        Expense(id, 1, date, amountMinor = 1000, currency = currency, rate = rate?.let(::BigDecimal), paidById = paidById, reportId = report, hidden = hidden),
        category = null,
        tags = emptyList(),
        photos = emptyList(),
        paybacks = if (paidBack) listOf(Payback(1, 1, date, fromId = null, toId = USER_ID, totalMinor = 1000)) else emptyList(),
        report = report?.let { SubmittedReport(it, 1, date, 1000, ReportState.PAID) },
    )

    private val owed = expense(1)
    private val byAccount = expense(2, paidById = null)
    private val paidBack = expense(3, paidBack = true, report = 7)
    private val euros = expense(4, currency = "EUR", rate = "1.5", paidBack = true, report = 8)
    // Its date was changed after it was paid back, so it waits for a rate.
    private val pending = expense(5, currency = "EUR", paidBack = true, report = 8)
    private val hidden = expense(6, paidBack = true, report = 7, hidden = true)

    private val all = listOf(owed, byAccount, paidBack, euros, pending, hidden)

    private fun ids(expenses: List<ExpenseDetails>) = expenses.map { it.expense.id }

    @Test
    fun whatIsPaidBackAndNotYetHiddenCanBeHidden() {
        val found = hideable(all.map { it.paid }, "CHF")
        assertEquals(listOf(3L, 4L, 5L), found.ids)
        assertEquals(Sum(3, 2500, 1), found.sum)
    }

    @Test
    fun afterAReportIsPaidOnlyItsExpensesAreOffered() {
        assertEquals(listOf(3L), hideable(all.map { it.paid }, "CHF", reportId = 7).ids)
        assertEquals(listOf(4L, 5L), hideable(all.map { it.paid }, "CHF", reportId = 8).ids)
        assertEquals(emptyList<Long>(), hideable(all.map { it.paid }, "CHF", reportId = 9).ids)
    }

    @Test
    fun aPaidReportWithNothingToHideIsNotAskedAbout() {
        val refused = expense(7, report = 9).let { it.copy(expense = it.expense.copy(notReimbursed = true)) }
        val open = expense(8, report = 10).let { it.copy(report = it.report?.copy(state = ReportState.OPEN)) }
        val paid = (all + refused + open).map { it.paid }
        assertTrue(nothingToHide(paid, "CHF", reportId = 9))
        assertFalse(nothingToHide(paid, "CHF", reportId = 7))
        // Not paid yet, or not there yet: the answer comes once the expenses say that it is paid.
        assertFalse(nothingToHide(paid, "CHF", reportId = 10))
        assertFalse(nothingToHide(paid, "CHF", reportId = 11))
        // The button on the screen asks about everything, not about a report.
        assertFalse(nothingToHide(paid, "CHF", reportId = null))
    }

    @Test
    fun hiddenExpensesStayOutUnlessTheAccountDoesNotTrack() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(shownExpenses(work, all)))
        assertEquals(ids(all), ids(shownExpenses(work.copy(tracking = Tracking.OFF), all)))
    }

    @Test
    fun aSwipeStaysAmongTheHiddenOnesOrAmongTheOthers() {
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), ids(swipedThrough(work, all, paidBack)))
        assertEquals(listOf(6L), ids(swipedThrough(work, all, hidden)))
        assertEquals(ids(all), ids(swipedThrough(work.copy(tracking = Tracking.OFF), all, hidden)))
    }
}
