package ledger.receipt.data

import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExchangeRateDaoTest {
    private val dao = testDatabase().exchangeRates()
    private val date = LocalDate.of(2026, 12, 1)

    @Test
    fun findsTheRateOfTheSameDateAndCurrencies() = runTest {
        dao.put(ExchangeRate(date, "CHF", "EUR", BigDecimal("1.0710")))
        dao.put(ExchangeRate(date, "EUR", "CHF", BigDecimal("0.9337")))
        dao.put(ExchangeRate(date.plusDays(1), "CHF", "EUR", BigDecimal("1.0802")))

        assertEquals(BigDecimal("1.0710"), dao.find(date, "CHF", "EUR"))
        assertEquals(BigDecimal("0.9337"), dao.find(date, "EUR", "CHF"))
        assertNull(dao.find(date, "CHF", "GBP"))
        assertNull(dao.find(date.minusDays(1), "CHF", "EUR"))
    }

    @Test
    fun replacesTheRateOfTheSameKey() = runTest {
        dao.put(ExchangeRate(date, "CHF", "EUR", BigDecimal("1.0710")))
        dao.put(ExchangeRate(date, "CHF", "EUR", BigDecimal("1.0720")))
        assertEquals(BigDecimal("1.0720"), dao.find(date, "CHF", "EUR"))
    }
}
