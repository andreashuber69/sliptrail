package app.sliptrail.backup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.core.backup.BACKUP_FORMAT
import app.sliptrail.core.backup.BackupException
import app.sliptrail.core.backup.BackupManifest
import app.sliptrail.core.backup.writeBackup
import app.sliptrail.data.LedgerDatabase
import app.sliptrail.data.addSampleData
import app.sliptrail.data.assertFailsWith
import app.sliptrail.data.content
import app.sliptrail.data.schemaVersion
import app.sliptrail.data.testDatabase
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LedgerBackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    /** A phone: its database, its files and the backup that works on them. */
    private inner class Phone(name: String) {
        val db: LedgerDatabase = testDatabase()
        val files: File = folder.newFolder(name, "files")
        val cache: File = folder.newFolder(name, "cache")
        val backup = LedgerBackup(db, files, cache, "0.2.1", BundledSQLiteDriver())

        fun photo(path: String, content: String) = files.resolve(path).apply { parentFile.mkdirs() }.writeText(content)

        fun photoFiles() = files.resolve("photos").list().orEmpty().sorted()

        suspend fun backedUp(): ByteArray = ByteArrayOutputStream().also { backup.create(it) }.toByteArray()

        suspend fun restore(bytes: ByteArray) = backup.restore(ByteArrayInputStream(bytes))
    }

    @Test
    fun aRoundTripRestoresIdenticalData() = runTest {
        val source = Phone("source").apply {
            db.addSampleData(photoPath = "photos/a.jpg")
            photo("photos/a.jpg", "photo a")
            photo("photos/orphan.jpg", "nobody refers to it")
        }
        val target = Phone("target").apply {
            db.addSampleData(photoPath = "photos/old.jpg")
            photo("photos/old.jpg", "an old photo")
        }
        val out = ByteArrayOutputStream()
        assertEquals(BackupSummary(expenses = 4, photos = 1, missingPhotos = 0), source.backup.create(out))

        assertEquals(BackupSummary(expenses = 4, photos = 1, missingPhotos = 0), target.restore(out.toByteArray()))

        assertEquals(source.db.content(), target.db.content())
        // The photo comes along, the orphan stays out, and the photo of a replaced expense is gone.
        assertEquals(listOf("a.jpg"), target.photoFiles())
        assertEquals("photo a", target.files.resolve("photos/a.jpg").readText())
        assertFalse(target.cache.resolve("backup").exists())
        assertFalse(source.cache.resolve("backup").exists())
    }

    @Test
    fun aFreshPhoneTakesABackup() = runTest {
        val source = Phone("source").apply {
            db.addSampleData(photoPath = "photos/a.jpg")
            photo("photos/a.jpg", "photo a")
        }
        val fresh = Phone("fresh")
        fresh.restore(source.backedUp())
        assertEquals(source.db.content(), fresh.db.content())
        assertEquals(listOf("a.jpg"), fresh.photoFiles())
    }

    @Test
    fun restoringOnTheSamePhoneKeepsItsPhotos() = runTest {
        val phone = Phone("phone").apply {
            db.addSampleData(photoPath = "photos/a.jpg")
            photo("photos/a.jpg", "photo a")
        }
        val bytes = phone.backedUp()
        val before = phone.db.content()
        phone.restore(bytes)
        assertEquals(before, phone.db.content())
        assertEquals("photo a", phone.files.resolve("photos/a.jpg").readText())
    }

    @Test
    fun aPhotoThatIsGoneIsCountedAndTheExpenseStays() = runTest {
        val source = Phone("source").apply { db.addSampleData(photoPath = "photos/gone.jpg") }
        val bytes = ByteArrayOutputStream()
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 1), source.backup.create(bytes))

        val target = Phone("target")
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 1), target.restore(bytes.toByteArray()))
        assertEquals(source.db.content(), target.db.content())
    }

    @Test
    fun somethingThatIsNoBackupChangesNothing() = runTest {
        val target = Phone("target").apply { db.addSampleData(photoPath = "photos/old.jpg"); photo("photos/old.jpg", "old") }
        val before = target.db.content()
        for (junk in listOf(ByteArray(0), "not a zip".toByteArray(), ByteArray(3000) { it.toByte() })) {
            assertFailsWith<BackupException> { target.restore(junk) }
        }
        assertEquals(before, target.db.content())
        assertEquals(listOf("old.jpg"), target.photoFiles())
        assertFalse(target.cache.resolve("backup").exists())
    }

    @Test
    fun aBackupOfAnotherSchemaIsRefusedBeforeAnythingIsUnpacked() = runTest {
        val target = Phone("target").apply { db.addSampleData() }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val database = folder.newFile("other.db").apply { writeText("rows") }
        val newer = BackupManifest(BACKUP_FORMAT, target.db.schemaVersion() + 1, "9.9", Instant.now())
        val bytes = ByteArrayOutputStream().also { writeBackup(it, newer, database, listOf("photos/a.jpg"), source.files) }.toByteArray()

        val problem = runCatching { target.restore(bytes) }.exceptionOrNull()
        assertTrue("$problem", problem is BackupException && "newer" in problem.message.orEmpty())
        assertEquals(before, target.db.content())
        assertEquals(emptyList<String>(), target.photoFiles())
    }

    @Test
    fun aBackupFromBeforeTheScanRecordIsRefusedBeforeAnythingIsUnpacked() = runTest {
        val target = Phone("target").apply { db.addSampleData() }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val database = folder.newFile("old.db").apply { writeText("rows") }
        // As the test builds up to 0.4.5 wrote them: schema 2 has no migration to 3.
        val old = BackupManifest(2, 2, "0.4.5", Instant.now())
        val bytes = ByteArrayOutputStream().also { writeBackup(it, old, database, listOf("photos/a.jpg"), source.files) }.toByteArray()

        val problem = runCatching { target.restore(bytes) }.exceptionOrNull()
        assertTrue("$problem", problem is BackupException && "older" in problem.message.orEmpty())
        assertEquals(before, target.db.content())
        assertEquals(emptyList<String>(), target.photoFiles())
    }

    @Test
    fun aBackupOfAnOlderFormatIsRefusedEvenWithTheCurrentSchema() = runTest {
        val target = Phone("target").apply { db.addSampleData() }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val database = folder.newFile("other.db").apply { writeText("rows") }
        val older = BackupManifest(1, target.db.schemaVersion(), "0.3.0", Instant.now())
        val bytes = ByteArrayOutputStream().also { writeBackup(it, older, database, listOf("photos/a.jpg"), source.files) }.toByteArray()

        val problem = runCatching { target.restore(bytes) }.exceptionOrNull()
        assertTrue("$problem", problem is BackupException && "older" in problem.message.orEmpty())
        assertEquals(before, target.db.content())
        assertEquals(emptyList<String>(), target.photoFiles())
    }

    @Test
    fun aDamagedDatabaseInTheBackupChangesNothingAndLeavesNoPhotos() = runTest {
        val target = Phone("target").apply { db.addSampleData(photoPath = "photos/old.jpg"); photo("photos/old.jpg", "old") }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val damaged = folder.newFile("damaged.db").apply { writeText("this is not a database ".repeat(100)) }
        val manifest = BackupManifest(BACKUP_FORMAT, target.db.schemaVersion(), "0.2.1", Instant.now())
        val bytes = ByteArrayOutputStream().also { writeBackup(it, manifest, damaged, listOf("photos/a.jpg"), source.files) }.toByteArray()

        assertFailsWith<Exception> { target.restore(bytes) }
        assertEquals(before, target.db.content())
        assertEquals(listOf("old.jpg"), target.photoFiles())
    }

    @Test
    fun theBackupIsAZipWithTheManifestFirst() = runTest {
        val phone = Phone("phone").apply { db.addSampleData() }
        val names = ZipInputStream(ByteArrayInputStream(phone.backedUp())).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name }.toList()
        }
        assertEquals(listOf("manifest.txt", "ledger.db"), names)
    }
}
