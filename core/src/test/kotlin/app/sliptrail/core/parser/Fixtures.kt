package app.sliptrail.core.parser

import java.io.File
import java.time.LocalDate

/**
 * A receipt in `src/test/resources/receipts`: a header of `field: value [CONFIDENCE]` lines (`-` for
 * a field the parser must leave empty; `merchant:` may be left out), then `---`, then the receipt,
 * drawn in text (`*.receipt`, see [drawReceipt]) or as OCR lines (`*.lines`, see [OcrLine.format]).
 */
/** The day that tests parse on, so that no result depends on the clock. */
internal val testToday: LocalDate = LocalDate.of(2030, 1, 1)

class Fixture(val name: String, val expected: Map<String, String>, val lines: List<OcrLine>) {
    /** The day to parse on: the header's `today:`, for a result that depends on it, else [testToday]. */
    val today: LocalDate = expected["today"]?.let(LocalDate::parse) ?: testToday
}

fun loadFixtures(): List<Fixture> = File(Fixture::class.java.getResource("/receipts")!!.toURI()).listFiles()!!.sorted().map { file ->
    val (header, body) = file.readText().split(Regex("\\n---\\n"), limit = 2)
    val expected = header.lines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
        line.substringBefore(':').trim() to line.substringAfter(':').trim()
    }
    val lines = when (file.extension) {
        "receipt" -> drawReceipt(body.trimEnd('\n').lines(), expected["skew"]?.toDouble() ?: 0.0, file.name.hashCode())
        "lines" -> OcrLine.parse(body)
        else -> error("Unknown fixture type: ${file.name}")
    }
    Fixture(file.name, expected, lines)
}
