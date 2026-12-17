package app.sliptrail.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.sliptrail.core.Share
import java.io.File
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OldDatabaseTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val driver = BundledSQLiteDriver()

    /**
     * A file as version 1 of the app left it (schemas/.../1.json), with an account and an expense in it, or with
     * [version] 2 also the share column (2.json has it in another place, which makes no difference to a file that is dropped).
     */
    private fun oldFile(version: Int): File = folder.newFile("ledger-$version.db").also { file ->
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
            ) + (
                if (version < 2) emptyList() else listOf(
                    "ALTER TABLE `Expense` ADD COLUMN `share` TEXT NOT NULL DEFAULT '1/1'",
                    "UPDATE room_master_table SET identity_hash = 'c6e2b9df67c20324d2807fdb662cad85'",
                )
            ) + "PRAGMA user_version = $version") {
                connection.execSQL(sql)
            }
        }
    }

    private fun open(file: File) = Room.databaseBuilder<LedgerDatabase>(file.path).setDriver(driver).withStarterCategories().allowDroppingOldVersions().build()

    @Test
    fun aVersion1Or2FileIsEmptiedAndThenTakesSharesAndScanRecords() = runTest {
        for (version in 1..2) {
            val db = open(oldFile(version))

            assertEquals(emptyList<Account>(), db.accounts().observeAll().first())
            val account = db.newAccount()
            val scanned = Expense(
                accountId = account.id, date = LocalDate.of(2026, 12, 1), amountMinor = 900, currency = "EUR", share = Share.of(1, 3)!!,
                scan = ScanRecord(Instant.parse("2026-12-13T08:30:12Z"), "0.5.0", 50, 2, 1),
            )
            val id = db.expenses().insert(scanned)
            assertEquals(scanned.copy(id = id), db.expenses().get(id))
            assertEquals(4, db.schemaVersion())
            db.close()
        }
    }

    @Test
    fun aNewDatabaseGetsTheStarterCategoriesOnce() = runTest {
        val file = folder.root.resolve("new.db")
        val db = open(file)
        assertEquals(listOf("Lodging", "Meals", "Other", "Transport"), db.categories().observeAll().first().map { it.name })
        // A category the user deletes stays gone.
        db.categories().delete(db.categories().observeAll().first().first { it.name == "Other" }.id)
        db.close()

        val again = open(file)
        assertEquals(listOf("Lodging", "Meals", "Transport"), again.categories().observeAll().first().map { it.name })
        again.close()
    }

    @Test
    fun aFileOfAnotherVersionWithoutAMigrationStillFails() = runTest {
        // A newer file, as after installing an older build over a newer one.
        val db = open(oldFile(version = 5))

        val failure = runCatching { db.accounts().observeAll().first() }.exceptionOrNull()
        assertTrue("$failure", failure is IllegalStateException || failure?.cause is IllegalStateException)
    }
}
