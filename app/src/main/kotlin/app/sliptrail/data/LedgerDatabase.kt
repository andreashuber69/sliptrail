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
 * [photosDir], which nothing refers to any more, are deleted and the starter categories added, as in a new database.
 * Any other version without a migration still fails instead of losing data, and the next schema change needs a
 * migration again.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingOldVersions(photosDir: File) =
    fallbackToDestructiveMigrationFrom(true, 1, 2, 3).addCallback(DroppedVersion(photosDir))

/** Gives a new database the starter categories, once: a category that the user deletes stays gone. */
fun RoomDatabase.Builder<LedgerDatabase>.withStarterCategories() = addCallback(StarterCategories)

private object StarterCategories : RoomDatabase.Callback() {
    // Runs in the transaction that creates the tables.
    override suspend fun onCreate(connection: SQLiteConnection) = connection.insertStarterCategories()
}

private class DroppedVersion(private val photosDir: File) : RoomDatabase.Callback() {
    private var dropped = false

    // Room calls this after dropping the old tables and before creating the new ones, so the rest waits for onOpen,
    // which also comes after the commit: no photo is deleted while the old data could still come back.
    override suspend fun onDestructiveMigration(connection: SQLiteConnection) {
        dropped = true
    }

    override suspend fun onOpen(connection: SQLiteConnection) {
        if (!dropped) return
        dropped = false
        connection.insertStarterCategories()
        photosDir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    }
}

private fun SQLiteConnection.insertStarterCategories() =
    execSQL("INSERT INTO Category (name) VALUES ${STARTER_CATEGORIES.joinToString { "('$it')" }}")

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
