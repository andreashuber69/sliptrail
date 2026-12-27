package app.sliptrail.core.report

import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.loadFixtures
import app.sliptrail.core.parser.parseReceipt
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MisreadReportTest {
    private val sample = loadFixtures().first { it.name == "de-g0-sample.lines" }.lines
    private val entered = Entered(LocalDate.of(2026, 12, 8), LocalTime.of(14, 37), "23.45", "EUR")
    private val scan = "Scanned 2026-12-08T13:40:02Z by app 0.1.0 (7), kept photo 1 of 2."

    @Test
    fun tableSetsTheParsersReadingAgainstTheEnteredValues() {
        val report = misreadReport(sample, entered.let { Entered(it.date, null, "23.54", it.currency) }, scan)
        val table = report.lines().filter { it.startsWith("| ") }.drop(2)
        assertEquals(
            listOf(
                "| Date | 2026-12-08 | 2026-12-08 | HIGH | the receipt's only date (lines 13, 25) |",
                "| Time | 14:37 | none | HIGH | the receipt's only time (lines 13, 25) |",
                "| Total | 23.45 | 23.54 | HIGH | labeled “summe”; matches cash minus change, sum of 6 items (lines 11, 21) |",
                "| Currency | EUR | EUR | HIGH | currency sign on the total row (lines 11, 21) |",
            ),
            table,
        )
        assertTrue(report.startsWith("$scan Letters of names are masked"))
    }

    @Test
    fun linesAreMaskedAndPasteBackAsAFixture() {
        val report = misreadReport(sample, entered, scan)
        for (name in listOf("MUSTERLADEN", "Hauptstraße", "Musterstadt", "Brot", "Kaffee")) assertFalse(name in report, name)

        val block = report.substringAfter("```text\n").substringBefore("\n```")
        val pasted = OcrLine.parse(block)
        assertEquals(maskLines(sample), pasted)
        assertEquals(parseReceipt(sample).total?.value, parseReceipt(pasted).total?.value)
    }

    @Test
    fun aReceiptWithNothingReadStillGivesAReport() {
        val report = misreadReport(emptyList(), Entered(null, null, null, null), scan)
        assertTrue("| Total | none | none |  |  |" in report)
    }

    @Test
    fun backticksInTheTextCannotEndTheFence() {
        val report = misreadReport(listOf(OcrLine("``` SUMME `` 1,00", Box(0, 0, 10, 10))), entered, scan)
        assertTrue("````text\n" in report)
        assertTrue(report.trimEnd().endsWith("\n````"))
    }

    @Test
    fun aLongNumberTakenForTheTotalIsMaskedInTheTableToo() {
        // A loyalty card's number, taken for the total of a receipt in a currency without cents, and saved as it was read.
        val lines = listOf(OcrLine("Osszesen 8765432109 Ft", Box(0, 0, 200, 20)))
        assertEquals("8765432109", parseReceipt(lines).total?.value?.toPlainString())
        val report = misreadReport(lines, Entered(null, null, "8765432109", "HUF"), scan)
        assertFalse("8765432109" in report)
        assertTrue("| Total | ********** | ********** |" in report)
    }
}
