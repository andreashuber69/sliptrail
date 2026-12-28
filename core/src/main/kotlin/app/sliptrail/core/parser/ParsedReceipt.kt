package app.sliptrail.core.parser

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/**
 * What the parser read from a receipt. A field is null if the receipt didn't show it or the
 * parser couldn't find it.
 *
 * [total] is the amount as printed, with as many decimals as the receipt shows; it becomes minor
 * units only once the currency is settled, which the user may still change on the review screen.
 * [currency] is an ISO 4217 code. [merchant] is the shop's name as printed at the top of the receipt,
 * or the payee of its payment slip.
 */
data class ParsedReceipt(
    val date: Field<LocalDate>?,
    val time: Field<LocalTime>?,
    val total: Field<BigDecimal>?,
    val currency: Field<String>?,
    val merchant: Field<String>? = null,
)

/** A value the parser read, how sure it is, and why. [alternatives] are the other values that it found for the same field, best first. */
data class Field<T>(val value: T, val confidence: Confidence, val evidence: Evidence, val alternatives: List<T> = emptyList())

enum class Confidence {
    /** A guess, such as the largest amount when no total line was found: the user should check it. */
    LOW,

    /** Read from a labeled line, but nothing else on the receipt confirms it. */
    MEDIUM,

    /** Read from a labeled line and confirmed elsewhere, or the receipt's only candidate. */
    HIGH,
}

/** The lines a value was read from, for highlighting on the photo, and the rules that chose it. */
data class Evidence(val lines: List<OcrLine>, val reason: Reason)
