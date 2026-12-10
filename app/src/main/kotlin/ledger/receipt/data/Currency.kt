package ledger.receipt.data

import java.util.Currency

/**
 * Returns [code] if it is an ISO 4217 currency code, and throws [IllegalArgumentException] otherwise. It does not
 * use [Currency.getInstance]: on Android that accepts any three letters and upper-cases them.
 */
internal fun requireCurrency(code: String): String {
    require(Currency.getAvailableCurrencies().any { it.currencyCode == code }) { "Unknown currency code: $code" }
    return code
}
