package app.sliptrail

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import app.sliptrail.backup.BackupReminder
import app.sliptrail.backup.BackupRunner
import app.sliptrail.backup.LedgerBackup
import app.sliptrail.core.rates.FrankfurterClient
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.CategoryRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.LedgerDatabase
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.TagRepository
import app.sliptrail.data.allowDroppingOldVersions
import app.sliptrail.data.starterCategoryNames
import app.sliptrail.data.withFirstRows
import app.sliptrail.data.withMigrations
import app.sliptrail.rates.RateFetcher
import app.sliptrail.privacy.AppLock
import app.sliptrail.privacy.ScreenshotBlock
import app.sliptrail.scan.MultiShot
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.ShareInbox
import kotlinx.coroutines.MainScope

/** Holds the database and the repositories; dependencies are wired by hand. */
class LedgerApplication : Application() {
    private val database by lazy {
        val starters = starterCategoryNames(resources)
        Room.databaseBuilder<LedgerDatabase>(this, getDatabasePath("ledger.db").path)
            .setDriver(AndroidSQLiteDriver())
            .withFirstRows(starters)
            .withMigrations()
            .allowDroppingOldVersions(filesDir.resolve("photos"), starters)
            .build()
    }

    val accounts by lazy { AccountRepository(database.accounts(), filesDir) }
    val categories by lazy { CategoryRepository(database.categories()) }
    val tags by lazy { TagRepository(database.tags()) }
    val people by lazy { PersonRepository(database.people()) }
    val expenses by lazy { ExpenseRepository(database.expenses(), filesDir) }
    val reimbursements by lazy { ReimbursementRepository(database.reimbursements(), filesDir) }
    val exchangeRates by lazy { database.exchangeRates() }
    val rates by lazy { RateFetcher(expenses, exchangeRates, FrankfurterClient()) }
    val multiShot by lazy { MultiShot(this) }
    val scanner by lazy { ReceiptScanner(this, multiShot) }
    val shares by lazy { ShareInbox(scanner) }
    val backupReminder by lazy { BackupReminder(this) }
    val backupRunner by lazy { BackupRunner(MainScope()) }
    val screenshots by lazy { ScreenshotBlock(this) }
    val lock by lazy { AppLock(this) }
    val backup by lazy {
        LedgerBackup(database, filesDir, cacheDir, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty(), AndroidSQLiteDriver()) {
            Room.databaseBuilder<LedgerDatabase>(this, it.path)
        }
    }
}
