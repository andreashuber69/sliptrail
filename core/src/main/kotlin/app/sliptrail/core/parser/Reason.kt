package app.sliptrail.core.parser

import java.util.Locale

/**
 * Why the parser chose a value or doubts it: a [key] and its [args], so that the review screen can say it in the app's
 * language, while the misread report and the tests read it in [english]. An argument is a count or a page number, a
 * text from the receipt (a total's label, a currency code) or a reason itself, such as each of the clauses that [AND]
 * joins. A key that counts something takes the count as its first argument.
 */
data class Reason(val key: Key, val args: List<Any> = emptyList()) {
    /** The reason in English: the parser's own words, unchanged since they were sentences of its own. */
    val english: String
        get() {
            val count = args.firstOrNull() as? Int
            val text = if (key.one != null && count == 1) key.one else key.text
            return String.format(Locale.ROOT, text, *args.map { (it as? Reason)?.english ?: it }.toTypedArray())
        }

    /**
     * The reasons the parser gives, with their English: [text], and for a key that counts something, [one] for a count
     * of one. The app has a resource for each, named after the key.
     */
    enum class Key(internal val text: String, internal val one: String? = null) {
        // Clauses joined: two reasons one after the other, the page that a value was read on, and a list.
        AND("%1\$s; %2\$s"),
        ON_PAGE("%1\$s (page %2\$d)"),
        LIST("%1\$s, %2\$s"),

        // The date and the time.
        ONLY_DATE("the receipt's only date"),
        ONLY_TIME("the receipt's only time"),
        BEST_PLACED_DATES("best placed of %1\$d different dates", "best placed of %1\$d different date"),
        BEST_PLACED_TIMES("best placed of %1\$d different times", "best placed of %1\$d different time"),
        LATEST_DATES("latest of %1\$d different dates", "latest of %1\$d different date"),
        LATEST_TIMES("latest of %1\$d different times", "latest of %1\$d different time"),
        OTHER_YEAR_CUT_OFF("another date's year may be cut off"),
        YEAR_CUT_OFF("the year may be cut off"),
        MONTH_LOST_ONE("the month may be 11: a digit may be missing"),
        DAY_LOST_ONE("the day may have lost a leading 1"),
        TIME_DIGIT_MISREAD("the last digit of the time may be misread"),
        ALL_DATES_FUTURE("every date on the receipt is in the future"),
        PLACED_DATE_FUTURE("the date next to a time or label is in the future"),
        ONLY_DATE_UP_TO_TODAY("the only date up to today"),

        // The total.
        LABELED("labeled “%1\$s”"),
        MATCHES("matches %1\$s"),
        IGNORING("ignoring amounts in %1\$s"),
        CASH_PAID("cash paid"),
        CASH_MINUS_CHANGE("cash minus change"),
        CARD_PAYMENT("card payment"),
        SUBTOTAL("subtotal"),
        ITEMS_SUM("sum of %1\$d items", "sum of %1\$d item"),
        SECOND_TOTAL_ROW("second total row"),
        NO_TOTAL_ROW("no total row"),
        CASH_PAID_MINUS_CHANGE("cash paid minus change"),
        LARGEST_AMOUNT("largest amount"),
        THREE_DECIMALS("a whole amount in a currency with three decimals, maybe read as thousands"),

        // The currency.
        KR_SWEDISH("“kr” with Swedish words"),
        KR_NORWEGIAN("“kr” with Norwegian words"),
        KR_DANISH("“kr” with Danish words"),
        KR_ICELANDIC("“kr” with Icelandic words"),
        CURRENCIES("the receipt shows several currencies: %1\$s"),
        SIGN_ON_TOTAL("currency sign on the total row"),
        SIGN_ON_ROWS("currency sign on %1\$d row(s)", "currency sign on %1\$d row(s)"),
        NO_SIGN("no currency sign; guessed from VAT numbers and tax words"),

        // The merchant.
        NAME_FIRST_LINE("the first line at the top that looks like a name; none is printed larger"),
        NAME_TILTED("the largest print at the top, but the photo is too tilted to compare print sizes"),
        NAME_LINE_ABOVE("a line in large print, but a line above it may be the name"),
        NAME_SMALL_BESIDE("large print at the top, but with smaller print beside it"),
        NAME_LARGEST("the largest print at the top"),
        NAME_AS_LARGE("a line in large print, but others at the top are about as large"),
        NAME_PAYEE("the payee of the payment slip, who may not be the shop"),

        // A receipt of several pages.
        PAGES_DATES("latest of %1\$d different dates on the pages", "latest of %1\$d different date on the pages"),
        PAGES_TIMES("latest of %1\$d different times on the pages", "latest of %1\$d different time on the pages"),
        PAGE_LARGER_AMOUNT("page %1\$d shows a larger amount"),
        PAGE_SURER_AMOUNT("page %1\$d is surer of another amount"),
        PAGE_UNREAD("nothing could be read on page %1\$d"),
        PAGES_CURRENCIES("the pages show several currencies: %1\$s"),
        ;

        /** Whether the key counts something, so that its text is a plural. */
        val counts: Boolean get() = one != null
    }
}

/** This reason, then [next]. */
internal infix fun Reason.and(next: Reason) = Reason(Reason.Key.AND, listOf(this, next))

/** This reason for a value read on page [number] of several, counted from 1. */
internal fun Reason.onPage(number: Int) = Reason(Reason.Key.ON_PAGE, listOf(this, number))

/**
 * [items], reasons or texts from the receipt, at least one, as one argument: the item if there is one, else a
 * [Reason.Key.LIST].
 */
internal fun listed(items: List<Any>): Any = items.reduceRight { item, rest -> Reason(Reason.Key.LIST, listOf(item, rest)) }
