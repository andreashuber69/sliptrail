package app.sliptrail.ui

import app.sliptrail.data.Expense
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Payback
import app.sliptrail.data.ReportState
import app.sliptrail.data.SubmittedReport
import app.sliptrail.data.USER_ID
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class ReportLinesTest {
    private fun report(id: Long, state: ReportState) = SubmittedReport(id, 1, LocalDate.of(2026, 12, id.toInt()), 9999, state)

    private fun payback(reportId: Long?) = Payback(1, 1, LocalDate.of(2026, 12, 20), fromId = null, toId = USER_ID, totalMinor = 0, reportId = reportId)

    private fun expense(
        amountMinor: Long,
        report: SubmittedReport? = null,
        currency: String = "CHF",
        paidById: Long? = USER_ID,
        notReimbursed: Boolean = false,
        paybacks: List<Payback> = emptyList(),
    ) = PaidExpense(
        Expense(accountId = 1, date = LocalDate.of(2026, 12, 1), amountMinor = amountMinor, currency = currency, paidById = paidById, notReimbursed = notReimbursed, reportId = report?.id),
        paybacks,
        report,
    )

    private val open = report(3, ReportState.OPEN)
    private val rejected = report(2, ReportState.REJECTED)
    private val paid = report(1, ReportState.PAID)

    private fun lines(vararg expenses: PaidExpense, paybacks: List<Payback> = emptyList()) =
        reportLines(listOf(open, rejected, paid), paybacks, expenses.toList(), "CHF")

    @Test
    fun keepsTheOrderOfTheReportsAndSaysWhenOneWasPaid() {
        val lines = lines(paybacks = listOf(payback(reportId = 1), payback(reportId = null)))
        assertEquals(listOf(open, rejected, paid), lines.map { it.report })
        assertEquals(listOf(null, null, LocalDate.of(2026, 12, 20)), lines.map { it.paidOn })
    }

    @Test
    fun whatIsDueIsWhatTheAccountOwesOfTheReport() {
        val line = lines(
            expense(1000, open),
            expense(200, open),
            expense(5000, open, paidById = null),
            expense(30, open, notReimbursed = true),
            expense(7, rejected),
            expense(1),
        ).first()
        assertEquals(Sum(count = 2, totalMinor = 1200, pendingCount = 0), line.due)
    }

    @Test
    fun asksWhoGotTheMoneyOnlyIfSomeoneElsePaidWhatIsDue() {
        assertEquals(false, lines(expense(1000, open), expense(5000, open, paidById = null), expense(30, open, paidById = 2, notReimbursed = true)).first().asksRecipient)
        assertEquals(true, lines(expense(1000, open), expense(200, open, paidById = 2)).first().asksRecipient)
    }

    @Test
    fun aPendingRateIsCountedAndLeftOutOfTheTotal() {
        val line = lines(expense(1000, open), expense(1800, open, currency = "EUR")).first()
        assertEquals(Sum(count = 2, totalMinor = 1000, pendingCount = 1), line.due)
    }

    @Test
    fun aRejectedReportHoldsWhatSomebodyIsStillOutOfPocketFor() {
        val paidBack = payback(reportId = null)
        val line = lines(
            expense(1000, rejected),
            // Refused by the account, so the user keeps paying for it.
            expense(3500, rejected, notReimbursed = true),
            expense(5000, rejected, paidById = null),
            expense(600, rejected, paybacks = listOf(paidBack)),
        )[1]
        assertEquals(Sum(count = 2, totalMinor = 4500, pendingCount = 0), line.notResubmitted)
    }

    @Test
    fun aRejectedReportWhoseExpensesAllWentIntoALaterOneHoldsNothing() {
        assertEquals(0, lines(expense(1000, open))[1].notResubmitted.count)
    }

    @Test
    fun notSubmittedYetAddsUpWhatTheNextReportHasToHave() {
        val expenses = listOf(expense(1000), expense(200, rejected), expense(30, open), expense(5000, paidById = null), expense(1800, currency = "EUR"))
        assertEquals(Sum(count = 3, totalMinor = 1200, pendingCount = 1), notSubmitted(expenses, "CHF"))
    }
}
