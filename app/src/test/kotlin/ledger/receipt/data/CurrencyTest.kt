package ledger.receipt.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CurrencyTest {
    @Test
    fun acceptsTheCurrenciesOfTheSupportedCountries() {
        for (code in listOf("EUR", "CHF", "GBP", "PLN", "CZK", "HUF", "RON", "SEK", "NOK", "DKK", "ISK")) {
            assertEquals(code, requireCurrency(code))
        }
    }

    @Test
    fun rejectsAnythingButAnExactCurrencyCode() {
        for (code in listOf("", "XYZ", "ABC", "eur", "Eur", " EUR", "EUR ", "EU", "EURO")) {
            assertFailsWith<IllegalArgumentException> { requireCurrency(code) }
        }
    }
}
