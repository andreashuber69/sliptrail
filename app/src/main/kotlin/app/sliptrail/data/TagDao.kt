package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class TagDao {
    @Query("SELECT * FROM Tag ORDER BY name")
    abstract fun observeAll(): Flow<List<Tag>>

    @Query("SELECT * FROM Tag")
    abstract suspend fun all(): List<Tag>

    /** Returns the new id, or -1 when another tag has the name (names ignore case). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(tag: Tag): Long

    /** The id of the tag named [name], ignoring case, or null when there is none. */
    @Query("SELECT id FROM Tag WHERE name = :name")
    abstract suspend fun idOf(name: String): Long?

    /** Returns the number of renamed tags: 0 when another tag has the name, or [id] is unknown. */
    @Query("UPDATE OR IGNORE Tag SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String): Int

    /** Returns the new id, or null when another tag has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun createUnique(name: String): Long? =
        if (all().any { it.name.equals(name, ignoreCase = true) }) null else insert(Tag(name = name)).takeIf { it > 0 }

    /** Renames the tag; false, and nothing renamed, when another one has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun renameUnique(id: Long, name: String): Boolean =
        all().none { it.id != id && it.name.equals(name, ignoreCase = true) } && rename(id, name) > 0

    @Query("SELECT COUNT(*) FROM ExpenseTag WHERE tagId = :id")
    abstract suspend fun expenseCount(id: Long): Int

    /** Deletes the tag; it goes from every expense that has it. */
    @Query("DELETE FROM Tag WHERE id = :id")
    abstract suspend fun delete(id: Long)
}
