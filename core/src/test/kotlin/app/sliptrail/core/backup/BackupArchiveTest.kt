package app.sliptrail.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupArchiveTest {
    private val root = Files.createTempDirectory("backup-test").toFile()
    private val source = root.resolve("source").apply { mkdirs() }
    private val target = root.resolve("target").apply { mkdirs() }
    private val manifest = BackupManifest(BACKUP_FORMAT, 4, "0.2.1", Instant.parse("2026-12-10T15:00:00Z"))

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun photo(dir: File, name: String, content: String) {
        dir.resolve("photos").mkdirs()
        dir.resolve("photos/$name").writeText(content)
    }

    private fun database(content: String = "database") = root.resolve("ledger.db").apply { writeText(content) }

    private fun backup(paths: List<String>): ByteArray =
        ByteArrayOutputStream().also { writeBackup(it, manifest, database(), paths, source) }.toByteArray()

    private fun restore(bytes: ByteArray, check: (BackupManifest) -> Unit = {}) =
        readBackup(ByteArrayInputStream(bytes), target, target.resolve("restored.db"), check)

    @Test
    fun roundTripKeepsTheDatabaseAndThePhotos() {
        photo(source, "a.jpg", "photo a")
        photo(source, "b.jpg", "photo b")
        val out = ByteArrayOutputStream()
        val contents = writeBackup(out, manifest, database(), listOf("photos/a.jpg", "photos/b.jpg"), source)
        assertEquals(BackupContents(photos = 2, missingPhotos = 0), contents)

        val restored = restore(out.toByteArray())
        assertEquals(manifest, restored.manifest)
        assertEquals("database", target.resolve("restored.db").readText())
        assertEquals("photo a", target.resolve("photos/a.jpg").readText())
        assertEquals("photo b", target.resolve("photos/b.jpg").readText())
    }

    @Test
    fun photosKeepEveryByte() {
        val bytes = ByteArray(100_000) { (it * 31 % 251).toByte() }
        source.resolve("photos").mkdirs()
        source.resolve("photos/a.jpg").writeBytes(bytes)
        restore(backup(listOf("photos/a.jpg")))
        assertContentEquals(bytes, target.resolve("photos/a.jpg").readBytes())
    }

    @Test
    fun storesThePhotosAndCompressesTheDatabase() {
        photo(source, "a.jpg", "photo a")
        val methods = ZipInputStream(ByteArrayInputStream(backup(listOf("photos/a.jpg")))).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to it.method }
        }
        assertEquals(mapOf("manifest.txt" to ZipEntry.DEFLATED, "ledger.db" to ZipEntry.DEFLATED, "photos/a.jpg" to ZipEntry.STORED), methods)
    }

    @Test
    fun leavesOutPhotosThatNobodyRefersTo() {
        photo(source, "kept.jpg", "kept")
        photo(source, "orphan.jpg", "orphan")
        restore(backup(listOf("photos/kept.jpg")))
        assertTrue(target.resolve("photos/kept.jpg").exists())
        assertFalse(target.resolve("photos/orphan.jpg").exists())
    }

    @Test
    fun countsPhotosThatAreMissingAndSkipsOddPaths() {
        photo(source, "a.jpg", "a")
        val contents = writeBackup(ByteArrayOutputStream(), manifest, database(), listOf("photos/a.jpg", "photos/gone.jpg", "../escape.jpg", "photos/../x", "photos/a.jpg"), source)
        assertEquals(BackupContents(photos = 1, missingPhotos = 3), contents)
    }

    @Test
    fun keepsAPhotoThatIsThereAlready() {
        photo(source, "a.jpg", "from the backup")
        photo(target, "a.jpg", "on the phone")
        val restored = restore(backup(listOf("photos/a.jpg")))
        assertEquals("on the phone", target.resolve("photos/a.jpg").readText())
        // Not added by the restore, so discarding it leaves the phone's own photo alone.
        restored.discard()
        assertTrue(target.resolve("photos/a.jpg").exists())
    }

    @Test
    fun discardRemovesWhatTheRestoreAdded() {
        photo(source, "a.jpg", "a")
        val restored = restore(backup(listOf("photos/a.jpg")))
        restored.discard()
        assertFalse(target.resolve("photos/a.jpg").exists())
    }

    @Test
    fun theCheckSeesTheManifestBeforeAnythingIsUnpacked() {
        photo(source, "a.jpg", "a")
        val bytes = backup(listOf("photos/a.jpg"))
        val problem = assertFailsWith<BackupException> { restore(bytes) { throw BackupException(BackupProblem.OLDER) } }
        assertEquals(BackupProblem.OLDER, problem.problem)
        assertFalse(target.resolve("restored.db").exists())
        assertFalse(target.resolve("photos").exists())
    }

    @Test
    fun refusesWhatIsNoBackup() {
        for (bytes in listOf(ByteArray(0), "just text".toByteArray(), ByteArray(5000) { it.toByte() })) {
            assertFailsWith<BackupException> { restore(bytes) }
        }
        assertFailsWith<BackupException> { restore(zipOf("notes.txt" to "hello")) }
        assertFailsWith<BackupException> { restore(zipOf("manifest.txt" to "format=one")) }
    }

    @Test
    fun refusesABackupWithoutADatabase() {
        assertFailsWith<BackupException> { restore(zipOf("manifest.txt" to manifest.toText())) }
    }

    @Test
    fun refusesABackupThatStartsWithAnotherEntry() {
        assertFailsWith<BackupException> { restore(zipOf("ledger.db" to "rows", "manifest.txt" to manifest.toText())) }
    }

    @Test
    fun refusesPathsThatLeaveThePhotosDirectory() {
        for (name in listOf("../escape.jpg", "photos/../escape.jpg", "/etc/passwd", "photos/sub/a.jpg", "photos/.hidden")) {
            val bytes = zipOf("manifest.txt" to manifest.toText(), "ledger.db" to "rows", name to "x")
            assertFailsWith<BackupException>(name) { restore(bytes) }
            assertFalse(root.resolve("escape.jpg").exists())
            assertFalse(target.resolve("restored.db").exists(), "nothing stays behind after $name")
        }
    }

    @Test
    fun aTruncatedBackupLeavesNothingBehind() {
        photo(source, "a.jpg", "a".repeat(50_000))
        photo(source, "b.jpg", "b".repeat(50_000))
        val bytes = backup(listOf("photos/a.jpg", "photos/b.jpg"))
        assertFailsWith<BackupException> { restore(bytes.copyOf(bytes.size - 30_000)) }
        assertFalse(target.resolve("restored.db").exists())
        assertEquals(emptyList(), target.resolve("photos").list().orEmpty().toList())
    }

    @Test
    fun manifestRoundTrips() {
        assertEquals(manifest, BackupManifest.parse(manifest.toText()))
    }

    @Test
    fun manifestChecksTheFormatAndTheSchema() {
        manifest.check(currentSchema = 4)
        // An older database is migrated when it is restored.
        manifest.check(currentSchema = 5)
        val newerApp = assertFailsWith<BackupException> { manifest.copy(format = BACKUP_FORMAT + 1).check(4) }
        assertEquals(BackupProblem.NEWER, newerApp.problem)
        assertEquals(BackupProblem.OLDER, assertFailsWith<BackupException> { manifest.copy(format = 1).check(4) }.problem)
        // Format 2 is v1.0.x (schema 3), and also refused when its manifest says schema 4.
        for (schema in 3..4) {
            assertEquals(BackupProblem.OLDER, assertFailsWith<BackupException> { manifest.copy(format = 2, schema = schema).check(4) }.problem)
        }
        assertEquals(BackupProblem.NEWER, assertFailsWith<BackupException> { manifest.check(currentSchema = 3) }.problem)
        assertEquals(BackupProblem.OLDER, assertFailsWith<BackupException> { manifest.copy(schema = 3).check(currentSchema = 5) }.problem)
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
            }
        }
        return out.toByteArray()
    }
}
