package app.sliptrail.ui

import app.sliptrail.data.ScanRecord
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class MisreadReportTest {
    @Test
    fun theSentenceNamesTheStoredScanAndNotTheInstalledVersion() {
        val record = ScanRecord(Instant.parse("2026-12-13T08:30:12Z"), "0.5.0", 50, 3, 2)
        assertEquals("Scanned 2026-12-13T08:30:12Z by app 0.5.0 (50), kept photo 2 of 3.", scanSentence(record, "0.6.0 (61)"))
    }

    @Test
    fun withoutARecordItSaysSoAndNamesTheInstalledVersion() {
        assertEquals("Scan not recorded, app 0.6.0 (61) installed now.", scanSentence(null, "0.6.0 (61)"))
    }

    @Test
    fun theSentenceNamesThePageOfSeveral() {
        val record = ScanRecord(Instant.parse("2026-12-13T08:30:12Z"), "0.5.0", 50, 3, 2)
        val whole = "the entered values are those of the whole receipt."
        assertEquals(
            "Page 1 of 3 of one receipt; $whole Scanned 2026-12-13T08:30:12Z by app 0.5.0 (50), kept photo 2 of 3.",
            scanSentence(record, "0.6.0 (61)", 1, 3),
        )
        assertEquals(
            "Page 2 of 3 of one receipt; $whole The first page was scanned 2026-12-13T08:30:12Z by app 0.5.0 (50).",
            scanSentence(record, "0.6.0 (61)", 2, 3),
        )
        assertEquals(
            "Page 2 of 2 of one receipt; $whole Scan not recorded, app 0.6.0 (61) installed now.",
            scanSentence(null, "0.6.0 (61)", 2, 2),
        )
    }

    @Test
    fun theSentenceSaysWhichPageTheRecordBelongsTo() {
        val record = ScanRecord(Instant.parse("2026-12-13T08:30:12Z"), "0.5.0", 50, 3, 2)
        val whole = "the entered values are those of the whole receipt."
        // Page 1 could not be read, so the record is page 2's.
        assertEquals(
            "Page 2 of 3 of one receipt; $whole Scanned 2026-12-13T08:30:12Z by app 0.5.0 (50), kept photo 2 of 3.",
            scanSentence(record, "0.6.0 (61)", 2, 3, 2),
        )
        assertEquals(
            "Page 3 of 3 of one receipt; $whole Page 2 was scanned 2026-12-13T08:30:12Z by app 0.5.0 (50).",
            scanSentence(record, "0.6.0 (61)", 3, 3, 2),
        )
    }
}
