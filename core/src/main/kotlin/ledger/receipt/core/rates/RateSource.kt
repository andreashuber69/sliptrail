package ledger.receipt.core.rates

import java.math.BigDecimal
import java.time.LocalDate

/** What asking for one exchange rate came back with. */
sealed interface RateResult {
    /** [rate] units of the quote currency per unit of the base currency. */
    data class Found(val rate: BigDecimal) : RateResult

    /** The service has no usable rate for this pair and date; asking again won't help. */
    data object None : RateResult

    /** No answer, or one that makes no sense; asking again later may work. */
    data object Failed : RateResult
}

/** Where rates come from; [FrankfurterClient] is the only implementation. */
fun interface RateSource {
    /** Blocks while it talks to the service, so call it off the main thread. */
    fun rate(date: LocalDate, base: String, quote: String): RateResult
}
