package ledger.receipt.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** The currencies that accounts and receipts can have: the euro area plus the other target countries. */
val CURRENCIES = listOf("EUR", "CHF", "GBP", "PLN", "CZK", "HUF", "RON", "SEK", "NOK", "DKK", "ISK")

private fun fractionDigits(currency: String) = Currency.getInstance(currency).defaultFractionDigits

/** For example "1,234.50 EUR": the locale's separators, then the currency code. */
fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = fractionDigits(currency)
    val format = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return "${format.format(BigDecimal.valueOf(minor, digits))} $currency"
}

/** The amount as typed into a field: plain digits and a point, for example "1234.50". */
fun amountText(minor: Long, currency: String): String = BigDecimal.valueOf(minor, fractionDigits(currency)).toPlainString()

/**
 * Parses a typed amount to minor units. The last point or comma is the decimal separator, so "1.234,50" and
 * "1,234.50" both mean 1234.50; earlier separators must be the other kind. Returns null unless the amount is
 * positive and has no more decimals than the currency.
 */
fun parseMinor(text: String, currency: String): Long? {
    val digits = fractionDigits(currency)
    val compact = text.filterNot { it.isWhitespace() }
    val separator = compact.lastIndexOfAny(charArrayOf('.', ','))
    val whole = (if (separator < 0) compact else compact.take(separator)).filterNot { it == '.' || it == ',' }
    val fraction = if (separator < 0) "" else compact.substring(separator + 1)
    if (fraction.length > digits || !(whole + fraction).all { it in '0'..'9' }) return null
    if (separator >= 0 && compact[separator] in compact.take(separator)) return null
    return (whole + fraction.padEnd(digits, '0')).toLongOrNull()?.takeIf { it > 0 }
}

/** [minor] of [from] converted to minor units of [to], at [rate] units of [to] per unit of [from]. */
fun convertMinor(minor: Long, from: String, to: String, rate: BigDecimal): Long =
    BigDecimal.valueOf(minor, fractionDigits(from)).multiply(rate)
        .setScale(fractionDigits(to), RoundingMode.HALF_UP).unscaledValue().longValueExact()
