package ledger.receipt.data

import androidx.room3.useReaderConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import ledger.receipt.core.backup.BackupException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DatabaseCopyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val driver = BundledSQLiteDriver()

    /** Runs [sql] on the database file itself, as a backup that someone changed. */
    private fun File.execute(sql: String) {
        driver.open(path).use { connection -> connection.prepare(sql).use { it.step() } }
    }

    private suspend fun LedgerDatabase.snapshot(): File = folder.newFolder().resolve("copy.db").also { snapshotTo(it) }

    @Test
    fun theListOfTablesIsComplete() = runTest {
        val tables = testDatabase().useReaderConnection { connection ->
            connection.usePrepared("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'room_%'") {
                buildSet { while (it.step()) add(it.getText(0)) }
            }
        }
        assertEquals(tables, TABLES.toSet())
    }

    @Test
    fun aSnapshotHasTheRowsAndTheSchemaVersion() = runTest {
        val source = testDatabase().apply { addSampleData() }
        val file = source.snapshot()
        driver.open(file.path).use { copy ->
            assertEquals(source.schemaVersion().toLong(), copy.prepare("PRAGMA user_version").use { it.step(); it.getLong(0) })
            assertEquals(4L, copy.prepare("SELECT COUNT(*) FROM Expense").use { it.step(); it.getLong(0) })
        }
    }

    @Test
    fun replacingTakesEveryRowAndKeepsTheIds() = runTest {
        val source = testDatabase().apply { addSampleData(photoPath = "photos/a.jpg") }
        val target = testDatabase().apply { newAccount("Old", "SEK").also { expenses().insert(expense(it)) } }
        assertNotEquals(source.content(), target.content())

        target.replaceContentWith(source.snapshot(), driver)

        assertEquals(source.content(), target.content())
        // New rows go on after the restored ones.
        val restoredMax = target.accounts().observeAll().first().maxOf { it.id }
        assertTrue(target.accounts().insert(Account(name = "New", currency = "EUR")) > restoredMax)
    }

    @Test
    fun replacingAnEmptyDatabaseAndWithAnEmptyOneWorks() = runTest {
        val full = testDatabase().apply { addSampleData() }
        val empty = testDatabase()
        empty.replaceContentWith(full.snapshot(), driver)
        assertEquals(full.content(), empty.content())
        empty.replaceContentWith(testDatabase().snapshot(), driver)
        assertEquals(testDatabase().content(), empty.content())
    }

    @Test
    fun refusesAnotherSchemaVersionAndChangesNothing() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        val file = testDatabase().apply { addSampleData(); newAccount("Extra") }.snapshot()
        file.execute("PRAGMA user_version = ${target.schemaVersion() + 1}")
        assertFailsWith<BackupException> { target.replaceContentWith(file, driver) }
        file.execute("PRAGMA user_version = ${target.schemaVersion() - 1}")
        assertFailsWith<BackupException> { target.replaceContentWith(file, driver) }
        assertEquals(before, target.content())
    }

    @Test
    fun aFailureHalfWayRollsEverythingBack() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        // Accounts and expenses copy fine, then the last table fails.
        val file = testDatabase().apply { addSampleData(); newAccount("Extra") }.snapshot().also { it.execute("DROP TABLE ExchangeRate") }
        assertFailsWith<Exception> { target.replaceContentWith(file, driver) }
        assertEquals(before, target.content())
        // The database is still in working order.
        target.newAccount("After")
        assertEquals(3, target.accounts().observeAll().first().size)
    }

    @Test
    fun aFileThatIsNoDatabaseIsRefusedAndChangesNothing() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        val file = folder.newFile("junk.db").apply { writeText("this is not a database ".repeat(100)) }
        assertFailsWith<Exception> { target.replaceContentWith(file, driver) }
        assertEquals(before, target.content())
    }
}
