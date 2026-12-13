package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Update
import app.sliptrail.core.Share
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

/** The fields an edit may change; the rate fields follow from them, see [ExpenseDao.update]. */
data class ExpenseEdit(
    val id: Long,
    val accountId: Long,
    val date: LocalDate,
    val time: LocalTime?,
    val amountMinor: Long,
    val currency: String,
    val share: Share,
    val comment: String,
)

private const val PENDING_RATE =
    "SELECT Expense.id, date, Expense.currency, Account.currency AS accountCurrency " +
        "FROM Expense JOIN Account ON Account.id = accountId " +
        "WHERE rate IS NULL AND Expense.currency <> Account.currency ORDER BY date, Expense.id"

/** What a rate lookup needs: it converts [currency] to [accountCurrency] on [date]. */
data class PendingRate(val id: Long, val date: LocalDate, val currency: String, val accountCurrency: String)

@Dao
abstract class ExpenseDao {
    /** Newest first. */
    @Query("SELECT * FROM Expense WHERE accountId = :accountId ORDER BY date DESC, time DESC, id DESC")
    abstract fun observeByAccount(accountId: Long): Flow<List<Expense>>

    @Query("SELECT * FROM Expense WHERE id = :id")
    abstract fun observe(id: Long): Flow<Expense?>

    @Query("SELECT * FROM Expense WHERE id = :id")
    abstract suspend fun get(id: Long): Expense?

    /** Expenses in another currency than their account's that still wait for a rate, oldest first. */
    @Query(PENDING_RATE)
    abstract suspend fun pendingRate(): List<PendingRate>

    /** [pendingRate] again whenever it changes. */
    @Query(PENDING_RATE)
    abstract fun observePendingRate(): Flow<List<PendingRate>>

    @Query("SELECT COUNT(*) FROM Expense")
    abstract suspend fun count(): Int

    /** The photo files that expenses refer to, relative to the app's files directory. */
    @Query("SELECT photoPath FROM Expense WHERE photoPath IS NOT NULL")
    abstract suspend fun photoPaths(): List<String>

    @Insert
    abstract suspend fun insert(expense: Expense): Long

    @Query("DELETE FROM Expense WHERE id = :id")
    abstract suspend fun delete(id: Long)

    /**
     * Saves an edit and drops a rate that no longer fits: always when the receipt currency or the account's
     * currency changed, and when the date changed unless the user typed the rate.
     */
    @Transaction
    open suspend fun update(edit: ExpenseEdit) {
        val old = get(edit.id) ?: return
        val converts = old.currency != edit.currency ||
            accountCurrency(old.accountId) != accountCurrency(edit.accountId)
        if (converts || (old.date != edit.date && !old.rateManual)) clearRate(edit.id)
        updateFields(edit)
    }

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

    /** Moves the expense to the account [accountId]; its rate follows the rule of [update]. */
    @Transaction
    open suspend fun move(id: Long, accountId: Long) {
        val old = get(id) ?: return
        update(ExpenseEdit(id, accountId, old.date, old.time, old.amountMinor, old.currency, old.share, old.comment))
    }

    /**
     * Adds a copy of the expense to the account [accountId], with [photoPath] as its photo, and returns its id, or null
     * when the expense is gone. As in [update], the rate stays only in an account of the same currency as the original's.
     */
    @Transaction
    open suspend fun copy(id: Long, accountId: Long, photoPath: String?): Long? {
        val old = get(id) ?: return null
        val keepsRate = accountCurrency(old.accountId) == accountCurrency(accountId)
        return insert(
            old.copy(id = 0, accountId = accountId, rate = old.rate.takeIf { keepsRate }, rateManual = old.rateManual && keepsRate, photoPath = photoPath),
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
