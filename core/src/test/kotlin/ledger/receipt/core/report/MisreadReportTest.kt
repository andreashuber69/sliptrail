package ledger.receipt.core.report

import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import ledger.receipt.core.parser.Box
import ledger.receipt.core.parser.OcrLine
import ledger.receipt.core.parser.loadFixtures
import ledger.receipt.core.parser.parseReceipt

class MisreadReportTest {
    private val sample = loadFixtures().first { it.name == "de-g0-sample.lines" }.lines
    private val entered = Entered(LocalDate.of(2026, 12, 8), LocalTime.of(14, 37), "23.45", "EUR")

    @Test
    fun tableSetsTheParsersReadingAgainstTheEnteredValues() {
        val report = misreadReport(sample, entered.let { Entered(it.date, null, "23.54", it.currency) }, "0.1.0 (7)")
        val table = report.lines().filter { it.startsWith("| ") }.drop(2)
        assertEquals(
            listOf(
                "| Date | 2026-12-08 | 2026-12-08 | HIGH | the receipt's only date (lines 13, 25) |",
                "| Time | 14:37 | none | HIGH | the receipt's only time (lines 13, 25) |",
                "| Total | 23.45 | 23.54 | HIGH | labelled “summe”; matches cash minus change, sum of 6 items (lines 11, 21) |",
                "| Currency | EUR | EUR | HIGH | currency sign on the total row (lines 11, 21) |",
            ),
            table,
        )
        assertTrue(report.startsWith("App 0.1.0 (7)."))
    }

    @Test
    fun linesAreMaskedAndPasteBackAsAFixture() {
        val report = misreadReport(sample, entered, "0.1.0 (7)")
        for (name in listOf("MUSTERLADEN", "Hauptstraße", "Musterstadt", "Brot", "Kaffee")) assertFalse(name in report, name)

        val block = report.substringAfter("```text\n").substringBefore("\n```")
        val pasted = OcrLine.parse(block)
        assertEquals(maskLines(sample), pasted)
        assertEquals(parseReceipt(sample).total?.value, parseReceipt(pasted).total?.value)
    }

    @Test
    fun aReceiptWithNothingReadStillGivesAReport() {
        val report = misreadReport(emptyList(), Entered(null, null, null, null), "0.1.0 (7)")
        assertTrue("| Total | none | none |  |  |" in report)
    }

    @Test
    fun backticksInTheTextCannotEndTheFence() {
        val report = misreadReport(listOf(OcrLine("``` SUMME `` 1,00", Box(0, 0, 10, 10))), entered, "0.1.0 (7)")
        assertTrue("````text\n" in report)
        assertTrue(report.trimEnd().endsWith("\n````"))
    }

    @Test
    fun theMultiShotLogComesAfterTheLinesOnlyWhenThereIsOne() {
        assertFalse("Multi-shot" in misreadReport(sample, entered, "0.1.0 (7)"))

        val log = listOf("3 shots, 500 ms apart: scores 3/1 4/0 3/1, differ: total, kept 2", "2 shots, 0 ms apart: scores 2/2 2/2, differ: none, kept 1")
        val report = misreadReport(sample, entered, "0.1.0 (7)", log)
        assertEquals(log.joinToString("\n"), report.substringAfter("Multi-shot scans").substringAfter("```text\n").substringBefore("\n```"))
        assertEquals(maskLines(sample), OcrLine.parse(report.substringAfter("```text\n").substringBefore("\n```")))
    }
}
