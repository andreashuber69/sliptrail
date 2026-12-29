package app.sliptrail.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TokensTest {
    private fun amounts(text: String) = tokenize(text).amounts.filter { it.hasCents }.map { it.value }
    private fun dates(text: String) = tokenize(text).dates.map { it.value }
    private fun times(text: String) = tokenize(text).times.map { it.value }
    private fun money(vararg values: String) = values.map(::BigDecimal)

    @Test
    fun readsAmountsInEuropeanFormats() {
        assertEquals(money("23.45"), amounts("SUMME EUR 23,45"))
        assertEquals(money("23.45"), amounts("Total CHF 23.45"))
        assertEquals(money("1234.56"), amounts("1.234,56"))
        assertEquals(money("1234.50"), amounts("Total CHF 1'234.50"))
        assertEquals(money("1234.56"), amounts("TOTAL 1,234.56"))
        assertEquals(money("1234.56"), amounts("Celkem 1 234,56 Kč"))
        assertEquals(money("15.47"), amounts("TOTAL €15.47"))
        assertEquals(money("3.49"), amounts("Mleko 3,49A"))
    }

    @Test
    fun readsCentsAfterASpaceThatOcrInserted() {
        assertEquals(money("8.40"), amounts("ZW-SUMME   8. 40"))
        assertEquals(money("8.40"), amounts("Total 8, 40 CHF"))
        assertEquals(money("1234.50"), amounts("Total 1'234. 50 B"))
        // Only the amount that ends the row, and only after a decimal point or comma.
        assertEquals(emptyList(), amounts("ul. Długa 1, 00-001 Warszawa"))
        assertEquals(emptyList(), amounts("Tisch 8. 40 Personen"))
        assertEquals(emptyList(), amounts("Att betala 49: 50"))
        assertEquals(emptyList(), amounts("Pos 3. 123"))
        assertEquals(emptyList(), amounts("Menge 8 40"))
    }

    @Test
    fun readsSignsAndWholeUnitNotations() {
        assertEquals(money("-2.36"), amounts("Coupon -2,36"))
        assertEquals(money("-1.00"), amounts("Leergut 1,00-"))
        assertEquals(listOf(BigDecimal("49")), amounts("Summa 49:-"))
        assertEquals(listOf(BigDecimal("12")), amounts("Brot 12,-"))
    }

    @Test
    fun readsAmountsWithAGluedCurrency() {
        assertEquals(money("12.50"), amounts("SUMA PLN 12,50zł"))
        assertEquals(money("25.00"), amounts("Att betala 25,00kr"))
        assertEquals(money("23.45"), amounts("SUMME EUR23,45"))
        assertEquals(money("23.45"), amounts("Total Fr.23.45"))
        assertEquals(emptyList(), amounts("Saft 0,75ml"))
        assertEquals(emptyList(), amounts("Artikel ABC12,50"))
    }

    @Test
    fun readsColonCentsButNotTimestamps() {
        assertEquals(money("49.50"), amounts("Att betala 49:50"))
        assertEquals(money("12.50"), tokenize("Att betala 12:50", timesAsAmounts = true).amounts.map { it.value })
        assertEquals(listOf(LocalTime.of(12, 50)), times("Att betala 12:50"))
        assertEquals(emptyList(), tokenize("TSE 2026-12-08T23:31:02").amounts)
        assertEquals(emptyList(), tokenize("Ende 23:31:62").amounts)
    }

    @Test
    fun wholeNumbersHaveNoCents() {
        val amounts = tokenize("Samtals 4.596 kr.").amounts
        assertEquals(listOf(BigDecimal("4596")), amounts.map { it.value })
        assertEquals(listOf(false), amounts.map { it.hasCents })
    }

    @Test
    fun readsDigitsThatOcrSwappedForLetters() {
        assertEquals(money("10.80"), amounts("SUMME EUR l0,80"))
        assertEquals(money("20.00"), amounts("BAR 20,O0"))
        assertEquals(money("0.40"), amounts("Semmel 0,4O"))
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), dates("08.l2.2O26"))
        assertEquals(listOf(LocalTime.of(17, 5)), times("l7:05"))
    }

    @Test
    fun leavesWordsAndVolumesAlone() {
        assertEquals(emptyList(), tokenize("Il Forno lo Bio").amounts)
        assertEquals(emptyList(), amounts("Cola 0,5l"))
        assertEquals(emptyList(), amounts("Cola 1,5l"))
        assertEquals(emptyList(), amounts("Wasser 6x1,5 l"))
        assertEquals(emptyList(), amounts("Roggenbrot 750g"))
    }

    @Test
    fun masksPercentagesDatesAndTimes() {
        val tokens = tokenize("MwSt l0% enthalten 2,13")
        assertTrue(tokens.hasPercent)
        assertEquals(money("2.13"), tokens.amounts.map { it.value })
        assertEquals(emptyList(), tokenize("08.12.2026 14:37").amounts)
    }

    @Test
    fun readsDateFormats() {
        val day = LocalDate.of(2026, 12, 8)
        val formats = listOf(
            "08.12.2026", "8. 12. 2026", "08/12/26", "08-12-2026", "08.12.2026.", "2026-12-08", "2026.12.08.",
            "08 Dec 2026", "8. Dezember 2026", "8 déc. 2026", "December 08, 2026", "Dec. 8 2026", "Dec 8th, 2026",
        )
        for (text in formats) {
            assertEquals(listOf(day), dates("Datum $text"), text)
        }
    }

    @Test
    fun aStreetNamedLikeAMonthBeforeAPostalCodeIsNoDate() {
        // Postal codes of 2000 to 2099 look like years, and "Mar", "Mai" or "Meir" begin like months.
        for (text in listOf("Marktweg 12, 2000 Neuchâtel", "Grote Markt 1, 2000 Antwerpen", "Meir 12, 2000 Antwerpen", "Decimus 5 2012")) {
            assertEquals(emptyList(), dates(text), text)
        }
    }

    @Test
    fun aMonthNameBeforeTheDayNeedsAFourDigitYear() {
        assertEquals(emptyList(), dates("Dec 12 26"))
        assertEquals(emptyList(), dates("Total 12, 2026"))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates("December 09, 2026 23:50:44 CET"))
        assertEquals(listOf(LocalDate.of(2026, 9, 8)), dates("SEPT 8, 2026"))
        assertEquals(emptyList(), amounts("December 09, 2026 23:50:44 CET"))
    }

    @Test
    fun readsAYearThatLostItsLastDigitAsAnyYearOfItsDecade() {
        val found = tokenize("28-11-202").dates.single()
        assertEquals((2020..2029).map { LocalDate.of(it, 11, 28) }, found.options)
        assertEquals(LocalDate.of(2020, 11, 28), found.value)
        assertEquals(listOf(2020, 2024, 2028), tokenize("29.02.202").dates.single().options.map { it.year })
        assertEquals(emptyList(), dates("28-11-123"))
        assertEquals(emptyList(), dates("28-11-20267"))
        assertEquals((2020..2029).map { LocalDate.of(it, 11, 28) }, tokenize("28.11.2O2").dates.single().options)
    }

    @Test
    fun aStrayMarkAfterATwoDigitYearIsNotACutOff() {
        val day = LocalDate.of(2026, 11, 12)
        for (text in listOf("12.11.26|", "12.11.26l", "12.11.26I 14:37")) {
            assertEquals(listOf(day), dates(text), text)
            assertEquals(listOf(null), tokenize(text).dates.map { it.doubt }, text)
        }
        assertEquals(listOf(LocalDate.of(2020, 11, 12)), dates("12.11.20|"))
        assertEquals(emptyList(), dates("Art 12-03-002"))
    }

    @Test
    fun aOneGluedToAFourDigitYearIsNotPartOfTheDate() {
        assertEquals(listOf(LocalDate.of(2026, 12, 7)), dates("07.12.20261 18:05"))
        assertEquals(listOf(LocalTime.of(18, 5)), times("07.12.20261 18:05"))
        // Only a 1, only after a four-digit year, only before a time: "4.12.101" and an ID such as "Art 12-03-20241" are no dates.
        for (text in listOf("07.12.20262 18:05", "07.12.20267", "07.12.261 18:05", "4.12.101", "07.12.20261", "Art 12-03-20241")) {
            assertEquals(emptyList(), dates(text), text)
        }
    }

    @Test
    fun readsADateWhoseFirstDotOcrReadAsASpaceRightBeforeATime() {
        // ML Kit read "09.12.26 18:41" as "09 12. 26 18:41".
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates("09 12. 26 18:41 0815 02"))
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), dates("09 12.2026   18:41"))
        assertEquals(listOf(true), tokenize("09 12. 26 18:41").dates.map { it.fallback })
        assertEquals(listOf(LocalTime.of(18, 41)), times("09 12. 26 18:41"))
        // Only with a two-digit day, a dot second, a time right after and no other date on the row.
        for (text in listOf("7 12.26 18:41", "09 12 26 18:41", "09 12-26 18:41", "09 12.26", "09 12.26 Bon 18:41", "Tisch 12 4.80")) {
            assertEquals(emptyList(), dates(text), text)
        }
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), dates("08.12.2026 09 12.26 18:41"))
        assertEquals(listOf(false), tokenize("08.12.2026 18:41").dates.map { it.fallback })
    }

    @Test
    fun rejectsImpossibleDates() {
        assertEquals(emptyList(), dates("31.02.2026"))
        // A day of 0 is no day that lost a 1: "0.11.26" is not the 10th.
        assertEquals(emptyList(), dates("0.11.26 19:53"))
        assertEquals(emptyList(), dates("O.11:26 19:53"))
        assertEquals(emptyList(), dates("08.12.1987"))
        assertEquals(emptyList(), dates("Karte gültig bis 12/28"))
    }

    @Test
    fun roundsSecondsToTheNearestMinute() {
        assertEquals(listOf(LocalTime.of(14, 37)), times("14:37:29"))
        assertEquals(listOf(LocalTime.of(14, 38)), times("14:37:30"))
        assertEquals(listOf(LocalTime.of(23, 51)), times("23:50:53"))
        assertEquals(listOf(LocalTime.of(10, 0)), times("9:59:40"))
        assertEquals(listOf(LocalTime.of(12, 0)), times("11:59:30 AM"))
        assertEquals(listOf(LocalTime.of(0, 1)), times("12:00:30 am"))
    }

    @Test
    fun neverRoundsPastMidnight() {
        assertEquals(listOf(LocalTime.of(23, 59)), times("23:59:45"))
    }

    @Test
    fun readsTimeFormats() {
        assertEquals(listOf(LocalTime.of(14, 37)), times("14:37"))
        assertEquals(listOf(LocalTime.of(14, 37)), times("14:37:05"))
        assertEquals(listOf(LocalTime.of(8, 12)), times("Le 08/12/26 à 08h12"))
        assertEquals(listOf(LocalTime.of(14, 37)), times("2:37 PM"))
        assertEquals(listOf(LocalTime.of(0, 15)), times("12:15 am"))
        assertEquals(listOf(LocalTime.of(14, 37)), times("8.12.2026 14.37"))
    }

    @Test
    fun readsATimeWhoseLastDigitOcrReadAsALookalike() {
        assertEquals(listOf(LocalTime.of(20, 26)), times("20:2b"))
        assertEquals(listOf(LocalTime.of(19, 37)), times("17/11/2026 19:3/-R"))
        assertEquals("the last digit of the time may be misread", tokenize("20:2b").times.single().doubt?.english)
        assertEquals(null, tokenize("20:26").times.single().doubt)
        // A fraction, a letter that follows the digits, or a minute that can't exist is no time.
        assertEquals(emptyList(), times("Mehl 1:3/4"))
        assertEquals(emptyList(), times("Kasse 1:2bis"))
        assertEquals(emptyList(), times("Gang 12:6/"))
        assertEquals(listOf(LocalTime.of(12, 30)), times("Ticket 12:30/31"))
    }

    @Test
    fun leavesAnIbanOutOfTheAmounts() {
        for (iban in listOf(
            "CH93 0076 2011 6238 5295 7", "CH9300762011623852957", "AT61 1904 3002 3457 3201", "DE89 3704 0044 0532 0130 00",
            "GB29 NWBK 6016 1331 9268 19", "NO93 8601 1117 947",
        )) {
            assertEquals(emptyList(), tokenize("IBAN $iban").amounts.map { it.value }, iban)
            for (amount in listOf("39.00", "CHF 39.00", "1'290.00", "1290.-", "39,-")) {
                assertEquals(amounts(amount), amounts("Total $iban $amount"), "$iban $amount")
            }
        }
        assertEquals(money("1290.00"), amounts("Total CH93 0076 2011 6238 5295 7 1 290,00"))
        assertEquals(listOf(LocalDate.of(2026, 11, 5)), dates("CH93 0076 2011 6238 5295 7 05.11.2026"))
    }

    @Test
    fun keepsTheAmountsBehindLongNumbersThatAreNoIban() {
        assertEquals(money("1290.00"), amounts("Zahlbetrag RE2026110500123 1'290.00"))
        assertEquals(money("1290.00"), amounts("Zahlbetrag RE2026110500123 1 290,00"))
        assertEquals(money("1290"), amounts("Zahlbetrag RE2026110500123 1290.-"))
        // Whole numbers behind two capitals, which may be a currency.
        fun last(text: String) = tokenize(text).amounts.last().value
        assertEquals(BigDecimal("38970"), last("KR 12 990   25 980   38 970"))
        assertEquals(BigDecimal("38970"), last("KR 12 990 25 980 38 970"))
        assertEquals(BigDecimal("4990"), last("MC 5412751234123456 4 990"))
    }

    @Test
    fun leavesOpeningHoursOutOfTheAmounts() {
        assertEquals(emptyList(), tokenize("Mo-Fr 08:00-18:00   Sa 0-24:00").amounts)
        // Not hours: a discount of 10:00 and a price of 39:50.
        val prices = tokenize("Rabatt 10:00- 39:50", timesAsAmounts = true).amounts.map { it.value }
        assertEquals(money("-10.00", "39.50"), prices)
    }

    @Test
    fun skipsOpeningHourRangesAndDotAmounts() {
        assertEquals(emptyList(), times("Mo-Sa 8:00-20:00 Uhr"))
        assertEquals(emptyList(), times("Mo-Sa 8:00 - 20:00"))
        assertEquals(emptyList(), times("Brot 14.37"))
        assertEquals(emptyList(), times("25:61"))
    }
}
