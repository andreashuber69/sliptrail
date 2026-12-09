package ledger.receipt.core.parser

import java.io.File
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Parses every receipt in `src/test/resources/receipts` and compares the result with its expected
 * fields. A fixture is a header of `field: value [CONFIDENCE]` lines (`-` for a field the parser
 * must leave empty), then `---`, then the receipt: drawn in text (`*.receipt`, see [drawReceipt])
 * or as OCR lines (`*.lines`, see [OcrLine.format]). Each is parsed again with its lines reversed
 * and shuffled, which must not change the result.
 */
class FixtureTest {
    @Test
    fun fixturesParse() {
        val files = File(javaClass.getResource("/receipts")!!.toURI()).listFiles()!!.sorted()
        assertTrue(files.isNotEmpty())
        val failures = files.flatMap { file -> check(file).map { "${file.name}: $it" } }
        if (failures.isNotEmpty()) {
            fail("${failures.size} mismatches in ${files.size} fixtures:\n" + failures.joinToString("\n"))
        }
    }

    private fun check(file: File): List<String> {
        val (header, body) = file.readText().split(Regex("\\n---\\n"), limit = 2)
        val expected = header.lines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
            line.substringBefore(':').trim() to line.substringAfter(':').trim()
        }
        val lines = when (file.extension) {
            "receipt" -> drawReceipt(body.trimEnd('\n').lines(), expected["skew"]?.toDouble() ?: 0.0, file.name.hashCode())
            "lines" -> OcrLine.parse(body)
            else -> return listOf("unknown fixture type")
        }
        val result = parseReceipt(lines)
        val mismatches = mutableListOf<String>()

        fun <T> compare(name: String, field: Field<T>?, read: (String) -> T, same: (T, T) -> Boolean = { a, b -> a == b }) {
            val spec = expected[name]
            if (spec == null) {
                mismatches += "no expected $name"
                return
            }
            val (value, confidence) = spec.split(' ').let { it[0] to it.getOrNull(1) }
            val got = field?.let { "${it.value} (${it.evidence.reason})" }
            when {
                value == "-" -> if (field != null) mismatches += "$name: expected none, got $got"
                field == null -> mismatches += "$name: expected $value, got none"
                !same(field.value, read(value)) -> mismatches += "$name: expected $value, got $got"
                confidence != null && field.confidence.name != confidence ->
                    mismatches += "$name: expected confidence $confidence, got ${field.confidence} for $got"
            }
        }
        compare("date", result.date, LocalDate::parse)
        compare("time", result.time, LocalTime::parse)
        compare("total", result.total, ::BigDecimal) { a, b -> a.compareTo(b) == 0 }
        compare("currency", result.currency, { it })

        val orders = listOf("reversed" to lines.reversed()) + (1..3).map { "shuffle $it" to lines.shuffled(Random(it)) }
        for ((name, order) in orders) {
            val other = summary(parseReceipt(order))
            if (other != summary(result)) mismatches += "$name order gives $other instead of ${summary(result)}"
        }
        return mismatches
    }

    private fun summary(r: ParsedReceipt) =
        listOf(r.date, r.time, r.total, r.currency).joinToString { "${it?.value} ${it?.confidence}" }
}
