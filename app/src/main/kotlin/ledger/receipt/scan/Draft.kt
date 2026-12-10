package ledger.receipt.scan

import java.time.LocalDate
import java.time.LocalTime
import ledger.receipt.core.parser.Confidence
import ledger.receipt.core.parser.Field
import ledger.receipt.core.parser.ParsedReceipt
import ledger.receipt.core.toMinorUnits

/** The parts of the expense form that a scan fills in. */
enum class Part { DATE, TIME, AMOUNT, CURRENCY }

/**
 * What a scan makes of the expense form: starting values, and for each part that the user should check, why.
 * A null [date] or [amountMinor] means the receipt showed none. [currency] is the account's when none was found.
 * [otherDates] are the other dates that the receipt showed, best first, for the user to pick instead.
 */
class Draft(
    val date: LocalDate?,
    val time: LocalTime?,
    val amountMinor: Long?,
    val currency: String,
    val checks: Map<Part, String>,
    val otherDates: List<LocalDate> = emptyList(),
)

/** The draft for [parsed], or an empty one when the receipt could not be read. */
fun draftOf(parsed: ParsedReceipt?, accountCurrency: String): Draft {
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
    return Draft(date, time, amountMinor, currency, checks, parsed?.date?.alternatives.orEmpty())
}
