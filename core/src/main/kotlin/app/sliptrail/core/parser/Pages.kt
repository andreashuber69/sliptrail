package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.parser.Reason.Key
import java.time.LocalDate

/**
 * Merges the readings of a receipt's [pages], in their order, each read on its own by [parseReceipt]; a page that could
 * not be read is an empty reading, with every field null. One page is returned as it is. Of several, each field comes
 * from one page, whose number its reason names:
 * - the total from the last page that shows one, since a bill ends with its total and carries a subtotal forward
 *   from page to page, read on the page that is surest of that amount, as a bill may be surer than its card slip,
 *   unless the last page read it LOW;
 * - the merchant from the first page, as the top of a later page is the middle of the bill, unless that page only guesses
 *   it and a later one has the payment slip, whose payee it then is;
 * - the date and the time together from the page that shows the latest of them, as a payment slip comes after its
 *   bill, leaving out a date after [today] plus a day, as [parseReceipt] does, unless every page's date is;
 * - the currency from the page that is surest of it, of pages as sure from the total's page, so that it is the
 *   total's, else from the first.
 *
 * The total is LOW when another page shows a larger amount, as the subtotals of a bill in order grow up to its total,
 * while a tip slip, a deposit slip or pages in the wrong order do not, when another page is surer of another amount,
 * or when a page is empty, which may have held the total. The date is LOW when the pages show different dates, as it
 * is when one page does, and the other pages' dates become its alternatives, best first; the time is LOW when they
 * show different times on that date, and the currency when they show different currencies. No field is surer than
 * its page read it.
 */
fun mergePages(pages: List<ParsedReceipt>, today: LocalDate = LocalDate.now()): ParsedReceipt {
    require(pages.isNotEmpty()) { "A receipt has at least one page" }
    if (pages.size == 1) return pages.single()

    val limit = today.plusDays(1)
    val all = pages.indices.toList()
    val past = all.filter { page -> pages[page].date.let { it == null || it.value <= limit } }
    val dated = past.takeIf { kept -> kept.any { pages[it].date != null } } ?: all
    val ranked = dated.sortedWith(
        compareBy<Int>(
            { pages[it].date?.value }, { pages[it].time?.value }, { pages[it].date?.confidence },
            { pages[it].time?.confidence }, { -it },
        ).reversed(),
    )
    val latest = ranked.first()
    val date = pages[latest].date
    val dates = dated.mapNotNull { pages[it].date?.value }.distinct()
    val times = dated.filter { pages[it].date?.value == date?.value }.mapNotNull { pages[it].time?.value }.distinct()
    fun doubt(values: List<*>, key: Key) = Reason(key, listOf(values.size)).takeIf { values.size > 1 }
    // The dates for the user to pick instead, best first: the pages' dates from the latest, then the pages' own others.
    val otherDates = ranked.mapNotNull { pages[it].date?.value } + ranked.flatMap { pages[it].date?.alternatives.orEmpty() }
    fun amount(page: Int?) = page?.let { pages[it].total?.value }
    val lastTotal = all.lastOrNull { amount(it) != null }
    // The page surest of the last page's total, unless the last page only guessed it.
    val totalPage = lastTotal?.takeIf { pages[it].total?.confidence != LOW }?.let { last ->
        all.filter { compareValues(amount(it), amount(last)) == 0 }
            .maxWith(compareBy({ pages[it].total?.confidence }, { it == last }))
    } ?: lastTotal
    val larger = all.maxWith(compareBy({ amount(it) }, { -it })).takeIf { compareValues(amount(it), amount(totalPage)) > 0 }
    val confidence = totalPage?.let { pages[it].total?.confidence }
    val surer = all.firstOrNull {
        compareValues(amount(it), amount(totalPage)) != 0 && compareValues(pages[it].total?.confidence, confidence) > 0
    }
    val unread = all.firstOrNull { lastTotal != null && pages[it] == ParsedReceipt(null, null, null, null) }
    val totalDoubt = larger?.let { Reason(Key.PAGE_LARGER_AMOUNT, listOf(it + 1)) }
        ?: surer?.let { Reason(Key.PAGE_SURER_AMOUNT, listOf(it + 1)) }
        ?: unread?.let { Reason(Key.PAGE_UNREAD, listOf(it + 1)) }
    val currencyPage = all.filter { pages[it].currency != null }
        .maxWithOrNull(compareBy({ pages[it].currency?.confidence }, { it == totalPage }, { -it }))
    val codes = pages.mapNotNull { it.currency?.value }.distinct()
    val payeePage = all.firstOrNull { pages[it].merchant.isPayee }.takeIf { pages.first().merchant?.confidence != MEDIUM }
    fun several(code: String) = Reason(Key.PAGES_CURRENCIES, listOf(listed(listOf(code) + (codes - code))))
    return ParsedReceipt(
        date = date?.on(latest, doubt(dates, Key.PAGES_DATES))
            ?.let { it.copy(alternatives = otherDates.distinct() - it.value) },
        time = pages[latest].time?.on(latest, doubt(times, Key.PAGES_TIMES)),
        total = totalPage?.let { pages[it].total?.on(it, totalDoubt) },
        currency = currencyPage?.let { page ->
            pages[page].currency?.let { it.on(page, several(it.value).takeIf { codes.size > 1 }) }
        },
        merchant = (payeePage ?: 0).let { pages[it].merchant?.on(it) },
    )
}

/**
 * The field as read on page [index], counted from 0, which its reason names; LOW for a [doubt], whose reason follows
 * the page's own when the page already read it LOW.
 */
private fun <T> Field<T>.on(index: Int, doubt: Reason? = null): Field<T> {
    val reason = listOfNotNull(evidence.reason.takeIf { doubt == null || confidence == LOW }, doubt).reduce(Reason::and)
    val confidence = if (doubt == null) confidence else LOW
    return copy(confidence = confidence, evidence = evidence.copy(reason = reason.onPage(index + 1)))
}
