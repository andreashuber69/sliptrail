package ledger.receipt.ui

import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoneyTest {
    @Test
    fun formatsWithTheLocalesSeparators() {
        assertEquals("1,234.50 EUR", formatMoney(123450, "EUR", Locale.US))
        assertEquals("1.234,50 EUR", formatMoney(123450, "EUR", Locale.GERMANY))
        assertEquals("0.05 CHF", formatMoney(5, "CHF", Locale.US))
        assertEquals("1,250 ISK", formatMoney(1250, "ISK", Locale.US))
    }

    @Test
    fun editableAmountsRoundTrip() {
        assertEquals("12.50", amountText(1250, "EUR"))
        assertEquals("1250", amountText(1250, "ISK"))
        for ((minor, currency) in listOf(1250L to "EUR", 5L to "CHF", 1250L to "ISK", 99_999_999L to "HUF")) {
            assertEquals(minor, parseMinor(amountText(minor, currency), currency))
        }
    }

    @Test
    fun parsesEitherDecimalSeparatorAndGrouping() {
        assertEquals(1250L, parseMinor("12.50", "EUR"))
        assertEquals(1250L, parseMinor(" 12,5 ", "EUR"))
        assertEquals(123450L, parseMinor("1.234,50", "EUR"))
        assertEquals(123450L, parseMinor("1,234.50", "EUR"))
        assertEquals(123456789L, parseMinor("1.234.567,89", "EUR"))
        assertEquals(1200L, parseMinor("12", "EUR"))
        assertEquals(50L, parseMinor(".50", "EUR"))
        assertEquals(1234L, parseMinor("1 234", "ISK"))
    }

    @Test
    fun rejectsAmountsThatAreNotPositiveOrFitTheCurrency() {
        for (text in listOf("", " ", "0", "0.00", "-1", "+1", "12.345", "1e3", "12.5.0", "1,234,5", "abc", "99999999999999999999")) {
            assertNull("'$text'", parseMinor(text, "EUR"))
        }
        assertNull(parseMinor("12.5", "ISK"))
    }

    @Test
    fun convertsBetweenCurrenciesWithDifferentDigits() {
        assertEquals(1337L, convertMinor(1250, "CHF", "EUR", BigDecimal("1.0696")))
        assertEquals(9_000L, convertMinor(12_500, "ISK", "EUR", BigDecimal("0.0072")))
        assertEquals(12_500L, convertMinor(9_000, "EUR", "ISK", BigDecimal("138.8889")))
        assertEquals(11L, convertMinor(10, "EUR", "EUR", BigDecimal("1.05")))
    }

    @Test
    fun parsesATypedRate() {
        assertEquals(BigDecimal("1.0710"), parseRate("1.0710"))
        assertEquals(BigDecimal("0.0025"), parseRate(" 0,0025 "))
        assertEquals(BigDecimal("400"), parseRate("400"))
        assertEquals(BigDecimal("0.0000000001"), parseRate("0.0000000001"))
    }

    @Test
    fun refusesWhatIsNotAPositiveRate() {
        for (text in listOf("", " ", "0", "0.0", "-1.07", "+1.07", "1.0.7", "1,000.5", "1.", ".5", "abc", "1e-3", "1234567", "1.00000000001")) {
            assertNull(text, parseRate(text))
        }
    }

    @Test
    fun showsARateWithoutTrailingZeros() {
        assertEquals("1.071", rateText(BigDecimal("1.0710")))
        assertEquals("400", rateText(BigDecimal("4E+2")))
        assertEquals("0.0025", rateText(BigDecimal("0.00250")))
        assertEquals(BigDecimal("0.0025"), parseRate(rateText(BigDecimal("0.00250"))))
    }
}
