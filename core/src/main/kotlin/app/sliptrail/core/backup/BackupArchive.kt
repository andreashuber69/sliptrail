package app.sliptrail.core.backup

import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// A backup is a ZIP of the manifest, then the database, then the photos, in this order, so that a restore can
// refuse a backup it cannot read before it has unpacked the photos.
private const val MANIFEST = "manifest.txt"
private const val DATABASE = "ledger.db"
private const val MANIFEST_LIMIT = 4096

// The photos' names in the app's files directory: `photos/<name>`, a name without a path in it.
private val photoPath = Regex("photos/[A-Za-z0-9_-][A-Za-z0-9._-]*")

/** What [writeBackup] put in the ZIP: [missingPhotos] are photos that expenses refer to but that are gone or unreadable. */
data class BackupContents(val photos: Int, val missingPhotos: Int)

/**
 * Writes the backup ZIP to [out] and closes it: the [manifest], the database file [database], and the photos at
 * [photoPaths] (relative to [filesDir]). Files that nobody refers to are not part of it.
 */
fun writeBackup(out: OutputStream, manifest: BackupManifest, database: File, photoPaths: Collection<String>, filesDir: File): BackupContents {
    var photos = 0
    var missing = 0
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(manifest.toText().toByteArray(Charsets.UTF_8))
        zip.putNextEntry(ZipEntry(DATABASE))
        database.inputStream().use { it.copyTo(zip) }
        zip.closeEntry() // setLevel applies to the next entries, but on Android 13 it broke the one still open
        zip.setLevel(Deflater.NO_COMPRESSION) // JPEG does not shrink any more
        for (path in photoPaths.distinct()) {
            val input = if (photoPath.matches(path)) runCatching { filesDir.resolve(path).inputStream() }.getOrNull() else null
            if (input == null) {
                missing++
                continue
            }
            input.use {
                zip.putNextEntry(ZipEntry(path))
                it.copyTo(zip)
            }
            photos++
        }
    }
    return BackupContents(photos, missing)
}

/** What [readBackup] added to the files directory; [discard] takes the photos out again. */
class RestoredBackup(val manifest: BackupManifest, private val added: List<File>) {
    fun discard() {
        added.forEach(File::delete)
    }
}

/**
 * Unpacks the backup ZIP from [input] and closes it: the database goes to the file [database], the photos to `photos/`
 * in [filesDir], except those that are there already (a photo never changes once it is saved). [check] sees the manifest
 * before anything else is unpacked and throws a [BackupException] to refuse the backup. When anything fails, nothing is left behind.
 */
fun readBackup(input: InputStream, filesDir: File, database: File, check: (BackupManifest) -> Unit): RestoredBackup {
    val added = mutableListOf<File>()
    try {
        var manifest: BackupManifest? = null
        var hasDatabase = false
        ZipInputStream(input).use { zip ->
            while (true) {
                val name = (zip.nextEntry ?: break).name
                val current = manifest
                when {
                    current == null -> {
                        if (name != MANIFEST) throw BackupException(NOT_A_BACKUP)
                        manifest = BackupManifest.parse(String(zip.readNBytes(MANIFEST_LIMIT), Charsets.UTF_8)).also(check)
                    }
                    name == DATABASE -> {
                        database.outputStream().use { zip.copyTo(it) }
                        hasDatabase = true
                    }
                    photoPath.matches(name) -> filesDir.resolve(name).let { target ->
                        if (!target.exists()) {
                            target.parentFile.mkdirs()
                            val part = File(target.path + ".part")
                            try {
                                part.outputStream().use { zip.copyTo(it) }
                                if (!part.renameTo(target)) throw IOException("Cannot save ${target.name}")
                                added += target
                            } finally {
                                part.delete()
                            }
                        }
                    }
                    else -> throw BackupException(NOT_A_BACKUP)
                }
            }
        }
        val read = manifest
        if (read == null || !hasDatabase) throw BackupException(NOT_A_BACKUP)
        return RestoredBackup(read, added)
    } catch (e: Throwable) {
        added.forEach(File::delete)
        database.delete()
        throw if (e is ZipException || e is EOFException) BackupException(NOT_A_BACKUP, e) else e
    }
}
