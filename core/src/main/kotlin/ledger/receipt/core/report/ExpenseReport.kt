package ledger.receipt.core.report

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import ledger.receipt.core.Share
import ledger.receipt.core.convertMinor

/** The days that a report covers, both ends included. */
sealed interface ReportPeriod {
    val from: LocalDate
    val to: LocalDate

    /** For a file name: "2026-11", "2026" or "2026-11-03_2026-11-20". */
    val fileName: String

    fun label(locale: Locale): String

    data class Month(val month: YearMonth) : ReportPeriod {
        override val from: LocalDate get() = month.atDay(1)
        override val to: LocalDate get() = month.atEndOfMonth()
        override val fileName get() = month.toString()

        override fun label(locale: Locale): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(month)
    }

    data class Year(val year: Int) : ReportPeriod {
        override val from: LocalDate get() = LocalDate.of(year, 1, 1)
        override val to: LocalDate get() = LocalDate.of(year, 12, 31)
        override val fileName get() = year.toString()

        override fun label(locale: Locale) = year.toString()
    }

    data class Custom(override val from: LocalDate, override val to: LocalDate) : ReportPeriod {
        init {
            require(!to.isBefore(from)) { "The period ends before it starts" }
        }

        override val fileName get() = "${from}_$to"

        override fun label(locale: Locale) = "$from – $to"
    }
}

operator fun ReportPeriod.contains(date: LocalDate) = date >= from && date <= to

/**
 * An expense as the report needs it. [rate] is the account's currency per unit of [currency], and null while it is
 * pending or when [currency] is the account's; [photoPath] is relative to the app's files directory. [ocrText] is what
 * was read from the photo, as `OcrLine.format` writes it, and null for an expense that was typed in. [amountMinor] is
 * the whole receipt; only its [share] counts in the report.
 */
class ReportExpense(
    val id: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val amountMinor: Long,
    val currency: String,
    val rate: BigDecimal?,
    val rateTyped: Boolean,
    val comment: String,
    val photoPath: String?,
    val ocrText: String? = null,
    val share: Share = Share.ALL,
)

/**
 * A line of the report: [number] counts from 1 in date order. [convertedMinor] is the expense's share in the account's
 * currency, and null while the rate is pending.
 */
class ReportRow(val number: Int, val expense: ReportExpense, val convertedMinor: Long?)

/**
 * The expenses of one account in [period], oldest first. The total adds up the shares of what has a rate; an expense
 * whose rate is pending is listed, and left out of the total.
 */
class ExpenseReport(val accountName: String, val currency: String, val period: ReportPeriod, val rows: List<ReportRow>) {
    val totalMinor: Long = rows.sumOf { it.convertedMinor ?: 0L }
    val pendingCount: Int = rows.count { it.convertedMinor == null }
}

/** The report of the account's [expenses] that fall in [period], converted to the account's [currency]. */
fun buildReport(accountName: String, currency: String, period: ReportPeriod, expenses: List<ReportExpense>): ExpenseReport {
    val inPeriod = expenses.filter { it.date in period }.sortedWith(compareBy({ it.date }, { it.time }, { it.id }))
    val rows = inPeriod.mapIndexed { index, expense ->
        val converted = when {
            expense.currency == currency -> expense.share.of(expense.amountMinor)
            expense.rate != null -> convertMinor(expense.amountMinor, expense.currency, currency, expense.rate, expense.share)
            else -> null
        }
        ReportRow(index + 1, expense, converted)
    }
    return ExpenseReport(accountName, currency, period, rows)
}
