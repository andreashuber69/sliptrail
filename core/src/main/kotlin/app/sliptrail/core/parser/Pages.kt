package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.LOW
import java.time.LocalDate

/**
 * Merges the readings of a receipt's [pages], in their order, each read on its own by [parseReceipt]. One page is
 * returned as it is. Of several, each field comes from one page, whose number its reason names:
 * - the total from the last page that shows one, since a bill ends with its total and carries a subtotal forward
 *   from page to page, read on the page that is surest of that amount, as a bill may be surer than its card slip;
 * - the merchant from the first page only, as the top of a later page is the middle of the bill;
 * - the date and the time together from the page that shows the latest of them, as a payment slip comes after its
 *   bill, leaving out a date after [today] plus a day, as [parseReceipt] does, unless every page's date is;
 * - the currency from the total's page, so that it is the total's, or else from the first page that shows one,
 *   again read on the page that is surest of it.
 *
 * The date is LOW when the pages show different dates, as it is when one page does, and the other pages' dates become
 * its alternatives; the time is LOW when they show different times on that date, and the currency when they show
 * different currencies. No field is surer than its page read it.
 */
fun mergePages(pages: List<ParsedReceipt>, today: LocalDate = LocalDate.now()): ParsedReceipt {
    require(pages.isNotEmpty()) { "A receipt has at least one page" }
    if (pages.size == 1) return pages.single()

    val limit = today.plusDays(1)
    val all = pages.indices.toList()
    val past = all.filter { page -> pages[page].date.let { it == null || it.value <= limit } }
    val dated = past.takeIf { kept -> kept.any { pages[it].date != null } } ?: all
    val latest = dated.maxWith(
        compareBy(
            { pages[it].date?.value }, { pages[it].time?.value }, { pages[it].date?.confidence },
            { pages[it].time?.confidence }, { -it },
        ),
    )
    val date = pages[latest].date
    val dates = dated.mapNotNull { pages[it].date?.value }.distinct()
    val times = dated.filter { pages[it].date?.value == date?.value }.mapNotNull { pages[it].time?.value }.distinct()
    fun doubt(values: List<*>, what: String) = "latest of ${values.size} different $what on the pages".takeIf { values.size > 1 }
    // The other pages' dates, after the page's own others, for the user to pick instead.
    val otherDates = dated.flatMap { listOfNotNull(pages[it].date?.value) + pages[it].date?.alternatives.orEmpty() }
    // Of the pages that show the value of page [chosen]'s field, the one that read it surest, else [chosen].
    fun <T> surest(chosen: Int?, field: (ParsedReceipt) -> Field<T>?): Int? {
        val value = chosen?.let { field(pages[it]) }?.value ?: return chosen
        return all.filter { field(pages[it])?.value == value }.maxWith(compareBy({ field(pages[it])?.confidence }, { it == chosen }))
    }
    val lastTotal = all.lastOrNull { pages[it].total != null }
    val totalPage = if (lastTotal?.let { pages[it].total?.confidence } == LOW) lastTotal else surest(lastTotal) { it.total }
    fun amount(page: Int?) = page?.let { pages[it].total?.value }
    val larger = all.maxWith(compareBy({ amount(it) }, { -it })).takeIf { compareValues(amount(it), amount(totalPage)) > 0 }
    val unread = all.firstOrNull { lastTotal != null && it > lastTotal && pages[it] == ParsedReceipt(null, null, null, null) }
    val totalDoubt = larger?.let { "page ${it + 1} shows a larger amount" }
        ?: unread?.let { "nothing could be read on page ${it + 1}" }
    val firstCurrency = all.firstOrNull { pages[it].currency != null }
    val currencyPage = surest(totalPage?.takeIf { pages[it].currency != null } ?: firstCurrency) { it.currency }
    val codes = pages.mapNotNull { it.currency?.value }.distinct()
    fun several(code: String) = "the pages show several currencies: ${(listOf(code) + (codes - code)).joinToString(", ")}"
    return ParsedReceipt(
        date = date?.on(latest, doubt(dates, "dates"))
            ?.let { it.copy(alternatives = (it.alternatives + otherDates).distinct() - it.value) },
        time = pages[latest].time?.on(latest, doubt(times, "times")),
        total = totalPage?.let { pages[it].total?.on(it, totalDoubt) },
        currency = currencyPage?.let { page ->
            pages[page].currency?.let { it.on(page, several(it.value).takeIf { codes.size > 1 }) }
        },
        merchant = pages.first().merchant?.on(0),
    )
}

/**
 * The field as read on page [index], counted from 0, which its reason names; LOW for a [doubt], unless the page
 * already read it LOW, whose reason is about the value itself.
 */
private fun <T> Field<T>.on(index: Int, doubt: String? = null): Field<T> {
    val (confidence, reason) = if (doubt != null && confidence != LOW) LOW to doubt else confidence to evidence.reason
    return copy(confidence = confidence, evidence = evidence.copy(reason = "$reason (page ${index + 1})"))
}
