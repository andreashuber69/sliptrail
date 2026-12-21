package app.sliptrail.core.report

import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.loadFixtures
import app.sliptrail.core.parser.mergePages
import app.sliptrail.core.parser.parseReceipt
import app.sliptrail.core.parser.testToday
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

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
    fun ibansBecomeStarsKeepingTheSpaces() {
        assertEquals("**** **** **** **** **** *", maskText("CH93 0076 2011 6238 5295 7"))
        assertEquals("XXXX **** **** **** **** **** *", maskText("IBAN CH93 0076 2011 6238 5295 7"))
        assertEquals("*********************", maskText("CH9300762011623852957"))
        assertEquals("**** **** **** **** **** **", maskText("DE89 3704 0044 0532 0130 00"))
        assertEquals("**** **** **** **** **** **", maskText("GB29 NWBK 6016 1331 9268 19"))
        assertEquals("**** **** **** ** *****", maskText("CH93 0076 2011 62 38529"))
    }

    @Test
    fun ibansMaskedAfterOcrMistakes() {
        assertEquals("**** **** **** **** **** *", maskText("CH93 OO76 2O11 6238 5295 7"))
        assertEquals("**** **** **** **** **** **", maskText("DE89 37O4 OO44 O532 Ol30 OO"))
        assertEquals("** ** **** **** **** **** *", maskText("CH 93 0076 2011 6238 5295 7"))
        assertEquals("**** **** **** *** ***** *", maskText("CH93 0076 2011 623 85295 7"))
        assertEquals("**** ********** **** **** *", maskText("CH93 0076201162 3852 9570 1"))
    }

    @Test
    fun aDateTimeOrAmountBehindAnIbanStays() {
        assertEquals("**** **** **** **** **** * 07.12.2026 18:05", maskText("CH93 0076 2011 6238 5295 7 07.12.2026 18:05"))
        assertEquals("**** **** **** **** **** * 07-12-2026", maskText("CH93 0076 2011 6238 5295 7 07-12-2026"))
        assertEquals("**** **** **** **** **** * 12.50", maskText("CH93 0076 2011 6238 5295 7 12.50"))
        assertEquals("Xxxxx 07.12.2026 **** **** **** **** **** *", maskText("Konto 07.12.2026 CH93 0076 2011 6238 5295 7"))
    }

    @Test
    fun ibansMaskedAfterADigitReadAsALetter() {
        assertEquals("**** **** **** **** **** *", maskText("CH93 0076 2011 6238 S295 7"))
        assertEquals("XXXX **** **** **** **** **** *", maskText("IBAN CH93 0076 2011 6238 S295 7"))
        assertEquals("**** **** **** **** **** **", maskText("DE89 37O4 OO44 O532 Ol30 B0"))
        assertEquals("**** **** **** **** **** *", maskText("CH9S 0076 2Z11 6238 52g5 7"))
        assertEquals("**** **** **** **** **** * TOTAL 12.50", maskText("CH93 0076 2011 6238 S295 7 TOTAL 12.50"))
    }

    @Test
    fun numbersThatAreNoIbansStay() {
        assertEquals("NR 12 3456 7890", maskText("NR 12 3456 7890"))
        assertEquals("GB 123 4567 89", maskText("GB 123 4567 89"))
        assertEquals("Xxx 044 123 45 67", maskText("Tel 044 123 45 67"))
        assertEquals("CHF 1 234 567.80", maskText("CHF 1 234 567.80"))
        assertEquals("CHE-123.456.789 MWST", maskText("CHE-123.456.789 MWST"))
    }

    @Test
    fun anInvoiceKeepsItsTotalAndLosesItsIban() {
        val masked = maskLines(loadFixtures().single { it.name == "ch-invoice-iban-payment-details.receipt" }.lines).map { it.text }
        assertContains(masked, "1 210.50")
        assertContains(masked, "XXXX **** **** **** **** **** *")
    }

    @Test
    fun icelandicLettersStay() {
        assertEquals("Xxxxxð", maskText("Kaffið"))
        assertEquals("xxxxþxx", maskText("kaffþir"))
    }

    @Test
    fun maskedFixturesParseAsBefore() {
        val differences = loadFixtures().mapNotNull { fixture ->
            val before = summary(fixture.pages)
            val after = summary(fixture.pages.map(::maskLines))
            if (before == after) null else "${fixture.name}: $before, masked $after"
        }
        assertEquals(emptyList(), differences)
    }

    // The merchant is left out: masking turns a shop's name into x letters, which is also why no real name can become a fixture.
    private fun summary(pages: List<List<OcrLine>>) = mergePages(pages.map { parseReceipt(it, testToday) }, testToday).let { r ->
        listOf(r.date, r.time, r.total, r.currency).joinToString { "${it?.value} ${it?.confidence} ${it?.evidence?.reason}" }
    }
}
