package app.sliptrail.core.search

import app.sliptrail.core.folded
import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.report.convertedMinor
import java.io.Serializable
import java.time.LocalDate

/**
 * Where an expense stands that a person paid, or that the account refused to pay back, as the filter offers it. A
 * [HIDDEN] one was paid back and taken out of the list: it passes only the filter that asks for it.
 */
enum class Reimbursement { NOT_SUBMITTED, SUBMITTED, PAID_BACK, NOT_REIMBURSED, HIDDEN }

/**
 * What the expense list is narrowed to; every part that is unset lets all through, so the default shows everything. It
 * is [Serializable] so that the screen can keep it across process death. [category] and [tag] are names, as in the
 * report; the amounts are minor units of the account's currency, both ends included, as the report counts them.
 */
data class ExpenseFilter(
    /** Words that must all occur in the merchant, the comment, the category, the tags or the text read from a page; case and accents do not matter. */
    val query: String = "",
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val minMinor: Long? = null,
    val maxMinor: Long? = null,
    val category: String? = null,
    val tag: String? = null,
    /** The receipt's currency, which can differ from the account's. */
    val currency: String? = null,
    val reimbursement: Reimbursement? = null,
    /** A person, by id: only the expenses that they are out of pocket for. */
    val owedTo: Long? = null,
) : Serializable {
    /** How many filters are set; the date range counts once, and so does the amount range. The search words are not counted. */
    val count: Int get() = listOf(from ?: to, minMinor ?: maxMinor, category, tag, currency, reimbursement ?: owedTo).count { it != null }

    /** The filter without the search words, so that "clear filters" leaves what was typed. */
    fun withoutFilters() = ExpenseFilter(query)
}

/**
 * An expense to search, with its [reimbursement] state, or none when the account paid it itself, and the person who is
 * out of pocket for it ([owedTo]), if anybody is; the text that the words are matched against is made on the first search
 * and kept.
 */
class SearchableExpense(val expense: ReportExpense, val reimbursement: Reimbursement? = null, val owedTo: Long? = null) {
    private val text: String by lazy {
        val pages = expense.pages.mapNotNull { it.ocrText }.map(::textOfOcrLines)
        folded((listOf(expense.merchant, expense.comment, expense.category.orEmpty()) + expense.tags + pages).joinToString("\n"))
    }

    internal fun contains(words: List<String>) = words.all { it in text }
}

/**
 * The expenses that pass the filter, in the order given, with their total in the account's [currency] counted as the
 * report counts it: the shares of the expenses that have a rate, those whose rate is still pending ([pendingCount])
 * left out.
 */
class SearchResult(val expenses: List<ReportExpense>, val totalMinor: Long, val pendingCount: Int)

/**
 * The [expenses] that [filter] lets through; hidden ones only if it asks for them. A pending expense has no amount in the account's [currency], so it stays
 * out while an amount range is set.
 */
fun search(expenses: List<SearchableExpense>, filter: ExpenseFilter, currency: String): SearchResult {
    val words = folded(filter.query).split(WHITESPACE).filter { it.isNotEmpty() }
    val amounts = ArrayList<Long?>()
    val passed = expenses.filter { searchable ->
        val amount = searchable.expense.convertedMinor(currency)
        (filter.allows(searchable.expense, amount) && filter.allowsDebt(searchable) && searchable.contains(words))
            .also { if (it) amounts += amount }
    }
    return SearchResult(passed.map { it.expense }, amounts.sumOf { it ?: 0L }, amounts.count { it == null })
}

private val WHITESPACE = Regex("\\s+")

private fun ExpenseFilter.allowsDebt(searchable: SearchableExpense): Boolean {
    val state = searchable.reimbursement
    return (if (reimbursement == null) state != Reimbursement.HIDDEN else state == reimbursement) && (owedTo == null || searchable.owedTo == owedTo)
}

/** Whether [expense], which counts [amount] in the account's currency, passes the filter without its search words, state and debt. */
private fun ExpenseFilter.allows(expense: ReportExpense, amount: Long?): Boolean =
    (from == null || expense.date >= from) && (to == null || expense.date <= to) &&
        ((minMinor == null && maxMinor == null) || (amount != null && amount >= (minMinor ?: amount) && amount <= (maxMinor ?: amount))) &&
        (category == null || expense.category.equals(category, ignoreCase = true)) &&
        (tag == null || expense.tags.any { it.equals(tag, ignoreCase = true) }) &&
        (currency == null || expense.currency == currency)

/**
 * The text of stored OCR lines, one per row: each line is `left top right bottom angle|text` (`OcrLine.format`), and
 * only the text after the first bar is words; the numbers before it are the line's box.
 */
internal fun textOfOcrLines(ocrText: String): String =
    ocrText.lineSequence().mapNotNull { line -> line.indexOf('|').takeIf { it > 0 }?.let { line.substring(it + 1) } }.joinToString("\n")
