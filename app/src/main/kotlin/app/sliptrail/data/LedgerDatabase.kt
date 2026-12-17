package app.sliptrail.data

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Version 1 had no receipt share and version 2 no scan record. Their data is dropped instead of migrated, as the owner
 * chose: no release with the application ID app.sliptrail had either of them, only test builds. Such a file is emptied
 * when it is opened; any other version without a migration still fails instead of losing data.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingOldVersions() = fallbackToDestructiveMigrationFrom(true, 1, 2)

/** Gives a new database the starter categories, once: a category that the user deletes stays gone. */
fun RoomDatabase.Builder<LedgerDatabase>.withStarterCategories() = addCallback(StarterCategories)

private object StarterCategories : RoomDatabase.Callback() {
    // Runs in the transaction that creates the tables.
    override suspend fun onCreate(connection: SQLiteConnection) = connection.insertStarterCategories()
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
