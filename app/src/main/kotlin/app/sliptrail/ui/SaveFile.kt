package app.sliptrail.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Lets [write] fill the new document at [uri], and deletes the document if that fails. Returns what [write] returned and
 * the size of the file, if the file provider tells it. Runs to the end even if the screen is left, so that a file is
 * never left half written.
 */
internal suspend fun <T> saveFile(context: Context, uri: Uri, write: (OutputStream) -> T): Pair<T, Long?> =
    withContext(Dispatchers.IO + NonCancellable) {
        val resolver = context.contentResolver
        try {
            // "wt" truncates: the picker can return an existing file, and the default mode leaves the end of a longer old one.
            val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
            val result = BufferedOutputStream(stream).use { write(it) }
            val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
            result to size
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
    }
