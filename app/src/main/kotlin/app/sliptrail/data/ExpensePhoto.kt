package app.sliptrail.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey

/**
 * The photo of one page of an expense's receipt, with the lines read from it. A scanned receipt has one page or more
 * (hotel bills often have several), in the order of [position]; an expense typed in by hand has none. The rows go with
 * their expense.
 */
@Entity(
    primaryKeys = ["expenseId", "position"],
    foreignKeys = [ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE)],
)
data class ExpensePhoto(
    val expenseId: Long = 0,
    /** The page's place in the receipt, counted from 0. */
    val position: Int = 0,
    /** Relative to the app's files directory, so that a restored backup finds it on any device. */
    val path: String,
    /** The recognized lines with their boxes and angles, in `OcrLine.format` form; null when the page could not be read. */
    val ocrText: String? = null,
    /** True when the photo was deleted on purpose, with its expense hidden: the file at [path] is gone, but not missing. */
    @ColumnInfo(defaultValue = "0") val removed: Boolean = false,
)

/** The most pages an expense has, which keeps the memory that a PDF report needs in check. */
const val MAX_PAGES = 10
