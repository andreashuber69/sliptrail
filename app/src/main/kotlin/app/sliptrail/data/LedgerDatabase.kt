package app.sliptrail.data

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import java.io.File

/**
 * Version 1 had no receipt share and version 2 no scan record; only test builds before 1.0 had them. Version 3 is the
 * schema of v1.0.x, with one photo per expense and no merchant, categories or tags. Their data is dropped instead of
 * migrated, as the owner chose (2026-12-16): such a file is emptied when it is opened, and then the photo files in
 * [photosDir], which nothing refers to any more, are deleted and the starter categories [starters] added, as in a new database.
 * Any other version without a migration still fails instead of losing data, and the next schema change needs a
 * migration again.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingOldVersions(photosDir: File, starters: List<String>) =
    fallbackToDestructiveMigrationFrom(true, 1, 2, 3).addCallback(DroppedVersion(photosDir, starters))

/** Gives a new database the categories named [starters], once: a category that the user deletes stays gone. */
fun RoomDatabase.Builder<LedgerDatabase>.withStarterCategories(starters: List<String>) = addCallback(StarterCategories(starters))

private class StarterCategories(private val starters: List<String>) : RoomDatabase.Callback() {
    // Runs in the transaction that creates the tables.
    override suspend fun onCreate(connection: SQLiteConnection) = connection.insertStarterCategories(starters)
}

private class DroppedVersion(private val photosDir: File, private val starters: List<String>) : RoomDatabase.Callback() {
    // Room calls this after dropping the old tables and before creating the new ones, inside the transaction that
    // drops them. The marker commits with the drop, and the rest waits for onOpen, which comes after the commit: no
    // photo is deleted while the old data could still come back, and work that a crash cut short is done on the next
    // open.
    override suspend fun onDestructiveMigration(connection: SQLiteConnection) = connection.execSQL("CREATE TABLE $DROPPED (x)")

    override suspend fun onOpen(connection: SQLiteConnection) {
        val marked = connection.prepare("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$DROPPED'").use { it.step() }
        if (!marked) return
        // Deleting again after a crash does no harm.
        photosDir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        connection.execSQL("BEGIN IMMEDIATE TRANSACTION")
        try {
            connection.insertStarterCategories(starters)
            connection.execSQL("DROP TABLE $DROPPED")
            connection.execSQL("END TRANSACTION")
        } catch (e: Throwable) {
            connection.execSQL("ROLLBACK TRANSACTION")
            throw e
        }
    }
}

/** A table that exists from the drop of an old version until the photos are deleted and the starter categories added. */
private const val DROPPED = "dropped_old_version"

private fun SQLiteConnection.insertStarterCategories(names: List<String>) = prepare("INSERT INTO Category (name) VALUES (?)").use { insert ->
    for (name in names) {
        insert.bindText(1, name)
        insert.step()
        insert.reset()
    }
}

@Database(
    entities = [Account::class, Category::class, Tag::class, Expense::class, ExpensePhoto::class, ExpenseTag::class, ExchangeRate::class],
    version = 4,
)
@ColumnTypeConverters(Converters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    abstract fun categories(): CategoryDao

    abstract fun tags(): TagDao

    abstract fun expenses(): ExpenseDao

    abstract fun exchangeRates(): ExchangeRateDao
}
