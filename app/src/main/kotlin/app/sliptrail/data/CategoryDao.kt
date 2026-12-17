package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CategoryDao {
    @Query("SELECT * FROM Category ORDER BY name")
    abstract fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM Category")
    abstract suspend fun all(): List<Category>

    /** Returns the new id, or -1 when another category has the name (names ignore case). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(category: Category): Long

    /** Returns the number of renamed categories: 0 when another category has the name, or [id] is unknown. */
    @Query("UPDATE OR IGNORE Category SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String): Int

    /** Returns the new id, or null when another category has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun createUnique(name: String): Long? =
        if (all().any { it.name.equals(name, ignoreCase = true) }) null else insert(Category(name = name)).takeIf { it > 0 }

    /** Renames the category; false, and nothing renamed, when another one has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun renameUnique(id: Long, name: String): Boolean =
        all().none { it.id != id && it.name.equals(name, ignoreCase = true) } && rename(id, name) > 0

    @Query("SELECT COUNT(*) FROM Expense WHERE categoryId = :id")
    abstract suspend fun expenseCount(id: Long): Int

    /** Deletes the category; its expenses are left without one. */
    @Query("DELETE FROM Category WHERE id = :id")
    abstract suspend fun delete(id: Long)
}
