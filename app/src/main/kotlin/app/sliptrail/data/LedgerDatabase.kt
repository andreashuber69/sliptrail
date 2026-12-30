package app.sliptrail.data

import androidx.room3.ColumnTypeConverters
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import java.io.File

/**
 * Version 1 had no receipt share and version 2 no scan record; only test builds before 1.0 had them. Version 3 is the
 * schema of v1.0.x, with one photo per expense and no merchant, categories or tags. Their data is dropped instead of
 * migrated, as the owner chose (2026-12-16): such a file is emptied when it is opened, and then the photo files in
 * [photosDir], which nothing refers to any more, are deleted and the first rows added, as in a new database.
 * Any other version without a migration still fails instead of losing data.
 */
fun RoomDatabase.Builder<LedgerDatabase>.allowDroppingOldVersions(photosDir: File, starters: List<String>) =
    fallbackToDestructiveMigrationFrom(true, 1, 2, 3).addCallback(DroppedVersion(photosDir, starters))

/**
 * Gives a new database its first rows: the user ([USER_ID]) and the categories named [starters], once: a category that
 * the user deletes stays gone.
 */
fun RoomDatabase.Builder<LedgerDatabase>.withFirstRows(starters: List<String>) = addCallback(FirstRows(starters))

private class FirstRows(private val starters: List<String>) : RoomDatabase.Callback() {
    // Runs in the transaction that creates the tables.
    override suspend fun onCreate(connection: SQLiteConnection) = connection.insertFirstRows(starters)
}

/** Every migration there is, for the app's own database and for the one in a backup. */
fun RoomDatabase.Builder<LedgerDatabase>.withMigrations() = addMigrations(MIGRATION_4_5)

/**
 * Version 5 keeps track of who has to be paid back (#321). Every row that is there gets the values that mean "the account
 * paid, nothing to pay back". The statements are those of the schema files, which Room compares the result with.
 */
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override suspend fun migrate(connection: SQLiteConnection) {
        for (sql in listOf(
            "CREATE TABLE `Person` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL COLLATE NOCASE)",
            "CREATE UNIQUE INDEX `index_Person_name` ON `Person` (`name`)",
            "CREATE TABLE `SubmittedReport` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `accountId` INTEGER NOT NULL, `date` TEXT NOT NULL, " +
                "`totalMinor` INTEGER NOT NULL, `state` TEXT NOT NULL, `resubmitted` INTEGER NOT NULL, " +
                "FOREIGN KEY(`accountId`) REFERENCES `Account`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX `index_SubmittedReport_accountId` ON `SubmittedReport` (`accountId`)",
            "CREATE TABLE `Payback` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `accountId` INTEGER NOT NULL, `date` TEXT NOT NULL, `fromId` INTEGER, " +
                "`toId` INTEGER NOT NULL, `totalMinor` INTEGER NOT NULL, `reportId` INTEGER, " +
                "FOREIGN KEY(`accountId`) REFERENCES `Account`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`fromId`) REFERENCES `Person`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , " +
                "FOREIGN KEY(`toId`) REFERENCES `Person`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , " +
                "FOREIGN KEY(`reportId`) REFERENCES `SubmittedReport`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX `index_Payback_accountId` ON `Payback` (`accountId`)",
            "CREATE INDEX `index_Payback_fromId` ON `Payback` (`fromId`)",
            "CREATE INDEX `index_Payback_toId` ON `Payback` (`toId`)",
            "CREATE UNIQUE INDEX `index_Payback_reportId` ON `Payback` (`reportId`)",
            "CREATE TABLE `PaybackExpense` (`paybackId` INTEGER NOT NULL, `expenseId` INTEGER NOT NULL, PRIMARY KEY(`paybackId`, `expenseId`), " +
                "FOREIGN KEY(`paybackId`) REFERENCES `Payback`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`expenseId`) REFERENCES `Expense`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX `index_PaybackExpense_expenseId` ON `PaybackExpense` (`expenseId`)",
            "ALTER TABLE `Account` ADD COLUMN `tracking` TEXT NOT NULL DEFAULT 'OFF'",
            "ALTER TABLE `Expense` ADD COLUMN `paidById` INTEGER REFERENCES `Person`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT",
            "ALTER TABLE `Expense` ADD COLUMN `reportId` INTEGER REFERENCES `SubmittedReport`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL",
            "ALTER TABLE `Expense` ADD COLUMN `notReimbursed` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `Expense` ADD COLUMN `hidden` INTEGER NOT NULL DEFAULT 0",
            "CREATE INDEX `index_Expense_paidById` ON `Expense` (`paidById`)",
            "CREATE INDEX `index_Expense_reportId` ON `Expense` (`reportId`)",
            "ALTER TABLE `ExpensePhoto` ADD COLUMN `removed` INTEGER NOT NULL DEFAULT 0",
            INSERT_USER,
        )) {
            connection.execSQL(sql)
        }
    }
}

private class DroppedVersion(private val photosDir: File, private val starters: List<String>) : RoomDatabase.Callback() {
    // Room calls this after dropping the old tables and before creating the new ones, inside the transaction that
    // drops them. The marker commits with the drop, and the rest waits for onOpen, which comes after the commit: no
    // photo is deleted while the old data could still come back, and work that a crash cut short is done on the next
    // open.
    override suspend fun onDestructiveMigration(connection: SQLiteConnection) = connection.execSQL("CREATE TABLE $DROPPED (x)")

    override suspend fun onOpen(connection: SQLiteConnection) {
        val marked = connection.prepare("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = '$DROPPED'").use { it.step() }
        if (!marked) return
        // Deleting again after a crash does no harm.
        photosDir.listFiles()?.filter { it.isFile }?.forEach { it.delete() }
        connection.execSQL("BEGIN IMMEDIATE TRANSACTION")
        try {
            connection.insertFirstRows(starters)
            connection.execSQL("DROP TABLE $DROPPED")
            connection.execSQL("END TRANSACTION")
        } catch (e: Throwable) {
            connection.execSQL("ROLLBACK TRANSACTION")
            throw e
        }
    }
}

/** A table that exists from the drop of an old version until the photos are deleted and the first rows added. */
private const val DROPPED = "dropped_old_version"

/** The user's row is there already when the migration added it to a database whose first rows [DroppedVersion] still has to add. */
private const val INSERT_USER = "INSERT OR IGNORE INTO `Person` (`id`, `name`) VALUES ($USER_ID, '')"

private fun SQLiteConnection.insertFirstRows(starters: List<String>) {
    execSQL(INSERT_USER)
    prepare("INSERT INTO Category (name) VALUES (?)").use { insert ->
        for (name in starters) {
            insert.bindText(1, name)
            insert.step()
            insert.reset()
        }
    }
}

@Database(
    entities = [
        Account::class, Category::class, Tag::class, Expense::class, ExpensePhoto::class, ExpenseTag::class, ExchangeRate::class,
        Person::class, SubmittedReport::class, Payback::class, PaybackExpense::class,
    ],
    version = 5,
)
@ColumnTypeConverters(Converters::class)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun accounts(): AccountDao

    abstract fun categories(): CategoryDao

    abstract fun tags(): TagDao

    abstract fun expenses(): ExpenseDao

    abstract fun exchangeRates(): ExchangeRateDao

    abstract fun people(): PersonDao

    abstract fun reimbursements(): ReimbursementDao
}
