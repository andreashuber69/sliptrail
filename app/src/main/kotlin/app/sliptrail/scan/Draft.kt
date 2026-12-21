package app.sliptrail.scan

import app.sliptrail.core.parser.Confidence
import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.toMinorUnits
import java.time.LocalDate
import java.time.LocalTime

/** The parts of the expense form that a scan fills in. */
enum class Part { DATE, TIME, AMOUNT, CURRENCY, MERCHANT }

/**
 * What a scan makes of the expense form: starting values, and for each part that the user should check, why.
 * A null [date], [amountMinor] or [merchant] means the receipt showed none. [currency] is the account's when none was
 * found. [otherDates] are the other dates that the receipt showed, best first, for the user to pick instead.
 */
class Draft(
    val date: LocalDate?,
    val time: LocalTime?,
    val amountMinor: Long?,
    val currency: String,
    val merchant: String?,
    val checks: Map<Part, String>,
    val otherDates: List<LocalDate> = emptyList(),
)

/**
 * The draft for [parsed], or an empty one when the receipt could not be read. [storedMerchant] is how an earlier expense
 * spells the merchant that was read, if one does; the draft takes it, and says so when it spells the name otherwise or
 * the reading was not sure of it.
 */
fun draftOf(parsed: ParsedReceipt?, accountCurrency: String, storedMerchant: String? = null): Draft {
    val checks = linkedMapOf<Part, String>()

    fun <T> value(part: Part, field: Field<T>?, missing: String?): T? {
        when {
            field == null -> if (missing != null) checks[part] = missing
            field.confidence == Confidence.LOW -> checks[part] = "Not sure: ${field.evidence.reason}."
        }
        return field?.value
    }

    val date = value(Part.DATE, parsed?.date, "No date found. Today's date is filled in.")
    val time = value(Part.TIME, parsed?.time, null)
    val currency = value(Part.CURRENCY, parsed?.currency, "No currency found. The account's currency is filled in.")
        ?: accountCurrency
    val total = value(Part.AMOUNT, parsed?.total, "No total found.")
    val amountMinor = total?.let { toMinorUnits(it, currency) }
    if (total != null && amountMinor == null) {
        checks[Part.AMOUNT] = "Read ${total.toPlainString()}, which does not fit $currency."
    }
    val read = value(Part.MERCHANT, parsed?.merchant, null)
    val stored = storedMerchant?.takeIf { read != null }
    if (stored != null && (stored != read || Part.MERCHANT in checks)) {
        checks[Part.MERCHANT] = if (stored == read) "Same name as an earlier expense." else "Same name as an earlier expense, read as \"$read\"."
    }
    return Draft(date, time, amountMinor, currency, stored ?: read, checks, parsed?.date?.alternatives.orEmpty())
}
