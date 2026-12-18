package app.sliptrail.data

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/**
 * A label from one list for the whole app; an expense has any number of them. Names are unique, ignoring case. Totals
 * by tag stay inside one account, since each account has its own currency.
 */
@Entity(indices = [Index("name", unique = true)])
data class Tag(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

/** Expense [expenseId] has tag [tagId]. The row goes with either of them. */
@Entity(
    primaryKeys = ["expenseId", "tagId"],
    foreignKeys = [
        ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Tag::class, parentColumns = ["id"], childColumns = ["tagId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("tagId")],
)
data class ExpenseTag(val expenseId: Long, val tagId: Long)
