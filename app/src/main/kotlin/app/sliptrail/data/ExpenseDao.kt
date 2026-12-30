package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import app.sliptrail.core.Share
import app.sliptrail.core.folded
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The fields an edit may change; the rate fields follow from them, see [ExpenseDao.update]. None has a default, so that
 * an edit cannot reset one by accident.
 */
data class ExpenseEdit(
    val id: Long,
    val accountId: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val amountMinor: Long,
    val currency: String,
    val share: Share,
    val comment: String,
    val merchant: String,
    val categoryId: Long?,
    val paidById: Long?,
)

private const val PENDING_RATE =
    "SELECT Expense.id, date, Expense.currency, Account.currency AS accountCurrency " +
        "FROM Expense JOIN Account ON Account.id = accountId " +
        "WHERE rate IS NULL AND Expense.currency <> Account.currency ORDER BY date, Expense.id"

/** An expense's merchant and category. */
data class MerchantCategory(val merchant: String, val categoryId: Long?)

/** What a rate lookup needs: it converts [currency] to [accountCurrency] on [date]. */
data class PendingRate(val id: Long, val date: LocalDate, val currency: String, val accountCurrency: String)

@Dao
abstract class ExpenseDao {
    /** The account's expenses, newest first, each with its category, its tags by name and its photos in page order. */
    fun observeByAccount(accountId: Long): Flow<List<ExpenseDetails>> = observeDetails(accountId).map { list -> list.map { it.inOrder() } }

    @Transaction
    @Query("SELECT * FROM Expense WHERE accountId = :accountId ORDER BY date DESC, time DESC, id DESC")
    protected abstract fun observeDetails(accountId: Long): Flow<List<ExpenseDetails>>

    @Query("SELECT * FROM Expense WHERE id = :id")
    abstract fun observe(id: Long): Flow<Expense?>

    @Query("SELECT * FROM Expense WHERE id = :id")
    abstract suspend fun get(id: Long): Expense?

    /** The photos of the expense's pages, in order. */
    @Query("SELECT * FROM ExpensePhoto WHERE expenseId = :id ORDER BY position")
    abstract suspend fun photos(id: Long): List<ExpensePhoto>

    /** The ids of the expense's tags. */
    @Query("SELECT tagId FROM ExpenseTag WHERE expenseId = :id")
    abstract suspend fun tagIds(id: Long): List<Long>

    /**
     * The merchant and category of the latest expense of [merchant], compared by [folded], or null when there is none
     * or [merchant] is blank. The names are compared here, as SQLite's NOCASE folds only the letters A to Z, and
     * receipts print names such as BÄCKEREI in capitals.
     */
    suspend fun latestOf(merchant: String): MerchantCategory? {
        val name = folded(merchant).takeIf { it.isNotEmpty() } ?: return null
        return merchants().firstOrNull { folded(it.merchant) == name }
    }

    /** The merchant and category of every expense with a merchant, the latest first. */
    @Query("SELECT merchant, categoryId FROM Expense WHERE merchant <> '' ORDER BY date DESC, time DESC, id DESC")
    protected abstract suspend fun merchants(): List<MerchantCategory>

    /**
     * The earliest expense of the account that is the same receipt as the one described: the same date, total and
     * currency, found by the query, and the same time (none equals none) and merchant, compared here by [folded],
     * with an empty merchant equal to an empty one. [exceptId] is the expense that is being edited, which
     * is not its own duplicate.
     */
    suspend fun duplicateOf(accountId: Long, date: LocalDate, time: LocalTime?, amountMinor: Long, currency: String, merchant: String, exceptId: Long = 0): Expense? {
        val name = folded(merchant)
        return sameDay(accountId, date, amountMinor, currency, exceptId).firstOrNull { it.time == time && folded(it.merchant) == name }
    }

    @Query(
        "SELECT * FROM Expense WHERE accountId = :accountId AND date = :date AND amountMinor = :amountMinor " +
            "AND currency = :currency AND id <> :exceptId ORDER BY id",
    )
    protected abstract suspend fun sameDay(accountId: Long, date: LocalDate, amountMinor: Long, currency: String, exceptId: Long): List<Expense>

    /** Expenses in another currency than their account's that still wait for a rate, oldest first. */
    @Query(PENDING_RATE)
    abstract suspend fun pendingRate(): List<PendingRate>

    /** [pendingRate] again whenever it changes. */
    @Query(PENDING_RATE)
    abstract fun observePendingRate(): Flow<List<PendingRate>>

    @Query("SELECT COUNT(*) FROM Expense")
    abstract suspend fun count(): Int

    /** Whether any account holds an expense, again whenever that changes. */
    @Query("SELECT COUNT(*) > 0 FROM Expense")
    abstract fun observeAny(): Flow<Boolean>

    /** The photo files that expenses refer to, relative to the app's files directory, without those that were removed on purpose. */
    @Query("SELECT path FROM ExpensePhoto WHERE NOT removed")
    abstract suspend fun photoPaths(): List<String>

    @Insert
    abstract suspend fun insert(expense: Expense): Long

    /**
     * Adds the expense with the photos of its pages and its tags, and returns its id. The photos' expense and position
     * are set here, in the order of [photos]. A category or tag that no longer exists, because it was deleted while the
     * form was open, counts as none, and a person as the account.
     */
    @Transaction
    open suspend fun insertWithPhotos(expense: Expense, photos: List<ExpensePhoto>, tagIds: Collection<Long> = emptyList()): Long {
        val id = insert(expense.copy(categoryId = existing(expense.categoryId), paidById = existingPerson(expense.paidById)))
        insertPhotos(photos.mapIndexed { position, photo -> photo.copy(expenseId = id, position = position) })
        insertTags(existingTags(tagIds).map { ExpenseTag(id, it) })
        return id
    }

    @Insert
    protected abstract suspend fun insertPhotos(photos: List<ExpensePhoto>)

    @Insert
    protected abstract suspend fun insertTags(tags: List<ExpenseTag>)

    /** Gives the expense exactly the tags [tagIds]; one that no longer exists is left out. */
    @Transaction
    open suspend fun setTags(id: Long, tagIds: Collection<Long>) {
        deleteTags(id)
        insertTags(existingTags(tagIds).map { ExpenseTag(id, it) })
    }

    /** The ids of [tagIds] that are tags, each once. */
    private suspend fun existingTags(tagIds: Collection<Long>): List<Long> =
        tagIds.distinct().let { ids -> if (ids.isEmpty()) ids else tagsAmong(ids).toSet().let { found -> ids.filter { it in found } } }

    @Query("SELECT id FROM Tag WHERE id IN (:ids)")
    protected abstract suspend fun tagsAmong(ids: List<Long>): List<Long>

    @Query("DELETE FROM ExpenseTag WHERE expenseId = :id")
    protected abstract suspend fun deleteTags(id: Long)

    /** Deletes the expense; the rows of its photos and tags go with it. */
    @Query("DELETE FROM Expense WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /**
     * Saves an edit and drops a rate that no longer fits: always when the receipt currency or the account's
     * currency changed, and when the date changed unless the user typed the rate. As in [insertWithPhotos], a category
     * that no longer exists counts as none. In another account, the expense leaves the rejected report it was submitted
     * in, and that the old account refused to pay it back no longer counts, nor does it once the account paid. An expense
     * that [staysInAccount] cannot go there, and one with a payback keeps who paid it.
     */
    @Transaction
    open suspend fun update(edit: ExpenseEdit) {
        val old = get(edit.id) ?: return
        check(old.accountId == edit.accountId || !staysInAccount(edit.id)) { "The expense is submitted or paid back" }
        check(old.paidById == edit.paidById || !hasPayback(edit.id)) { "The expense has a payback" }
        val converts = old.currency != edit.currency ||
            accountCurrency(old.accountId) != accountCurrency(edit.accountId)
        if (converts || (old.date != edit.date && !old.rateManual)) clearRate(edit.id)
        if (old.accountId != edit.accountId) forgetReport(edit.id)
        val paidById = existingPerson(edit.paidById)
        if (paidById == null) forgetRefusal(edit.id)
        updateFields(edit.copy(categoryId = existing(edit.categoryId), paidById = paidById))
    }

    @Query("UPDATE Expense SET reportId = NULL, notReimbursed = 0 WHERE id = :id")
    protected abstract suspend fun forgetReport(id: Long)

    @Query("UPDATE Expense SET notReimbursed = 0 WHERE id = :id")
    protected abstract suspend fun forgetRefusal(id: Long)

    /** [categoryId] if the category still exists, else null. */
    private suspend fun existing(categoryId: Long?): Long? = categoryId?.takeIf { categoryExists(it) }

    /** [personId] if the person still exists, else null. */
    private suspend fun existingPerson(personId: Long?): Long? = personId?.takeIf { personExists(it) }

    @Query("SELECT COUNT(*) > 0 FROM Person WHERE id = :id")
    protected abstract suspend fun personExists(id: Long): Boolean

    /** Whether the expense has a payback, which would no longer add up if somebody else had paid the expense. */
    @Query("SELECT COUNT(*) > 0 FROM PaybackExpense WHERE expenseId = :id")
    abstract suspend fun hasPayback(id: Long): Boolean

    /** Whether the expense cannot move to another account, which would not owe it: it is in an open or paid report or has a payback. */
    @Query(
        "SELECT EXISTS (SELECT 1 FROM PaybackExpense WHERE expenseId = :id) OR EXISTS (SELECT 1 FROM Expense " +
            "JOIN SubmittedReport ON SubmittedReport.id = reportId WHERE Expense.id = :id AND state <> 'REJECTED')",
    )
    abstract suspend fun staysInAccount(id: Long): Boolean

    @Query("SELECT COUNT(*) > 0 FROM Category WHERE id = :id")
    protected abstract suspend fun categoryExists(id: Long): Boolean

    /**
     * [update], then makes [typedRate] the rate. Null means that the user left the rate empty: a typed rate is
     * dropped so that the next lookup replaces it, and a fetched rate stays.
     */
    @Transaction
    open suspend fun updateWithRate(edit: ExpenseEdit, typedRate: BigDecimal?) {
        update(edit)
        if (typedRate != null) {
            setManualRate(edit.id, typedRate)
        } else if (get(edit.id)?.rateManual == true) {
            clearRate(edit.id)
        }
    }

    /** [updateWithRate] and [setTags] in one transaction, so that a failure leaves the fields and the tags as they were. */
    @Transaction
    open suspend fun updateWithRate(edit: ExpenseEdit, typedRate: BigDecimal?, tagIds: Collection<Long>) {
        if (get(edit.id) == null) return
        setTags(edit.id, tagIds)
        updateWithRate(edit, typedRate)
    }

    /**
     * Moves the expense to the account [accountId]; its rate follows the rule of [update]. Returns false, and moves
     * nothing, when the expense is gone or [staysInAccount].
     */
    @Transaction
    open suspend fun move(id: Long, accountId: Long): Boolean {
        val old = get(id)?.takeUnless { staysInAccount(id) } ?: return false
        update(
            ExpenseEdit(
                id, accountId, old.date, old.time, old.amountMinor, old.currency, old.share, old.comment, old.merchant, old.categoryId,
                payerIn(accountId, old),
            ),
        )
        return true
    }

    /**
     * Who paid [old] once it, or a copy of it, is in the account [accountId]: the same person if both accounts track
     * reimbursements, otherwise whoever usually pays there.
     */
    private suspend fun payerIn(accountId: Long, old: Expense): Long? {
        val tracking = tracking(accountId) ?: Tracking.OFF
        return if (tracking != Tracking.OFF && tracking(old.accountId) != Tracking.OFF) old.paidById else tracking.usualPayer
    }

    @Query("SELECT tracking FROM Account WHERE id = :id")
    protected abstract suspend fun tracking(id: Long): Tracking?

    /**
     * Adds a copy of the expense with its tags to the account [accountId], and returns its id, or null when the expense
     * is gone. [photoPaths] are the files of the copy's pages, in page order, one for each page of the original, whose
     * lines they keep. As in [update], the rate stays only in an account of the same currency as the original's. The copy
     * was not submitted or paid back yet, whatever became of the original.
     */
    @Transaction
    open suspend fun copy(id: Long, accountId: Long, photoPaths: List<String>): Long? {
        val old = get(id) ?: return null
        val photos = photos(id)
        require(photoPaths.size == photos.size) { "${photoPaths.size} files for ${photos.size} pages" }
        val keepsRate = accountCurrency(old.accountId) == accountCurrency(accountId)
        return insertWithPhotos(
            old.copy(
                id = 0, accountId = accountId, rate = old.rate.takeIf { keepsRate }, rateManual = old.rateManual && keepsRate,
                paidById = payerIn(accountId, old), reportId = null, notReimbursed = false, hidden = false,
            ),
            photos.zip(photoPaths) { photo, path -> photo.copy(path = path) },
            tagIds(id),
        )
    }

    @Query("SELECT currency FROM Account WHERE id = :id")
    protected abstract suspend fun accountCurrency(id: Long): String?

    @Update(entity = Expense::class)
    protected abstract suspend fun updateFields(edit: ExpenseEdit)

    /**
     * Stores a fetched rate for converting [currency] to [quote] on [date], unless the expense changed or got a
     * typed rate since the lookup started. [quote] must still be the account's currency.
     */
    @Query(
        "UPDATE Expense SET rate = :rate WHERE id = :id AND date = :date AND currency = :currency AND NOT rateManual " +
            "AND (SELECT currency FROM Account WHERE Account.id = Expense.accountId) = :quote",
    )
    abstract suspend fun setFetchedRate(id: Long, date: LocalDate, currency: String, quote: String, rate: BigDecimal): Int

    @Query("UPDATE Expense SET rate = :rate, rateManual = 1 WHERE id = :id")
    abstract suspend fun setManualRate(id: Long, rate: BigDecimal)

    /** Makes the rate pending again, so that the next lookup replaces a typed or fetched rate. */
    @Query("UPDATE Expense SET rate = NULL, rateManual = 0 WHERE id = :id")
    abstract suspend fun clearRate(id: Long)
}
