package ledger.receipt.core.report

import kotlin.test.Test
import kotlin.test.assertEquals
import ledger.receipt.core.parser.OcrLine
import ledger.receipt.core.parser.loadFixtures
import ledger.receipt.core.parser.parseReceipt
import ledger.receipt.core.parser.testToday

class MaskingTest {
    @Test
    fun namesBecomeXKeepingCaseAndLength() {
        assertEquals("XXXXX XXXXXXXXXX", maskText("MARKT MUSTERMANN"))
        assertEquals("Xxxxxxxxxxx 12, 12345 Xxxxxxxxxxx", maskText("Beispielweg 12, 12345 Musterstadt"))
        assertEquals("Xxxxx Xxx Xxxxxxxx", maskText("Ünder Eva Schröder"))
    }

    @Test
    fun wordsTheParserLooksForStay() {
        for (text in listOf("SUMME EUR 17,86", "Zu zahlen", "Rückgeld", "Kartenzahlung", "inkl. MwSt 19%", "zuzahlen", "Att betala kr 49:50")) {
            assertEquals(text, maskText(text))
        }
    }

    @Test
    fun datesTimesAndAmountsStay() {
        for (text in listOf("08.12.2026 18:22:41", "8 Dez 2026", "Datum 2026-12-08 Uhrzeit 14:37 Uhr", "10:15 PM", "1 250 000,00", "l0.l2.2O26", "EUR23,45", "Fr.23.45", "Total 23.45 USD")) {
            assertEquals(text, maskText(text))
        }
    }

    @Test
    fun aStreetNamedLikeAMonthIsMaskedLikeAnyName() {
        assertEquals("Xxxxxxxx 12, 2000 Xxxxxxxxx", maskText("Marktweg 12, 2000 Neuchâtel"))
    }

    @Test
    fun currencyCodesStayOnlyInCapitals() {
        assertEquals("Total 23.45 USD", maskText("Total 23.45 USD"))
        assertEquals("Xxx du Xxx 12", maskText("Rue du Mur 12"))
    }

    @Test
    fun unitsAndSingleLettersStay() {
        assertEquals("1,234 kg x 1,45 EUR/kg", maskText("1,234 kg x 1,45 EUR/kg"))
        assertEquals("Xxxxxxxxxxxxx 6x1,5l 3,66 B", maskText("Mineralwasser 6x1,5l 3,66 B"))
    }

    @Test
    fun longNumbersBecomeStars() {
        assertEquals("Xxxxxxxxxxxx ****************", maskText("Kundennummer 4111111111111111"))
        assertEquals("Xxxxx 123456", maskText("Beleg 123456"))
        assertEquals("Xxxxx: *******", maskText("Kunde: 1234567"))
    }

    @Test
    fun taxIdsKeepTheirCountryPrefix() {
        assertEquals("GB 123 4567 89", maskText("GB 123 4567 89"))
        assertEquals("GB *** **** **", maskText("GB *** **** **"))
        assertEquals("CHE-123.456.789 MWST", maskText("CHE-123.456.789 MWST"))
        assertEquals("DE*********", maskText("DE123456789"))
        assertEquals("ATU********", maskText("ATU12345678"))
    }

    @Test
    fun icelandicLettersStay() {
        assertEquals("Xxxxxð", maskText("Kaffið"))
        assertEquals("xxxxþxx", maskText("kaffþir"))
    }

    @Test
    fun maskedFixturesParseAsBefore() {
        val differences = loadFixtures().mapNotNull { fixture ->
            val before = summary(fixture.lines)
            val after = summary(maskLines(fixture.lines))
            if (before == after) null else "${fixture.name}: $before, masked $after"
        }
        assertEquals(emptyList(), differences)
    }

    private fun summary(lines: List<OcrLine>) = parseReceipt(lines, testToday).let { r ->
        listOf(r.date, r.time, r.total, r.currency).joinToString { "${it?.value} ${it?.confidence} ${it?.evidence?.reason}" }
    }
}
