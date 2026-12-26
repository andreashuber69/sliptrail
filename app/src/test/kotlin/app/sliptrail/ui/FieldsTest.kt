package app.sliptrail.ui

import app.sliptrail.core.isoCurrencies
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldsTest {
    @Test
    fun aBlankQueryListsEverything() {
        assertEquals(isoCurrencies, currenciesMatching("", Locale.ENGLISH))
        assertEquals(isoCurrencies, currenciesMatching("  ", Locale.ENGLISH))
    }

    @Test
    fun matchesCodesAndNamesWithoutRegardToCase() {
        assertEquals(listOf("USD"), currenciesMatching("usd", Locale.ENGLISH))
        assertTrue("JPY" in currenciesMatching("yen", Locale.ENGLISH))
        assertTrue("CHF" in currenciesMatching("Swiss", Locale.ENGLISH))
        assertEquals(emptyList<String>(), currenciesMatching("zzzz", Locale.ENGLISH))
    }

    @Test
    fun listsCodesThatStartWithTheQueryFirst() {
        val matches = currenciesMatching("ch", Locale.ENGLISH)
        assertEquals("CHF", matches.first())
        assertTrue("CZK" in matches)
    }

    @Test
    fun currencyNamesFollowTheLocaleThatIsPassedIn() {
        assertTrue("CHF" in currenciesMatching("swiss franc", Locale.ENGLISH))
        assertTrue("CHF" in currenciesMatching("Schweizer Franken", Locale.GERMANY))
        assertTrue("CHF" !in currenciesMatching("swiss franc", Locale.GERMANY))
    }
}
