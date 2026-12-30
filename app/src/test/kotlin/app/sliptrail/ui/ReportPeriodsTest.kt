package app.sliptrail.ui

import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.data.Account
import app.sliptrail.data.Expense
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.Payback
import app.sliptrail.data.ReportState
import app.sliptrail.data.SubmittedReport
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportPeriodsTest {
    private val work = account(Tracking.USER_PAYS)

    private fun account(tracking: Tracking) = Account(1, "Work", "CHF", tracking)

    private fun expense(
        id: Long,
        day: Int = 17,
        currency: String = "CHF",
        paidById: Long? = USER_ID,
        notReimbursed: Boolean = false,
        paidBack: Boolean = false,
        report: ReportState? = null,
    ) = ExpenseDetails(
        Expense(id, 1, LocalDate.of(2026, 12, day), amountMinor = 1000, currency = currency, paidById = paidById, notReimbursed = notReimbursed),
        category = null,
        tags = emptyList(),
        photos = emptyList(),
        paybacks = if (paidBack) listOf(Payback(1, 1, LocalDate.of(2026, 12, 20), fromId = null, toId = USER_ID, totalMinor = 1000)) else emptyList(),
        report = report?.let { SubmittedReport(1, 1, LocalDate.of(2026, 12, 18), 1000, it) },
    )

    private val all = listOf(
        expense(1),
        expense(2, paidById = null),
        expense(3, notReimbursed = true),
        expense(4, paidBack = true),
        expense(5, report = ReportState.OPEN),
        expense(6, report = ReportState.REJECTED),
    )

    private fun ids(expenses: List<ExpenseDetails>) = expenses.map { it.expense.id }

    @Test
    fun notSubmittedYetHoldsWhatTheAccountOwesAndNoOpenReportHas() {
        assertEquals(listOf(1L, 6L), ids(expensesFor(PeriodKind.NOT_SUBMITTED, all)))
    }

    @Test
    fun owedToMeHoldsWhatIsNotPaidBackAlsoWhenSubmitted() {
        assertEquals(listOf(1L, 5L, 6L), ids(expensesFor(PeriodKind.OWED_TO_ME, all)))
        // Once the user passed the account's money on, somebody else is out of pocket.
        assertEquals(emptyList<Long>(), ids(expensesFor(PeriodKind.OWED_TO_ME, listOf(expense(1, paidById = 2)))))
    }

    @Test
    fun daysHoldEverything() {
        for (kind in listOf(PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM)) assertEquals(all, expensesFor(kind, all))
    }

    @Test
    fun aReportThatIsNotPickedByItsDaysCoversThoseOfItsExpenses() {
        val period = daysOf(listOf(expense(1, day = 17), expense(2, day = 3), expense(3, day = 9)))
        assertEquals(ReportPeriod.Custom(LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 17)), period)
        assertNull(daysOf(emptyList()))
    }

    @Test
    fun anAccountWhereTheUserPaysStartsWithWhatIsNotSubmitted() {
        assertEquals(
            listOf(PeriodKind.NOT_SUBMITTED, PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM, PeriodKind.OWED_TO_ME),
            periodKinds(work, all),
        )
        // With nothing left, the period stays and says so.
        assertEquals(listOf(PeriodKind.NOT_SUBMITTED, PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM), periodKinds(work, emptyList()))
    }

    @Test
    fun otherAccountsStartWithTheMonth() {
        val days = listOf(PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM)
        assertEquals(days, periodKinds(account(Tracking.OFF), all))
        assertEquals(days + PeriodKind.OWED_TO_ME, periodKinds(account(Tracking.ACCOUNT_PAYS), all))
    }

    @Test
    fun asksOnlyAboutAReportThatCanBeSubmitted() {
        assertTrue(asksAboutSubmitting(work, listOf(expense(1), expense(2, paidById = null))))
        assertFalse(asksAboutSubmitting(work, emptyList()))
        assertFalse(asksAboutSubmitting(work, listOf(expense(2, paidById = null))))
        assertFalse(asksAboutSubmitting(work, listOf(expense(1), expense(5, report = ReportState.OPEN))))
        // The user has the money for this one already.
        assertFalse(asksAboutSubmitting(work, listOf(expense(1), expense(4, paidBack = true))))
        // A rate that is still pending would leave the total too low.
        assertFalse(asksAboutSubmitting(work, listOf(expense(1), expense(2, currency = "EUR"))))
        assertFalse(asksAboutSubmitting(account(Tracking.OFF), listOf(expense(1))))
        assertFalse(asksAboutSubmitting(account(Tracking.ACCOUNT_PAYS), listOf(expense(1))))
    }
}
