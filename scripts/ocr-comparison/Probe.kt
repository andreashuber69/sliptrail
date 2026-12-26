import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.parseReceipt
import app.sliptrail.core.parser.uprightTurns
import java.time.LocalDate

/**
 * Runs the receipt parser of :core on a lines file, without Gradle (see docs/ocr-comparison.md).
 * Reads blocks of `=== <receipt> <today>` followed by OcrLine.format lines from stdin and prints one line per block:
 * `receipt|date|conf|time|conf|total|conf|currency|conf|turns=N|D:<reason>; T:<reason>; A:<reason>; C:<reason>`
 * where `-|-` stands for a field the parser did not find.
 */
fun main() {
    val blocks = LinkedHashMap<String, Pair<LocalDate, MutableList<String>>>()
    var current: MutableList<String>? = null
    generateSequence(::readlnOrNull).forEach { line ->
        if (line.startsWith("=== ")) {
            val (name, today) = line.removePrefix("=== ").split(" ")
            current = mutableListOf<String>().also { blocks[name] = LocalDate.parse(today) to it }
        } else {
            current?.add(line)
        }
    }
    for ((name, block) in blocks) {
        val lines = OcrLine.parse(block.second.joinToString("\n"))
        val receipt = parseReceipt(lines, block.first)
        fun <T> value(field: Field<T>?) = if (field == null) "-|-" else "${field.value}|${field.confidence}"
        fun <T> reason(field: Field<T>?) = field?.evidence?.reason?.english.orEmpty()
        println(
            "$name|${value(receipt.date)}|${value(receipt.time)}|${value(receipt.total)}|${value(receipt.currency)}" +
                "|turns=${uprightTurns(lines)}|D:${reason(receipt.date)}; T:${reason(receipt.time)}; " +
                "A:${reason(receipt.total)}; C:${reason(receipt.currency)}",
        )
    }
}
