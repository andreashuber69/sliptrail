package app.sliptrail.data

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Opens a database as an older version of the app made it. Room compares the migrated tables with its own when it opens
 * them, so a migration that forgets a column, a key or an index fails here.
 */
class MigrationTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val driver = BundledSQLiteDriver()

    /** An empty database of version [version], made by the statements of its schema file. */
    private fun fileOfVersion(version: Int): File = folder.root.resolve("ledger-$version.db").also { file ->
        val schema = File("schemas/app.sliptrail.data.LedgerDatabase/$version.json").readText()
        driver.open(file.path).use { connection ->
            var table = ""
            for (match in Regex("\"(tableName|createSql)\": \"(.*)\"|\"(CREATE|INSERT)( .*)\"").findAll(schema)) {
                val (key, value, verb, rest) = match.destructured
                when (key) {
                    "tableName" -> table = value
                    "createSql" -> connection.execSQL(value.replace("\${TABLE_NAME}", table))
                    else -> connection.execSQL(verb + rest)
                }
            }
            connection.execSQL("PRAGMA user_version = $version")
        }
    }

    /** The rows of [table], each as its columns by name. */
    private fun SQLiteConnection.rows(table: String): List<Map<String, String?>> = prepare("SELECT * FROM $table").use { row ->
        buildList { while (row.step()) add((0 until row.getColumnCount()).associate { row.getColumnName(it) to if (row.isNull(it)) null else row.getText(it) }) }
    }

    @Test
    fun version4KeepsEveryRowAndHasNothingToPayBack() = runTest {
        val file = fileOfVersion(4)
        val tables = listOf("Account", "Category", "Tag", "Expense", "ExpensePhoto", "ExpenseTag", "ExchangeRate")
        val before = driver.open(file.path).use { connection ->
            for (sql in listOf(
                "INSERT INTO Account VALUES (3, 'Work', 'CHF'), (5, 'Family', 'EUR')",
                "INSERT INTO Category VALUES (2, 'Lodging')",
                "INSERT INTO Tag VALUES (7, 'Trip to Bern')",
                "INSERT INTO Expense VALUES (11, 3, '2026-12-01', '18:22', 1250, 'EUR', '1/3', '0.9312', 0, 'Lunch with Ä', 'Café Ö', 2, " +
                    "'2026-12-01T17:22:41Z', '1.4.2', 44, 2, 1)",
                "INSERT INTO Expense VALUES (12, 5, '2026-12-02', NULL, 900, 'EUR', '1/1', NULL, 0, '', '', NULL, NULL, NULL, NULL, NULL, NULL)",
                "INSERT INTO ExpensePhoto VALUES (11, 0, 'photos/a.jpg', 'SUMME 12,50'), (11, 1, 'photos/b.jpg', NULL)",
                "INSERT INTO ExpenseTag VALUES (11, 7)",
                "INSERT INTO ExchangeRate VALUES ('2026-12-01', 'EUR', 'CHF', '0.9312')",
            )) {
                connection.execSQL(sql)
            }
            tables.associateWith { connection.rows(it) }
        }
        assertTrue("$before", before.values.none { it.isEmpty() })

        val db = databaseFile(file).setDriver(driver).withMigrations().build()

        assertEquals(5, db.schemaVersion())
        assertEquals(listOf(Account(5, "Family", "EUR", Tracking.OFF), Account(3, "Work", "CHF", Tracking.OFF)), db.accounts().observeAll().first())
        val expense = db.expenses().get(11)!!
        assertEquals(LocalDate.of(2026, 12, 1), expense.date)
        assertEquals("Café Ö", expense.merchant)
        assertEquals(listOf(null, null, false, false), listOf(expense.paidById, expense.reportId, expense.notReimbursed, expense.hidden))
        assertEquals(listOf(false, false), db.expenses().photos(11).map { it.removed })
        db.close()
        driver.open(file.path).use { connection ->
            for ((table, rows) in before) {
                assertEquals(table, rows, connection.rows(table).map { row -> row.filterKeys { it in rows.first() } })
            }
            assertEquals(listOf(mapOf("id" to "$USER_ID", "name" to "")), connection.rows("Person"))
            for (table in listOf("SubmittedReport", "Payback", "PaybackExpense")) assertEquals(table, emptyList<Any>(), connection.rows(table))
            assertEquals(emptyList<Any>(), connection.rows("pragma_foreign_key_check"))
        }
    }

    @Test
    fun aMigratedDatabaseHasTheTablesOfANewOne() = runTest {
        val migrated = fileOfVersion(4)
        databaseFile(migrated).setDriver(driver).withMigrations().build().apply { schemaVersion(); close() }
        val new = fileOfVersion(5)

        // Room compares no sort rules (NOCASE), which are in the columns of the indexes.
        fun File.tables() = driver.open(path).use { connection ->
            TABLES.associateWith { table ->
                val indexes = connection.rows("pragma_index_list('$table')").map { it - "seq" }
                listOf(
                    connection.rows("pragma_table_info('$table')").map { it - "cid" }.toSet(),
                    connection.rows("pragma_foreign_key_list('$table')").map { it - "id" }.toSet(),
                    indexes.map { index -> index to connection.rows("pragma_index_xinfo('${index["name"]}')").map { it - "cid" } }.toSet(),
                )
            }
        }
        assertEquals(new.tables(), migrated.tables())
    }

    @Test
    fun aVersion4FileWhoseCleanupACrashCutShortOpens() = runTest {
        val file = fileOfVersion(4)
        // As version 4 left it after dropping the data of v1.0.x, before it added the first rows.
        driver.open(file.path).use { it.execSQL("CREATE TABLE dropped_old_version (x)") }

        val db = databaseFile(file).setDriver(driver).withMigrations().allowDroppingOldVersions(folder.root.resolve("photos"), listOf("Meals")).build()

        assertEquals(listOf("Meals"), db.categories().observeAll().first().map { it.name })
        assertEquals(listOf(mapOf("id" to "$USER_ID", "name" to "")), db.rows().getValue("Person"))
        db.close()
    }
}
