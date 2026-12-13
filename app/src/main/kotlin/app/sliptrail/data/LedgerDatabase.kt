package app.sliptrail.data

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase

/**
 * Version 1 had no receipt share and version 2 no scan record. Their data is dropped instead of migrated, as the owner
 * chose: no release with the application ID app.sliptrail had either of them, only test builds. Such a file is emptied
 * when it is opened; any other version without a migration still fails instead of losing data.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingOldVersions() = fallbackToDestructiveMigrationFrom(true, 1, 2)

@Database(entities = [Account::class, Expense::class, ExchangeRate::class], version = 3)
@ColumnTypeConverters(Converters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    abstract fun expenses(): ExpenseDao

    abstract fun exchangeRates(): ExchangeRateDao
}
