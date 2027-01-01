package app.sliptrail.core.report

import java.time.LocalDate
import java.util.Locale

/**
 * The words of a report in one language, apart from what the expenses themselves say: the headings, the notes and the captions
 * of the PDF, and the headings of the CSV. A report need not speak the language of the app, so [layoutReport] and [writeCsv]
 * take the words from here. The numbers and dates come from the report's [Locale], made by [reportLocale].
 */
interface ReportTexts {
    val title: String
    val date: String
    val note: String
    val amount: String
    val share: String
    val rate: String

    /** The heading of the column of what each expense is worth in the account's [currency]. */
    fun inCurrency(currency: String): String

    fun account(name: String, currency: String): String

    /** The line that says a report holds what is owed to [name], or to the one who reports when that is null. */
    fun owedTo(name: String?): String

    /** The line that names the [period], as [ReportPeriod.label] writes it. */
    fun period(period: String): String

    fun tag(name: String): String

    fun created(date: LocalDate): String
    val noExpenses: String
    val ratePending: String

    /** The note that [count] expenses are left out of the total because their exchange rate is not known yet. */
    fun pendingNote(count: Int): String
    val shareNote: String
    val typedRateNote: String
    val ecbRateNote: String

    /** The label of the total of [count] expenses. */
    fun total(count: Int): String
    val byCategory: String
    val noCategory: String

    /** How the caption of a photo names page [page] of the [pages] of expense number [number]. */
    fun receiptPage(number: Int, page: Int, pages: Int): String

    /** What the caption of a photo says of the [share] of the receipt that counts. */
    fun shareCaption(share: String): String
    val photoUnavailable: String

    /** The footer's page number: [page] of [pages], both counted from 1. */
    fun pageOf(page: Int, pages: Int): String

    /** The headings of the CSV's columns, without the one of the photos. */
    val csvHeadings: List<String>

    /** The heading of the CSV's extra column that names the photos. */
    val csvPhotos: String
}

/** The report in English, as it always was. */
object EnglishReportTexts : ReportTexts {
    override val title = "Expense report"
    override val date = "Date"
    override val note = "Note"
    override val amount = "Amount"
    override val share = "Share"
    override val rate = "Rate"

    override fun inCurrency(currency: String) = "In $currency"

    override fun account(name: String, currency: String) = "Account: $name ($currency)"

    override fun owedTo(name: String?) = "Owed to ${name ?: "me"}"

    override fun period(period: String) = "Period: $period"

    override fun tag(name: String) = "Tag: $name"

    override fun created(date: LocalDate) = "Created: $date"
    override val noExpenses = "No expenses in this period."
    override val ratePending = "rate pending"

    override fun pendingNote(count: Int) = "${expenses(count)} without an exchange rate yet ${if (count == 1) "is" else "are"} not in the total."
    override val shareNote = "Amount is the whole receipt; only its share counts in the total."
    override val typedRateNote = "* Rate entered by hand."
    override val ecbRateNote = "Other rates: ECB reference rate of the receipt date, or of the last day before it that has one."

    override fun total(count: Int) = "Total (${expenses(count)})"
    override val byCategory = "By category"
    override val noCategory = "No category"

    override fun receiptPage(number: Int, page: Int, pages: Int) = "#$number, page $page of $pages"

    override fun shareCaption(share: String) = "share $share"
    override val photoUnavailable = "Photo unavailable"

    override fun pageOf(page: Int, pages: Int) = "Page $page of $pages"

    override val csvHeadings = listOf(
        "Date", "Time", "Merchant", "Category", "Tags", "Comment", "Receipt amount", "Receipt currency", "Share", "Rate", "Account amount",
        "Account currency",
    )
    override val csvPhotos = "Photos"

    // English: one for exactly 1, else other.
    private fun expenses(count: Int) = if (count == 1) "1 expense" else "$count expenses"
}

/**
 * The words of a report in the language of [tag], a language tag such as "de" or "de-CH"; English for any other. A region does not
 * change the words: Swiss German reads as German, and the only difference of its app texts, ss for ß, is none in the report.
 */
fun reportTexts(tag: String): ReportTexts = if (Locale.forLanguageTag(tag).language == "de") GermanReportTexts else EnglishReportTexts

/**
 * The locale of a report in the language of [tag], for a user whose app runs in [app]: the language's own, with the region of the
 * tag, or else of the app, so that a German report for someone in Switzerland writes its numbers and months as de-CH does, and "de-CH"
 * does so for everyone.
 */
fun reportLocale(tag: String, app: Locale): Locale {
    val language = Locale.forLanguageTag(tag)
    return Locale.Builder().setLanguage(language.language).setRegion(language.country.ifEmpty { app.country }).build()
}
