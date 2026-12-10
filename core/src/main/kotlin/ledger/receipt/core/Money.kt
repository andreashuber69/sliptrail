package ledger.receipt.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** The decimals in the minor unit of [currency], an ISO 4217 code: 2 for EUR, 0 for ISK. */
fun fractionDigits(currency: String): Int = Currency.getInstance(currency).defaultFractionDigits

/** For example "1,234.50 EUR": the locale's separators, then the currency code. */
fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = fractionDigits(currency)
    val format = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return "${format.format(BigDecimal.valueOf(minor, digits))} $currency"
}

/** [minor] of [from] converted to minor units of [to], at [rate] units of [to] per unit of [from]. */
fun convertMinor(minor: Long, from: String, to: String, rate: BigDecimal): Long =
    BigDecimal.valueOf(minor, fractionDigits(from)).multiply(rate)
        .setScale(fractionDigits(to), RoundingMode.HALF_UP).unscaledValue().longValueExact()

/**
 * [amount] as printed on a receipt, in minor units of [currency] (an ISO 4217 code), by the
 * currency's own fraction digits: 1234 is 1234 ISK but 123400 HUF. Null if the amount isn't
 * positive, has decimals that the currency has no minor unit for, or doesn't fit a Long.
 */
fun toMinorUnits(amount: BigDecimal, currency: String): Long? {
    val digits = fractionDigits(currency)
    if (digits < 0) return null
    val minor = try {
        amount.setScale(digits, RoundingMode.UNNECESSARY).unscaledValue()
    } catch (_: ArithmeticException) {
        return null
    }
    return if (minor.signum() > 0 && minor.bitLength() < Long.SIZE_BITS) minor.toLong() else null
}
