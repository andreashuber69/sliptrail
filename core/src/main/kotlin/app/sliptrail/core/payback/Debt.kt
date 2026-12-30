package app.sliptrail.core.payback

import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.report.convertedMinor

/** Money given to the person [to]: by the person [from], or by the account when that is null. Persons are ids. */
data class Transfer(val from: Long?, val to: Long)

/**
 * What is still to be paid back for an expense: the person [to] is out of pocket, and the person [from] owes them, or
 * the account when that is null. A person owes when the account gave them the money that another one is out of pocket for.
 */
data class Debt(val from: Long?, val to: Long) {
    val byAccount get() = from == null
}

/**
 * Who is out of pocket for an expense that the person [paidBy] paid, after [paybacks] in the order they were recorded;
 * null when nobody is, because the account paid (null) or everything was paid back. Whoever pays the one who is out of
 * pocket takes their place, until it is the one who owes the money: then it is settled. The result does not depend on
 * whether the account paid before or after the others.
 */
fun debtOf(paidBy: Long?, paybacks: List<Transfer>): Debt? {
    var debt = Debt(null, paidBy ?: return null)
    for (payback in paybacks) debt = debt.after(payback) ?: return null
    return debt
}

/** What is left of this debt after [payback]; null when it is settled. */
fun Debt.after(payback: Transfer): Debt? = when (payback) {
    Transfer(from, to) -> null
    // The account paid someone else, who has to pass it on.
    else -> if (payback.from == null) Debt(payback.to, to) else Debt(from, payback.from)
}

/**
 * Whether [payback] pays something of this debt: the account pays only once, to anyone, and a person only the one who is
 * out of pocket.
 */
fun Debt.takes(payback: Transfer): Boolean = if (payback.from == null) byAccount else payback.to == to && payback.from != to

/**
 * The [expenses] for which [debt] is owed, with their total in the account's currency, counted as the report counts it:
 * those whose rate is still pending ([pendingCount]) are left out.
 */
class Owed(val debt: Debt, val expenses: List<ReportExpense>, val totalMinor: Long, val pendingCount: Int)

/** What is owed in an account with this [currency], each debt once: first what the account owes, then by person. */
fun owed(expenses: List<Pair<ReportExpense, Debt?>>, currency: String): List<Owed> =
    expenses.filter { (_, debt) -> debt != null }.groupBy({ (_, debt) -> debt!! }, { (expense, _) -> expense })
        .map { (debt, owed) ->
            val amounts = owed.map { it.convertedMinor(currency) }
            Owed(debt, owed, amounts.filterNotNull().sum(), amounts.count { it == null })
        }
        .sortedWith(compareBy({ it.debt.from ?: 0L }, { it.debt.to }))
