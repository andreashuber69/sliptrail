package app.sliptrail.backup

import androidx.sqlite.SQLiteDriver
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import app.sliptrail.core.backup.BACKUP_FORMAT
import app.sliptrail.core.backup.BackupManifest
import app.sliptrail.core.backup.readBackup
import app.sliptrail.core.backup.writeBackup
import app.sliptrail.data.LedgerDatabase
import app.sliptrail.data.replaceContentWith
import app.sliptrail.data.schemaVersion
import app.sliptrail.data.snapshotTo

/** What a backup or a restore handled. [missingPhotos] are photos that expenses refer to but that are not there. */
data class BackupSummary(val expenses: Int, val photos: Int, val missingPhotos: Int)

/**
 * Backs up the database and the photos to a ZIP, and restores them from one, replacing what is there. The ZIP holds
 * a consistent copy of the database and the photos that expenses refer to; photos that nothing refers to stay out.
 * [driver] opens the database file inside a backup, [cacheDir] is where a copy of it waits meanwhile.
 */
class LedgerBackup(
    private val database: LedgerDatabase,
    private val filesDir: File,
    cacheDir: File,
    private val appVersion: String,
    private val driver: SQLiteDriver,
) {
    private val workDir = cacheDir.resolve("backup")
    private val one = Mutex()

    /** Writes the backup to [out] and closes it. */
    suspend fun create(out: OutputStream): BackupSummary = withContext(Dispatchers.IO) {
        one.withLock {
            withWorkFile { copy ->
                database.snapshotTo(copy)
                val manifest = BackupManifest(BACKUP_FORMAT, database.schemaVersion(), appVersion, Instant.now())
                val expenses = database.expenses()
                val contents = writeBackup(out, manifest, copy, expenses.photoPaths(), filesDir)
                BackupSummary(expenses.count(), contents.photos, contents.missingPhotos)
            }
        }
    }

    /**
     * Replaces all accounts, expenses and photos with those in the backup that [input] reads, and closes it. A backup
     * that cannot be restored throws a [app.sliptrail.core.backup.BackupException] and changes nothing.
     */
    suspend fun restore(input: InputStream): BackupSummary = withContext(Dispatchers.IO) {
        one.withLock {
            withWorkFile { copy ->
                val schema = database.schemaVersion()
                val restored = readBackup(input, filesDir, copy) { it.check(schema) }
                val expenses = database.expenses()
                val before = expenses.photoPaths()
                try {
                    database.replaceContentWith(copy, driver)
                } catch (e: Throwable) {
                    restored.discard()
                    throw e
                }
                val after = expenses.photoPaths()
                // Photos of the expenses that are gone. Others that nothing refers to are none of our business.
                (before - after.toSet()).forEach(::deletePhoto)
                BackupSummary(expenses.count(), after.count { filesDir.resolve(it).isFile }, after.count { !filesDir.resolve(it).isFile })
            }
        }
    }

    /** Runs [block] with the file that a copy of the database goes to, and removes everything of it afterwards. */
    private suspend fun <T> withWorkFile(block: suspend (File) -> T): T {
        workDir.deleteRecursively()
        workDir.mkdirs()
        try {
            return block(workDir.resolve("ledger.db"))
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun deletePhoto(path: String) {
        val file = filesDir.resolve(path).normalize()
        if (file.startsWith(filesDir.normalize())) file.delete()
    }
}
