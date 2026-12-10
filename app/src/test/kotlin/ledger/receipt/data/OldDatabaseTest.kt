package ledger.receipt.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import ledger.receipt.core.Share
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OldDatabaseTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val driver = BundledSQLiteDriver()

    /** A file as version 1 of the app left it (schemas/.../1.json), with an account and an expense in it. */
    private fun oldFile(version: Int): File = folder.newFile("ledger.db").also { file ->
        driver.open(file.path).use { connection ->
            for (sql in listOf(
                "CREATE TABLE IF NOT EXISTS `Account` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE, `currency` TEXT NOT NULL)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_Account_name` ON `Account` (`name`)",
                "CREATE TABLE IF NOT EXISTS `Expense` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `accountId` INTEGER NOT NULL, `date` TEXT NOT NULL, `time` TEXT, " +
                    "`amountMinor` INTEGER NOT NULL, `currency` TEXT NOT NULL, `rate` TEXT, `rateManual` INTEGER NOT NULL, `comment` TEXT NOT NULL, `photoPath` TEXT, " +
                    "`ocrText` TEXT, FOREIGN KEY(`accountId`) REFERENCES `Account`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )",
                "CREATE INDEX IF NOT EXISTS `index_Expense_accountId_date` ON `Expense` (`accountId`, `date`)",
                "CREATE TABLE IF NOT EXISTS `ExchangeRate` (`date` TEXT NOT NULL, `base` TEXT NOT NULL, `quote` TEXT NOT NULL, `rate` TEXT NOT NULL, PRIMARY KEY(`date`, `base`, `quote`))",
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '12dd0b1f6a2d333498161b61c900d3ef')",
                "INSERT INTO Account (name, currency) VALUES ('Cash', 'EUR')",
                "INSERT INTO Expense (accountId, date, amountMinor, currency, rateManual, comment) VALUES (1, '2026-12-01', 1250, 'EUR', 0, 'Lunch')",
                "PRAGMA user_version = $version",
            )) {
                connection.execSQL(sql)
            }
        }
    }

    private fun open(file: File) = Room.databaseBuilder<LedgerDatabase>(file.path).setDriver(driver).allowDroppingVersion1().build()

    @Test
    fun aVersion1FileIsEmptiedAndThenWorksWithShares() = runTest {
        val db = open(oldFile(version = 1))

        assertEquals(emptyList<Account>(), db.accounts().observeAll().first())
        val account = db.newAccount()
        val id = db.expenses().insert(Expense(accountId = account.id, date = LocalDate.of(2026, 12, 1), amountMinor = 900, currency = "EUR", share = Share.of(1, 3)!!))
        assertEquals(Share.of(1, 3), db.expenses().get(id)!!.share)
        assertEquals(2, db.schemaVersion())
        db.close()
    }

    @Test
    fun aFileOfAnyOtherVersionWithoutAMigrationStillFails() = runTest {
        val db = open(oldFile(version = 3))

        val failure = runCatching { db.accounts().observeAll().first() }.exceptionOrNull()
        assertTrue("$failure", failure is IllegalStateException || failure?.cause is IllegalStateException)
    }
}
