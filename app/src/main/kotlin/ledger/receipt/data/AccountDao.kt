package ledger.receipt.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AccountDao {
    @Query("SELECT * FROM Account ORDER BY name")
    fun observeAll(): Flow<List<Account>>

    @Query("SELECT * FROM Account WHERE id = :id")
    suspend fun get(id: Long): Account?

    /** Returns the new id, or -1 when another account has the name (names ignore case). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(account: Account): Long

    /** Returns the number of renamed accounts: 0 when another account has the name, or [id] is unknown. */
    @Query("UPDATE OR IGNORE Account SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String): Int

    /** Returns the number of deleted accounts: 0 when the account still has expenses. */
    @Query("DELETE FROM Account WHERE id = :id AND NOT EXISTS (SELECT 1 FROM Expense WHERE accountId = :id)")
    suspend fun deleteIfEmpty(id: Long): Int
}
