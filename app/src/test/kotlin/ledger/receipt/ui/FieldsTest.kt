package ledger.receipt.ui

import java.util.Locale
import ledger.receipt.core.isoCurrencies
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FieldsTest {
    private val display = Locale.getDefault(Locale.Category.DISPLAY)

    @Before
    fun names() = Locale.setDefault(Locale.Category.DISPLAY, Locale.ENGLISH)

    @After
    fun restoreNames() = Locale.setDefault(Locale.Category.DISPLAY, display)

    @Test
    fun aBlankQueryListsEverything() {
        assertEquals(isoCurrencies, currenciesMatching(""))
        assertEquals(isoCurrencies, currenciesMatching("  "))
    }

    @Test
    fun matchesCodesAndNamesWithoutRegardToCase() {
        assertEquals(listOf("USD"), currenciesMatching("usd"))
        assertTrue("JPY" in currenciesMatching("yen"))
        assertTrue("CHF" in currenciesMatching("Swiss"))
        assertEquals(emptyList<String>(), currenciesMatching("zzzz"))
    }

    @Test
    fun listsCodesThatStartWithTheQueryFirst() {
        val matches = currenciesMatching("ch")
        assertEquals("CHF", matches.first())
        assertTrue("CZK" in matches)
    }
}
