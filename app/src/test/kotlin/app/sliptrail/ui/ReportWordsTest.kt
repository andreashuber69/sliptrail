package app.sliptrail.ui

import app.sliptrail.core.report.EnglishReportTexts
import app.sliptrail.core.report.GermanReportTexts
import java.text.DecimalFormatSymbols
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ReportWordsTest {
    @Test
    fun aReportInTheAppsLanguageUsesTheAppsLocaleAndWords() {
        val swiss = reportWords(null, Locale.forLanguageTag("de-CH"))
        assertEquals(Locale.forLanguageTag("de-CH"), swiss.locale)
        assertSame(GermanReportTexts, swiss.texts)
        val american = reportWords(null, Locale.US)
        assertEquals(Locale.US, american.locale)
        assertSame(EnglishReportTexts, american.texts)
    }

    @Test
    fun aLanguageThatTheAppHasNoTextsForReadsEnglishWithTheNumbersOfTheLocale() {
        val french = reportWords(null, Locale.FRANCE)
        assertEquals(Locale.FRANCE, french.locale)
        assertSame(EnglishReportTexts, french.texts)
    }

    @Test
    fun aChosenLanguageKeepsTheRegionOfTheApp() {
        val german = reportWords(Language.GERMAN, Locale.US)
        assertEquals(Locale.forLanguageTag("de-US"), german.locale)
        assertSame(GermanReportTexts, german.texts)
        val english = reportWords(Language.ENGLISH, Locale.GERMANY)
        assertEquals(Locale.forLanguageTag("en-DE"), english.locale)
        assertSame(EnglishReportTexts, english.texts)
    }

    @Test
    fun swissGermanIsGermanWordsWithSwissNumbersWhateverTheRegionOfTheApp() {
        for (app in listOf(Locale.US, Locale.GERMANY, Locale.forLanguageTag("de-CH"))) {
            val swiss = reportWords(Language.GERMAN_SWITZERLAND, app)
            assertEquals(Locale.forLanguageTag("de-CH"), swiss.locale)
            assertSame(GermanReportTexts, swiss.texts)
            assertEquals('.', DecimalFormatSymbols.getInstance(swiss.locale).decimalSeparator)
        }
    }

    @Test
    fun theLanguageAndTheRegionOfTheReportDecideTheDecimalSeparator() {
        fun separator(language: Language, app: Locale) = DecimalFormatSymbols.getInstance(reportWords(language, app).locale).decimalSeparator
        assertEquals(',', separator(Language.GERMAN, Locale.US))
        assertEquals('.', separator(Language.ENGLISH, Locale.GERMAN))
        // English in Germany writes the numbers the way that the country does.
        assertEquals(',', separator(Language.ENGLISH, Locale.GERMANY))
    }
}
