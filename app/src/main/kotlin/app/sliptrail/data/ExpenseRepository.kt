package app.sliptrail.data

import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** [filesDir] is what [Expense.photoPath] is relative to. */
class ExpenseRepository(private val dao: ExpenseDao, private val filesDir: File) {
    fun observeByAccount(accountId: Long) = dao.observeByAccount(accountId)

    fun observe(id: Long) = dao.observe(id)

    suspend fun get(id: Long) = dao.get(id)

    suspend fun pendingRate() = dao.pendingRate()

    fun observePendingRate() = dao.observePendingRate()

    suspend fun add(expense: Expense): Long {
        require(!expense.rateManual || expense.rate != null) { "A typed rate needs a value" }
        return dao.insert(expense.copy(currency = requireCurrency(expense.currency)))
    }

    /**
     * Adds the expense with a copy of [photo] under a new UUID name, so that no name shows what the photo
     * is, and the copy stays out of the way of a failed insert: it is deleted again, and [photo] is left alone.
     * Copy and insert run off the calling thread and are not cancellable: a caller that leaves meanwhile
     * would otherwise delete the photo of an expense that is saved after all.
     */
    suspend fun addWithPhoto(expense: Expense, photo: File): Long = withContext(Dispatchers.IO + NonCancellable) {
        val path = copyPhoto(photo)
        try {
            add(expense.copy(photoPath = path))
        } catch (e: Throwable) {
            filesDir.resolve(path).delete()
            throw e
        }
    }

    /** Copies [photo] under a new UUID name and returns the name, relative to [filesDir]. */
    private fun copyPhoto(photo: File): String {
        val path = "photos/${UUID.randomUUID()}.jpg"
        filesDir.resolve("photos").mkdirs()
        photo.copyTo(filesDir.resolve(path))
        return path
    }

    suspend fun update(edit: ExpenseEdit) = dao.update(edit.copy(currency = requireCurrency(edit.currency)))

    /** [update] with the rate field of the form: a typed rate, or null to have the rate looked up. */
    suspend fun updateWithRate(edit: ExpenseEdit, typedRate: BigDecimal?) {
        require(typedRate == null || typedRate.signum() > 0) { "A typed rate must be positive" }
        dao.updateWithRate(edit.copy(currency = requireCurrency(edit.currency)), typedRate)
    }

    /** Moves the expense to the account [accountId]. The photo stays with it. */
    suspend fun move(id: Long, accountId: Long) = dao.move(id, accountId)

    /**
     * Adds a copy of the expense to the account [accountId] and returns its id, or null when the expense is gone. The
     * copy gets a file of its own for the photo, because deleting an expense deletes its photo and a backup stores
     * every expense's photo as it is; if the copy cannot be made, nothing is added and an [IOException] says why.
     */
    suspend fun copy(id: Long, accountId: Long): Long? = withContext(Dispatchers.IO + NonCancellable) {
        val source = dao.get(id) ?: return@withContext null
        val path = source.photoPath?.let { relative ->
            val photo = filesDir.resolve(relative).normalize()
            if (!photo.startsWith(filesDir.normalize())) throw IOException("The photo is not in the app's files")
            copyPhoto(photo)
        }
        val copied = runCatching { dao.copy(id, accountId, path) }
        if (copied.getOrNull() == null) path?.let { filesDir.resolve(it).delete() }
        copied.getOrThrow()
    }

    /** Deletes the photo file once the expense is gone, so that a failed delete never leaves a photoless expense. */
    suspend fun delete(id: Long) {
        val photo = dao.get(id)?.photoPath?.let { filesDir.resolve(it).normalize() }
        dao.delete(id)
        if (photo != null && photo.startsWith(filesDir.normalize())) photo.delete()
    }

    /** Returns false when the expense, or its account's currency, changed, or it got a typed rate, since the lookup. */
    suspend fun setFetchedRate(id: Long, date: LocalDate, currency: String, quote: String, rate: BigDecimal): Boolean =
        dao.setFetchedRate(id, date, currency, quote, rate) > 0

    suspend fun setManualRate(id: Long, rate: BigDecimal) = dao.setManualRate(id, rate)

    suspend fun clearRate(id: Long) = dao.clearRate(id)
}
