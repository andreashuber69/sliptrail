package app.sliptrail.scan

import app.sliptrail.core.parser.Confidence
import app.sliptrail.core.parser.Evidence
import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.parser.Reason
import app.sliptrail.data.ScanRecord
import app.sliptrail.strings.english
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PageReadingTest {
    private fun <T> field(value: T) = Field(value, Confidence.HIGH, Evidence(emptyList(), Reason(Reason.Key.ONLY_DATE)))

    private val first = ParsedReceipt(field(LocalDate.of(2026, 12, 1)), null, field(BigDecimal("40.00")), field("CHF"), field("Hotel Alpenblick"))
    private val last = ParsedReceipt(field(LocalDate.of(2026, 12, 3)), null, field(BigDecimal("120.00")), null)

    @Test
    fun onePageReadsAsItDid() {
        assertEquals(first, mergedReading(listOf(first)))
    }

    @Test
    fun severalPagesReadAsOne() {
        val merged = mergedReading(listOf(first, last))!!
        assertEquals(BigDecimal("120.00"), merged.total!!.value)
        assertEquals("Hotel Alpenblick", merged.merchant!!.value)
        assertEquals("CHF", merged.currency!!.value)
    }

    @Test
    fun aPageThatCouldNotBeReadStillCountsAsAPage() {
        val merged = mergedReading(listOf(first, null))!!
        assertEquals(BigDecimal("40.00"), merged.total!!.value)
        assertEquals(Confidence.LOW, merged.total!!.confidence)
    }

    @Test
    fun nothingReadMeansNoReading() {
        assertNull(mergedReading(listOf(null)))
        assertNull(mergedReading(listOf(null, null)))
    }

    @Test
    fun noProblemWhenEveryPageWasRead() {
        assertNull(readingProblem(listOf(null, null))?.english())
    }

    @Test
    fun aSingleFailureSaysAsBefore() {
        assertEquals("The receipt could not be read: boom. Fill in the fields yourself.", readingProblem(listOf("boom"))?.english())
        assertEquals("The receipt could not be read: boom. Fill in the fields yourself.", readingProblem(listOf("boom", "bang"))?.english())
    }

    @Test
    fun aFailedPageIsNamedByItsNumber() {
        assertEquals("Page 2 could not be read: boom.", readingProblem(listOf(null, "boom", null))?.english())
        assertEquals("Page 1 could not be read: a. Page 3 could not be read: b.", readingProblem(listOf("a", null, "b"))?.english())
    }

    @Test
    fun theRecordIsTheFirstReadPages() {
        val record = ScanRecord(Instant.parse("2026-12-13T08:30:12Z"), "1.0", 10, 2, 1)
        assertEquals(record to 2, recordOf(listOf(null, record, null)))
        assertNull(recordOf(listOf(null)))
    }
}
