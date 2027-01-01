package app.sliptrail.data

import androidx.room3.useReaderConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.core.backup.BackupException
import app.sliptrail.core.backup.BackupProblem
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
        val source = testDatabase().apply { addSampleData("photos/a.jpg"); addSampleReimbursements() }
        assertTrue(source.rows().values.none { it.isEmpty() })
        val target = testDatabase().apply { newAccount("Old", "SEK").also { expenses().insert(expense(it)) } }
        assertNotEquals(source.content(), target.content())

        target.replaceContentWith(source.snapshot(), driver, ::databaseFile)

        assertEquals(source.rows(), target.rows())
        assertEquals(source.content(), target.content())
        // New rows go on after the restored ones.
        val restoredMax = target.accounts().observeAll().first().maxOf { it.id }
        assertTrue(target.accounts().insert(Account(name = "New", currency = "EUR")) > restoredMax)
    }

    @Test
    fun replacingAnEmptyDatabaseAndWithAnEmptyOneWorks() = runTest {
        val full = testDatabase().apply { addSampleData() }
        val empty = testDatabase()
        empty.replaceContentWith(full.snapshot(), driver, ::databaseFile)
        assertEquals(full.content(), empty.content())
        empty.replaceContentWith(testDatabase().snapshot(), driver, ::databaseFile)
        assertEquals(testDatabase().content(), empty.content())
    }

    @Test
    fun refusesAnotherSchemaVersionAndChangesNothing() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        val file = testDatabase().apply { addSampleData(); newAccount("Extra") }.snapshot()
        file.execute("PRAGMA user_version = ${target.schemaVersion() + 1}")
        assertFailsWith<BackupException> { target.replaceContentWith(file, driver, ::databaseFile) }
        file.execute("PRAGMA user_version = 3")
        assertFailsWith<BackupException> { target.replaceContentWith(file, driver, ::databaseFile) }
        assertEquals(before, target.content())
    }

    @Test
    fun aFailureHalfWayRollsEverythingBack() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        // Accounts and expenses copy fine, then the last table fails.
        val file = testDatabase().apply { addSampleData(); newAccount("Extra") }.snapshot().also { it.execute("DROP TABLE ExchangeRate") }
        assertFailsWith<Exception> { target.replaceContentWith(file, driver, ::databaseFile) }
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
        assertFailsWith<Exception> { target.replaceContentWith(file, driver, ::databaseFile) }
        assertEquals(before, target.content())
    }

    @Test
    fun aDatabaseWithoutItsTablesIsRefusedAndChangesNothing() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        val file = folder.root.resolve("no-tables.db").also { it.execute("PRAGMA user_version = ${target.schemaVersion()}") }
        assertFailsWith<Exception> { target.replaceContentWith(file, driver, ::databaseFile) }
        assertEquals(before, target.content())
    }

    @Test
    fun aDamagedDatabaseThatAndroidReplacesWithAnEmptyOneChangesNothing() = runTest {
        val target = testDatabase().apply { addSampleData() }
        val before = target.content()
        // Android finds the damage at the first look at the file, or only when Room opens it.
        for (found in 1..2) {
            val file = testDatabase().apply { addSampleData() }.snapshot()
            var opened = 0
            val android = object : SQLiteDriver {
                override fun open(fileName: String): SQLiteConnection {
                    if (++opened == found) file.delete()
                    return driver.open(fileName)
                }
            }
            val problem = runCatching { target.replaceContentWith(file, android, ::databaseFile) }.exceptionOrNull()
            assertTrue("$problem", problem is BackupException && problem.problem == BackupProblem.NOT_A_BACKUP)
            assertEquals(before, target.content())
        }
    }
}
