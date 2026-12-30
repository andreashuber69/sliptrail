package app.sliptrail.ui

import app.sliptrail.R
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.payback.Owed
import app.sliptrail.core.payback.owed
import app.sliptrail.data.Account
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.data.amounts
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
