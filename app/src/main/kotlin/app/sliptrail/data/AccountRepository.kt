package app.sliptrail.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** [filesDir] is what the paths of [ExpensePhoto] are relative to. */
class AccountRepository(private val dao: AccountDao, private val filesDir: File) {
    val accounts = dao.observeAll()

    suspend fun get(id: Long) = dao.get(id)

    /** Returns the new account's id, or null when another account already has the name. */
    suspend fun create(name: String, currency: String): Long? =
        dao.insert(Account(name = requireName(name), currency = requireCurrency(currency))).takeIf { it > 0 }

    /**
     * Returns false, and renames nothing, when another account already has the name. The currency stays: the
     * converted amounts of the account's expenses depend on it.
     */
    suspend fun rename(id: Long, name: String): Boolean = dao.rename(id, requireName(name)) > 0

    /** Says whether the account keeps track of who has to be paid back. What it kept so far stays, also while it is off. */
    suspend fun setTracking(id: Long, tracking: Tracking) = dao.setTracking(id, tracking)

    suspend fun expenseCount(id: Long) = dao.expenseCount(id)

    /**
     * Deletes the account with its expenses, and their photo files once that has succeeded, so that a failed
     * delete never leaves expenses without photos. Not cancellable: a caller that leaves meanwhile would
     * otherwise leave the files behind.
     */
    suspend fun delete(id: Long) = withContext(Dispatchers.IO + NonCancellable) {
        dao.deleteWithExpenses(id).forEach { deletePhoto(filesDir, it) }
    }
}
