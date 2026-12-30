package app.sliptrail.ui

import app.sliptrail.R
import app.sliptrail.data.Account
import app.sliptrail.data.Tracking
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText

/** Says who paid an expense of [account] when that is not who usually does; null otherwise, and while tracking is off. */
internal fun paidByNote(account: Account, paidById: Long?): UiText? = when {
    account.tracking == Tracking.OFF || paidById == account.tracking.usualPayer -> null
    paidById == null -> uiText(R.string.list_paid_by_account, account.name)
    else -> uiText(R.string.list_paid_by_me)
}
