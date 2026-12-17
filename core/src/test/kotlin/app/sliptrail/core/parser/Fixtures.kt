package app.sliptrail.core.parser

import java.io.File
import java.time.LocalDate

/**
 * A receipt in `src/test/resources/receipts`: a header of `field: value [CONFIDENCE] [(page N)]` lines (`-` for
 * a field the parser must leave empty; `merchant:` may be left out), then `---`, then the receipt,
 * drawn in text (`*.receipt`, see [drawReceipt]) or as OCR lines (`*.lines`, see [OcrLine.format]).
 * A receipt of several pages starts each page after the first with a line `--- page N ---`; the
 * header's `(page N)` is the page that the field must come from.
 */
/** The day that tests parse on, so that no result depends on the clock. */
internal val testToday: LocalDate = LocalDate.of(2030, 1, 1)

class Fixture(val name: String, val expected: Map<String, String>, val pages: List<List<OcrLine>>) {
    /** The day to parse on: the header's `today:`, for a result that depends on it, else [testToday]. */
    val today: LocalDate = expected["today"]?.let(LocalDate::parse) ?: testToday

    /** The lines of a receipt with one page. */
    val lines get() = pages.single()

    /** Reads every page, after [change] to its lines, and merges the readings. */
    fun parse(change: (List<OcrLine>) -> List<OcrLine> = { it }) = mergePages(pages.map { parseReceipt(change(it), today) }, today)
}

fun loadFixtures(): List<Fixture> = File(Fixture::class.java.getResource("/receipts")!!.toURI()).listFiles()!!.sorted().map { file ->
    val (header, body) = file.readText().split(Regex("\\n---\\n"), limit = 2)
    val expected = header.lines().filter { it.isNotBlank() && !it.startsWith("#") }.associate { line ->
        line.substringBefore(':').trim() to line.substringAfter(':').trim()
    }
    val numbers = pageBreak.findAll(body).map { it.groupValues[1].toInt() }.toList()
    require(numbers == (2..numbers.size + 1).toList()) { "${file.name}: pages numbered $numbers" }
    val pages = body.split(pageBreak).mapIndexed { i, page ->
        when (file.extension) {
            "receipt" -> drawReceipt(page.trimEnd('\n').lines(), expected["skew"]?.toDouble() ?: 0.0, file.name.hashCode() + i)
            "lines" -> OcrLine.parse(page)
            else -> error("Unknown fixture type: ${file.name}")
        }
    }
    Fixture(file.name, expected, pages)
}

private val pageBreak = Regex("(?m)^--- page (\\d+) ---\\n")
