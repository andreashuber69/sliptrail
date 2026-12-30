package app.sliptrail.ui

import app.sliptrail.core.search.Reimbursement
import app.sliptrail.data.Expense
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.Payback
import app.sliptrail.data.ReportState
import app.sliptrail.data.SubmittedReport
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the filter calls each expense and what its menu offers about its reimbursement. */
class ReimbursementStateTest {
    private val date = LocalDate.of(2026, 12, 17)
    private val spouse = 2L
    private val names = mapOf(spouse to "Sam")

    private fun expense(
        paidById: Long? = USER_ID,
        notReimbursed: Boolean = false,
        paybackTo: Long? = null,
        report: ReportState? = null,
        hidden: Boolean = false,
    ) = ExpenseDetails(
        Expense(1, 1, date, amountMinor = 1000, currency = "CHF", paidById = paidById, notReimbursed = notReimbursed, hidden = hidden),
        category = null,
        tags = emptyList(),
        photos = emptyList(),
        paybacks = listOfNotNull(paybackTo?.let { Payback(1, 1, date, fromId = null, toId = it, totalMinor = 1000) }),
        report = report?.let { SubmittedReport(1, 1, date, 1000, it) },
    )

    private val notSubmitted = expense()
    private val byAccount = expense(paidById = null)
    private val refused = expense(notReimbursed = true)
    private val paidBack = expense(paybackTo = USER_ID, report = ReportState.PAID)
    private val submitted = expense(report = ReportState.OPEN)
    private val rejected = expense(report = ReportState.REJECTED)
    // The account gave the user the money for what the spouse paid: the user has to pass it on.
    private val toPassOn = expense(paidById = spouse, paybackTo = USER_ID)

    private val hidden = expense(paybackTo = USER_ID, report = ReportState.PAID, hidden = true)

    private val all = listOf(notSubmitted, byAccount, refused, paidBack, submitted, rejected, toPassOn, hidden)

    @Test
    fun everyExpenseThatSomebodyPaidHasOneState() {
        assertEquals(
            listOf(
                Reimbursement.NOT_SUBMITTED, null, Reimbursement.NOT_REIMBURSED, Reimbursement.PAID_BACK, Reimbursement.SUBMITTED,
                Reimbursement.NOT_SUBMITTED, null, Reimbursement.HIDDEN,
            ),
            all.map { it.paid.reimbursement },
        )
    }

    @Test
    fun theMenuMarksWhatTheAccountOwesAndTakesTheMarkOff() {
        assertEquals(listOf(true, null, false, null, true, true, null, null), all.map { markOffered(Tracking.USER_PAYS, it.paid) })
        assertEquals(listOf<Boolean?>(null), all.map { markOffered(Tracking.OFF, it.paid) }.distinct())
    }

    @Test
    fun theFilterOffersTheStatesThatOccurWhileTheAccountTracksThem() {
        assertEquals(Reimbursement.entries, filterChoices(all, Tracking.USER_PAYS, names).reimbursements)
        assertEquals(listOf(Reimbursement.NOT_REIMBURSED), filterChoices(listOf(byAccount, refused), Tracking.USER_PAYS, names).reimbursements)
        assertEquals(emptyList<Reimbursement>(), filterChoices(all, Tracking.OFF, names).reimbursements)
    }

    @Test
    fun theFilterOffersWhoIsOwedWhileTheAccountTracksThem() {
        // The spouse is owed what the user has to pass on, also where that is all, so no expense has a state.
        assertEquals(listOf(spouse, USER_ID), filterChoices(all, Tracking.USER_PAYS, names).owedTo)
        assertEquals(listOf(spouse), filterChoices(listOf(toPassOn), Tracking.ACCOUNT_PAYS, names).owedTo)
        assertEquals(emptyList<Reimbursement>(), filterChoices(listOf(toPassOn), Tracking.ACCOUNT_PAYS, names).reimbursements)
        assertEquals(emptyList<Long>(), filterChoices(listOf(byAccount, refused, paidBack), Tracking.USER_PAYS, names).owedTo)
        assertEquals(emptyList<Long>(), filterChoices(all, Tracking.OFF, names).owedTo)
    }
}
