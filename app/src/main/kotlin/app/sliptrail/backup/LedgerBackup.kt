package app.sliptrail.backup

import androidx.sqlite.SQLiteDriver
import app.sliptrail.core.backup.BACKUP_FORMAT
import app.sliptrail.core.backup.BackupManifest
import app.sliptrail.core.backup.PasswordRequiredException
import app.sliptrail.core.backup.RestoredBackup
import app.sliptrail.core.backup.decryptBackup
import app.sliptrail.core.backup.encryptBackup
import app.sliptrail.core.backup.isEncryptedBackup
import app.sliptrail.core.backup.readBackup
import app.sliptrail.core.backup.writeBackup
import app.sliptrail.data.DatabaseBuilder
import app.sliptrail.data.LedgerDatabase
import app.sliptrail.data.deletePhoto
import app.sliptrail.data.replaceContentWith
import app.sliptrail.data.schemaVersion
import app.sliptrail.data.snapshotTo
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What a backup or a restore handled. [missingPhotos] are photos that expenses refer to but that are not there. */
data class BackupSummary(val expenses: Int, val photos: Int, val missingPhotos: Int)

/**
 * Backs up the database and the photos to a ZIP, and restores them from one, replacing what is there. The ZIP holds
 * a consistent copy of the database and the photos that expenses refer to; photos that nothing refers to stay out.
 * With a password the ZIP is sealed in an envelope on its way out, and a restore opens it first, into a file in the cache.
 * [driver] opens the database file inside a backup and [builder] builds Room's database for it, which migrates an older
 * one; [cacheDir] is where a copy of it waits meanwhile.
 */
class LedgerBackup(
    private val database: LedgerDatabase,
    private val filesDir: File,
    cacheDir: File,
    private val appVersion: String,
    private val driver: SQLiteDriver,
    private val builder: DatabaseBuilder,
) {
    private val workDir = cacheDir.resolve("backup")
    private val one = Mutex()

    /** Writes the backup to [out] and closes it; encrypted with [password] unless that is null. */
    suspend fun create(out: OutputStream, password: String? = null): BackupSummary = withContext(Dispatchers.IO) {
        one.withLock {
            withWorkFile { copy ->
                database.snapshotTo(copy)
                val manifest = BackupManifest(BACKUP_FORMAT, database.schemaVersion(), appVersion, Instant.now())
                val expenses = database.expenses()
                val contents = writeBackup(if (password == null) out else encryptBackup(out, password), manifest, copy, expenses.photoPaths(), filesDir)
                BackupSummary(expenses.count(), contents.photos, contents.missingPhotos)
            }
        }
    }

    /**
     * Replaces all accounts, expenses and photos with those in the backup that [input] reads, and closes it. A backup
     * that cannot be restored throws a [app.sliptrail.core.backup.BackupException] and changes nothing; an encrypted one
     * throws a [PasswordRequiredException] if [password] is null, and a [app.sliptrail.core.backup.WrongPasswordException]
     * if it is wrong. A [password] for a backup that is not encrypted is not used.
     */
    suspend fun restore(input: InputStream, password: String? = null): BackupSummary = withContext(Dispatchers.IO) {
        one.withLock {
            withWorkFile { copy ->
                val restored = unpack(input, password, copy)
                val expenses = database.expenses()
                val before = expenses.photoPaths()
                try {
                    database.replaceContentWith(copy, driver, builder)
                } catch (e: Throwable) {
                    restored.discard()
                    throw e
                }
                val after = expenses.photoPaths()
                // Photos of the expenses that are gone. Others that nothing refers to are none of our business.
                (before - after.toSet()).forEach { deletePhoto(filesDir, it) }
                BackupSummary(expenses.count(), after.count { filesDir.resolve(it).isFile }, after.count { !filesDir.resolve(it).isFile })
            }
        }
    }

    // An encrypted backup is opened completely before the usual restore starts, so that a damaged or cut-off one is found
    // without anything unpacked; the ZIP in the cache is deleted as soon as it is read.
    private suspend fun unpack(input: InputStream, password: String?, copy: File): RestoredBackup {
        val schema = database.schemaVersion()
        val stream = BufferedInputStream(input)
        if (!isEncryptedBackup(stream)) return readBackup(stream, filesDir, copy) { it.check(schema) }
        if (password == null) {
            stream.close()
            throw PasswordRequiredException()
        }
        val zip = workDir.resolve("backup.zip")
        try {
            decryptBackup(stream, password, zip)
            return readBackup(zip.inputStream().buffered(), filesDir, copy) { it.check(schema) }
        } finally {
            zip.delete()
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
}
