package app.sliptrail.scan

import app.sliptrail.core.parser.Confidence
import app.sliptrail.core.parser.Evidence
import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.parser.Reason
import app.sliptrail.core.parser.Reason.Key
import app.sliptrail.strings.english
import app.sliptrail.text.UiText
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DraftTest {
    private fun <T> field(value: T, confidence: Confidence = Confidence.HIGH, reason: Reason = Reason(Key.SIGN_ON_TOTAL)) =
        Field(value, confidence, Evidence(emptyList(), reason))

    private val date = LocalDate.of(2026, 12, 1)
    private val time = LocalTime.of(18, 22)

    @Test
    fun fillsTheFormFromAConfidentReceipt() {
        val parsed = ParsedReceipt(field(date), field(time), field(BigDecimal("23.45")), field("CHF"))

        val draft = draftOf(parsed, "EUR")

        assertEquals(date, draft.date)
        assertEquals(time, draft.time)
        assertEquals(2345L, draft.amountMinor)
        assertEquals("CHF", draft.currency)
        assertEquals(emptyMap<Part, UiText>(), draft.checks)
        assertEquals(emptyMap<Part, UiText>(), draft.notes)
    }

    @Test
    fun marksLowConfidenceFieldsAndKeepsTheirValues() {
        val parsed = ParsedReceipt(
            field(date, Confidence.LOW, Reason(Key.LATEST_DATES, listOf(2))),
            field(time, Confidence.MEDIUM),
            field(BigDecimal("23.45"), Confidence.LOW, Reason(Key.AND, listOf(Reason(Key.NO_TOTAL_ROW), Reason(Key.LARGEST_AMOUNT)))),
            field("EUR", Confidence.LOW, Reason(Key.NO_SIGN)),
        )

        val draft = draftOf(parsed, "EUR")

        assertEquals(date, draft.date)
        assertEquals(2345L, draft.amountMinor)
        assertEquals(setOf(Part.DATE, Part.AMOUNT, Part.CURRENCY), draft.checks.keys)
        assertEquals("Not sure: no total row; largest amount.", draft.checks[Part.AMOUNT]?.english())
    }

    @Test
    fun offersTheOtherDatesOfTheReceipt() {
        val other = LocalDate.of(2026, 11, 29)
        val parsed = ParsedReceipt(
            Field(date, Confidence.LOW, Evidence(emptyList(), Reason(Key.LATEST_DATES, listOf(2))), listOf(other)),
            null,
            null,
            null,
        )

        assertEquals(listOf(other), draftOf(parsed, "EUR").otherDates)
        assertEquals(emptyList<LocalDate>(), draftOf(ParsedReceipt(field(date), null, null, null), "EUR").otherDates)
    }

    @Test
    fun marksWhatWasNotFound() {
        val draft = draftOf(ParsedReceipt(null, null, null, null), "SEK")

        assertNull(draft.date)
        assertNull(draft.time)
        assertNull(draft.amountMinor)
        assertEquals("SEK", draft.currency)
        assertNull(draft.merchant)
        // A receipt need not show a time or the shop's name.
        assertEquals(setOf(Part.DATE, Part.AMOUNT, Part.CURRENCY), draft.checks.keys)
    }

    @Test
    fun passesTheMerchantOnAndMarksItWhenUnsure() {
        val sure = draftOf(ParsedReceipt(null, null, null, null, field("Beispiel", Confidence.MEDIUM)), "EUR")
        assertEquals("Beispiel", sure.merchant)
        assertNull(sure.checks[Part.MERCHANT])

        val guess = draftOf(ParsedReceipt(null, null, null, null, field("Beispiel", Confidence.LOW, Reason(Key.NAME_FIRST_LINE))), "EUR")
        assertEquals("Beispiel", guess.merchant)
        assertEquals(
            "Not sure: the first line at the top that looks like a name; none is printed larger.",
            guess.checks[Part.MERCHANT]?.english(),
        )
    }

    @Test
    fun takesTheSpellingOfAnEarlierExpenseAndSaysSo() {
        fun merchant(read: String, confidence: Confidence) =
            ParsedReceipt(null, null, null, null, field(read, confidence, Reason(Key.NAME_FIRST_LINE)))

        val misread = draftOf(merchant("cAfe Beispiel", Confidence.LOW), "EUR", "Café Beispiel")
        assertEquals("Café Beispiel", misread.merchant)
        assertEquals("Same name as an earlier expense, read as \"cAfe Beispiel\".", misread.notes[Part.MERCHANT]?.english())
        assertNull(misread.checks[Part.MERCHANT])

        val sureButSpelledOtherwise = draftOf(merchant("CAFÉ BEISPIEL", Confidence.MEDIUM), "EUR", "Café Beispiel")
        assertEquals("Café Beispiel", sureButSpelledOtherwise.merchant)
        assertEquals("Same name as an earlier expense, read as \"CAFÉ BEISPIEL\".", sureButSpelledOtherwise.notes[Part.MERCHANT]?.english())
        assertNull(sureButSpelledOtherwise.checks[Part.MERCHANT])

        // A guess spelled as before needs no check: the earlier expense is the reason to trust it.
        val guess = draftOf(merchant("Café Beispiel", Confidence.LOW), "EUR", "Café Beispiel")
        assertEquals("Café Beispiel", guess.merchant)
        assertEquals("Same name as an earlier expense.", guess.notes[Part.MERCHANT]?.english())
        assertNull(guess.checks[Part.MERCHANT])

        val sure = draftOf(merchant("Café Beispiel", Confidence.MEDIUM), "EUR", "Café Beispiel")
        assertEquals("Café Beispiel", sure.merchant)
        assertNull(sure.checks[Part.MERCHANT])
        assertNull(sure.notes[Part.MERCHANT])

        // Without a merchant read there is nothing to spell.
        val none = draftOf(ParsedReceipt(null, null, null, null), "EUR", "Café Beispiel")
        assertNull(none.merchant)
        assertNull(none.checks[Part.MERCHANT])
        assertNull(none.notes[Part.MERCHANT])
    }

    @Test
    fun draftsAnUnreadableReceiptLikeAnEmptyOne() {
        val draft = draftOf(null, "EUR")

        assertNull(draft.date)
        assertNull(draft.amountMinor)
        assertEquals(setOf(Part.DATE, Part.AMOUNT, Part.CURRENCY), draft.checks.keys)
    }

    @Test
    fun convertsByTheFractionDigitsOfTheReceiptsCurrency() {
        assertEquals(123400L, draftOf(ParsedReceipt(null, null, field(BigDecimal("1234")), field("HUF")), "EUR").amountMinor)
        assertEquals(1234L, draftOf(ParsedReceipt(null, null, field(BigDecimal("1234")), field("ISK")), "EUR").amountMinor)
    }

    @Test
    fun usesTheAccountsCurrencyWhenNoneWasFound() {
        val draft = draftOf(ParsedReceipt(null, null, field(BigDecimal("1234")), null), "ISK")

        assertEquals(1234L, draft.amountMinor)
        assertEquals("ISK", draft.currency)
    }

    @Test
    fun leavesTheAmountEmptyWhenItDoesNotFitTheCurrency() {
        val draft = draftOf(ParsedReceipt(null, null, field(BigDecimal("12.345")), field("EUR")), "EUR")

        assertNull(draft.amountMinor)
        assertEquals("Read 12.345, which does not fit EUR.", draft.checks[Part.AMOUNT]?.english())
    }
}
