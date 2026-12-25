package app.sliptrail.core.parser

import app.sliptrail.core.parser.Confidence.HIGH
import app.sliptrail.core.parser.Confidence.LOW
import app.sliptrail.core.parser.Confidence.MEDIUM
import app.sliptrail.core.parser.Reason.Key
import java.time.LocalDate
import java.time.LocalTime

/** A field and the row it was read from. */
internal class Located<T>(val field: Field<T>, val row: Row)

/**
 * Finds the purchase date. Dates labelled as validity, expiry, due or return dates don't count, and
 * nor do dates after [today] plus a day, for a receipt from a time zone ahead: a purchase can't lie
 * in the future, so such a date is a deadline without a label, or a misread year. Of the rest, a
 * date next to a time or a "Datum" label wins, then the latest, since an invoice lists the days of
 * a stay or an order before its own date. A date that may have lost a digit is only a guess, unless
 * another row shows the same date plainly; if it may have lost it in several ways, as "16.1.26" may be
 * January or November and "4.11.26" the 4th or the 14th, each is a date of its own. So is the pick when
 * a better placed date was dropped as future, or when every date is in the future. A year that lost its
 * last digit stands for the latest year that isn't in the future, but counts only if that is within the
 * last twelve months, and is only a guess, too. Of dates placed alike a plain one beats it, since a printed
 * year is evidence and a cut-off's is a guess. A fallback date, read from numbers that may be something
 * else, stands in only for a receipt without any other date. The other dates found are the
 * field's alternatives, best first.
 */
internal fun findDate(rows: List<Row>, today: LocalDate): Located<LocalDate>? {
    val limit = today.plusDays(1)
    val read = rows.filter { it.normalized !in otherDate }.flatMap { row ->
        val score = (if (row.tokens.times.isNotEmpty()) 2 else 0) + (if (row.normalized in dateLabel) 1 else 0)
        row.tokens.dates.mapNotNull { found -> found.on(limit)?.let { Scored(it, row, score, found.doubt, found.fallback) } }
    }
    val all = read.filterNot { it.fallback }.ifEmpty { read }
    val (past, future) = all.partition { it.value <= limit }
    val order = compareByDescending<Scored<LocalDate>> { it.score }.thenBy { it.doubt == CUT_OFF }.thenByDescending { it.value }
    val found = pick(past.ifEmpty { all }, order, Key.ONLY_DATE, Key.BEST_PLACED_DATES, Key.LATEST_DATES) ?: return null
    return when {
        past.isEmpty() -> found.reasoned(LOW, Key.ALL_DATES_FUTURE)
        future.any { it.score > past.maxOf { other -> other.score } } ->
            found.reasoned(LOW, Key.PLACED_DATE_FUTURE)
        future.isNotEmpty() && found.field.confidence == HIGH -> found.reasoned(HIGH, Key.ONLY_DATE_UP_TO_TODAY)
        else -> found
    }
}

/**
 * The date; for a cut-off year, the latest of its options up to [limit] if that is less than a year before it, since
 * another decade is more likely an ID or a price than a year that faded from print, and none otherwise. A fallback date
 * counts only up to [limit] and within the twelve months before it, as an older one is more likely a price.
 */
private fun Found<LocalDate>.on(limit: LocalDate) = when {
    doubt == CUT_OFF -> options.lastOrNull { it <= limit }?.takeIf { it >= limit.minusYears(1) }
    fallback -> value.takeIf { it <= limit && it >= limit.minusYears(1) }
    else -> value
}

private fun <T> Located<T>.reasoned(confidence: Confidence, key: Key) =
    Located(field.copy(confidence = confidence, evidence = Evidence(field.evidence.lines, Reason(key))), row)

/**
 * Finds the purchase time: one on the date's row wins, then one labelled "Zeit" or the like, then
 * the latest, since a slip lists when the order was made before when it was paid. Opening hours and
 * times on total rows, such as Swedish "12:50" prices, don't count. A time whose last digit ML Kit
 * read as a b or a slash is only a guess. Times are to the minute, seconds rounded.
 */
internal fun findTime(rows: List<Row>, date: Located<LocalDate>?): Field<LocalTime>? {
    val candidates = rows.filter { it.normalized !in openingHours && it.totalStrength == 0 }.flatMap { row ->
        val score = (if (row == date?.row) 2 else 0) + (if (row.normalized in timeLabel) 1 else 0)
        row.tokens.times.map { Scored(it.value, row, score, it.doubt) }
    }
    val order = compareByDescending<Scored<LocalTime>> { it.score }.thenByDescending { it.value }
    return pick(candidates, order, Key.ONLY_TIME, Key.BEST_PLACED_TIMES, Key.LATEST_TIMES)?.field
}

private class Scored<T>(val value: T, val row: Row, val score: Int, val doubt: Reason? = null, val fallback: Boolean = false)

/**
 * The best of [candidates] by [order], which says so in its reason: the [only] value, [bestPlaced] of the values, or,
 * when no placement separates it from the next, the [latest] of them.
 */
private fun <T> pick(candidates: List<Scored<T>>, order: Comparator<Scored<T>>, only: Key, bestPlaced: Key, latest: Key): Located<T>? {
    val ranked = candidates.sortedWith(order)
    val best = ranked.firstOrNull() ?: return null
    val rival = ranked.firstOrNull { it.value != best.value }
    val distinct = ranked.map { it.value }.distinct().size
    val (confidence, reason) = when {
        best.doubt != null && ranked.none { it.value == best.value && it.doubt == null } -> LOW to best.doubt
        rival == null -> HIGH to Reason(only)
        rival.score < best.score -> MEDIUM to Reason(bestPlaced, listOf(distinct))
        rival.doubt == CUT_OFF -> LOW to Reason(Key.OTHER_YEAR_CUT_OFF)
        else -> LOW to Reason(latest, listOf(distinct))
    }
    val alternatives = ranked.map { it.value }.distinct().drop(1)
    return Located(Field(best.value, confidence, Evidence(best.row.lines, reason), alternatives), best.row)
}
