package app.sliptrail.core.report

import app.sliptrail.core.formatMoney
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ReportTextsTest {
    @Test
    fun aReportLocaleHasTheLanguageAndTheRegionOfTheApp() {
        assertEquals(Locale.forLanguageTag("de-CH"), reportLocale("de", Locale.forLanguageTag("en-CH")))
        assertEquals(Locale.forLanguageTag("de-AT"), reportLocale("de", Locale.forLanguageTag("de-AT")))
        assertEquals(Locale.forLanguageTag("en-DE"), reportLocale("en", Locale.forLanguageTag("de-DE")))
        assertEquals(Locale.GERMAN, reportLocale("de", Locale.ENGLISH))
        assertEquals(Locale.GERMAN, reportLocale("de", Locale.ROOT))
        // A tag with a region keeps it, whatever the app's region is.
        assertEquals(Locale.forLanguageTag("de-CH"), reportLocale("de-CH", Locale.GERMANY))
        assertEquals(Locale.forLanguageTag("de-CH"), reportLocale("de-CH", Locale.ROOT))
    }

    @Test
    fun theRegionDecidesTheNumberFormat() {
        assertEquals(',', DecimalFormatSymbols.getInstance(reportLocale("de", Locale.ENGLISH)).decimalSeparator)
        assertEquals('.', DecimalFormatSymbols.getInstance(reportLocale("de", Locale.forLanguageTag("fr-CH"))).decimalSeparator)
    }

    @Test
    fun swissGermanWritesNumbersTheSwissWayAndGermanTheGermanWay() {
        assertEquals("1\u2019234.50 EUR", formatMoney(123450, "EUR", reportLocale("de-CH", Locale.GERMANY)))
        assertEquals("1.234,50 EUR", formatMoney(123450, "EUR", reportLocale("de", Locale.GERMANY)))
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
    fun germanCountsOneAsSingularAndEverythingElseAsPlural() {
        assertEquals("Summe (1 Auslage)", GermanReportTexts.total(1))
        assertEquals("Summe (0 Auslagen)", GermanReportTexts.total(0))
        assertEquals("Summe (2 Auslagen)", GermanReportTexts.total(2))
        assertEquals("1 Auslage ohne Wechselkurs ist noch nicht in der Summe.", GermanReportTexts.pendingNote(1))
        assertEquals("3 Auslagen ohne Wechselkurs sind noch nicht in der Summe.", GermanReportTexts.pendingNote(3))
    }

    @Test
    fun germanNamesThePagesOfAReceiptAndKeepsTheColumnsOfTheCsv() {
        assertEquals("#4, Seite 2 von 3", GermanReportTexts.receiptPage(4, 2, 3))
        assertEquals("Seite 1 von 5", GermanReportTexts.pageOf(1, 5))
        assertEquals(EnglishReportTexts.csvHeadings.size, GermanReportTexts.csvHeadings.size)
    }

    @Test
    fun aLanguageGetsItsOwnWordsAndEnglishIsTheRest() {
        assertSame(GermanReportTexts, reportTexts("de"))
        assertSame(EnglishReportTexts, reportTexts("en"))
        assertSame(EnglishReportTexts, reportTexts("fr"))
        assertSame(GermanReportTexts, reportTexts("de-CH"))
        assertSame(EnglishReportTexts, reportTexts("en-CH"))
    }

    @Test
    fun englishNamesThePagesOfAReceipt() {
        assertEquals("#4, page 2 of 3", EnglishReportTexts.receiptPage(4, 2, 3))
        assertEquals("Page 1 of 5", EnglishReportTexts.pageOf(1, 5))
        assertEquals(12, EnglishReportTexts.csvHeadings.size)
    }
}
