package app.sliptrail.data

import androidx.room3.PooledConnection
import androidx.room3.RoomDatabase
import androidx.room3.executeSQL
import androidx.room3.immediateTransaction
import androidx.room3.useReaderConnection
import androidx.room3.useWriterConnection
import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import app.sliptrail.core.backup.checkSchema
import java.io.File

/** Every table that holds data, parents before children. A test checks that none is missing. */
internal val TABLES = listOf("Account", "Category", "Tag", "Expense", "ExpensePhoto", "ExpenseTag", "ExchangeRate")

/** The schema version, which Room keeps in `PRAGMA user_version`. */
suspend fun RoomDatabase.schemaVersion(): Int =
    useReaderConnection { it.usePrepared("PRAGMA user_version") { statement -> statement.step(); statement.getLong(0).toInt() } }

/** Writes a consistent copy of the whole database to [file], which must not exist yet. Its schema version is kept. */
suspend fun RoomDatabase.snapshotTo(file: File) {
    useWriterConnection { it.usePrepared("VACUUM INTO ?") { statement -> statement.bindText(1, file.path); statement.step() } }
}

/**
 * Replaces all rows with those of the database in [file], which [driver] opens: all or nothing, so that a failure
 * leaves the data as it was. The rows are copied one by one instead of attaching the file, because attached
 * databases and Android's connection pool in write-ahead mode do not go together. A backup of another schema
 * version is refused; the first migration has to open the file with Room, which migrates it, before it comes here.
 * Observers of the tables are notified when it is done.
 */
suspend fun RoomDatabase.replaceContentWith(file: File, driver: SQLiteDriver) {
    driver.open(file.path).use { source ->
        checkSchema(source.prepare("PRAGMA user_version").use { it.step(); it.getLong(0).toInt() }, schemaVersion())
        useWriterConnection { target ->
            target.immediateTransaction {
                for (table in TABLES.reversed()) executeSQL("DELETE FROM $table")
                for (table in TABLES) copyRows(source, this, table)
            }
        }
    }
}

private suspend fun copyRows(source: SQLiteConnection, target: PooledConnection, table: String) {
    // The target's own column names, so that the order of columns in the file doesn't matter.
    val columns = target.usePrepared("PRAGMA table_info($table)") { statement -> buildList { while (statement.step()) add(statement.getText(1)) } }
    val names = columns.joinToString { "\"$it\"" }
    source.prepare("SELECT $names FROM $table").use { read ->
        target.usePrepared("INSERT INTO $table ($names) VALUES (${columns.joinToString { "?" }})") { write ->
            while (read.step()) {
                for (index in columns.indices) {
                    when (read.getColumnType(index)) {
                        SQLITE_DATA_INTEGER -> write.bindLong(index + 1, read.getLong(index))
                        SQLITE_DATA_FLOAT -> write.bindDouble(index + 1, read.getDouble(index))
                        SQLITE_DATA_TEXT -> write.bindText(index + 1, read.getText(index))
                        SQLITE_DATA_BLOB -> write.bindBlob(index + 1, read.getBlob(index))
                        else -> write.bindNull(index + 1)
                    }
                }
                write.step()
                write.reset()
            }
        }
    }
}
