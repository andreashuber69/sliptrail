package app.sliptrail.data

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
abstract class PersonDao {
    /** Everyone but the user, by name. */
    @Query("SELECT * FROM Person WHERE id <> $USER_ID ORDER BY name")
    abstract fun observeOthers(): Flow<List<Person>>

    @Query("SELECT * FROM Person")
    abstract suspend fun all(): List<Person>

    /** Returns the new id, or -1 when another person has the name (names ignore case). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insert(person: Person): Long

    /** Returns the number of renamed people: 0 when another one has the name, or [id] is unknown. */
    @Query("UPDATE OR IGNORE Person SET name = :name WHERE id = :id")
    abstract suspend fun rename(id: Long, name: String): Int

    /** Returns the new id, or null when another person has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun createUnique(name: String): Long? =
        if (all().any { it.name.equals(name, ignoreCase = true) }) null else insert(Person(name = name)).takeIf { it > 0 }

    /** Renames the person; false, and nothing renamed, when another one has the name, ignoring case for every letter. */
    @Transaction
    open suspend fun renameUnique(id: Long, name: String): Boolean =
        all().none { it.id != id && it.name.equals(name, ignoreCase = true) } && rename(id, name) > 0

    /** Whether an expense or a payback names the person, which keeps them from being deleted. */
    @Query("SELECT EXISTS (SELECT 1 FROM Expense WHERE paidById = :id) OR EXISTS (SELECT 1 FROM Payback WHERE fromId = :id OR toId = :id)")
    abstract suspend fun isNamed(id: Long): Boolean

    /** Deletes the person unless they are the user, paid an expense or took part in a payback; returns how many went. */
    @Query(
        "DELETE FROM Person WHERE id = :id AND id <> $USER_ID AND NOT EXISTS (SELECT 1 FROM Expense WHERE paidById = :id) " +
            "AND NOT EXISTS (SELECT 1 FROM Payback WHERE fromId = :id OR toId = :id)",
    )
    abstract suspend fun deleteUnused(id: Long): Int
}
