package app.sliptrail.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import java.time.LocalDate

/** Money that someone got for expenses, listed in [PaybackExpense]. It goes with its account. */
@Entity(
    foreignKeys = [
        ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["fromId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = Person::class, parentColumns = ["id"], childColumns = ["toId"], onDelete = ForeignKey.RESTRICT),
        ForeignKey(entity = SubmittedReport::class, parentColumns = ["id"], childColumns = ["reportId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("accountId"), Index("fromId"), Index("toId"), Index("reportId", unique = true)],
)
data class Payback(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val date: LocalDate,
    /** The person who gave the money; null for the account itself. */
    val fromId: Long?,
    val toId: Long,
    /** What was paid, in the minor units of the account's currency; later changes to the expenses leave it. */
    val totalMinor: Long,
    /** The report that was marked as paid with it; null for a payback of its own. */
    val reportId: Long? = null,
)

/** Payback [paybackId] covers expense [expenseId], which can have several in a row. The row goes with either of them. */
@Entity(
    primaryKeys = ["paybackId", "expenseId"],
    foreignKeys = [
        ForeignKey(entity = Payback::class, parentColumns = ["id"], childColumns = ["paybackId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("expenseId")],
)
data class PaybackExpense(val paybackId: Long, val expenseId: Long)
