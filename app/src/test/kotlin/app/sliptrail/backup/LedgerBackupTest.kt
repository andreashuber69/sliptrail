package app.sliptrail.backup

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.core.backup.BACKUP_FORMAT
import app.sliptrail.core.backup.BackupException
import app.sliptrail.core.backup.BackupManifest
import app.sliptrail.core.backup.BackupProblem
import app.sliptrail.core.backup.PasswordRequiredException
import app.sliptrail.core.backup.WrongPasswordException
import app.sliptrail.core.backup.encryptBackup
import app.sliptrail.core.backup.writeBackup
import app.sliptrail.data.LedgerDatabase
import app.sliptrail.data.Tracking
import app.sliptrail.data.addSampleData
import app.sliptrail.data.addSampleReimbursements
import app.sliptrail.data.assertFailsWith
import app.sliptrail.data.content
import app.sliptrail.data.databaseFile
import app.sliptrail.data.rows
import app.sliptrail.data.schemaVersion
import app.sliptrail.data.testDatabase
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.ZipInputStream
import kotlinx.coroutines.flow.first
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
        val backup = LedgerBackup(db, files, cache, "0.2.1", BundledSQLiteDriver(), ::databaseFile)

        fun photo(path: String, content: String) = files.resolve(path).apply { parentFile.mkdirs() }.writeText(content)

        fun photoFiles() = files.resolve("photos").list().orEmpty().sorted()

        suspend fun backedUp(password: String? = null): ByteArray = ByteArrayOutputStream().also { backup.create(it, password) }.toByteArray()

        suspend fun restore(bytes: ByteArray, password: String? = null) = backup.restore(ByteArrayInputStream(bytes), password)
    }

    @Test
    fun aRoundTripRestoresIdenticalData() = runTest {
        val source = Phone("source").apply {
            db.addSampleData("photos/a.jpg")
            photo("photos/a.jpg", "photo a")
            photo("photos/orphan.jpg", "nobody refers to it")
        }
        val target = Phone("target").apply {
            db.addSampleData("photos/old.jpg")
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
            db.addSampleData("photos/a.jpg")
            photo("photos/a.jpg", "photo a")
        }
        val fresh = Phone("fresh")
        fresh.restore(source.backedUp())
        assertEquals(source.db.content(), fresh.db.content())
        assertEquals(listOf("a.jpg"), fresh.photoFiles())
    }

    @Test
    fun severalPagesCategoriesAndTagsSurviveIntoAFreshPhone() = runTest {
        val paths = listOf("photos/p1.jpg", "photos/p2.jpg", "photos/p3.jpg")
        val source = Phone("source").apply {
            db.addSampleData(*paths.toTypedArray())
            paths.forEach { photo(it, "file of $it") }
        }
        val fresh = Phone("fresh")
        // A fresh phone has all four starter categories; the backup has three, because the user deleted one.
        assertEquals(4, fresh.db.categories().observeAll().first().size)

        assertEquals(BackupSummary(expenses = 4, photos = 3, missingPhotos = 0), fresh.restore(source.backedUp()))

        assertEquals(source.db.content(), fresh.db.content())
        assertEquals(listOf("Gifts", "Lodging", "Meals", "Other"), fresh.db.categories().observeAll().first().map { it.name }.sorted())
        assertEquals(listOf("Q4", "Trip to Bern"), fresh.db.tags().observeAll().first().map { it.name }.sorted())
        val item = fresh.db.expenses().observeByAccount(fresh.db.accounts().observeAll().first().first().id).first().single()
        assertEquals("Café Ö", item.expense.merchant)
        assertEquals(paths, fresh.db.expenses().photoPaths())
        assertEquals(listOf("p1.jpg", "p2.jpg", "p3.jpg"), fresh.photoFiles())
        paths.forEach { assertEquals("file of $it", fresh.files.resolve(it).readText()) }
    }

    @Test
    fun aBackupOfSchema4Restores() = runTest {
        // The demo account of the flows, made by an app of schema 4.
        val target = Phone("target").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }

        val summary = target.restore(File("../maestro/data/report-data.zip").readBytes())

        assertEquals(99, summary.expenses)
        assertEquals(0, summary.missingPhotos)
        assertEquals(target.photoFiles().size, summary.photos)
        assertFalse("old.jpg" in target.photoFiles())
        val account = target.db.accounts().observeAll().first().single()
        assertEquals(Tracking.OFF, account.tracking)
        assertTrue(target.db.expenses().observeByAccount(account.id).first().all { it.expense.paidById == null })
    }

    @Test
    fun aPhotoThatWasRemovedOnPurposeIsNotMissing() = runTest {
        val source = Phone("source").apply { db.addSampleData("photos/a.jpg"); db.addSampleReimbursements() }
        val bytes = ByteArrayOutputStream()
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 0), source.backup.create(bytes))

        val target = Phone("target")
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 0), target.restore(bytes.toByteArray()))
        assertEquals(source.db.rows(), target.db.rows())
    }

    @Test
    fun aMissingPageIsCountedAndTheExpenseKeepsItsOtherPages() = runTest {
        val source = Phone("source").apply {
            db.addSampleData("photos/p1.jpg", "photos/p2.jpg", "photos/p3.jpg")
            photo("photos/p1.jpg", "one")
            photo("photos/p3.jpg", "three")
        }
        val target = Phone("target")
        val summary = target.restore(source.backedUp())

        assertEquals(BackupSummary(expenses = 4, photos = 2, missingPhotos = 1), summary)
        assertEquals(source.db.content(), target.db.content())
        assertEquals(listOf("photos/p1.jpg", "photos/p2.jpg", "photos/p3.jpg"), target.db.expenses().photoPaths())
        assertEquals(listOf("p1.jpg", "p3.jpg"), target.photoFiles())
    }

    @Test
    fun restoringReplacesTheFilesOfTheReplacedPages() = runTest {
        val source = Phone("source").apply {
            db.addSampleData("photos/new1.jpg", "photos/new2.jpg")
            photo("photos/new1.jpg", "n1")
            photo("photos/new2.jpg", "n2")
        }
        val target = Phone("target").apply {
            db.addSampleData("photos/old1.jpg", "photos/old2.jpg", "photos/old3.jpg")
            listOf("old1", "old2", "old3").forEach { photo("photos/$it.jpg", it) }
            photo("photos/orphan.jpg", "nobody refers to it")
        }
        target.restore(source.backedUp())
        assertEquals(listOf("new1.jpg", "new2.jpg", "orphan.jpg"), target.photoFiles())
    }

    @Test
    fun restoringOnTheSamePhoneKeepsItsPhotos() = runTest {
        val phone = Phone("phone").apply {
            db.addSampleData("photos/a.jpg")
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
        val source = Phone("source").apply { db.addSampleData("photos/gone.jpg") }
        val bytes = ByteArrayOutputStream()
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 1), source.backup.create(bytes))

        val target = Phone("target")
        assertEquals(BackupSummary(expenses = 4, photos = 0, missingPhotos = 1), target.restore(bytes.toByteArray()))
        assertEquals(source.db.content(), target.db.content())
    }

    @Test
    fun somethingThatIsNoBackupChangesNothing() = runTest {
        val target = Phone("target").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }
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
        assertTrue("$problem", problem is BackupException && problem.problem == BackupProblem.NEWER)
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
        assertTrue("$problem", problem is BackupException && problem.problem == BackupProblem.OLDER)
        assertEquals(before, target.db.content())
        assertEquals(emptyList<String>(), target.photoFiles())
    }

    @Test
    fun backupsOfOlderFormatsAreRefusedWhateverTheirSchema() = runTest {
        val target = Phone("target").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val database = folder.newFile("other.db").apply { writeText("rows") }
        // Format 1, format 2 with the current schema, and a v1.0.x backup: format 2, schema 3.
        for ((format, schema) in listOf(1 to target.db.schemaVersion(), 2 to target.db.schemaVersion(), 2 to 3)) {
            val older = BackupManifest(format, schema, "1.0.1", Instant.now())
            val bytes = ByteArrayOutputStream().also { writeBackup(it, older, database, listOf("photos/a.jpg"), source.files) }.toByteArray()

            val problem = runCatching { target.restore(bytes) }.exceptionOrNull()
            assertTrue("$problem", problem is BackupException && problem.problem == BackupProblem.OLDER)
            assertEquals(before, target.db.content())
            assertEquals(listOf("old.jpg"), target.photoFiles())
        }
    }

    @Test
    fun aDamagedDatabaseInTheBackupChangesNothingAndLeavesNoPhotos() = runTest {
        val target = Phone("target").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val damaged = folder.newFile("damaged.db").apply { writeText("this is not a database ".repeat(100)) }
        val manifest = BackupManifest(BACKUP_FORMAT, target.db.schemaVersion(), "0.2.1", Instant.now())
        val bytes = ByteArrayOutputStream().also { writeBackup(it, manifest, damaged, listOf("photos/a.jpg"), source.files) }.toByteArray()

        assertFailsWith<Exception> { target.restore(bytes) }
        assertEquals(before, target.db.content())
        assertEquals(listOf("old.jpg"), target.photoFiles())
    }

    /** A phone with a photo of 250 KB, so that the envelope of its backup has four chunks or more. */
    private suspend fun phoneWithBigPhoto(name: String) = Phone(name).apply {
        db.addSampleData("photos/big.jpg")
        photo("photos/big.jpg", "x".repeat(250_000))
    }

    @Test
    fun anEncryptedBackupRoundTripsAndIsNoZip() = runTest {
        val source = phoneWithBigPhoto("source")
        val target = Phone("target").apply {
            db.addSampleData("photos/old.jpg")
            photo("photos/old.jpg", "an old photo")
        }
        val bytes = source.backedUp("Pässword 1")
        assertEquals("SLIPBAK", String(bytes, 0, 7))
        // Not a word of the ZIP and not a byte of the photo shows.
        val text = String(bytes, Charsets.ISO_8859_1)
        assertFalse("manifest.txt" in text || "photos/big.jpg" in text || "xxxxxxxx" in text)

        assertEquals(BackupSummary(expenses = 4, photos = 1, missingPhotos = 0), target.restore(bytes, "Pässword 1"))

        assertEquals(source.db.content(), target.db.content())
        assertEquals(listOf("big.jpg"), target.photoFiles())
        assertEquals("x".repeat(250_000), target.files.resolve("photos/big.jpg").readText())
        // Neither the decrypted ZIP nor anything else is left in the cache.
        assertFalse(target.cache.resolve("backup").exists())
        assertFalse(source.cache.resolve("backup").exists())
    }

    @Test
    fun anEncryptedBackupAsksForItsPasswordAndChangesNothing() = runTest {
        val source = phoneWithBigPhoto("source")
        val target = Phone("target").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }
        val before = target.db.content()
        val bytes = source.backedUp("secret")

        assertFailsWith<PasswordRequiredException> { target.restore(bytes) }
        for (password in listOf("Secret", "secret ", "")) {
            assertFailsWith<WrongPasswordException> { target.restore(bytes, password) }
        }
        assertEquals(before, target.db.content())
        assertEquals(listOf("old.jpg"), target.photoFiles())
        assertFalse(target.cache.resolve("backup").exists())
        // And the right password still works afterwards.
        target.restore(bytes, "secret")
        assertEquals(source.db.content(), target.db.content())
    }

    @Test
    fun aDamagedOrCutOffEncryptedBackupChangesNothingAndUnpacksNothing() = runTest {
        val bytes = phoneWithBigPhoto("source").backedUp("secret")
        val chunk = 65_536 + 16
        assertTrue("${bytes.size} bytes", bytes.size > 28 + 3 * chunk)
        val broken = listOf(
            "a byte in the middle of the photo" to bytes.copyOf().also { it[bytes.size / 2] = (it[bytes.size / 2].toInt() xor 1).toByte() },
            "a byte at the end" to bytes.copyOf().also { it[bytes.size - 1] = (it[bytes.size - 1].toInt() xor 1).toByte() },
            "cut off in a chunk" to bytes.copyOf(bytes.size - 100),
            "cut off after a chunk" to bytes.copyOf(28 + 2 * chunk),
            "with a byte added" to bytes + byteArrayOf(0),
            "without its header" to bytes.copyOfRange(28, bytes.size),
        )
        for ((what, bad) in broken) {
            val target = Phone("target-${what.hashCode()}").apply { db.addSampleData("photos/old.jpg"); photo("photos/old.jpg", "old") }
            val before = target.db.content()
            val problem = runCatching { target.restore(bad, "secret") }.exceptionOrNull()
            assertTrue("$what: $problem", problem is BackupException)
            assertEquals(what, before, target.db.content())
            assertEquals(what, listOf("old.jpg"), target.photoFiles())
            assertFalse(what, target.cache.resolve("backup").exists())
        }
    }

    @Test
    fun aPlainBackupRestoresWhetherOrNotAPasswordIsGiven() = runTest {
        val source = phoneWithBigPhoto("source")
        val bytes = source.backedUp()
        assertEquals("PK", String(bytes, 0, 2))
        for (password in listOf(null, "not needed")) {
            val target = Phone("target-$password")
            target.restore(bytes, password)
            assertEquals(source.db.content(), target.db.content())
            assertEquals(listOf("big.jpg"), target.photoFiles())
        }
    }

    @Test
    fun anEncryptedBackupFromAnotherSchemaIsRefusedAfterItsPasswordIsRight() = runTest {
        val target = Phone("target").apply { db.addSampleData() }
        val before = target.db.content()
        val source = Phone("source").apply { photo("photos/a.jpg", "photo a") }
        val database = folder.newFile("other.db").apply { writeText("rows") }
        val newer = BackupManifest(BACKUP_FORMAT, target.db.schemaVersion() + 1, "9.9", Instant.now())
        val out = ByteArrayOutputStream()
        writeBackup(encryptBackup(out, "secret"), newer, database, listOf("photos/a.jpg"), source.files)

        val problem = runCatching { target.restore(out.toByteArray(), "secret") }.exceptionOrNull()
        assertTrue("$problem", problem is BackupException && problem.problem == BackupProblem.NEWER)
        assertEquals(before, target.db.content())
        assertEquals(emptyList<String>(), target.photoFiles())
        assertFailsWith<WrongPasswordException> { target.restore(out.toByteArray(), "wrong") }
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
