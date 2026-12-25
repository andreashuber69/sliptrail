package app.sliptrail.scan

import app.sliptrail.R
import app.sliptrail.core.parser.Confidence
import app.sliptrail.core.parser.Field
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.toMinorUnits
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText
import java.time.LocalDate
import java.time.LocalTime

/** The parts of the expense form that a scan fills in. */
enum class Part { DATE, TIME, AMOUNT, CURRENCY, MERCHANT }

/**
 * What a scan makes of the expense form: starting values, and for each part that the user should check, why.
 * A part has a note instead when the scan settled it and the user need not look at it, as with a merchant that an
 * earlier expense spells. A null [date], [amountMinor] or [merchant] means the receipt showed none. [currency] is the
 * account's when none was found. [otherDates] are the other dates that the receipt showed, best first, for the user to
 * pick instead.
 */
class Draft(
    val date: LocalDate?,
    val time: LocalTime?,
    val amountMinor: Long?,
    val currency: String,
    val merchant: String?,
    val checks: Map<Part, UiText>,
    val notes: Map<Part, UiText>,
    val otherDates: List<LocalDate> = emptyList(),
)

/**
 * The draft for [parsed], or an empty one when the receipt could not be read. [storedMerchant] is how an earlier expense
 * spells the merchant that was read, if one does; the draft takes it, and says so when it spells the name otherwise or
 * the reading was not sure of it.
 */
fun draftOf(parsed: ParsedReceipt?, accountCurrency: String, storedMerchant: String? = null): Draft {
    val checks = linkedMapOf<Part, UiText>()
    val notes = linkedMapOf<Part, UiText>()

    fun <T> value(part: Part, field: Field<T>?, missing: Int?): T? {
        when {
            field == null -> if (missing != null) checks[part] = uiText(missing)
            field.confidence == Confidence.LOW -> checks[part] = uiText(R.string.check_not_sure, field.evidence.reason.uiText())
        }
        return field?.value
    }

    val date = value(Part.DATE, parsed?.date, R.string.check_no_date)
    val time = value(Part.TIME, parsed?.time, null)
    val currency = value(Part.CURRENCY, parsed?.currency, R.string.check_no_currency) ?: accountCurrency
    val total = value(Part.AMOUNT, parsed?.total, R.string.check_no_total)
    val amountMinor = total?.let { toMinorUnits(it, currency) }
    if (total != null && amountMinor == null) {
        checks[Part.AMOUNT] = uiText(R.string.check_does_not_fit, total.toPlainString(), currency)
    }
    val read = value(Part.MERCHANT, parsed?.merchant, null)
    val stored = storedMerchant?.takeIf { read != null }
    if (stored != null && (stored != read || Part.MERCHANT in checks)) {
        checks -= Part.MERCHANT
        notes[Part.MERCHANT] = if (stored == read) uiText(R.string.check_same_merchant) else uiText(R.string.check_same_merchant_read_as, read.orEmpty())
    }
    return Draft(date, time, amountMinor, currency, stored ?: read, checks, notes, parsed?.date?.alternatives.orEmpty())
}
