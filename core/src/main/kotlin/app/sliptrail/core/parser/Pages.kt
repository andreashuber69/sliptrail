package app.sliptrail.core.parser

import java.time.LocalDate

/**
 * Merges the readings of a receipt's [pages], in their order, each read on its own by [parseReceipt]. One page is
 * returned as it is. Of several, each field comes from one page, whose number its reason names:
 * - the total from the last page that shows one, since a bill ends with its total and carries a subtotal forward
 *   from page to page;
 * - the merchant from the first page only, as the top of a later page is the middle of the bill;
 * - the date and the time together from the page that shows the latest of them, as a payment slip comes after its
 *   bill, leaving out a date after [today] plus a day, as [parseReceipt] does, unless every page's date is;
 * - the currency from the total's page, so that it is the total's, or else from the first page that shows one.
 *
 * No field is surer than its page read it.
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
    val totalPage = all.lastOrNull { pages[it].total != null }
    val currencyPage = totalPage?.takeIf { pages[it].currency != null } ?: all.firstOrNull { pages[it].currency != null }
    return ParsedReceipt(
        date = pages[latest].date?.on(latest),
        time = pages[latest].time?.on(latest),
        total = totalPage?.let { pages[it].total?.on(it) },
        currency = currencyPage?.let { pages[it].currency?.on(it) },
        merchant = pages.first().merchant?.on(0),
    )
}

/** The field as read on page [index], counted from 0, which its reason names. */
private fun <T> Field<T>.on(index: Int) = copy(evidence = evidence.copy(reason = "${evidence.reason} (page ${index + 1})"))
