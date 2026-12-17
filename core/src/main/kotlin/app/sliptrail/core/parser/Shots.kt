package app.sliptrail.core.parser

/**
 * How well one shot of a receipt read: the fields (date, time, total, currency) read with HIGH confidence, and those not
 * found. The merchant is left out, as it is never HIGH and many receipts show none.
 */
data class ShotScore(val high: Int, val missing: Int)

fun scoreOf(parsed: ParsedReceipt): ShotScore {
    val fields = listOf(parsed.date, parsed.time, parsed.total, parsed.currency)
    return ShotScore(fields.count { it?.confidence == Confidence.HIGH }, fields.count { it == null })
}

/** The index of the best of [scores] (not empty): the most HIGH fields, then the fewest missing ones, then the first. */
fun bestShot(scores: List<ShotScore>): Int =
    scores.indices.maxWith(compareBy<Int>({ scores[it].high }, { -scores[it].missing }, { -it }))
