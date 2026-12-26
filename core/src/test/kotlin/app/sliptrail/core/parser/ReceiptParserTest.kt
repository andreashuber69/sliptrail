package app.sliptrail.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReceiptParserTest {
    private fun parse(text: String, today: LocalDate = testToday) = parseReceipt(OcrLine.stack(text.trimIndent()), today)

    @Test
    fun readsPlainTextWithLabelsAndAmountsOnOneLine() {
        val receipt = parse(
            """
            Brot 3,20
            Milch 1,49
            SUMME EUR 4,69
            Bar 5,00
            Rückgeld 0,31
            08.12.2026 14:37
            """,
        )
        assertEquals(LocalDate.of(2026, 12, 8), receipt.date?.value)
        assertEquals(LocalTime.of(14, 37), receipt.time?.value)
        assertEquals(BigDecimal("4.69"), receipt.total?.value)
        assertEquals(Confidence.HIGH, receipt.total?.confidence)
        assertEquals("EUR", receipt.currency?.value)
        assertEquals(listOf("SUMME EUR 4,69"), receipt.total?.evidence?.lines?.map { it.text })
    }

    @Test
    fun aMonthOfOneNextToATwoDigitDayMayHaveLostAOne() {
        // ML Kit read "16.11.26" as "16.1.26"; most cash registers pad the month, so it more likely lost a 1 than stands for January.
        for (text in listOf("16.1.26 17:39", "07.1.26 17:39", "16/1/2026 17:39", "16/l/2026 17:39")) {
            val date = parse("Summe 5,00\n$text", today = LocalDate.of(2026, 12, 11)).date
            val day = text.take(2).toInt()
            assertEquals(LocalDate.of(2026, 11, day), date?.value, text)
            assertEquals(Confidence.LOW, date?.confidence, text)
            assertEquals(listOf(LocalDate.of(2026, 1, day)), date?.alternatives, text)
        }
    }

    @Test
    fun aMonthOfOneThatCannotBeNovemberYetIsJanuary() {
        val date = parse("Summe 5,00\n16.1.26 17:39", today = LocalDate.of(2026, 2, 1)).date
        assertEquals(LocalDate.of(2026, 1, 16), date?.value)
        assertEquals(emptyList(), date?.alternatives)
        // Known limit: the warning is not needed here, since November is still to come.
        assertEquals(Confidence.LOW, date?.confidence)
    }

    @Test
    fun aOneDigitDayBeforeATwoDigitMonthMayHaveLostAOne() {
        // ML Kit read "14.11.26 19:53" as "4.11:26 19:53"; most cash registers pad the day, so it more likely lost a 1 than stands for the 4th.
        for (text in listOf("4.11:26 19:53", "4.11.26 19:53", "4/11/26 19:53")) {
            val date = parse("Summe 5,00\n$text", today = LocalDate.of(2026, 12, 17)).date
            assertEquals(LocalDate.of(2026, 11, 14), date?.value, text)
            assertEquals(Confidence.LOW, date?.confidence, text)
            assertEquals(listOf(LocalDate.of(2026, 11, 4)), date?.alternatives, text)
        }
    }

    @Test
    fun aPlainCopyOfTheOneDigitDayDoesNotClearTheDoubt() {
        // As for a month of 1: the footer's reading with a 1 in front stays the default, LOW, the plain date one tap away.
        val date = parse("Datum 04.11.26\nSumme 5,00\n4.11:26 19:53", today = LocalDate.of(2026, 12, 17)).date
        assertEquals(LocalDate.of(2026, 11, 14), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals(listOf(LocalDate.of(2026, 11, 4)), date?.alternatives)
    }

    @Test
    fun aOneDigitDayThatCannotBeInTheTeensYetIsItself() {
        val date = parse("Summe 5,00\n4.11.26 19:53", today = LocalDate.of(2026, 11, 10)).date
        assertEquals(LocalDate.of(2026, 11, 4), date?.value)
        assertEquals(emptyList(), date?.alternatives)
        // Known limit, as for the month: the warning is not needed here, since the 14th is still to come.
        assertEquals(Confidence.LOW, date?.confidence)
    }

    @Test
    fun aOneDigitDayIsNotDoubtedWithAFourDigitYearOrAOneDigitMonth() {
        for (text in listOf("4.11.2026", "8.12.2026", "4.3.26")) {
            val date = parse("Summe 5,00\n$text 17:39", today = LocalDate.of(2026, 12, 17)).date
            assertEquals(Confidence.HIGH, date?.confidence, text)
        }
    }

    @Test
    fun datesWithoutLeadingZerosAreNotDoubted() {
        val date = parse("Summe 5,00\n7.1.2026 17:39").date
        assertEquals(LocalDate.of(2026, 1, 7), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun datesThatCouldNotHaveLostAOneAreNotDoubted() {
        for (text in listOf("16.01.26", "16.3.26", "07.3.26", "10.12.26")) {
            val date = parse("Summe 5,00\n$text 17:39", today = LocalDate.of(2026, 12, 11)).date
            assertEquals(Confidence.HIGH, date?.confidence, text)
        }
    }

    @Test
    fun aColonForTheSecondDotOfADateIsRead() {
        // ML Kit read "14.11.26 19:53" as "14.11:26 19:53".
        val receipt = parse("Summe 5,00\n14.11:26 19:53", today = LocalDate.of(2026, 12, 11))
        assertEquals(LocalDate.of(2026, 11, 14), receipt.date?.value)
        assertEquals(Confidence.HIGH, receipt.date?.confidence)
        assertEquals(LocalTime.of(19, 53), receipt.time?.value)
    }

    @Test
    fun aSpaceForTheFirstDotOfADateIsRead() {
        // ML Kit read "09.12.26 18:41" as "09 12. 26 18:41", and "19.11.26 11:33" as "19 1.26 11:33", which also lost a 1.
        val receipt = parse("Summe 5,00\n09 12. 26 18:41 0815", today = LocalDate.of(2026, 12, 17))
        assertEquals(LocalDate.of(2026, 12, 9), receipt.date?.value)
        assertEquals(Confidence.HIGH, receipt.date?.confidence)
        assertEquals(LocalTime.of(18, 41), receipt.time?.value)
        val date = parse("Summe 5,00\n19 1.26 11:33 0815", today = LocalDate.of(2026, 12, 17)).date
        assertEquals(LocalDate.of(2026, 11, 19), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals(listOf(LocalDate.of(2026, 1, 19)), date?.alternatives)
    }

    @Test
    fun aDateReadAcrossASpaceStandsInOnlyForAMissingRecentDate() {
        // A number and a price before a time read like a day, a month and a year: "12 2.25" is 12 February 2025.
        val today = LocalDate.of(2026, 12, 17)
        val printed = listOf("Datum 08.12.2026\nTisch 12 8.00 19:30", "08.12.2026\nTisch 12 2.25 19:30", "08.12.2026\nTisch 12 2.26 19:30")
        for (text in printed + "08.12.2026\nTisch 12 4.80 19:30") {
            val date = parse("$text\nSumme 5,00", today).date
            assertEquals(LocalDate.of(2026, 12, 8), date?.value, text)
            assertEquals(Confidence.HIGH, date?.confidence, text)
            assertEquals(emptyList(), date?.alternatives, text)
        }
        for (text in listOf("Tisch 12 2.25 19:30", "Tisch 12 8.00 19:30", "Tisch 12 4.80 19:30")) {
            assertNull(parse("$text\nSumme 5,00", today).date, text)
        }
        // A printed date in the future, such as a misread year, keeps it out too.
        val future = parse("08.12.2028 19:30\nTisch 12 2.26 19:30\nSumme 5,00", today).date
        assertEquals(LocalDate.of(2028, 12, 8), future?.value)
        assertEquals(Confidence.LOW, future?.confidence)
        // Known limit: on a receipt without another date, a price within the last year still reads as a date.
        assertEquals(LocalDate.of(2026, 2, 12), parse("Tisch 12 2.26 19:30\nSumme 5,00", today).date?.value)
    }

    @Test
    fun openingHoursWithAColonAreNoDate() {
        val date = parse("Summe 5,00\nDatum 14.11.26\nMo-Fr 8-18:30 Sa 8-12:00", today = LocalDate.of(2026, 12, 11)).date
        assertEquals(LocalDate.of(2026, 11, 14), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun aTimeWithSecondsIsNoDate() {
        val receipt = parse("Summe 5,00\nZeit 14:11:26", today = LocalDate.of(2026, 12, 11))
        assertNull(receipt.date)
        assertEquals(LocalTime.of(14, 11), receipt.time?.value)
    }

    @Test
    fun anAddressWithAStreetNamedLikeAMonthIsNoDate() {
        assertNull(parse("Marktweg 12, 2000 Neuchâtel\nSumme 5,00").date)
        val date = parse("Marktweg 12, 2000 Neuchâtel\nDatum 08.12.2026\nSumme 5,00").date
        assertEquals(LocalDate.of(2026, 12, 8), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun emptyInputReadsNothing() {
        assertEquals(ParsedReceipt(null, null, null, null), parseReceipt(emptyList()))
    }

    @Test
    fun withoutATotalLabelGuessesTheLargestAmount() {
        val total = parse("Brot 3,20\nKäse 4,58\nMwSt 7% 0,51").total
        assertEquals(BigDecimal("4.58"), total?.value)
        assertEquals(Confidence.LOW, total?.confidence)
    }

    @Test
    fun withoutATotalLabelTakesCashMinusChange() {
        val total = parse("Brot 3,20\nKäse 4,58\nBar 10,00\nRückgeld 2,22").total
        assertEquals(BigDecimal("7.78"), total?.value)
        assertEquals(Confidence.MEDIUM, total?.confidence)
    }

    @Test
    fun withoutATotalLabelCashThatMatchesTheSubtotalIsConfirmed() {
        val total = parse("Subtotal 47,40\nBar CHF 47,40").total
        assertEquals(BigDecimal("47.40"), total?.value)
        assertEquals(Confidence.HIGH, total?.confidence)
        assertEquals(Confidence.LOW, parse("Subtotal 47,40\nBar CHF 50,00").total?.confidence)
    }

    @Test
    fun disagreeingTotalLabelsGiveLowConfidence() {
        val total = parse("Summe 12,00\nTotal 13,50").total
        assertEquals(Confidence.LOW, total?.confidence)
    }

    @Test
    fun confirmedTotalBeatsAClearerLabel() {
        // The change row is missing, so "zu zahlen" can't be checked, but the items add up to the "Summe".
        val total = parse("Brot 3,20\nKäse 4,58\nSumme 7,78\nZu zahlen 7,87").total
        assertEquals(BigDecimal("7.78"), total?.value)
    }

    @Test
    fun aDateWithItsTimeBeatsAnotherDate() {
        val date = parse("Mitglied seit 01.12.2026\n08.12.2026 14:37\nSumme 5,00").date
        assertEquals(LocalDate.of(2026, 12, 8), date?.value)
        assertEquals(Confidence.MEDIUM, date?.confidence)
    }

    @Test
    fun validityAndReturnDatesDontCount() {
        val date = parse("01.12.2026\nSumme 5,00\nGutschein gültig bis 31.12.2026\nUmtausch bis 07.01.2027").date
        assertEquals(LocalDate.of(2026, 12, 1), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun unlabelledDatesGiveTheLatestWithLowConfidenceAndTheOthersAsAlternatives() {
        val date = parse("08.12.2026\nSumme 5,00\n15.12.2026\n03.12.2026").date
        assertEquals(LocalDate.of(2026, 12, 15), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals("latest of 3 different dates", date?.evidence?.reason?.english)
        assertEquals(listOf(LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 3)), date?.alternatives)
    }

    @Test
    fun aYearThatLostItsLastDigitIsTheLatestOneUpToTodayAndOnlyAGuess() {
        // A label printer's fading print left "28-11-2026" as "28-11-202".
        val text = "Summe 33,90\n28-11-202"
        val date = parse(text, today = LocalDate.of(2026, 12, 10)).date
        assertEquals(LocalDate.of(2026, 11, 28), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals("the year may be cut off", date?.evidence?.reason?.english)
        assertEquals(LocalDate.of(2025, 11, 28), parse(text, today = LocalDate.of(2026, 11, 26)).date?.value)
    }

    @Test
    fun aYearThatLostItsLastDigitIsNotDoubtedWhereAnotherRowShowsTheDate() {
        val date = parse("Summe 33,90\n28-11-202\n28.11.2026", today = LocalDate.of(2026, 12, 10)).date
        assertEquals(LocalDate.of(2026, 11, 28), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun aPlainDateBeatsAYearThatLostItsLastDigit() {
        val today = LocalDate.of(2026, 12, 10)
        // The cut-off would be 2026-12-01, the later date, but the printed year is evidence and its guess isn't.
        val date = parse("28.11.2026\nCharge 1.12.202", today).date
        assertEquals(LocalDate.of(2026, 11, 28), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals("another date's year may be cut off", date?.evidence?.reason?.english)
        assertEquals(listOf(LocalDate.of(2026, 12, 1)), date?.alternatives)
        // With no plain date it is the pick, and the latest of two such dates wins.
        assertEquals(LocalDate.of(2026, 12, 1), parse("Charge 1.12.202\n28.11.202", today).date?.value)
    }

    @Test
    fun aYearThatLostItsLastDigitMustBeFromTheLastTwelveMonths() {
        val today = LocalDate.of(2026, 12, 10)
        // IDs and prices of other decades: "02-12-205", "2.10.201", "1.5.200 g".
        for (text in listOf("Tel 02-12-205", "V 2.10.201", "1.5.200 g")) {
            assertNull(parse("Summe 5,00\n$text", today).date, text)
        }
        val date = parse("28.11.2026\nBon 01.02.205 14:37", today).date
        assertEquals(LocalDate.of(2026, 11, 28), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
        // The decade of the last twelve months, as 2029 is on the first day of 2030.
        assertEquals(LocalDate.of(2029, 12, 28), parse("28-12-202", today = LocalDate.of(2030, 1, 1)).date?.value)
    }

    @Test
    fun datesAfterTodayDontCount() {
        val date = parse("08.12.2026\nSumme 5,00\n15.12.2026", today = LocalDate.of(2026, 12, 10)).date
        assertEquals(LocalDate.of(2026, 12, 8), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
        assertEquals("the only date up to today", date?.evidence?.reason?.english)
        assertEquals(emptyList(), date?.alternatives)
    }

    @Test
    fun aBetterPlacedDateInTheFutureMakesThePickAGuess() {
        val date = parse("08.12.2028 14:37\nSumme 5,00\nKunde seit 01.03.2019", today = LocalDate.of(2026, 12, 10)).date
        assertEquals(LocalDate.of(2019, 3, 1), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals("the date next to a time or label is in the future", date?.evidence?.reason?.english)
    }

    @Test
    fun dueDatesDontCountEvenOnceTheyArePast() {
        val date = parse("Rechnung 01.12.2026\nFällig am 31.12.2026\nZahlbar bis 15.01.2027\nSumme 5,00", today = LocalDate.of(2027, 2, 1)).date
        assertEquals(LocalDate.of(2026, 12, 1), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun aDateOneDayAheadIsAReceiptFromAnotherTimeZone() {
        val date = parse("10.12.2026 08:15\nSumme 5,00", today = LocalDate.of(2026, 12, 9)).date
        assertEquals(LocalDate.of(2026, 12, 10), date?.value)
        assertEquals(Confidence.HIGH, date?.confidence)
    }

    @Test
    fun aReceiptWithOnlyFutureDatesIsAGuess() {
        val date = parse("08.12.2026\nSumme 5,00\n15.12.2026", today = LocalDate.of(2026, 11, 1)).date
        assertEquals(LocalDate.of(2026, 12, 15), date?.value)
        assertEquals(Confidence.LOW, date?.confidence)
        assertEquals("every date on the receipt is in the future", date?.evidence?.reason?.english)
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), date?.alternatives)
    }

    @Test
    fun timeKeepsTheLatestOfSeveral() {
        val receipt = parse("08.12.2026\nSumme 5,00\n14:37\n15:02")
        assertEquals(LocalTime.of(15, 2), receipt.time?.value)
        assertEquals("latest of 2 different times", receipt.time?.evidence?.reason?.english)
        assertEquals(listOf(LocalTime.of(14, 37)), receipt.time?.alternatives)
    }

    @Test
    fun aPlacedTimeBeatsALaterOne() {
        val onTheDateRow = parse("08.12.2026 14:37\nSumme 5,00\nGedruckt 16:05").time
        assertEquals(LocalTime.of(14, 37), onTheDateRow?.value)
        assertEquals("best placed of 2 different times", onTheDateRow?.evidence?.reason?.english)
        val labelled = parse("08.12.2026\nSumme 5,00\nZeit 14:37\n16:05").time
        assertEquals(LocalTime.of(14, 37), labelled?.value)
        assertEquals("best placed of 2 different times", labelled?.evidence?.reason?.english)
    }

    @Test
    fun timesInTheSameMinuteAreOneTime() {
        val receipt = parse("09.12.2026\nSumme 5,00\nCreated 23:50:44\nFunded 23:50:53")
        assertEquals(LocalTime.of(23, 51), receipt.time?.value)
        assertEquals(Confidence.HIGH, receipt.time?.confidence)
    }

    @Test
    fun readsSwedishColonDecimals() {
        val receipt = parse(
            """
            Kaffe 25:50
            Kanelbulle 24:00
            Att betala 49:50
            Kort 49:50
            2026-12-08 kl. 16:02
            """,
        )
        assertEquals(BigDecimal("49.50"), receipt.total?.value)
        assertEquals(Confidence.HIGH, receipt.total?.confidence)
        assertEquals(LocalTime.of(16, 2), receipt.time?.value)
    }

    @Test
    fun readsAColonTotalThatLooksLikeATime() {
        val receipt = parse("Kaffe 12:50\nAtt betala 12:50\n2026-12-08 kl. 16:02")
        assertEquals(BigDecimal("12.50"), receipt.total?.value)
        assertEquals(LocalTime.of(16, 2), receipt.time?.value)
    }

    @Test
    fun openingHoursDontSwitchColonDecimalsOn() {
        val receipt = parse("Mo-Fr 08:00-20:00\nSo 0-24:00\nBrot 3,20\nSumme 3,20\n14:37")
        assertEquals(BigDecimal("3.20"), receipt.total?.value)
        assertEquals(LocalTime.of(14, 37), receipt.time?.value)
    }

    @Test
    fun openingHoursUntilMidnightDontSwitchColonDecimalsOn() {
        val receipt = parse("Brot 3,20\nSumme EUR 3,20\nÖffnungszeiten täglich 6:00 bis 24:00\n14:37")
        assertEquals(BigDecimal("3.20"), receipt.total?.value)
        assertEquals(LocalTime.of(14, 37), receipt.time?.value)
    }

    @Test
    fun aCardRowsTimeDoesntSwitchColonDecimalsOn() {
        val receipt = parse("Brot 3,20\nSumme 3,20\nKartenzahlung 18:22\n14:37")
        assertEquals(BigDecimal("3.20"), receipt.total?.value)
        assertEquals(LocalTime.of(18, 22), receipt.time?.value)
    }

    @Test
    fun readsASubtotalOrCashRowThatLooksLikeATime() {
        assertEquals(BigDecimal("12.50"), parse("Kaffe 12:50\nDelsumma 12:50\n2026-12-08").total?.value)
        assertEquals(BigDecimal("12.50"), parse("Kaffe 12:50\nKontant 20:00\nVäxel 7:50").total?.value)
    }

    @Test
    fun readsACardRowThatLooksLikeATimeOnlyOnASwedishReceipt() {
        assertEquals(BigDecimal("12.50"), parse("Kaffe 12:50 kr\nKort 12:50 kr\n2026-12-08").total?.value)
    }

    @Test
    fun keepsTimesOnReceiptsWithoutColonDecimals() {
        val receipt = parse("Brot 3,20\nSumme 3,20\nKasse 2 Zeit 14:37")
        assertEquals(BigDecimal("3.20"), receipt.total?.value)
        assertEquals(LocalTime.of(14, 37), receipt.time?.value)
    }

    @Test
    fun aFrenchVatNumberOrDomainIsNoSwissFranc() {
        val currency = parse("N° TVA FR 12 345678901\nCafé crème 2,60\nTOTAL 2,60\nwww.cafe-exemple.fr 2,60").currency
        assertEquals("EUR", currency?.value)
        assertEquals(Confidence.LOW, currency?.confidence)
    }

    @Test
    fun aSwissVatRateBesideATaxWordIsACueEvenWithoutItsPercentSign() {
        val currency = parse("Bar 43.00\nMWST 2.6Z 1.09").currency
        assertEquals("CHF", currency?.value)
        assertEquals(Confidence.LOW, currency?.confidence)
    }

    @Test
    fun aTaxWordInsideAnotherWordIsNoSwissCue() {
        assertNull(parse("Festival 2.6\nSumme 2.6").currency)
    }

    @Test
    fun readsASpacedFrenchVatNumberAsAEuroCue() {
        assertEquals("EUR", parse("FR 12 345678901\nTOTAL 2,60").currency?.value)
    }

    @Test
    fun signWordsCountNextToAmounts() {
        assertEquals("CHF", parse("Total Fr. 23.45").currency?.value)
        assertEquals("HUF", parse("Összesen 2 345 Ft").currency?.value)
        assertEquals("PLN", parse("SUMA 12,50 zł").currency?.value)
    }

    @Test
    fun readsATotalFollowedByAnItemCount() {
        val total = parse("Brot 20,00\nMilch 3,45\nSumme EUR 23,45   2 Artikel").total
        assertEquals(BigDecimal("23.45"), total?.value)
        assertEquals(Confidence.HIGH, total?.confidence)
    }

    @Test
    fun readsATotalWithAGluedCurrency() {
        val receipt = parse("Chleb 12,50zł\nSUMA 12,50zł")
        assertEquals(BigDecimal("12.50"), receipt.total?.value)
        assertEquals("PLN", receipt.currency?.value)
    }

    @Test
    fun krWithoutNordicWordsLeavesTheCurrencyOpen() {
        assertNull(parse("Kaffe 25,00 kr\nTotal 25,00 kr").currency)
    }

    @Test
    fun readsTheCodeOfAnyIsoCurrencyNextToAnAmount() {
        assertEquals("USD", parse("Total 23.45 USD").currency?.value)
        assertEquals("AED", parse("Total AED 23.45").currency?.value)
        assertEquals("JPY", parse("Total JPY 1,280").currency?.value)
    }

    @Test
    fun ignoresTheCodeOfAnotherCurrencyAwayFromAnAmountOrInLowerCase() {
        assertNull(parse("Zahlung in USD erfolgt\nSumme 12,50").currency)
        assertNull(parse("Total 23.45 usd").currency)
        assertEquals("EUR", parse("Summe 12,50 EUR\nUSD-Konto").currency?.value)
    }

    @Test
    fun ignoresCodesThatAreAlsoWords() {
        assertNull(parse("PEN 1,20\nTOP 3,50\nSumme 4,70").currency)
    }

    @Test
    fun readsAWholeTotalOfACurrencyWithoutMinorUnitsEvenWhenAnotherRowHasCents() {
        val receipt = parse("Pfand 0.50\nTotal 1280\nCash JPY 1500")
        assertEquals("JPY", receipt.currency?.value)
        assertEquals(BigDecimal("1280"), receipt.total?.value)
    }

    @Test
    fun ignoresTheCodeOfAnotherCurrencyOnItemRows() {
        val receipt = parse("USt-IdNr. DE123456789\nDRY RUB 3,49\nBananas 1.234 KGS\nSumme 3,49\nBar 5,00\nRückgeld 1,51")
        assertEquals("EUR", receipt.currency?.value)
        assertEquals(Confidence.LOW, receipt.currency?.confidence)
        assertEquals(BigDecimal("3.49"), receipt.total?.value)
    }

    @Test
    fun aWholeTotalInACurrencyWithThreeDecimalsIsOnlyAGuess() {
        val receipt = parse("Milk 0.450\nTotal KWD 12.500\nCash KWD 15.000")
        assertEquals(BigDecimal("12500"), receipt.total?.value)
        assertEquals(Confidence.LOW, receipt.total?.confidence)
        assertEquals(Confidence.HIGH, receipt.currency?.confidence)
    }

    // A line of text 40 pixels high, 20 pixels per character.
    private fun at(text: String, left: Int, top: Int) = OcrLine(text, Box(left, top, left + 20 * text.length, top + 40))

    @Test
    fun readsAnAmountUnderItsLabelBesideAnotherColumn() {
        // The "838.06 CHF" line shares its row with a fee of the other column.
        val receipt = parseReceipt(listOf(at("Amount sent", 100, 100), at("838.06 CHF", 100, 160), at("Fee 2.37 CHF", 700, 150)))
        assertEquals(BigDecimal("838.06"), receipt.total?.value)
        assertEquals("labelled “amount”", receipt.total?.evidence?.reason?.english)
        assertEquals(listOf("Amount sent", "838.06 CHF"), receipt.total?.evidence?.lines?.map { it.text })
    }

    @Test
    fun anAmountUnderALabelIsNoItemOfALaterTotal() {
        // The fee total of the right column would be "confirmed" by the 2.37 on the row of the left column's amount.
        val receipt = parseReceipt(
            listOf(
                at("Amount sent", 100, 100), at("838.06 CHF", 100, 160), at("Fee 2.37 CHF", 700, 150), at("Total 2.37 CHF", 700, 230),
            ),
        )
        assertEquals(Confidence.LOW, receipt.total?.confidence)
    }

    @Test
    fun anItemsPriceUnderAColumnHeadingIsNotTheAmountUnderIt() {
        // "Total" heads the column of prices, so the first price stands under it, but the item's name stands left of it.
        val slip = parseReceipt(
            listOf(
                at("Artikel", 100, 100), at("Total", 700, 100), at("Brot", 100, 160), at("4.95", 720, 160),
                at("Kase", 100, 220), at("4.95", 720, 220), at("Milch", 100, 280), at("4.95", 720, 280),
                at("Total CHF", 100, 400), at("14.85", 700, 400),
            ),
        )
        assertEquals(BigDecimal("14.85"), slip.total?.value)
        assertEquals(Confidence.HIGH, slip.total?.confidence)
        val invoice = parseReceipt(
            listOf(
                at("Description", 100, 100), at("Qty", 500, 100), at("Amount", 700, 100),
                at("Advice", 100, 160), at("1", 500, 160), at("100.00", 700, 160),
                at("Material", 100, 220), at("1", 500, 220), at("65.50", 720, 220),
                at("Total", 100, 340), at("165.50", 700, 340),
            ),
        )
        assertEquals(BigDecimal("165.50"), invoice.total?.value)
        assertEquals(Confidence.HIGH, invoice.total?.confidence)
    }

    @Test
    fun aFeeTotalIsNoTotalEvenWhenItsColumnIsShiftedAgainstTheOther() {
        // The transfer above with the fees a line lower: "Total 2.37" matches its one fee, which proves nothing.
        val receipt = parseReceipt(
            listOf(
                at("Amount sent", 100, 100), at("838.06 CHF", 100, 160),
                at("Fee 2.37 CHF", 700, 216), at("Total 2.37 CHF", 700, 296),
                at("Amount converted", 100, 360), at("835.69 CHF", 100, 420),
                at("Total to recipient", 100, 520), at("899.00 EUR", 100, 580),
            ),
        )
        assertEquals(BigDecimal("838.06"), receipt.total?.value)
        assertEquals(Confidence.LOW, receipt.total?.confidence)
    }

    @Test
    fun readsTheCodeOfAnyCurrencyOnTheRowUnderATotalLabel() {
        // Dollars are no target currency, so their code counts on money rows only, and the amount under a label is on none.
        val receipt = parseReceipt(
            listOf(
                at("Amount sent", 100, 100), at("838.06 CHF", 100, 160),
                at("Fee 2.37 CHF", 700, 150), at("Total 2.37 CHF", 700, 230),
                at("Amount converted", 100, 260), at("835.69 CHF", 100, 320),
                at("Total to recipient", 100, 420), at("950.12 USD", 100, 480),
            ),
        )
        assertEquals("CHF", receipt.currency?.value)
        assertEquals(BigDecimal("838.06"), receipt.total?.value)
        assertEquals("labelled “amount”; ignoring amounts in USD", receipt.total?.evidence?.reason?.english)
    }

    @Test
    fun anAmountAwayFromTheLabelsEdgeIsNotUnderTheLabel() {
        val receipt = parseReceipt(listOf(at("Total", 100, 100), at("Bread", 100, 160), at("12.50", 700, 160), at("4.00", 700, 220)))
        assertEquals("no total row; largest amount", receipt.total?.evidence?.reason?.english)
        assertEquals(BigDecimal("12.50"), receipt.total?.value)
    }

    @Test
    fun onAReceiptInSeveralCurrenciesTheLargestAmountInTheReceiptsCurrencyIsTheTotal() {
        val receipt = parse("Amount sent 838.06 CHF\nTotal fees 2.37 CHF\nAmount converted 835.69 CHF\nTotal to recipient 899.00 EUR")
        assertEquals("CHF", receipt.currency?.value)
        assertEquals(BigDecimal("838.06"), receipt.total?.value)
        assertEquals(Confidence.LOW, receipt.total?.confidence)
        assertEquals("labelled “amount”; ignoring amounts in EUR", receipt.total?.evidence?.reason?.english)
    }

    @Test
    fun aTotalInAnotherCurrencyIsNeverTheTotalOfTheReceiptsCurrency() {
        val receipt = parse("Total CHF 52.00\nTotal EUR 48.20")
        assertEquals("CHF", receipt.currency?.value)
        assertEquals(BigDecimal("52.00"), receipt.total?.value)
        assertEquals(Confidence.LOW, receipt.total?.confidence)
        assertEquals("the receipt shows several currencies: CHF, EUR", receipt.currency?.evidence?.reason?.english)
    }

    @Test
    fun anAmountInAnotherCurrencyUnderALabelIsNoItemOfTheTotal() {
        val total = parse("Amount received\n5.00 EUR\nFee 1.00 CHF\nFee 4.00 CHF\nTotal CHF 5.00").total
        assertEquals(BigDecimal("5.00"), total?.value)
        assertEquals("labelled “total”; matches sum of 2 items; ignoring amounts in EUR", total?.evidence?.reason?.english)
    }

    @Test
    fun ofConfirmedTotalsTheLowerRowWinsEvenWithATotalInAnotherCurrency() {
        // A credit note after the first total: both CHF totals match the items above them, the last one is the receipt's.
        val total = parse("Wein 23.40\nTotal CHF 23.40\nGutschrift -2.00\nTotal CHF 21.40\nTotal EUR 22.80").total
        assertEquals(BigDecimal("21.40"), total?.value)
        assertEquals(Confidence.HIGH, total?.confidence)
    }

    @Test
    fun inOneCurrencyTheLowerOfTwoDisagreeingTotalsStillWins() {
        assertEquals(BigDecimal("13.50"), parse("Summe 14,00\nTotal 13,50").total?.value)
        assertEquals(BigDecimal("14.00"), parse("Summe 13,50\nTotal 14,00").total?.value)
    }
}
