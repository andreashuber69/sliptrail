package ledger.receipt.core.parser

/** How well one shot of a receipt read: the fields (date, time, total, currency) read with HIGH confidence, and those not found. */
data class ShotScore(val high: Int, val missing: Int)

fun scoreOf(parsed: ParsedReceipt): ShotScore {
    val fields = listOf(parsed.date, parsed.time, parsed.total, parsed.currency)
    return ShotScore(fields.count { it?.confidence == Confidence.HIGH }, fields.count { it == null })
}

/** The index of the best of [scores] (not empty): the most HIGH fields, then the fewest missing ones, then the first. */
fun bestShot(scores: List<ShotScore>): Int =
    scores.indices.maxWith(compareBy<Int>({ scores[it].high }, { -scores[it].missing }, { -it }))

private val parts = listOf<Pair<String, (ParsedReceipt) -> Any?>>(
    "date" to { it.date?.value },
    "time" to { it.time?.value },
    "total" to { it.total?.value?.stripTrailingZeros() },
    "currency" to { it.currency?.value },
)

/**
 * The parts (date, time, total, currency) whose value is not the same in every one of [readings], each with how many of
 * the readings have the value that reading [kept] has: "total 1 of 3" means that the other two agree on something else,
 * which a vote per part would have taken. A part that only some readings found differs too.
 */
fun disagreements(readings: List<ParsedReceipt>, kept: Int): List<String> = parts.mapNotNull { (name, value) ->
    val values = readings.map(value)
    if (values.distinct().size > 1) "$name ${values.count { it == values[kept] }} of ${values.size}" else null
}

/**
 * A line of the multi-shot log for one scan: the shots read, [intervalMillis] apart as set, each one's score as HIGH
 * fields/missing fields, the [differing] parts (see [disagreements]), and the shot kept (counted from 1). It holds nothing from the receipt.
 */
fun shotLogLine(scores: List<ShotScore>, differing: List<String>, kept: Int, intervalMillis: Long): String =
    "${scores.size} shots, $intervalMillis ms apart: scores ${scores.joinToString(" ") { "${it.high}/${it.missing}" }}, " +
        "differ: ${differing.joinToString().ifEmpty { "none" }}, kept ${kept + 1}"
