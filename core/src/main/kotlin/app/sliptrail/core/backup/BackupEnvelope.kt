package app.sliptrail.core.backup

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// An encrypted backup is the backup ZIP in an envelope; the ZIP and BACKUP_FORMAT stay as they are:
//
//   magic "SLIPBAK" (7 bytes), version (1 byte, now 1), PBKDF2 rounds (4 bytes, big endian), salt (16 bytes)
//   then the ZIP in chunks, each sealed with AES-256-GCM: 64 KiB of the ZIP plus a 16-byte tag, the last one shorter.
//
// The key is PBKDF2-HMAC-SHA256 of the password (NFKC, UTF-8) and the salt. As the salt is random, every backup has its own
// key, so the nonce does not need a random part: it is 7 zero bytes, the number of the chunk (4 bytes) and one byte that is 1
// for the last chunk and 0 for the others. The header is the associated data of every chunk. That is the construction of
// Tink's streaming AEAD without the library: a chunk is checked before any of it is used, a chunk moved elsewhere fails
// (its number is in the nonce), and so does a file cut off at a chunk's end (no chunk says it is the last), or one with
// something added to it, so a backup is whole or refused. One GCM message for the whole file would be checked only at its end.
private val MAGIC = "SLIPBAK".toByteArray(Charsets.US_ASCII)
private const val VERSION = 1
private const val SALT_SIZE = 16
private const val HEADER_SIZE = 7 + 1 + 4 + SALT_SIZE
private const val CHUNK = 64 * 1024
private const val TAG_SIZE = 16

/**
 * PBKDF2-HMAC-SHA256 rounds of a new backup: 600,000, what OWASP's Password Storage Cheat Sheet advises for it (checked again
 * on 2026-12-18; the figure was the same in 2023). The count is in the header, so a later release can raise it and still read this one.
 */
internal const val ROUNDS = 600_000

// A damaged or hostile header must not keep the phone hashing for minutes: Android's PBKDF2 is Java code and slower than the JVM's.
private const val MAX_ROUNDS = 4 * ROUNDS

private const val WRONG_PASSWORD = "Wrong password, or the backup is damaged."
private const val PASSWORD_REQUIRED = "This backup is encrypted. Enter its password."
private const val DAMAGED = "This encrypted backup is damaged or cut off."

/** The backup is encrypted and no password was given. */
class PasswordRequiredException : BackupException(PASSWORD_REQUIRED)

/**
 * The first chunk does not check: the password is wrong or the file is damaged, which the cipher cannot tell apart. A damaged
 * later chunk is a plain [BackupException], since the password has been proven right by then.
 */
class WrongPasswordException : BackupException(WRONG_PASSWORD)

/** Whether the backup that [input] reads is encrypted. Needs a stream that can [InputStream.mark], and leaves it at its start. */
fun isEncryptedBackup(input: InputStream): Boolean {
    require(input.markSupported())
    input.mark(MAGIC.size)
    val head = input.readNBytes(MAGIC.size)
    input.reset()
    return head.contentEquals(MAGIC)
}

/** The stream that seals what is written to it with [password], and writes the envelope to [out]. Closing it closes [out]. */
fun encryptBackup(out: OutputStream, password: String): OutputStream =
    EncryptingOutputStream(out, password, ByteArray(SALT_SIZE).also { SecureRandom().nextBytes(it) }, ROUNDS)

/**
 * Opens the envelope that [input] reads and writes the ZIP in it to [target], then closes [input]. Nothing is left in [target]
 * unless every chunk checked and the last one was there. Throws a [WrongPasswordException] if the password is wrong or the
 * first chunk is damaged, and a [BackupException] for anything else that is not an intact encrypted backup.
 */
fun decryptBackup(input: InputStream, password: String, target: File) {
    try {
        input.use { DecryptingInputStream(it, password).use { zip -> target.outputStream().use(zip::copyTo) } }
    } catch (e: Throwable) {
        target.delete()
        throw e
    }
}

internal class EncryptingOutputStream(private val out: OutputStream, password: String, salt: ByteArray, rounds: Int) : OutputStream() {
    init {
        require(password.isNotEmpty() && salt.size == SALT_SIZE && rounds in 1..MAX_ROUNDS)
    }

    private val header = ByteBuffer.allocate(HEADER_SIZE).put(MAGIC).put(VERSION.toByte()).putInt(rounds).put(salt).array()
    private val key = key(password, salt, rounds)
    private val buffer = ByteArray(CHUNK)
    private var filled = 0
    private var chunks = 0
    private var closed = false
    private var failed = false

    init {
        out.write(header)
    }

    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(b: ByteArray, off: Int, len: Int) {
        check(!closed)
        var at = off
        while (at < off + len) {
            // A full chunk waits for more data, so that the last chunk is known when the stream is closed.
            if (filled == CHUNK) seal(last = false)
            val n = minOf(CHUNK - filled, off + len - at)
            b.copyInto(buffer, filled, at, at + n)
            filled += n
            at += n
        }
    }

    override fun flush() = out.flush()

    override fun close() {
        if (closed) return
        closed = true
        try {
            // After a failed write the file lacks a chunk, and closing must not make it look whole.
            if (!failed) seal(last = true)
        } finally {
            out.close()
        }
    }

    private fun seal(last: Boolean) {
        failed = true
        out.write(cipher(Cipher.ENCRYPT_MODE, key, header, chunks, last).doFinal(buffer, 0, filled))
        failed = false
        chunks = Math.incrementExact(chunks)
        filled = 0
    }
}

internal class DecryptingInputStream(source: InputStream, password: String) : InputStream() {
    private val input = PushbackInputStream(source, 1)
    private val header = input.readNBytes(HEADER_SIZE)
    private val key: SecretKeySpec
    private val sealed = ByteArray(CHUNK + TAG_SIZE)
    private var plain = ByteArray(0)
    private var at = 0
    private var chunks = 0
    private var done = false

    init {
        if (header.size < HEADER_SIZE || !header.copyOf(MAGIC.size).contentEquals(MAGIC)) throw BackupException(NOT_A_BACKUP)
        val version = header[MAGIC.size].toInt() and 0xff
        if (version > VERSION) throw BackupException(NEWER)
        val rounds = ByteBuffer.wrap(header, MAGIC.size + 1, 4).int
        if (version < 1 || rounds !in 1..MAX_ROUNDS) throw BackupException(NOT_A_BACKUP)
        key = key(password, header.copyOfRange(HEADER_SIZE - SALT_SIZE, HEADER_SIZE), rounds)
    }

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (at == plain.size) {
            if (done) return -1
            open()
        }
        val n = minOf(len, plain.size - at)
        plain.copyInto(b, off, at, at + n)
        at += n
        return n
    }

    override fun close() = input.close()

    // Reads the next chunk. It is the last one if the file ends in it or right after it.
    private fun open() {
        val size = input.readNBytes(sealed, 0, sealed.size)
        if (size < TAG_SIZE) throw BackupException(DAMAGED)
        var last = size < sealed.size
        if (!last) {
            val next = input.read()
            if (next < 0) last = true else input.unread(next)
        }
        try {
            plain = cipher(Cipher.DECRYPT_MODE, key, header, chunks, last).doFinal(sealed, 0, size)
        } catch (e: BadPaddingException) {
            throw if (chunks == 0) WrongPasswordException() else BackupException(DAMAGED, e)
        }
        at = 0
        chunks = Math.incrementExact(chunks)
        done = last
    }
}

private fun key(password: String, salt: ByteArray, rounds: Int): SecretKeySpec {
    val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFKC).toCharArray(), salt, rounds, 256)
    try {
        return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
    } finally {
        spec.clearPassword()
    }
}

private fun cipher(mode: Int, key: SecretKeySpec, header: ByteArray, chunk: Int, last: Boolean): Cipher {
    val nonce = ByteArray(12).also { ByteBuffer.wrap(it).putInt(7, chunk); it[11] = if (last) 1 else 0 }
    return Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(TAG_SIZE * 8, nonce))
        updateAAD(header)
    }
}
