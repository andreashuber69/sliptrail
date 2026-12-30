package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import app.sliptrail.core.payback.Transfer
import app.sliptrail.core.payback.takes
import app.sliptrail.core.report.convertedMinor
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow

/** Why expenses cannot be submitted as one report; the first of these that applies. */
enum class SubmitProblem { NOTHING_OWED, SUBMITTED_ALREADY, NOT_REIMBURSED, HIDDEN, PAID_ALREADY, RATE_PENDING }

/** Why a report with these [expenses] of an account with this [currency] cannot be submitted, or null when it can be. */
fun submitProblem(expenses: List<PaidExpense>, currency: String): SubmitProblem? = when {
    expenses.none { it.debt?.byAccount == true } -> SubmitProblem.NOTHING_OWED
    expenses.any { it.isSubmitted } -> SubmitProblem.SUBMITTED_ALREADY
    expenses.any { it.expense.notReimbursed } -> SubmitProblem.NOT_REIMBURSED
    expenses.any { it.expense.hidden } -> SubmitProblem.HIDDEN
    expenses.any { it.isPaidByAccount } -> SubmitProblem.PAID_ALREADY
    expenses.any { it.expense.isRatePending(currency) } -> SubmitProblem.RATE_PENDING
    else -> null
}

/** Each change is one transaction and is checked again there: one that no longer fits throws and changes nothing. */
@Dao
abstract class ReimbursementDao {
    /** The account's submitted reports, the latest first. */
    @Query("SELECT * FROM SubmittedReport WHERE accountId = :accountId ORDER BY date DESC, id DESC")
    abstract fun observeReports(accountId: Long): Flow<List<SubmittedReport>>

    /** The account's paybacks, the latest first; those of a report that was marked as paid name it. */
    @Query("SELECT * FROM Payback WHERE accountId = :accountId ORDER BY date DESC, id DESC")
    abstract fun observePaybacks(accountId: Long): Flow<List<Payback>>

    /** The expenses that a person paid, in every account that tracks reimbursements, without the hidden ones. */
    @Transaction
    @Query(
        "SELECT Expense.* FROM Expense JOIN Account ON Account.id = accountId " +
            "WHERE paidById IS NOT NULL AND NOT hidden AND tracking <> 'OFF' ORDER BY date DESC, time DESC, Expense.id DESC",
    )
    abstract fun observePaid(): Flow<List<PaidExpense>>

    @Transaction
    @Query("SELECT * FROM Expense WHERE id IN (:ids)")
    abstract suspend fun expenses(ids: Collection<Long>): List<PaidExpense>

    @Transaction
    @Query("SELECT * FROM Expense WHERE reportId = :reportId")
    abstract suspend fun expensesOfReport(reportId: Long): List<PaidExpense>

    @Query("SELECT * FROM SubmittedReport WHERE id = :id")
    abstract suspend fun report(id: Long): SubmittedReport?

    /** Keeps the expenses [ids] of the account as submitted in one report, whose total was [totalMinor]; returns its id. */
    @Transaction
    open suspend fun submit(accountId: Long, ids: Collection<Long>, date: LocalDate, totalMinor: Long): Long {
        val expenses = expensesOf(accountId, ids)
        val problem = submitProblem(expenses, currency(accountId))
        check(problem == null) { "$problem" }
        for (rejected in expenses.mapNotNull { it.report?.id }.distinct()) setResubmitted(rejected)
        val report = insert(SubmittedReport(accountId = accountId, date = date, totalMinor = totalMinor))
        setReport(ids, report)
        return report
    }

    /** Marks the open report as rejected, which leaves its expenses to the next one. */
    @Transaction
    open suspend fun reject(reportId: Long) {
        openReport(reportId)
        setState(reportId, ReportState.REJECTED)
    }

    /**
     * Marks the open report as paid on [date]: the account gave the person [toId] the money for every expense of the
     * report that it still owed. For one that somebody else is out of pocket for, that person then owes it. Refused while
     * the rate of one of them is pending, as after a change of its date.
     */
    @Transaction
    open suspend fun pay(reportId: Long, date: LocalDate, toId: Long) {
        val report = openReport(reportId)
        val owed = expensesOfReport(reportId).filter { it.debt?.byAccount == true }
        insertPayback(Payback(accountId = report.accountId, date = date, fromId = null, toId = toId, totalMinor = 0, reportId = reportId), owed)
        setState(reportId, ReportState.PAID)
    }

    /**
     * Sets a report that was marked as paid or rejected by mistake back to open. What the account paid with it is taken
     * back, and an expense that was hidden for it shows again, though without its photos.
     */
    @Transaction
    open suspend fun reopen(reportId: Long) {
        val report = checkNotNull(report(reportId)) { "No report $reportId" }
        check(report.state != ReportState.OPEN) { "The report is open" }
        check(!report.resubmitted) { "An expense of the report has gone into a later one, or is free to" }
        paybackOfReport(reportId)?.let { removePayback(it) }
        setState(reportId, ReportState.OPEN)
    }

    /**
     * Records that the person [fromId], or the account when that is null, gave the person [toId] the money for the
     * expenses [ids] of the account; returns the payback's id. Refused while the rate of one of them is pending.
     */
    @Transaction
    open suspend fun payBack(accountId: Long, ids: Collection<Long>, date: LocalDate, fromId: Long?, toId: Long): Long {
        val expenses = expensesOf(accountId, ids)
        check(expenses.isNotEmpty() && expenses.all { it.debt?.takes(Transfer(fromId, toId)) == true }) { "The payback does not fit an expense" }
        return insertPayback(Payback(accountId = accountId, date = date, fromId = fromId, toId = toId, totalMinor = 0), expenses)
    }

    /**
     * Whether the payback can be deleted: it is not a report's, which is set back to open instead, and none of its
     * expenses has a later one.
     */
    @Query(
        "SELECT COUNT(*) > 0 FROM Payback WHERE id = :id AND reportId IS NULL AND NOT EXISTS (SELECT 1 FROM PaybackExpense AS mine " +
            "JOIN PaybackExpense AS later ON later.expenseId = mine.expenseId AND later.paybackId > mine.paybackId WHERE mine.paybackId = :id)",
    )
    abstract suspend fun canDeletePayback(id: Long): Boolean

    /** Deletes a payback that was recorded by mistake; its expenses are owed again, and hidden ones show again. */
    @Transaction
    open suspend fun deletePayback(id: Long) {
        check(canDeletePayback(id)) { "The payback cannot be deleted" }
        removePayback(id)
    }

    /**
     * Marks the expense as refused by the account, which has not paid it, or takes that back. It then leaves a report that
     * is paid, so that the next one can have it, and that report stays paid.
     */
    @Transaction
    open suspend fun setNotReimbursed(id: Long, notReimbursed: Boolean) {
        val before = expenses(listOf(id)).singleOrNull()
        check(!notReimbursed || before?.debt?.byAccount == true) { "The account does not owe the expense" }
        if (!notReimbursed && before?.expense?.notReimbursed == true && before.report?.state == ReportState.PAID) {
            setResubmitted(before.report.id)
            leaveReport(id)
        }
        updateNotReimbursed(id, notReimbursed)
    }

    /**
     * Hides those of the expenses [ids] that are paid back, and marks their photos as removed. Returns the photo files,
     * relative to the app's files directory, for the caller to delete.
     */
    @Transaction
    open suspend fun hide(ids: Collection<Long>): List<String> {
        val paidBack = expenses(ids).filter { it.isPaidBack }.map { it.expense.id }
        val photos = photoPaths(paidBack)
        setHidden(paidBack, true)
        removePhotos(paidBack)
        return photos
    }

    private suspend fun expensesOf(accountId: Long, ids: Collection<Long>): List<PaidExpense> = expenses(ids).also { found ->
        check(found.size == ids.toSet().size && found.all { it.expense.accountId == accountId }) { "An expense is gone or in another account" }
    }

    private suspend fun openReport(id: Long): SubmittedReport {
        val report = checkNotNull(report(id)) { "No report $id" }
        check(report.state == ReportState.OPEN) { "The report is ${report.state}" }
        return report
    }

    /** Adds [payback] for [expenses] with their total, which stays as it is and so needs every rate. */
    private suspend fun insertPayback(payback: Payback, expenses: List<PaidExpense>): Long {
        val currency = currency(payback.accountId)
        val total = expenses.sumOf { checkNotNull(it.expense.amounts().convertedMinor(currency)) { "A rate is pending" } }
        val id = insert(payback.copy(totalMinor = total))
        insert(expenses.map { PaybackExpense(id, it.expense.id) })
        return id
    }

    private suspend fun removePayback(id: Long) {
        setHidden(expensesOfPayback(id), false)
        delete(id)
    }

    @Query("SELECT currency FROM Account WHERE id = :id")
    protected abstract suspend fun currency(id: Long): String

    @Insert
    protected abstract suspend fun insert(report: SubmittedReport): Long

    @Insert
    protected abstract suspend fun insert(payback: Payback): Long

    @Insert
    protected abstract suspend fun insert(expenses: List<PaybackExpense>)

    @Query("UPDATE Expense SET reportId = :reportId WHERE id IN (:ids)")
    protected abstract suspend fun setReport(ids: Collection<Long>, reportId: Long)

    @Query("UPDATE SubmittedReport SET state = :state WHERE id = :id")
    protected abstract suspend fun setState(id: Long, state: ReportState)

    @Query("UPDATE SubmittedReport SET resubmitted = 1 WHERE id = :id")
    protected abstract suspend fun setResubmitted(id: Long)

    @Query("SELECT id FROM Payback WHERE reportId = :reportId")
    protected abstract suspend fun paybackOfReport(reportId: Long): Long?

    @Query("SELECT expenseId FROM PaybackExpense WHERE paybackId = :paybackId")
    protected abstract suspend fun expensesOfPayback(paybackId: Long): List<Long>

    @Query("DELETE FROM Payback WHERE id = :id")
    protected abstract suspend fun delete(id: Long)

    @Query("UPDATE Expense SET reportId = NULL WHERE id = :id")
    protected abstract suspend fun leaveReport(id: Long)

    @Query("UPDATE Expense SET notReimbursed = :notReimbursed WHERE id = :id")
    protected abstract suspend fun updateNotReimbursed(id: Long, notReimbursed: Boolean)

    @Query("UPDATE Expense SET hidden = :hidden WHERE id IN (:ids)")
    protected abstract suspend fun setHidden(ids: Collection<Long>, hidden: Boolean)

    @Query("SELECT path FROM ExpensePhoto WHERE expenseId IN (:ids) AND NOT removed")
    protected abstract suspend fun photoPaths(ids: Collection<Long>): List<String>

    @Query("UPDATE ExpensePhoto SET removed = 1 WHERE expenseId IN (:ids)")
    protected abstract suspend fun removePhotos(ids: Collection<Long>)
}
