package app.sliptrail.ui

import app.sliptrail.R
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.payback.Owed
import app.sliptrail.core.payback.owed
import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.data.Account
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.data.amounts
import app.sliptrail.data.submitProblem
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText

/** Says who paid an expense of [account] when that is not who usually does; null otherwise, and while tracking is off. */
internal fun paidByNote(account: Account, paidById: Long?): UiText? = when {
    account.tracking == Tracking.OFF || paidById == account.tracking.usualPayer -> null
    paidById == null -> uiText(R.string.list_paid_by_account, account.name)
    else -> uiText(R.string.list_paid_by_me)
}

/** What [account] owes the user for those of [paid] that are its own, or null when that is nothing. */
internal fun owedToUser(account: Account, paid: List<PaidExpense>): Owed? =
    owed(paid.filter { it.expense.accountId == account.id }.map { it.expense.amounts() to it.debt }, account.currency)
        .firstOrNull { it.debt == Debt(null, USER_ID) }

/** The periods that the report screen offers for [account] with these [expenses]; it starts with the first. */
internal fun periodKinds(account: Account, expenses: List<ExpenseDetails>): List<PeriodKind> = PeriodKind.entries.filter {
    when (it) {
        PeriodKind.NOT_SUBMITTED -> account.tracking == Tracking.USER_PAYS
        PeriodKind.OWED_TO_ME -> account.tracking != Tracking.OFF && expensesFor(it, expenses).isNotEmpty()
        PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM -> true
    }
}

/** Those of [expenses] that a report of [kind] picks from: all of them where its days say what it holds. */
internal fun expensesFor(kind: PeriodKind, expenses: List<ExpenseDetails>) = when (kind) {
    PeriodKind.NOT_SUBMITTED -> expenses.filter { it.paid.isNotSubmittedYet }
    PeriodKind.OWED_TO_ME -> expenses.filter { it.paid.debt?.to == USER_ID }
    PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM -> expenses
}

/** The days from the first to the last of [expenses], for a report that is not picked by its days; null when there are none. */
internal fun daysOf(expenses: List<ExpenseDetails>): ReportPeriod? =
    if (expenses.isEmpty()) null else ReportPeriod.Custom(expenses.minOf { it.expense.date }, expenses.maxOf { it.expense.date })

/** Whether saving a report of [account] with these [expenses] asks if it is being submitted. */
internal fun asksAboutSubmitting(account: Account, expenses: List<ExpenseDetails>) =
    account.tracking == Tracking.USER_PAYS && submitProblem(expenses.map { it.paid }, account.currency) == null
