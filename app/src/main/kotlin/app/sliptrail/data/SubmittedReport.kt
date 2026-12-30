package app.sliptrail.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import java.time.LocalDate

/**
 * A report that was handed in to whoever pays its expenses back. The expenses name it ([Expense.reportId]); the PDF or CSV
 * itself is not kept. It goes with its account.
 */
@Entity(
    foreignKeys = [ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["accountId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("accountId")],
)
data class SubmittedReport(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    /** The day it was submitted. */
    val date: LocalDate,
    /** The total as submitted, in the minor units of the account's currency; later changes to the expenses leave it. */
    val totalMinor: Long,
    val state: ReportState = ReportState.OPEN,
    /**
     * True once an expense of this report, which was rejected or refused it, has gone into a later one or is free to: the
     * report cannot be set back to open any more.
     */
    val resubmitted: Boolean = false,
)

/** [PAID] means that the account paid; a [REJECTED] report leaves its expenses to the next one. */
enum class ReportState { OPEN, PAID, REJECTED }
