package app.sliptrail.core.report

import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class ReportTextsTest {
    @Test
    fun aReportLocaleHasTheLanguageAndTheRegionOfTheApp() {
        assertEquals(Locale.forLanguageTag("de-CH"), reportLocale("de", Locale.forLanguageTag("en-CH")))
        assertEquals(Locale.forLanguageTag("de-AT"), reportLocale("de", Locale.forLanguageTag("de-AT")))
        assertEquals(Locale.forLanguageTag("en-DE"), reportLocale("en", Locale.forLanguageTag("de-DE")))
        assertEquals(Locale.GERMAN, reportLocale("de", Locale.ENGLISH))
        assertEquals(Locale.GERMAN, reportLocale("de", Locale.ROOT))
    }

    @Test
    fun theRegionDecidesTheNumberFormat() {
        assertEquals(',', DecimalFormatSymbols.getInstance(reportLocale("de", Locale.ENGLISH)).decimalSeparator)
        assertEquals('.', DecimalFormatSymbols.getInstance(reportLocale("de", Locale.forLanguageTag("fr-CH"))).decimalSeparator)
    }

    @Test
    fun englishCountsOneAsSingularAndEverythingElseAsPlural() {
        assertEquals("Total (1 expense)", EnglishReportTexts.total(1))
        assertEquals("Total (0 expenses)", EnglishReportTexts.total(0))
        assertEquals("Total (2 expenses)", EnglishReportTexts.total(2))
        assertEquals("1 expense without an exchange rate yet is not in the total.", EnglishReportTexts.pendingNote(1))
        assertEquals("3 expenses without an exchange rate yet are not in the total.", EnglishReportTexts.pendingNote(3))
    }

    @Test
    fun englishNamesThePagesOfAReceipt() {
        assertEquals("#4, page 2 of 3", EnglishReportTexts.receiptPage(4, 2, 3))
        assertEquals("Page 1 of 5", EnglishReportTexts.pageOf(1, 5))
        assertEquals(12, EnglishReportTexts.csvHeadings.size)
    }
}
