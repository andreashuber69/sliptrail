package ledger.receipt.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Currency

/**
 * [amount] as printed on a receipt, in minor units of [currency] (an ISO 4217 code), by the
 * currency's own fraction digits: 1234 is 1234 ISK but 123400 HUF. Null if the amount isn't
 * positive, has decimals that the currency has no minor unit for, or doesn't fit a Long.
 */
fun toMinorUnits(amount: BigDecimal, currency: String): Long? {
    val digits = Currency.getInstance(currency).defaultFractionDigits
    if (digits < 0) return null
    val minor = try {
        amount.setScale(digits, RoundingMode.UNNECESSARY).unscaledValue()
    } catch (_: ArithmeticException) {
        return null
    }
    return if (minor.signum() > 0 && minor.bitLength() < Long.SIZE_BITS) minor.toLong() else null
}
