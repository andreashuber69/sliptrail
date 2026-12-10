package ledger.receipt.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** The currencies of the countries the app is made for: the euro area plus the other European markets. */
val targetCurrencies = listOf("EUR", "CHF", "GBP", "PLN", "CZK", "HUF", "RON", "SEK", "NOK", "DKK", "ISK")

/**
 * The ISO 4217 currencies in use that this JVM or Android knows, funds and precious metals left out: the
 * [targetCurrencies] first, then the others by code.
 */
val isoCurrencies: List<String> = (
    targetCurrencies + (
        "AED AFN ALL AMD AOA ARS AUD AWG AZN BAM BBD BDT BHD BIF BMD BND BOB BRL BSD BTN BWP BYN BZD CAD CDF CLP CNY " +
            "COP CRC CUP CVE DJF DOP DZD EGP ERN ETB FJD FKP GEL GHS GIP GMD GNF GTQ GYD HKD HNL HTG IDR ILS INR IQD " +
            "IRR JMD JOD JPY KES KGS KHR KMF KPW KRW KWD KYD KZT LAK LBP LKR LRD LSL LYD MAD MDL MGA MKD MMK MNT MOP " +
            "MRU MUR MVR MWK MXN MYR MZN NAD NGN NIO NPR NZD OMR PAB PEN PGK PHP PKR PYG QAR RSD RUB RWF SAR SBD SCR " +
            "SDG SGD SHP SLE SOS SRD SSP STN SVC SYP SZL THB TJS TMT TND TOP TRY TTD TWD TZS UAH UGX USD UYU UZS VES " +
            "VND VUV WST XAF XCD XCG XOF XPF YER ZAR ZMW ZWG"
        ).split(' ')
    ).filter { code -> Currency.getAvailableCurrencies().any { it.currencyCode == code } }

private val noMinorUnit =
    setOf("BIF", "CLP", "DJF", "GNF", "ISK", "JPY", "KMF", "KRW", "PYG", "RWF", "UGX", "VND", "VUV", "XAF", "XOF", "XPF")

private val thousandths = setOf("BHD", "IQD", "JOD", "KWD", "LYD", "OMR", "TND")

/**
 * The decimals in the minor unit of [currency], an ISO 4217 code: 2 for EUR, 0 for ISK, 3 for KWD. Stored amounts
 * depend on this, so it is a fixed table of the ISO values: the phone's ICU data differs between Android versions
 * (CLDR 48 made HUF 0), which would change the meaning of stored amounts.
 */
fun fractionDigits(currency: String): Int = when (currency) {
    in noMinorUnit -> 0
    in thousandths -> 3
    else -> 2
}

/** For example "1,234.50 EUR": the locale's separators, then the currency code. */
fun formatMoney(minor: Long, currency: String, locale: Locale = Locale.getDefault()): String {
    val digits = fractionDigits(currency)
    val format = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return "${format.format(BigDecimal.valueOf(minor, digits))} $currency"
}

/**
 * [minor] of [from] converted to minor units of [to], at [rate] units of [to] per unit of [from]. Of the receipt only
 * [share] counts; it is applied before the one rounding, so that a third of 100.00 does not lose a cent twice.
 */
fun convertMinor(minor: Long, from: String, to: String, rate: BigDecimal, share: Share = Share.ALL): Long =
    BigDecimal.valueOf(minor, fractionDigits(from)).multiply(rate).multiply(BigDecimal(share.numerator))
        .divide(BigDecimal(share.denominator), fractionDigits(to), RoundingMode.HALF_UP).unscaledValue().longValueExact()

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
