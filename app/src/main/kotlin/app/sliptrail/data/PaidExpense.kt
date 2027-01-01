package app.sliptrail.data

import androidx.room3.Embedded
import androidx.room3.Junction
import androidx.room3.Relation
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.payback.Transfer
import app.sliptrail.core.payback.debtOf
import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.search.Reimbursement

/** An expense with what decides who has to be paid back for it: its paybacks and the report it was submitted in. */
data class PaidExpense(
    @Embedded val expense: Expense,
    @Relation(
        parentColumns = ["id"],
        entityColumns = ["id"],
        associateBy = Junction(PaybackExpense::class, parentColumns = ["expenseId"], entityColumns = ["paybackId"]),
    )
    val paybacks: List<Payback>,
    @Relation(parentColumns = ["reportId"], entityColumns = ["id"])
    val report: SubmittedReport?,
) {
    /** Who is out of pocket for it and who owes them; null when nobody is, or the account refused to pay. */
    val debt: Debt? get() = if (expense.notReimbursed) null else debtOf(expense.paidById, paybacks.sortedBy { it.id }.map { Transfer(it.fromId, it.toId) })

    /** True once the account has given somebody the money for it, who may still owe it to the one who paid. */
    val isPaidByAccount get() = expense.paidById != null && !expense.notReimbursed && debt?.byAccount != true

    /** True once whoever paid it has the money back. False when the account paid it itself, or refused to. */
    val isPaidBack get() = isPaidByAccount && debt == null

    /** True while it is in a report that is open or paid: no other report can have it, and it cannot leave the account. */
    val isSubmitted get() = report != null && report.state != ReportState.REJECTED

    /** True when the next report should have it: the account owes it and it is in no open or paid report. */
    val isNotSubmittedYet get() = debt?.byAccount == true && !isSubmitted

    /** What the filter calls it, or null when the account paid it itself, and while it only has to pass the money on. */
    val reimbursement get() = when {
        expense.hidden -> Reimbursement.HIDDEN
        expense.notReimbursed -> Reimbursement.NOT_REIMBURSED
        isPaidBack -> Reimbursement.PAID_BACK
        debt?.byAccount != true -> null
        isSubmitted -> Reimbursement.SUBMITTED
        else -> Reimbursement.NOT_SUBMITTED
    }
}

/** Its amounts as the report and the debts count them, without what neither needs for that. */
internal fun Expense.amounts() = ReportExpense(id, date, time, amountMinor, currency, rate, rateManual, comment, share = share, merchant = merchant)
