package app.sliptrail.core.report

import app.sliptrail.core.Share
import app.sliptrail.core.convertMinor
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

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
 * A page of a receipt: its photo, whose [path] is relative to the app's files directory, and what was read from it, as
 * `OcrLine.format` writes it, or null if nothing was. [removed] is true once the photo was deleted on purpose: what was
 * read from it stays, and it is not a photo that is missing.
 */
class PhotoPage(val path: String, val ocrText: String? = null, val removed: Boolean = false)

/**
 * An expense as the report needs it. [rate] is the account's currency per unit of [currency], and null while it is
 * pending or when [currency] is the account's; [pages] are the pages of the receipt in order, none for an expense that
 * was typed in. [amountMinor] is the whole receipt; only its [share] counts in the report. [merchant] and [category] (a name) are empty or null when
 * unset; [tags] are names.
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
    val pages: List<PhotoPage> = emptyList(),
    val share: Share = Share.ALL,
    val merchant: String = "",
    val category: String? = null,
    val tags: List<String> = emptyList(),
) {
    /** The pages whose photo a report shows: all but those whose photo was removed on purpose. */
    val pagesWithPhoto: List<PhotoPage> get() = pages.filterNot { it.removed }
}

/**
 * The expense's share in minor units of the account's [currency], as the report counts it, or null while the rate is
 * pending.
 */
fun ReportExpense.convertedMinor(currency: String): Long? = when {
    this.currency == currency -> share.of(amountMinor)
    rate != null -> convertMinor(amountMinor, this.currency, currency, rate, share)
    else -> null
}

/**
 * A line of the report: [number] counts from 1 in date order. [convertedMinor] is the expense's share in the account's
 * currency, and null while the rate is pending.
 */
class ReportRow(val number: Int, val expense: ReportExpense, val convertedMinor: Long?)

/** What the expenses of one [category] add up to; [category] is null for those that have none. */
class CategoryTotal(val category: String?, val totalMinor: Long)

/** Whom a report of what is owed is owed to: the person [name], or the one who reports when that is null. */
data class Creditor(val name: String?)

/**
 * The expenses of one account in [period], oldest first; with a [tag], only those that have it. The total adds up the
 * shares of what has a rate; an expense whose rate is pending is listed, and left out of the total. [owedTo] is set for a
 * report of what is owed.
 */
class ExpenseReport(
    val accountName: String,
    val currency: String,
    val period: ReportPeriod,
    val rows: List<ReportRow>,
    val tag: String? = null,
    val owedTo: Creditor? = null,
) {
    val totalMinor: Long = rows.sumOf { it.convertedMinor ?: 0L }
    val pendingCount: Int = rows.count { it.convertedMinor == null }

    /**
     * The total of each category by name, and last the expenses without one; empty unless some expense has a category.
     * An expense has one category, so these add up to [totalMinor] (tags overlap, so there is no such list for them).
     */
    val byCategory: List<CategoryTotal> = if (rows.none { it.expense.category != null }) {
        emptyList()
    } else {
        val groups = rows.groupBy { it.expense.category }
        groups.keys.filterNotNull().sortedWith(String.CASE_INSENSITIVE_ORDER).plus(null).filter { it in groups }
            .map { name -> CategoryTotal(name, groups.getValue(name).sumOf { it.convertedMinor ?: 0L }) }
    }
}

/**
 * The report of the account's [expenses] that fall in [period], converted to the account's [currency]; with a [tag],
 * only the expenses that have it.
 */
fun buildReport(
    accountName: String,
    currency: String,
    period: ReportPeriod,
    expenses: List<ReportExpense>,
    tag: String? = null,
    owedTo: Creditor? = null,
): ExpenseReport {
    val inPeriod = expenses
        .filter { it.date in period && (tag == null || it.tags.any { name -> name.equals(tag, ignoreCase = true) }) }
        .sortedWith(compareBy({ it.date }, { it.time }, { it.id }))
    val rows = inPeriod.mapIndexed { index, expense -> ReportRow(index + 1, expense, expense.convertedMinor(currency)) }
    return ExpenseReport(accountName, currency, period, rows, tag, owedTo)
}
