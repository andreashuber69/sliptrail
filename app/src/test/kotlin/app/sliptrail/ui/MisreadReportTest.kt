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
}
