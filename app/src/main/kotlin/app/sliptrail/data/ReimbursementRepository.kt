package app.sliptrail.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * The submitted reports and the paybacks of the accounts that track reimbursements. A change that does not fit throws an
 * [IllegalStateException] and changes nothing: the screens offer only what fits. [filesDir] is what the paths of
 * [ExpensePhoto] are relative to.
 */
class ReimbursementRepository(private val dao: ReimbursementDao, private val filesDir: File) {
    fun reports(accountId: Long) = dao.observeReports(accountId)

    fun paybacks(accountId: Long) = dao.observePaybacks(accountId)

    /** What people paid in all accounts that track reimbursements, for what is owed in each. */
    val paid = dao.observePaid()

    suspend fun submit(accountId: Long, expenses: Collection<Long>, date: LocalDate, totalMinor: Long): Long =
        dao.submit(accountId, expenses, date, totalMinor)

    suspend fun reject(reportId: Long) = dao.reject(reportId)

    suspend fun pay(reportId: Long, date: LocalDate, to: Long = USER_ID) = dao.pay(reportId, date, to)

    suspend fun reopen(reportId: Long) = dao.reopen(reportId)

    suspend fun payBack(accountId: Long, expenses: Collection<Long>, date: LocalDate, from: Long?, to: Long): Long =
        dao.payBack(accountId, expenses, date, from, to)

    suspend fun canDeletePayback(id: Long) = dao.canDeletePayback(id)

    suspend fun deletePayback(id: Long) = dao.deletePayback(id)

    suspend fun setNotReimbursed(expenseId: Long, notReimbursed: Boolean) = dao.setNotReimbursed(expenseId, notReimbursed)

    /**
     * Hides those of [expenses] that are paid back and deletes their photo files, once that has succeeded. Not cancellable:
     * a caller that leaves meanwhile would otherwise leave the files behind.
     */
    suspend fun hide(expenses: Collection<Long>) = withContext(Dispatchers.IO + NonCancellable) {
        dao.hide(expenses).forEach { deletePhoto(filesDir, it) }
    }
}
