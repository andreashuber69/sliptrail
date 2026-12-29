package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class AccountDao {
    @Query("SELECT * FROM Account ORDER BY name")
    abstract fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM Account WHERE id = :id")
    abstract suspend fun get(id: Long): Account?

    /** Returns the new id, or -1 when another account has the name (names ignore case). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(account: Account): Long

    /** Returns the number of renamed accounts: 0 when another account has the name, or [id] is unknown. */
    @Query("UPDATE OR IGNORE Account SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String): Int

    @Query("UPDATE Account SET tracking = :tracking WHERE id = :id")
    abstract suspend fun setTracking(id: Long, tracking: Tracking)

    @Query("SELECT COUNT(*) FROM Expense WHERE accountId = :id")
    abstract suspend fun expenseCount(id: Long): Int

    /**
     * Deletes the account and its expenses, with their photo and tag rows, in one transaction, so that a failure leaves
     * everything as it was. Returns the photo files of the deleted expenses' pages, relative to the app's files
     * directory, for the caller to delete.
     */
    @Transaction
    open suspend fun deleteWithExpenses(id: Long): List<String> {
        val photos = photoPaths(id)
        deleteExpenses(id)
        deleteAccount(id)
        return photos
    }

    @Query("SELECT path FROM ExpensePhoto JOIN Expense ON Expense.id = expenseId WHERE accountId = :id")
    protected abstract suspend fun photoPaths(id: Long): List<String>

    @Query("DELETE FROM Expense WHERE accountId = :id")
    protected abstract suspend fun deleteExpenses(id: Long)

    @Query("DELETE FROM Account WHERE id = :id")
    protected abstract suspend fun deleteAccount(id: Long)
}
