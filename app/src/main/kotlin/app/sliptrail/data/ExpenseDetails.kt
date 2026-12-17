package app.sliptrail.data

import androidx.room3.Embedded
import androidx.room3.Junction
import androidx.room3.Relation

/** An expense with what other tables hold for it: its category, its tags and the photos of its pages. */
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
) {
    /** The tags by name and the photos in page order, as relations come in no particular order. */
    internal fun inOrder() = copy(tags = tags.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }), photos = photos.sortedBy { it.position })
}
