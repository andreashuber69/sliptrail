package app.sliptrail.rates

import app.sliptrail.core.rates.RateResult
import app.sliptrail.core.rates.RateSource
import app.sliptrail.data.Account
import app.sliptrail.data.ExchangeRate
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.expense
import app.sliptrail.data.newAccount
import app.sliptrail.data.testDatabase
import java.io.File
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RateFetcherTest {
    private val db = testDatabase()
    private val repository = ExpenseRepository(db.expenses(), File("."))
    private val cache = db.exchangeRates()
    private val day = LocalDate.of(2026, 12, 1)
    private val rate = BigDecimal("1.0710")

    /** The questions the fake service was asked, in order. */
    private val asked = mutableListOf<Triple<LocalDate, String, String>>()
    private var answer: (String, String) -> RateResult = { _, _ -> RateResult.Found(rate) }
    private val source = RateSource { date, base, quote ->
        asked += Triple(date, base, quote)
        answer(base, quote)
    }

    private fun fetcher(now: String = "2026-12-09T12:00:00Z") =
        RateFetcher(repository, cache, source, Clock.fixed(Instant.parse(now), ZoneId.of("UTC")), retryAfter = 10.milliseconds)

    private suspend fun save(account: Account, date: LocalDate = day, currency: String = "CHF") =
        db.expenses().insert(expense(account, date, currency))

    private suspend fun rateOf(id: Long) = db.expenses().get(id)!!.rate

    @Test
    fun storesTheRateOfAnExpenseInAnotherCurrency() = runTest {
        val id = save(db.newAccount(currency = "EUR"))

        assertEquals(false, fetcher().fetch(db.expenses().pendingRate()))

        assertEquals(listOf(Triple(day, "CHF", "EUR")), asked)
        assertEquals(rate, rateOf(id))
        assertEquals(rate, cache.find(day, "CHF", "EUR"))
        assertEquals(emptyList<Any>(), db.expenses().pendingRate())
    }

    @Test
    fun oneLookupServesEveryExpenseOfTheSameDayAndCurrencies() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val other = db.newAccount("Other", "EUR")
        val first = save(euro)
        val second = save(other)
        val otherDay = save(euro, day.plusDays(1))
        val otherCurrency = save(euro, currency = "GBP")

        fetcher().fetch(db.expenses().pendingRate())

        assertEquals(setOf(Triple(day, "CHF", "EUR"), Triple(day.plusDays(1), "CHF", "EUR"), Triple(day, "GBP", "EUR")), asked.toSet())
        assertEquals(3, asked.size)
        assertEquals(listOf(rate, rate, rate, rate), listOf(first, second, otherDay, otherCurrency).map { rateOf(it) })
    }

    @Test
    fun asksForTheReceiptCurrencyInTheAccountsCurrency() = runTest {
        val id = save(db.newAccount(currency = "CHF"), currency = "EUR")
        answer = { base, quote -> RateResult.Found(if (base == "EUR" && quote == "CHF") BigDecimal("0.93") else BigDecimal("1.07")) }

        fetcher().fetch(db.expenses().pendingRate())

        assertEquals(BigDecimal("0.93"), rateOf(id))
    }

    @Test
    fun usesACachedRateInsteadOfAskingAgain() = runTest {
        val id = save(db.newAccount())
        cache.put(ExchangeRate(day, "CHF", "EUR", BigDecimal("1.0999")))

        fetcher().fetch(db.expenses().pendingRate())

        assertEquals(emptyList<Any>(), asked)
        assertEquals(BigDecimal("1.0999"), rateOf(id))
    }

    @Test
    fun waitsForTheEcbToPublishTodaysRate() = runTest {
        val account = db.newAccount()
        val today = save(account, LocalDate.of(2026, 12, 9))
        val tomorrow = save(account, LocalDate.of(2026, 12, 10))
        val yesterday = save(account, LocalDate.of(2026, 12, 8))

        assertEquals(false, fetcher("2026-12-09T15:59:00Z").fetch(db.expenses().pendingRate())) // 16:59 in Frankfurt
        assertEquals(listOf(LocalDate.of(2026, 12, 8)), asked.map { it.first })
        assertNull(rateOf(today))
        assertNull(rateOf(tomorrow))

        asked.clear()
        fetcher("2026-12-09T16:00:00Z").fetch(db.expenses().pendingRate()) // 17:00 in Frankfurt
        assertEquals(listOf(LocalDate.of(2026, 12, 9)), asked.map { it.first })
        assertEquals(rate, rateOf(today))
        assertNull(rateOf(tomorrow))
        assertEquals(rate, rateOf(yesterday))
    }

    @Test
    fun keepsAnExpenseWithoutRatePendingAndDoesNotAskAgain() = runTest {
        val account = db.newAccount()
        val unknown = save(account, currency = "CHF")
        val known = save(account, currency = "GBP")
        answer = { base, _ -> if (base == "CHF") RateResult.None else RateResult.Found(rate) }
        val fetcher = fetcher()

        assertEquals(false, fetcher.fetch(db.expenses().pendingRate()))
        assertNull(rateOf(unknown))
        assertEquals(rate, rateOf(known))

        asked.clear()
        assertEquals(false, fetcher.fetch(db.expenses().pendingRate()))
        assertEquals(emptyList<Any>(), asked)

        fetcher().fetch(db.expenses().pendingRate()) // A restart forgets it.
        assertEquals(listOf(Triple(day, "CHF", "EUR")), asked)
    }

    @Test
    fun stopsAtTheFirstFailureAndKeepsEverythingPending() = runTest {
        val account = db.newAccount()
        val first = save(account, day)
        val second = save(account, day.plusDays(1))
        answer = { _, _ -> RateResult.Failed }

        assertEquals(true, fetcher().fetch(db.expenses().pendingRate()))

        assertEquals(1, asked.size)
        assertNull(rateOf(first))
        assertNull(rateOf(second))
        assertEquals(2, db.expenses().pendingRate().size)
    }

    @Test
    fun leavesATypedRateAlone() = runTest {
        val id = save(db.newAccount())
        val stale = db.expenses().pendingRate()
        db.expenses().setManualRate(id, BigDecimal("1.5"))

        fetcher().fetch(stale)

        assertEquals(BigDecimal("1.5"), rateOf(id))
    }

    @Test
    fun looksUpTodaysRateOnceItIsSettledWhileTheAppStaysOpen() = runTest {
        val id = save(db.newAccount(), LocalDate.of(2026, 12, 9))
        val pending = db.expenses().pendingRate()
        // 16:59:59.700 in Frankfurt, and the clock goes on from there.
        val almostSettled = Instant.parse("2026-12-09T15:59:59.700Z")
        val clock = Clock.offset(Clock.systemUTC(), java.time.Duration.between(Instant.now(), almostSettled))

        withContext(Dispatchers.Default) {
            val job = launch { RateFetcher(repository, cache, source, clock).keepFetching(flowOf(pending)) }
            withTimeout(10.seconds) { db.expenses().observe(id).first { it?.rate != null } }
            job.cancel()
        }

        assertEquals(listOf(Triple(LocalDate.of(2026, 12, 9), "CHF", "EUR")), asked)
        assertEquals(rate, rateOf(id))
    }

    @Test
    fun triesAgainAfterAFailure() = runTest {
        val id = save(db.newAccount())
        val pending = db.expenses().pendingRate()
        var calls = 0
        answer = { _, _ -> if (++calls == 1) RateResult.Failed else RateResult.Found(rate) }

        // Real time: the retry delay is 10 ms, and the database answers on its own threads.
        withContext(Dispatchers.Default) {
            val job = launch { fetcher().keepFetching(flowOf(pending)) }
            withTimeout(10.seconds) { db.expenses().observe(id).first { it?.rate != null } }
            job.cancel()
        }

        assertEquals(2, calls)
        assertEquals(rate, rateOf(id))
    }
}
