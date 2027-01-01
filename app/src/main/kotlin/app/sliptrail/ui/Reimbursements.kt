package app.sliptrail.ui

import androidx.annotation.StringRes
import app.sliptrail.R
import app.sliptrail.core.payback.Debt
import app.sliptrail.core.payback.Owed
import app.sliptrail.core.payback.Transfer
import app.sliptrail.core.payback.after
import app.sliptrail.core.payback.owed
import app.sliptrail.core.payback.takes
import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.core.report.convertedMinor
import app.sliptrail.data.Account
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.PaidExpense
import app.sliptrail.data.Payback
import app.sliptrail.data.ReportState
import app.sliptrail.data.SubmittedReport
import app.sliptrail.data.Tracking
import app.sliptrail.data.USER_ID
import app.sliptrail.data.amounts
import app.sliptrail.data.submitProblem
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText
import java.time.LocalDate

/**
 * Says who paid an expense of [account] when that is a person who does not usually, and null otherwise, and while tracking is
 * off. What the account paid is not named: it is who bears the cost in the end. [names] are those of the people besides the
 * user; null too until the person's is read.
 */
internal fun paidByNote(account: Account, paidById: Long?, names: Map<Long, String>): UiText? = when {
    account.tracking == Tracking.OFF || paidById == null || paidById == account.tracking.usualPayer -> null
    paidById == USER_ID -> uiText(R.string.list_paid_by_me)
    else -> names[paidById]?.let { uiText(R.string.list_paid_by, it) }
}

/**
 * What the menu of a saved expense offers for [paid] in an account with this [tracking]: true marks it as not reimbursed,
 * false takes that back, and null is neither, as the account does not owe it.
 */
internal fun markOffered(tracking: Tracking, paid: PaidExpense): Boolean? = when {
    tracking == Tracking.OFF -> null
    paid.expense.notReimbursed -> false
    paid.debt?.byAccount == true -> true
    else -> null
}

/** What is owed in [account] for those of [paid] that are its own, each debt once: first what the account owes. */
internal fun owedIn(account: Account, paid: List<PaidExpense>): List<Owed> =
    owed(paid.filter { it.expense.accountId == account.id }.map { it.expense.amounts() to it.debt }, account.currency)

/** Who is out of pocket for one of [paid]: the others by their [names], then the user. */
internal fun owedPeople(paid: List<PaidExpense>, names: Map<Long, String>): List<Long> =
    paid.mapNotNull { it.debt?.to }.distinct().sortedWith(compareBy<Long> { it == USER_ID }.thenBy(String.CASE_INSENSITIVE_ORDER) { names[it].orEmpty() })

/** "Owed to me" for the user and "Owed to Mia" for another person, whose name is empty in [names] until it is read. */
internal fun owedToText(personId: Long, names: Map<Long, String>): UiText =
    if (personId == USER_ID) uiText(R.string.report_owed_to_me) else uiText(R.string.report_owed_to, names[personId].orEmpty())

/** What [account] owes the user for those of [paid] that are its own, or null when that is nothing. */
internal fun owedToUser(account: Account, paid: List<PaidExpense>): Owed? = owedIn(account, paid).firstOrNull { it.debt == Debt(null, USER_ID) }

/**
 * Who owes whom the [amount] of [debt], such as "Work owes you 12.50 EUR". Where the account is named above, [accountName]
 * is null, and what the account owes reads "Owes you …". [names] are those of the people besides the user; null too until
 * those of the debt are read.
 */
internal fun owedNote(debt: Debt, accountName: String?, names: Map<Long, String>, amount: String): UiText? {
    val (from, to) = debt
    val debtor = if (from == null) accountName else names[from]
    if (to == USER_ID) {
        if (from == null && accountName == null) return uiText(R.string.accounts_owes_you, amount)
        return debtor?.let { uiText(R.string.list_owes_you, it, amount) }
    }
    val creditor = names[to] ?: return null
    return when {
        from == USER_ID -> uiText(R.string.debt_you_owe, creditor, amount)
        from == null && accountName == null -> uiText(R.string.accounts_owes, creditor, amount)
        else -> debtor?.let { uiText(R.string.debt_owes, it, creditor, amount) }
    }
}

/** Who owes whom in [debt] of the account [accountName], without the amount, such as "Family owes Mia"; as [owedNote] otherwise. */
internal fun debtTitle(debt: Debt, accountName: String, names: Map<Long, String>): UiText? =
    whoOwes(debt, accountName, names, R.string.reimbursements_owes_you, R.string.reimbursements_you_owe, R.string.reimbursements_owes)

/** The sentence about [debt] among three, each naming who is not the user: [owesYou], [youOwe] and, between others, [owes]. */
private fun whoOwes(
    debt: Debt,
    accountName: String,
    names: Map<Long, String>,
    @StringRes owesYou: Int,
    @StringRes youOwe: Int,
    @StringRes owes: Int,
): UiText? {
    val (from, to) = debt
    val debtor = if (from == null) accountName else names[from]
    if (to == USER_ID) return debtor?.let { uiText(owesYou, it) }
    val creditor = names[to] ?: return null
    return if (from == USER_ID) uiText(youOwe, creditor) else debtor?.let { uiText(owes, it, creditor) }
}

/**
 * Who can have given the money for [debt], the account being null: the account only pays what it owes itself, a person
 * only somebody else. [others] are the people besides the user.
 */
internal fun payers(debt: Debt, others: List<Long>): List<Long?> = (listOf(null, USER_ID) + others).filter { debt.takes(Transfer(it, debt.to)) }

/** Who a new payback of [debt] starts with: whoever owes it, and for what the account owes somebody else, the user. */
internal fun usualPayer(debt: Debt): Long? = debt.from ?: USER_ID.takeIf { debt.to != USER_ID }

/**
 * What [debt] of the account [accountName] leaves owed when [payer] pays it, such as "Family then owes you this amount.";
 * null until the people are read. [names] are those of the people besides the user.
 */
internal fun afterPayback(debt: Debt, payer: Long?, accountName: String, names: Map<Long, String>): UiText? {
    val left = debt.after(Transfer(payer, debt.to)) ?: return uiText(R.string.payback_settles)
    return whoOwes(left, accountName, names, R.string.payback_then_owes_you, R.string.payback_then_you_owe, R.string.payback_then_owes)
}

/** Who gave whom the money of [payback], such as "you paid Mia"; null until the people are read, as in [owedNote]. */
internal fun paybackNote(payback: Payback, accountName: String, names: Map<Long, String>): UiText? {
    val from = payback.fromId
    val to = payback.toId
    if (from == USER_ID) return names[to]?.let { uiText(R.string.payback_you_paid, it) }
    val payer = (if (from == null) accountName else names[from]) ?: return null
    if (to == USER_ID) return uiText(R.string.payback_paid_you, payer)
    return names[to]?.let { uiText(R.string.payback_paid, payer, it) }
}

/**
 * Which of [paybacks] can be deleted: those that are not a report's, which is set back to open instead, and that are the
 * latest of every one of [expenses] that they cover.
 */
internal fun deletable(paybacks: List<Payback>, expenses: List<PaidExpense>): Set<Long> {
    val followed = expenses.flatMapTo(HashSet()) { expense -> expense.paybacks.map { it.id }.sorted().dropLast(1) }
    return paybacks.filter { it.reportId == null && it.id !in followed }.mapTo(HashSet()) { it.id }
}

/**
 * Those of [expenses] that the list and a report of [account] start with: all but the hidden ones. While it does not track
 * reimbursements, that is all of them, as nothing about reimbursements shows then.
 */
internal fun shownExpenses(account: Account, expenses: List<ExpenseDetails>) =
    if (account.tracking == Tracking.OFF) expenses else expenses.filterNot { it.expense.hidden }

/** Those of [expenses] that a swipe on the form of [open] goes through: the hidden ones among themselves, the others among theirs. */
internal fun swipedThrough(account: Account, expenses: List<ExpenseDetails>, open: ExpenseDetails): List<ExpenseDetails> {
    val shown = shownExpenses(account, expenses)
    return if (open in shown) shown else expenses - shown.toSet()
}

/**
 * The periods that the report screen offers for [account] with these [expenses]; it starts with the first. Those of what is
 * owed come last, one for each person who is out of pocket, ordered by their [names].
 */
internal fun periodChoices(account: Account, expenses: List<ExpenseDetails>, names: Map<Long, String>): List<PeriodChoice> = buildList {
    if (account.tracking == Tracking.USER_PAYS) add(PeriodChoice(PeriodKind.NOT_SUBMITTED))
    add(PeriodChoice(PeriodKind.MONTH))
    add(PeriodChoice(PeriodKind.YEAR))
    add(PeriodChoice(PeriodKind.CUSTOM))
    if (account.tracking != Tracking.OFF) owedPeople(expenses.map { it.paid }, names).forEach { add(PeriodChoice(PeriodKind.OWED, it)) }
}

/** Those of [expenses] that a report of [choice] picks from: all of them where its days say what it holds. */
internal fun expensesFor(choice: PeriodChoice, expenses: List<ExpenseDetails>) = when (choice.kind) {
    PeriodKind.NOT_SUBMITTED -> expenses.filter { it.paid.isNotSubmittedYet }
    PeriodKind.OWED -> expenses.filter { it.paid.debt?.to == choice.owedTo }
    PeriodKind.MONTH, PeriodKind.YEAR, PeriodKind.CUSTOM -> expenses
}

/** The days from the first to the last of [expenses], for a report that is not picked by its days; null when there are none. */
internal fun daysOf(expenses: List<ExpenseDetails>): ReportPeriod? =
    if (expenses.isEmpty()) null else ReportPeriod.Custom(expenses.minOf { it.expense.date }, expenses.maxOf { it.expense.date })

/** Whether saving a report of [account] with these [expenses] asks if it is being submitted. */
internal fun asksAboutSubmitting(account: Account, expenses: List<ExpenseDetails>) =
    account.tracking == Tracking.USER_PAYS && submitProblem(expenses.map { it.paid }, account.currency) == null

/** How many expenses, and their total in the account's currency as the report counts it: those without a rate are left out. */
internal data class Sum(val count: Int, val totalMinor: Long, val pendingCount: Int)

private fun sumOf(expenses: List<PaidExpense>, currency: String): Sum {
    val amounts = expenses.map { it.expense.amounts().convertedMinor(currency) }
    return Sum(amounts.size, amounts.filterNotNull().sum(), amounts.count { it == null })
}

/** What "Hide reimbursed expenses" takes out of the list: the expenses with these [ids], which add up to [sum]. */
internal class Hideable(val ids: List<Long>, val sum: Sum)

/** Those of [expenses] that are paid back and not hidden yet; with a [reportId], only those of that report. */
internal fun hideable(expenses: List<PaidExpense>, currency: String, reportId: Long? = null): Hideable {
    val found = expenses.filter { it.isPaidBack && !it.expense.hidden && (reportId == null || it.expense.reportId == reportId) }
    return Hideable(found.map { it.expense.id }, sumOf(found, currency))
}

/** True once the report [reportId] is paid and nothing of it can be hidden, so there is nothing to ask about, now or later. */
internal fun nothingToHide(expenses: List<PaidExpense>, currency: String, reportId: Long?): Boolean =
    hideable(expenses, currency, reportId).ids.isEmpty() &&
        expenses.any { it.expense.reportId == reportId && it.report?.state == ReportState.PAID }

/** Those of [expenses] that the next report should have. */
internal fun notSubmitted(expenses: List<PaidExpense>, currency: String): Sum = sumOf(expenses.filter { it.isNotSubmittedYet }, currency)

/**
 * A submitted report as the Reimbursements screen shows it: when it was marked as paid, what the account would pay with
 * it now ([due]) and whether someone else paid one of those, so that marking it as paid asks who received the money, and
 * what a rejected one still holds that somebody is out of pocket for ([notResubmitted]).
 */
internal data class ReportLine(val report: SubmittedReport, val paidOn: LocalDate?, val due: Sum, val asksRecipient: Boolean, val notResubmitted: Sum)

/** [reports] with what [paybacks] and [expenses] of their account say about them, in the same order. */
internal fun reportLines(reports: List<SubmittedReport>, paybacks: List<Payback>, expenses: List<PaidExpense>, currency: String): List<ReportLine> {
    val paidOn = paybacks.mapNotNull { payback -> payback.reportId?.let { it to payback.date } }.toMap()
    val held = expenses.groupBy { it.expense.reportId }
    return reports.map { report ->
        val own = held[report.id].orEmpty()
        val due = own.filter { it.debt?.byAccount == true }
        ReportLine(
            report,
            paidOn[report.id],
            due = sumOf(due, currency),
            asksRecipient = due.any { it.expense.paidById != USER_ID },
            // What the account paid itself was never anybody's to claim again.
            notResubmitted = sumOf(own.filter { it.expense.paidById != null && !it.isPaidBack }, currency),
        )
    }
}
