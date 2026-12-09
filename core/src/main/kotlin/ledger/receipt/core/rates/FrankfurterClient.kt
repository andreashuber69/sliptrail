package ledger.receipt.core.rates

import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URI
import java.time.DateTimeException
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val TIMEOUT_MS = 15_000

/** The ECB publishes no rates on weekends and TARGET holidays, so the service may answer with an earlier day. */
private const val MAX_DAYS_BEFORE = 7L

private val CODE = Regex("[A-Z]{3}")

/**
 * Asks [Frankfurter](https://frankfurter.dev) for the ECB reference rate of one day. The request carries nothing but
 * the date and two currency codes.
 */
class FrankfurterClient(private val baseUrl: String = "https://api.frankfurter.dev") : RateSource {
    override fun rate(date: LocalDate, base: String, quote: String): RateResult {
        require(CODE.matches(base) && CODE.matches(quote)) { "Not currency codes: $base, $quote" }
        val connection = URI("$baseUrl/v2/providers/ecb/rate/$base/$quote?date=$date").toURL().openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            when (connection.responseCode) {
                HttpURLConnection.HTTP_OK -> parse(connection.inputStream.use { it.readBytes().decodeToString() }, date, base, quote)
                HttpURLConnection.HTTP_NOT_FOUND, 422 -> RateResult.None
                else -> RateResult.Failed
            }
        } catch (_: IOException) {
            RateResult.Failed
        } finally {
            connection.disconnect()
        }
    }

    /** Reads `{"date": "2026-12-01", "base": "CHF", "quote": "EUR", "rate": 1.0710}`. */
    private fun parse(body: String, date: LocalDate, base: String, quote: String): RateResult = try {
        val json = Json.parseToJsonElement(body).jsonObject
        fun text(key: String) = json.getValue(key).jsonPrimitive.content
        val rate = BigDecimal(text("rate"))
        val rateDate = LocalDate.parse(text("date"))
        when {
            text("base") != base || text("quote") != quote || rate.signum() <= 0 -> RateResult.Failed
            rateDate.isAfter(date) || rateDate.isBefore(date.minusDays(MAX_DAYS_BEFORE)) -> RateResult.None
            else -> RateResult.Found(rate)
        }
    } catch (_: IllegalArgumentException) { // Malformed JSON, a field of the wrong kind or a bad number.
        RateResult.Failed
    } catch (_: NoSuchElementException) { // A missing field.
        RateResult.Failed
    } catch (_: DateTimeException) { // A bad date.
        RateResult.Failed
    }
}
