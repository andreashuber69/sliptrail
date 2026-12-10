package ledger.receipt.rates

import java.time.Clock
import java.time.LocalDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import ledger.receipt.core.rates.RateResult
import ledger.receipt.core.rates.RateSource
import ledger.receipt.core.rates.isRateSettled
import ledger.receipt.data.ExchangeRate
import ledger.receipt.data.ExchangeRateDao
import ledger.receipt.data.ExpenseRepository
import ledger.receipt.data.PendingRate

/**
 * Looks up the rates that expenses wait for. It runs only while the app is open: there is no background work, so
 * a receipt saved offline stays "rate pending" until the app is open again with a connection.
 */
class RateFetcher(
    private val expenses: ExpenseRepository,
    private val cache: ExchangeRateDao,
    private val source: RateSource,
    private val clock: Clock = Clock.systemUTC(),
    private val retryAfter: Duration = 1.minutes,
) {
    private data class Lookup(val date: LocalDate, val base: String, val quote: String)

    /** Lookups that found no rate; not repeated until the app restarts. */
    private val none = mutableSetOf<Lookup>()

    /** Fetches what [pending] lists now and whenever it changes, and again after a failure, until cancelled. */
    suspend fun keepFetching(pending: Flow<List<PendingRate>>) {
        pending.distinctUntilChanged().collectLatest { while (fetch(it)) delay(retryAfter) }
    }

    /**
     * Stores the rate of every expense in [pending] whose day is settled. One lookup serves all expenses of the same
     * day and currencies. Returns true when the service couldn't be reached, so that a later try may succeed.
     */
    suspend fun fetch(pending: List<PendingRate>): Boolean {
        val now = clock.instant()
        val settled = pending.filter { isRateSettled(it.date, now) }
        for ((lookup, group) in settled.groupBy { Lookup(it.date, it.currency, it.accountCurrency) }) {
            if (lookup in none) continue
            val rate = cache.find(lookup.date, lookup.base, lookup.quote) ?: when (val result = ask(lookup)) {
                is RateResult.Found -> result.rate.also { cache.put(ExchangeRate(lookup.date, lookup.base, lookup.quote, it)) }
                RateResult.None -> { none += lookup; continue }
                RateResult.Failed -> return true
            }
            for (expense in group) expenses.setFetchedRate(expense.id, lookup.date, lookup.base, lookup.quote, rate)
        }
        return false
    }

    private suspend fun ask(lookup: Lookup): RateResult =
        withContext(Dispatchers.IO) { source.rate(lookup.date, lookup.base, lookup.quote) }
}
