package ledger.receipt.data

import java.util.Currency

/** Returns [code] if it is an ISO 4217 currency code, and throws [IllegalArgumentException] otherwise. */
internal fun requireCurrency(code: String): String = Currency.getInstance(code).currencyCode
