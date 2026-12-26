package app.sliptrail.ui

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** The file that a save writes: the new, empty one that the file picker made, or one that the user chose to replace. */
internal interface PickedFile {
    /** What the file holds now. */
    fun read(): InputStream

    /** Opens the file for writing and throws away what it held. */
    fun write(): OutputStream

    /** False if whoever keeps the file cannot delete it. */
    fun delete(): Boolean
}

/**
 * Lets [fill] write [file] and returns what it returns. If that fails, a file that held something holds it again, as the
 * user chose to replace it only with what was to be written, and a new one is deleted, or stays empty if it cannot be.
 * What the file held waits in [spare] meanwhile, which is deleted afterwards. If it cannot be kept there, or the file
 * cannot be opened, nothing is changed.
 */
internal suspend fun <T> fillOrPutBack(file: PickedFile, spare: File, fill: suspend (OutputStream) -> T): T {
    try {
        val held = keep(file, spare)
        val out = file.write()
        try {
            return out.use { fill(it) }
        } catch (e: Throwable) {
            // A failure here must not hide the one that brought us here.
            runCatching {
                if (held) file.write().use { old -> spare.inputStream().use { it.copyTo(old) } }
                // Not every provider can delete: then at least nothing that looks like a backup or report stays.
                else if (!file.delete()) file.write().close()
            }
            throw e
        }
    } finally {
        spare.delete()
    }
}

/** Copies what [file] holds into [spare] and says whether there was anything. A new file may not be readable yet. */
private fun keep(file: PickedFile, spare: File): Boolean {
    val content = try {
        file.read()
    } catch (e: Exception) {
        return false
    }
    content.use { input -> spare.outputStream().use { input.copyTo(it) } }
    return spare.length() > 0
}

private class Document(private val resolver: ContentResolver, private val uri: Uri) : PickedFile {
    override fun read(): InputStream = resolver.openInputStream(uri) ?: throw IOException("Cannot open the file")

    // "wt" truncates: the picker can return an existing file, and the default mode leaves the end of a longer old one.
    override fun write(): OutputStream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")

    override fun delete() = runCatching { DocumentsContract.deleteDocument(resolver, uri) }.getOrDefault(false)
}

/**
 * Lets [write] fill the document at [uri] that the file picker returned; [fillOrPutBack] says what becomes of it if that
 * fails. Returns what [write] returned and the size of the file, if the file provider tells it. Runs to the end even if
 * the screen is left, so that a file is never left half written.
 */
internal suspend fun <T> saveFile(context: Context, uri: Uri, write: suspend (OutputStream) -> T): Pair<T, Long?> =
    withContext(Dispatchers.IO + NonCancellable) {
        val resolver = context.contentResolver
        val spare = File.createTempFile("replaced", null, context.cacheDir)
        val result = fillOrPutBack(Document(resolver, uri), spare) { out -> BufferedOutputStream(out).use { write(it) } }
        // The file is saved by now: a provider that cannot tell its size does not make that a failure.
        val size = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        }.getOrNull()
        result to size
    }
