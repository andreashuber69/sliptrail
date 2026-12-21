package app.sliptrail.data

import app.sliptrail.core.folded
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** A page of a new expense's receipt: the photo that the expense gets a copy of, and the lines read from it, if any. */
data class NewPage(val photo: File, val ocrText: String?)

/** [filesDir] is what the paths of [ExpensePhoto] are relative to. */
class ExpenseRepository(private val dao: ExpenseDao, private val filesDir: File) {
    fun observeByAccount(accountId: Long) = dao.observeByAccount(accountId)

    fun observe(id: Long) = dao.observe(id)

    suspend fun get(id: Long) = dao.get(id)

    /** The photos of the expense's pages, in order. */
    suspend fun photos(id: Long) = dao.photos(id)

    suspend fun tagIds(id: Long) = dao.tagIds(id)

    /**
     * The category of the latest expense of [merchant], ignoring case, accents and OCR's 0 for O ([folded]); null when
     * there is none, or [merchant] is blank. The default for a new expense of that merchant.
     */
    suspend fun latestCategoryOf(merchant: String): Long? = dao.latestOf(merchant)?.categoryId

    /**
     * How the latest expense of [merchant] spells it, compared as by [latestCategoryOf]; null when there is none, or
     * [merchant] is blank. A scan starts with it, so that a name that OCR misread in case, accents or a 0 for an O
     * becomes the one saved before.
     */
    suspend fun storedSpellingOf(merchant: String): String? = dao.latestOf(merchant)?.merchant?.trim()

    /**
     * The earliest expense of the account [accountId] that is the same receipt as one with this date, time, total,
     * currency and merchant, or null; see [ExpenseDao.duplicateOf]. For the form of a new expense, before it is saved.
     */
    suspend fun duplicateOf(accountId: Long, date: LocalDate, time: LocalTime?, amountMinor: Long, currency: String, merchant: String): Expense? =
        dao.duplicateOf(accountId, date, time, amountMinor, currency, merchant)

    /**
     * The earliest other expense of the account that [edit] would make a duplicate, or null: also null when the edit
     * leaves date, time, total, currency and merchant (ignoring case and accents) as they are, since it then adds no
     * duplicate, and when the expense is gone.
     */
    suspend fun duplicateAfter(edit: ExpenseEdit): Expense? {
        val old = dao.get(edit.id) ?: return null
        val same = old.date == edit.date && old.time == edit.time && old.amountMinor == edit.amountMinor &&
            old.currency == edit.currency && folded(old.merchant) == folded(edit.merchant)
        return if (same) null else dao.duplicateOf(edit.accountId, edit.date, edit.time, edit.amountMinor, edit.currency, edit.merchant, edit.id)
    }

    suspend fun pendingRate() = dao.pendingRate()

    fun observePendingRate() = dao.observePendingRate()

    /** Whether any account holds an expense. */
    val anyExpense = dao.observeAny()

    suspend fun add(expense: Expense, tagIds: Collection<Long> = emptyList()): Long = dao.insertWithPhotos(checked(expense), emptyList(), tagIds)

    private fun checked(expense: Expense): Expense {
        require(!expense.rateManual || expense.rate != null) { "A typed rate needs a value" }
        return expense.copy(currency = requireCurrency(expense.currency))
    }

    /**
     * Adds the expense with a copy of the photo of each of its [pages], each under a new UUID name, so that no name
     * shows what the photo is. The copies stay out of the way of a failed insert: they are deleted again, and the
     * pages' own files are left alone. Copies and insert run off the calling thread and are not cancellable: a caller
     * that leaves meanwhile would otherwise delete the photos of an expense that is saved after all.
     */
    suspend fun addWithPhotos(expense: Expense, pages: List<NewPage>, tagIds: Collection<Long> = emptyList()): Long =
        withContext(Dispatchers.IO + NonCancellable) {
            require(pages.size <= MAX_PAGES) { "${pages.size} pages, at most $MAX_PAGES" }
            val paths = mutableListOf<String>()
            try {
                for (page in pages) paths += copyPhoto(page.photo)
                dao.insertWithPhotos(checked(expense), pages.zip(paths) { page, path -> ExpensePhoto(path = path, ocrText = page.ocrText) }, tagIds)
            } catch (e: Throwable) {
                paths.forEach { filesDir.resolve(it).delete() }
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

    /**
     * [update] with the rate field of the form, a typed rate or null to have the rate looked up, and the expense's
     * tags, all or nothing.
     */
    suspend fun updateWithRate(edit: ExpenseEdit, typedRate: BigDecimal?, tagIds: Collection<Long>) {
        require(typedRate == null || typedRate.signum() > 0) { "A typed rate must be positive" }
        dao.updateWithRate(edit.copy(currency = requireCurrency(edit.currency)), typedRate, tagIds)
    }

    /** Gives the expense exactly the tags [tagIds]. */
    suspend fun setTags(id: Long, tagIds: Collection<Long>) = dao.setTags(id, tagIds)

    /** Moves the expense to the account [accountId]. Its photos and tags stay with it. */
    suspend fun move(id: Long, accountId: Long) = dao.move(id, accountId)

    /**
     * Adds a copy of the expense with its tags to the account [accountId] and returns its id, or null when the expense
     * is gone. The copy gets files of its own for the photos of its pages, because deleting an expense deletes its
     * photos and a backup stores every expense's photos as they are; if the copy cannot be made, nothing is added and
     * an [IOException] says why.
     */
    suspend fun copy(id: Long, accountId: Long): Long? = withContext(Dispatchers.IO + NonCancellable) {
        val copies = mutableListOf<String>()
        try {
            for (photo in dao.photos(id)) {
                val file = filesDir.resolve(photo.path).normalize()
                if (!file.startsWith(filesDir.normalize())) throw IOException("The photo is not in the app's files")
                copies += copyPhoto(file)
            }
            dao.copy(id, accountId, copies).also { if (it == null) copies.forEach { path -> filesDir.resolve(path).delete() } }
        } catch (e: Throwable) {
            copies.forEach { filesDir.resolve(it).delete() }
            throw e
        }
    }

    /**
     * Deletes the photo files once the expense is gone, so that a failed delete never leaves an expense without photos.
     * Not cancellable: a caller that leaves meanwhile would otherwise leave the files behind.
     */
    suspend fun delete(id: Long) = withContext(Dispatchers.IO + NonCancellable) {
        val photos = dao.photos(id)
        dao.delete(id)
        photos.forEach { deletePhoto(filesDir, it.path) }
    }

    /** Returns false when the expense, or its account's currency, changed, or it got a typed rate, since the lookup. */
    suspend fun setFetchedRate(id: Long, date: LocalDate, currency: String, quote: String, rate: BigDecimal): Boolean =
        dao.setFetchedRate(id, date, currency, quote, rate) > 0

    suspend fun setManualRate(id: Long, rate: BigDecimal) = dao.setManualRate(id, rate)

    suspend fun clearRate(id: Long) = dao.clearRate(id)
}
