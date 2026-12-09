package ledger.receipt.core

import java.math.BigDecimal
import kotlin.test.Test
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
}
