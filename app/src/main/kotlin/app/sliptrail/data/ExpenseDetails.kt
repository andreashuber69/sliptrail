package app.sliptrail.data

import androidx.room3.Embedded
import androidx.room3.Junction
import androidx.room3.Relation
import app.sliptrail.core.report.PhotoPage
import app.sliptrail.core.report.ReportExpense

/** An expense with what other tables hold for it: its category, its tags, the photos of its pages, its paybacks and its report. */
data class ExpenseDetails(
    @Embedded val expense: Expense,
    @Relation(parentColumns = ["categoryId"], entityColumns = ["id"])
    val category: Category?,
    @Relation(
        parentColumns = ["id"],
        entityColumns = ["id"],
        associateBy = Junction(ExpenseTag::class, parentColumns = ["expenseId"], entityColumns = ["tagId"]),
    )
    val tags: List<Tag>,
    @Relation(parentColumns = ["id"], entityColumns = ["expenseId"])
    val photos: List<ExpensePhoto>,
    @Relation(
        parentColumns = ["id"],
        entityColumns = ["id"],
        associateBy = Junction(PaybackExpense::class, parentColumns = ["expenseId"], entityColumns = ["paybackId"]),
    )
    val paybacks: List<Payback>,
    @Relation(parentColumns = ["reportId"], entityColumns = ["id"])
    val report: SubmittedReport?,
) {
    /** Who has to be paid back for it. */
    val paid get() = PaidExpense(expense, paybacks, report)

    /** The tags by name and the photos in page order, as relations come in no particular order. */
    internal fun inOrder() = copy(tags = tags.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }), photos = photos.sortedBy { it.position })
}

/** The expense as the report and the search read it: every page of the receipt, with its merchant, category and tags. */
fun ExpenseDetails.toReportExpense() = with(expense) {
    ReportExpense(
        id, date, time, amountMinor, currency, rate, rateManual, comment, photos.map { PhotoPage(it.path, it.ocrText, it.removed) }, share, merchant, category?.name,
        tags.map { it.name },
    )
}
