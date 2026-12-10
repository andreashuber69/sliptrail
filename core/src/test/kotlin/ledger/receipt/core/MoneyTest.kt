package ledger.receipt.core

import java.math.BigDecimal
import java.util.Currency
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MoneyTest {
    private fun minor(amount: String, currency: String) = toMinorUnits(BigDecimal(amount), currency)

    @Test
    fun usesTheCurrencysFractionDigits() {
        assertEquals(2345L, minor("23.45", "EUR"))
        assertEquals(1234L, minor("1234", "ISK"))
        assertEquals(123400L, minor("1234", "HUF"))
        assertEquals(2300L, minor("23", "CHF"))
    }

    @Test
    fun acceptsZerosBeyondTheMinorUnitAndExponents() {
        assertEquals(2350L, minor("23.5000", "EUR"))
        assertEquals(1234L, minor("1234.000", "ISK"))
        assertEquals(150000L, minor("1.5E+3", "EUR"))
    }

    @Test
    fun refusesDecimalsTheCurrencyCannotHold() {
        assertNull(minor("23.455", "EUR"))
        assertNull(minor("1234.5", "ISK"))
    }

    @Test
    fun refusesAmountsThatAreNotPositive() {
        assertNull(minor("0", "EUR"))
        assertNull(minor("-1.50", "EUR"))
    }

    @Test
    fun refusesAnAmountThatDoesNotFitALong() {
        assertEquals(Long.MAX_VALUE, minor("92233720368547758.07", "EUR"))
        assertNull(minor("92233720368547758.08", "EUR"))
    }

    @Test
    fun formatsWithTheLocalesSeparators() {
        assertEquals("1,234.50 EUR", formatMoney(123450, "EUR", Locale.US))
        assertEquals("1.234,50 EUR", formatMoney(123450, "EUR", Locale.GERMANY))
        assertEquals("0.05 CHF", formatMoney(5, "CHF", Locale.US))
        assertEquals("1,250 ISK", formatMoney(1250, "ISK", Locale.US))
    }

    @Test
    fun convertsBetweenCurrenciesWithDifferentDigits() {
        assertEquals(1337L, convertMinor(1250, "CHF", "EUR", BigDecimal("1.0696")))
        assertEquals(9_000L, convertMinor(12_500, "ISK", "EUR", BigDecimal("0.0072")))
        assertEquals(12_500L, convertMinor(9_000, "EUR", "ISK", BigDecimal("138.8889")))
        assertEquals(11L, convertMinor(10, "EUR", "EUR", BigDecimal("1.05")))
    }

    @Test
    fun convertsOnlyTheShareAndRoundsOnce() {
        val third = Share.of(1, 3)!!
        assertEquals(3333L, convertMinor(10_000, "EUR", "EUR", BigDecimal.ONE, third))
        // A third of 100.00 CHF at 0.95 is 31.6666... and rounds once to 31.67; sharing first (33.33) would give 31.66.
        assertEquals(3167L, convertMinor(10_000, "CHF", "EUR", BigDecimal("0.95"), third))
        assertEquals(4_500L, convertMinor(12_500, "ISK", "EUR", BigDecimal("0.0072"), Share.of(1, 2)!!))
        assertEquals(1337L, convertMinor(1250, "CHF", "EUR", BigDecimal("1.0696"), Share.ALL))
    }

    @Test
    fun listsTheTargetCurrenciesFirstAndTheOtherIsoCurrenciesAfterThem() {
        assertEquals(targetCurrencies, isoCurrencies.take(targetCurrencies.size))
        assertEquals(isoCurrencies.drop(targetCurrencies.size).sorted(), isoCurrencies.drop(targetCurrencies.size))
        assertEquals(isoCurrencies.size, isoCurrencies.toSet().size)
        listOf("USD", "JPY", "KWD", "AED").forEach { assertContains(isoCurrencies, it) }
    }

    @Test
    fun usesTheIsoMinorUnitsWhateverTheRuntimeKnows() {
        assertEquals(0, fractionDigits("JPY"))
        assertEquals(2, fractionDigits("HUF"))
        assertEquals(3, fractionDigits("KWD"))
        for (code in isoCurrencies) assertEquals(Currency.getInstance(code).defaultFractionDigits, fractionDigits(code), code)
    }
}
