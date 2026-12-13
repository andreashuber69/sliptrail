package ledger.receipt

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import ledger.receipt.backup.LedgerBackup
import ledger.receipt.core.rates.FrankfurterClient
import ledger.receipt.data.AccountRepository
import ledger.receipt.data.ExpenseRepository
import ledger.receipt.data.LedgerDatabase
import ledger.receipt.data.allowDroppingVersion1
import ledger.receipt.rates.RateFetcher
import ledger.receipt.scan.MultiShot
import ledger.receipt.scan.ReceiptScanner

/** Holds the database and the repositories; dependencies are wired by hand. */
class LedgerApplication : Application() {
    private val database by lazy {
        Room.databaseBuilder<LedgerDatabase>(this, getDatabasePath("ledger.db").path)
            .setDriver(AndroidSQLiteDriver())
            .allowDroppingVersion1()
            .build()
    }

    val accounts by lazy { AccountRepository(database.accounts()) }
    val expenses by lazy { ExpenseRepository(database.expenses(), filesDir) }
    val exchangeRates by lazy { database.exchangeRates() }
    val rates by lazy { RateFetcher(expenses, exchangeRates, FrankfurterClient()) }
    val multiShot by lazy { MultiShot(this) }
    val scanner by lazy { ReceiptScanner(this, multiShot) }
    val backup by lazy {
        LedgerBackup(database, filesDir, cacheDir, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(), AndroidSQLiteDriver())
    }
}
