package app.sliptrail.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.MessageDigest
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BackupEnvelopeTest {
    private val root = Files.createTempDirectory("envelope-test").toFile()
    private val target = root.resolve("backup.zip")
    private val salt = ByteArray(16) { it.toByte() }

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    private fun plain(size: Int, step: Int = 31) = ByteArray(size) { (it * step % 251).toByte() }

    // Few rounds, as the tests seal many times; the known answers and the default use the real count.
    private fun seal(plain: ByteArray, password: String = "secret", rounds: Int = 10): ByteArray {
        val out = ByteArrayOutputStream()
        EncryptingOutputStream(out, password, salt, rounds).use { stream ->
            // In pieces of every size and kind: single bytes, arrays and parts of arrays, and now and then none at all.
            var at = 0
            var turn = 0
            while (at < plain.size) {
                val n = minOf(listOf(1, 7, 49, 343, 2401, 16_807, 117_649)[turn % 7], plain.size - at)
                when (turn++ % 3) {
                    0 -> for (i in at until at + n) stream.write(plain[i].toInt())
                    1 -> stream.write(plain.copyOfRange(at, at + n))
                    else -> stream.write(plain, at, n)
                }
                stream.write(ByteArray(0))
                at += n
            }
        }
        return out.toByteArray()
    }

    private fun open(sealed: ByteArray, password: String = "secret", from: InputStream = ByteArrayInputStream(sealed)): ByteArray {
        decryptBackup(from, password, target)
        return target.readBytes()
    }

    /** What opening [sealed] throws; nothing may be left in the target file. */
    private fun refused(sealed: ByteArray, password: String = "secret"): BackupException {
        val problem = assertFailsWith<BackupException> { open(sealed, password) }
        assertFalse(target.exists(), "a refused backup leaves no file")
        return problem
    }

    private fun flipped(bytes: ByteArray, at: Int) = bytes.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun hex(text: String) = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    // The known answers come from a separate implementation: Python's hashlib.pbkdf2_hmac and the cryptography package's AESGCM,
    // following the layout in BackupEnvelope.kt.
    private val short = "534c495042414b01000927c0000102030405060708090a0b0c0d0e0f6836c6c829c3860f007f30f9c9922329ab2e1f3de4834d6bac2114017c44a6e854fd31e99f9183faa384a20f86a4c1"

    @Test
    fun knownAnswerOfOneChunk() {
        val message = "SlipTrail known answer, 1 chunk".toByteArray()
        val sealed = ByteArrayOutputStream().also { EncryptingOutputStream(it, "Ärger über Bäume", salt, ROUNDS).use { s -> s.write(message) } }.toByteArray()
        assertEquals(short, sealed.joinToString("") { "%02x".format(it) })
        assertContentEquals(message, open(hex(short), "\u00c4rger \u00fcber B\u00e4ume"))
    }

    @Test
    fun theSamePasswordInAnotherUnicodeFormOpensIt() {
        // "Ä" as one character or as A and a combining diaeresis, and "ü" the same, as a keyboard may type them.
        val composed = "Ärger über Bäume"
        val decomposed = "A\u0308rger u\u0308ber Ba\u0308ume"
        assertNotEquals(composed, decomposed)
        assertContentEquals("SlipTrail known answer, 1 chunk".toByteArray(), open(hex(short), decomposed))
    }

    @Test
    fun knownAnswerOfSeveralChunks() {
        val sealed = ByteArrayOutputStream().also { EncryptingOutputStream(it, "correct horse battery staple", salt, ROUNDS).use { s -> s.write(plain(150_000)) } }.toByteArray()
        assertEquals(28 + 150_000 + 3 * 16, sealed.size)
        assertEquals("546549b76c8aa6331094f5abc2cca447ebda62eb5cfbcf9d395d7f0c168b40de", sha256(sealed))
    }

    @Test
    fun knownAnswersOfAnExactNumberOfChunksAndOfNothing() {
        val twoChunks = seal(ByteArray(2 * 65_536) { (it * 7 % 256).toByte() }, "pw", rounds = 1000)
        assertEquals("92e059101994442b55f00c385eae31775f1fc80a492c6e0c2409c0b5815ee951", sha256(twoChunks))
        assertEquals("534c495042414b01000003e8000102030405060708090a0b0c0d0e0fa54e13107734be777b6f1230a937376d", seal(ByteArray(0), "pw", rounds = 1000).joinToString("") { "%02x".format(it) })
    }

    @Test
    fun aNewBackupUsesTheAdvisedRoundsAndAFreshSalt() {
        assertEquals(600_000, ROUNDS)
        val sealed = listOf("a", "b").map { text -> ByteArrayOutputStream().also { encryptBackup(it, "pw").use { s -> s.write(text.toByteArray()) } }.toByteArray() }
        for (bytes in sealed) {
            assertEquals(ROUNDS, ByteBuffer.wrap(bytes, 8, 4).int)
            assertEquals(28 + 1 + 16, bytes.size)
        }
        assertNotEquals(sealed[0].copyOfRange(12, 28).toList(), sealed[1].copyOfRange(12, 28).toList())
    }

    @Test
    fun roundTripOfEverySize() {
        for (size in listOf(0, 1, 15, 16, 17, 65_535, 65_536, 65_537, 2 * 65_536, 2 * 65_536 + 1, 150_000)) {
            val message = plain(size)
            val sealed = seal(message)
            assertEquals(28 + size + 16 * maxOf(1, (size + 65_535) / 65_536), sealed.size, "size of $size")
            assertContentEquals(message, open(sealed), "$size bytes")
        }
    }

    @Test
    fun aStreamThatGivesFewBytesAtATimeIsRead() {
        val message = plain(70_000)
        val trickle = object : InputStream() {
            private val source = ByteArrayInputStream(seal(message))
            override fun read() = source.read()
            override fun read(b: ByteArray, off: Int, len: Int) = source.read(b, off, minOf(len, 7))
        }
        assertContentEquals(message, open(ByteArray(0), from = trickle))
    }

    @Test
    fun thePlaintextIsNotInTheFile() {
        val sealed = seal(ByteArray(100) { 'A'.code.toByte() })
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("AAAA"))
        assertTrue(sealed.copyOf(7).contentEquals("SLIPBAK".toByteArray()))
    }

    @Test
    fun aWrongPasswordIsRefusedAsSuch() {
        val sealed = seal(plain(150_000))
        for (password in listOf("Secret", "secret ", "", "secre")) {
            assertIs<WrongPasswordException>(refused(sealed, password), password)
        }
    }

    @Test
    fun aWriterWantsAPassword() {
        assertFailsWith<IllegalArgumentException> { EncryptingOutputStream(ByteArrayOutputStream(), "", salt, 10) }
        assertFailsWith<IllegalArgumentException> { EncryptingOutputStream(ByteArrayOutputStream(), "pw", ByteArray(15), 10) }
        assertFailsWith<IllegalArgumentException> { EncryptingOutputStream(ByteArrayOutputStream(), "pw", salt, 0) }
    }

    @Test
    fun aChangedByteIsRefusedWhereverItIs() {
        val sealed = seal(plain(2 * 65_536 + 5000))
        val chunk = 65_536 + 16
        val positions = listOf(0, 6, 7, 8, 9, 10, 11, 12, 27, 28, 29, 28 + 65_535, 28 + 65_536, 28 + chunk - 1, 28 + chunk, 28 + chunk + 100, 28 + 2 * chunk - 1, 28 + 2 * chunk, sealed.size - 17, sealed.size - 16, sealed.size - 1)
        for (at in positions) {
            val problem = refused(flipped(sealed, at))
            // The cipher cannot tell a wrong password from a damaged first chunk, but later chunks prove the password right.
            if (at >= 28 + chunk) assertFalse(problem is WrongPasswordException, "byte $at") else assertNotNull(problem.problem)
        }
    }

    @Test
    fun aHeaderThatIsNotOursIsRefusedBeforeAnyHashing() {
        val sealed = seal(plain(10))
        assertEquals(BackupProblem.NOT_A_BACKUP, refused(flipped(sealed, 3)).problem)
        assertEquals(BackupProblem.NOT_A_BACKUP, refused(sealed.copyOf(20)).problem)
        assertEquals(BackupProblem.NOT_A_BACKUP, refused(sealed.copyOf(0)).problem)
        assertEquals(BackupProblem.NOT_A_BACKUP, refused("PK".toByteArray()).problem)
        val version = sealed.copyOf().also { it[7] = 0 }
        assertEquals(BackupProblem.NOT_A_BACKUP, refused(version).problem)
        assertEquals(BackupProblem.NEWER, refused(sealed.copyOf().also { it[7] = 2 }).problem)
        assertEquals(BackupProblem.NEWER, refused(sealed.copyOf().also { it[7] = -1 }).problem)
        // Rounds of 0 or past the limit, which would keep a phone busy for minutes.
        for (rounds in listOf(0, -1, Int.MAX_VALUE, 4 * ROUNDS + 1)) {
            val bytes = sealed.copyOf().also { ByteBuffer.wrap(it).putInt(8, rounds) }
            val started = System.nanoTime()
            assertEquals(BackupProblem.NOT_A_BACKUP, refused(bytes).problem, "$rounds rounds")
            assertTrue(System.nanoTime() - started < 1_000_000_000L)
        }
    }

    @Test
    fun aFileThatIsCutOffIsRefused() {
        val sealed = seal(plain(2 * 65_536 + 5000))
        val chunk = 65_536 + 16
        // Inside the header, after it, inside a chunk, at the end of a chunk (where no chunk was marked as the last), a byte or a tag short.
        val lengths = listOf(0, 7, 27, 28, 29, 28 + 15, 28 + 16, 28 + chunk - 1, 28 + chunk, 28 + chunk + 1, 28 + 2 * chunk, 28 + 2 * chunk + 15, sealed.size - 16, sealed.size - 1)
        for (length in lengths) refused(sealed.copyOf(length))
        // The same for a file whose last chunk is a full one: cut at the end of the first.
        val whole = seal(plain(2 * 65_536))
        refused(whole.copyOf(28 + chunk))
        refused(whole.copyOf(whole.size - 1))
    }

    @Test
    fun aFileWithSomethingAddedIsRefused() {
        for (message in listOf(plain(150_000), plain(2 * 65_536), plain(10), ByteArray(0))) {
            val sealed = seal(message)
            refused(sealed + byteArrayOf(0))
            refused(sealed + ByteArray(16))
            refused(sealed + sealed.copyOfRange(sealed.size - minOf(sealed.size - 28, 65_552), sealed.size))
            refused(sealed.copyOf(28) + sealed.copyOfRange(28, sealed.size) + sealed.copyOfRange(28, sealed.size))
        }
    }

    @Test
    fun chunksThatSwappedPlacesAreRefused() {
        val chunk = 65_536 + 16
        val sealed = seal(plain(3 * 65_536 + 100))
        fun part(n: Int) = sealed.copyOfRange(28 + n * chunk, 28 + (n + 1) * chunk)
        val header = sealed.copyOf(28)
        val last = sealed.copyOfRange(28 + 3 * chunk, sealed.size)

        // Chunks 1 and 2 swapped, chunk 1 twice, chunk 0 twice, and the last one in the middle.
        assertFalse(refused(header + part(0) + part(2) + part(1) + last) is WrongPasswordException)
        assertFalse(refused(header + part(0) + part(1) + part(1) + last) is WrongPasswordException)
        assertIs<WrongPasswordException>(refused(header + part(1) + part(0) + part(2) + last))
        assertFalse(refused(header + part(0) + last + part(1) + part(2)) is WrongPasswordException)
        // A chunk dropped, so that the numbers no longer fit.
        assertFalse(refused(header + part(0) + part(2) + last) is WrongPasswordException)
        assertContentEquals(plain(3 * 65_536 + 100), open(header + part(0) + part(1) + part(2) + last))
    }

    @Test
    fun aChunkOfAnotherBackupIsRefused() {
        val a = seal(plain(150_000))
        val b = ByteArrayOutputStream().also { EncryptingOutputStream(it, "secret", ByteArray(16) { 99 }, 10).use { s -> s.write(plain(150_000, step = 17)) } }.toByteArray()
        val chunk = 65_536 + 16
        refused(a.copyOf(28 + chunk) + b.copyOfRange(28 + chunk, b.size))
    }

    @Test
    fun aStreamThatFailedToWriteIsNotClosedAsWhole() {
        val written = ByteArrayOutputStream()
        var writes = 0
        val flaky = object : OutputStream() {
            override fun write(b: Int) = written.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) {
                // The header and the first chunk go through, the second is refused whole: closing must not seal the data
                // again as the last chunk, which would be a backup that is whole and short.
                if (++writes == 3) throw IOException("disk full")
                written.write(b, off, len)
            }
        }
        val stream = EncryptingOutputStream(flaky, "secret", salt, 10)
        assertFailsWith<IOException> { stream.write(plain(150_000)) }
        stream.close()
        assertEquals(28 + 65_536 + 16, written.size())
        refused(written.toByteArray())
    }

    @Test
    fun aRefusedBackupLeavesNoFileAndAGoodOneReplacesAnOldFile() {
        target.writeText("what was there")
        refused(flipped(seal(plain(100)), 40))
        target.writeText("what was there")
        assertContentEquals(plain(100), open(seal(plain(100))))
    }

    @Test
    fun theInputIsClosedWhateverHappens() {
        for (bytes in listOf(seal(plain(100)), "not ours".toByteArray())) {
            var closed = false
            val input = object : ByteArrayInputStream(bytes) {
                override fun close() {
                    closed = true
                }
            }
            runCatching { open(bytes, from = input) }
            assertTrue(closed)
        }
    }

    @Test
    fun isEncryptedBackupLooksAtTheStartOnly() {
        val stream = ByteArrayInputStream(seal(plain(100)))
        assertTrue(isEncryptedBackup(stream))
        assertEquals(28 + 100 + 16, stream.readAllBytes().size)
        assertFalse(isEncryptedBackup(ByteArrayInputStream(ByteArray(0))))
        assertFalse(isEncryptedBackup(ByteArrayInputStream("SLIPBA".toByteArray())))
        assertFalse(isEncryptedBackup(ByteArrayInputStream(byteArrayOf(0x50, 0x4b, 3, 4, 20, 0, 0, 0))))
        // A newer envelope is still recognised, so that it can say what it is.
        assertTrue(isEncryptedBackup(ByteArrayInputStream(seal(plain(5)).also { it[7] = 9 })))
    }

    @Test
    fun aBackupZipSurvivesTheEnvelope() {
        val source = root.resolve("source").apply { resolve("photos").mkdirs() }
        source.resolve("photos/a.jpg").writeBytes(plain(200_000))
        val database = root.resolve("ledger.db").apply { writeBytes(plain(90_000, step = 13)) }
        val manifest = BackupManifest(BACKUP_FORMAT, 4, "1.2.0", Instant.parse("2026-12-18T10:00:00Z"))
        val sealed = ByteArrayOutputStream()
        writeBackup(encryptBackup(sealed, "pw"), manifest, database, listOf("photos/a.jpg"), source)
        assertTrue(isEncryptedBackup(ByteArrayInputStream(sealed.toByteArray())))

        decryptBackup(ByteArrayInputStream(sealed.toByteArray()), "pw", target)
        val files = root.resolve("files").apply { mkdirs() }
        val restored = readBackup(target.inputStream(), files, root.resolve("restored.db")) { }
        assertEquals(manifest, restored.manifest)
        assertContentEquals(database.readBytes(), root.resolve("restored.db").readBytes())
        assertContentEquals(plain(200_000), files.resolve("photos/a.jpg").readBytes())
    }
}
