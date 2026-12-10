package ledger.receipt.data

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase

/**
 * Version 1 had no receipt share. The owner chose to drop its data instead of migrating it, so a version 1 file is
 * emptied when it is opened; any other version without a migration still fails instead of losing data.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingVersion1() = fallbackToDestructiveMigrationFrom(true, 1)

@Database(entities = [Account::class, Expense::class, ExchangeRate::class], version = 2)
@ColumnTypeConverters(Converters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    abstract fun expenses(): ExpenseDao

    abstract fun exchangeRates(): ExchangeRateDao
}
