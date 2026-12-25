package app.sliptrail.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Parses every receipt fixture (see [Fixture]) and compares the result with its expected fields.
 * Each is parsed again with each page's lines reversed and shuffled, which must not change the result.
 */
class FixtureTest {
    @Test
    fun fixturesParse() {
        val fixtures = loadFixtures()
        assertTrue(fixtures.isNotEmpty())
        val failures = fixtures.flatMap { fixture -> check(fixture).map { "${fixture.name}: $it" } }
        if (failures.isNotEmpty()) {
            fail("${failures.size} mismatches in ${fixtures.size} fixtures:\n" + failures.joinToString("\n"))
        }
    }

    private fun check(fixture: Fixture): List<String> {
        val expected = fixture.expected
        val result = fixture.parse()
        val mismatches = mutableListOf<String>()

        fun <T> compare(name: String, field: Field<T>?, read: (String) -> T, same: (T, T) -> Boolean = { a, b -> a == b }) {
            val full = expected[name]
            if (full == null) {
                if (name != "merchant") mismatches += "no expected $name"
                return
            }
            val page = pageSuffix.find(full)?.value
            val spec = full.removeSuffix(page.orEmpty()).trim()
            // The value may have spaces, as a shop's name does.
            val confidence = spec.substringAfterLast(' ').takeIf { word -> Confidence.entries.any { it.name == word } }
            val value = if (confidence == null) spec else spec.substringBeforeLast(' ')
            val got = field?.let { "${it.value} (${it.evidence.reason.english})" }
            when {
                value == "-" -> if (field != null) mismatches += "$name: expected none, got $got"
                field == null -> mismatches += "$name: expected $value, got none"
                !same(field.value, read(value)) -> mismatches += "$name: expected $value, got $got"
                confidence != null && field.confidence.name != confidence ->
                    mismatches += "$name: expected confidence $confidence, got ${field.confidence} for $got"
                page != null && !field.evidence.reason.english.endsWith(page) -> mismatches += "$name: expected $page, got $got"
            }
        }
        compare("date", result.date, LocalDate::parse)
        compare("time", result.time, LocalTime::parse)
        compare("total", result.total, ::BigDecimal) { a, b -> a.compareTo(b) == 0 }
        compare("currency", result.currency, { it })
        compare("merchant", result.merchant, { it })

        val orders = listOf("reversed" to { lines: List<OcrLine> -> lines.reversed() }) +
            (1..3).map { seed -> "shuffle $seed" to { lines: List<OcrLine> -> lines.shuffled(Random(seed)) } }
        for ((name, order) in orders) {
            val other = summary(fixture.parse(order))
            if (other != summary(result)) mismatches += "$name order gives $other instead of ${summary(result)}"
        }
        return mismatches
    }

    // The page that a field of a receipt with several pages must come from.
    private val pageSuffix = Regex("\\(page \\d+\\)$")

    private fun summary(r: ParsedReceipt) =
        listOf(r.date, r.time, r.total, r.currency, r.merchant).joinToString { "${it?.value} ${it?.confidence}" }
}
