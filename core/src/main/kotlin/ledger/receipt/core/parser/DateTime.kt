package ledger.receipt.core.parser

import java.time.LocalDate
import java.time.LocalTime
import ledger.receipt.core.parser.Confidence.HIGH
import ledger.receipt.core.parser.Confidence.LOW
import ledger.receipt.core.parser.Confidence.MEDIUM

/** A field and the row it was read from. */
internal class Located<T>(val field: Field<T>, val row: Row)

/**
 * Finds the purchase date. Dates labelled as validity, expiry or return deadlines don't count; of
 * the rest, a date next to a time or a "Datum" label wins, then the earliest, since the other
 * dates on a receipt tend to be later ones. A date that may have lost a digit is only a guess,
 * unless another row shows the same date plainly.
 */
internal fun findDate(rows: List<Row>): Located<LocalDate>? {
    val candidates = rows.filter { it.normalized !in otherDate }.flatMap { row ->
        val score = (if (row.tokens.times.isNotEmpty()) 2 else 0) + (if (row.normalized in dateLabel) 1 else 0)
        row.tokens.dates.map { Scored(it.value, row, score, it.suspect) }
    }
    return pick(candidates, compareByDescending<Scored<LocalDate>> { it.score }.thenBy { it.value }, "date")
}

/**
 * Finds the purchase time: one on the date's row wins, then one labelled "Zeit" or the like, then
 * the earliest. Opening hours and times on total rows, such as Swedish "12:50" prices, don't count.
 */
internal fun findTime(rows: List<Row>, date: Located<LocalDate>?): Field<LocalTime>? {
    val candidates = rows.filter { it.normalized !in openingHours && it.totalStrength == 0 }.flatMap { row ->
        val score = (if (row == date?.row) 2 else 0) + (if (row.normalized in timeLabel) 1 else 0)
        row.tokens.times.map { Scored(it.value, row, score) }
    }
    return pick(candidates, compareByDescending<Scored<LocalTime>> { it.score }.thenBy { it.value }, "time")?.field
}

private class Scored<T>(val value: T, val row: Row, val score: Int, val suspect: Boolean = false)

private fun <T> pick(candidates: List<Scored<T>>, order: Comparator<Scored<T>>, what: String): Located<T>? {
    val ranked = candidates.sortedWith(order)
    val best = ranked.firstOrNull() ?: return null
    val rival = ranked.firstOrNull { it.value != best.value }
    val distinct = ranked.map { it.value }.distinct().size
    val (confidence, reason) = when {
        best.suspect && ranked.none { it.value == best.value && !it.suspect } -> LOW to "a digit may be missing: the $what's day has a leading zero, its month doesn't"
        rival == null -> HIGH to "the receipt's only $what"
        rival.score < best.score -> MEDIUM to "best placed of $distinct different ${what}s"
        else -> LOW to "earliest of $distinct different ${what}s"
    }
    return Located(Field(best.value, confidence, Evidence(best.row.lines, reason)), best.row)
}
