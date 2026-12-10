package ledger.receipt.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import ledger.receipt.core.outline.Quad
import ledger.receipt.core.parser.Box
import ledger.receipt.core.parser.OcrLine
import ledger.receipt.core.parser.ParsedReceipt
import ledger.receipt.core.parser.parseReceipt
import ledger.receipt.core.parser.readableCharacters
import ledger.receipt.core.parser.uprightTurns
import ledger.receipt.ocr.withOcrService

/** A line break in a recognized line would break [OcrLine.format]'s one-line-per-line form. */
private val LINE_BREAKS = Regex("[\r\n]+")

/** What reading a receipt image found. [lines] is the recognized text in [OcrLine.format] form, kept for the misread export. */
class Scan(val parsed: ParsedReceipt, val lines: String)

/**
 * Turns an image from anywhere into a scan: [import] takes a Uri, which is the only way in, so that
 * the system camera, the photo picker or a later in-app camera all end up here.
 * A scan is an upright JPEG of at most [MAX_EDGE] pixels in the cache, named by a UUID, until the user
 * either saves the expense (which copies it to the photo store) or [discard]s it.
 */
class ReceiptScanner(private val context: Context) {
    private val dir = File(context.cacheDir, "scans")
    private val captures = File(context.cacheDir, "captures")
    private val authority = "${context.packageName}.captures"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reads = ConcurrentHashMap<String, Deferred<Scan>>()

    /** A Uri for the camera app or the in-app camera to write a photo to, which [import] deletes once it has read it. */
    fun newCapture(): Uri {
        captures.mkdirs()
        return FileProvider.getUriForFile(context, authority, File(captures, "${UUID.randomUUID()}.jpg"))
    }

    /**
     * Decodes the image here, since the OCR helper may not manage every format (HEIC), applies its
     * EXIF rotation and downscales it. With [outline], the receipt's outline that the camera showed as
     * the photo was taken, the receipt is also cut out and straightened if it is found at about that
     * place; otherwise the whole image is kept. Returns the scan's id.
     */
    suspend fun import(image: Uri, outline: Quad? = null): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        // Leftovers of a scan or camera photo that was never imported or reviewed.
        val cutoff = System.currentTimeMillis() - STALE_MILLIS
        for (old in listOf(dir, captures).flatMap { it.listFiles().orEmpty().asList() }) {
            if (old.lastModified() < cutoff) old.delete()
        }

        val id = UUID.randomUUID().toString()
        try {
            val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, image)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) + MAX_EDGE - 1) / MAX_EDGE)
            }
            // Cutting out the receipt is a convenience: if it fails, the whole photo is kept.
            val flat = outline?.let { try { flattenReceipt(decoded, it) } catch (e: Exception) { null } }
            val bitmap = flat ?: decoded
            if (flat != null) decoded.recycle()
            try {
                save(bitmap, file(id))
            } finally {
                bitmap.recycle()
            }
        } finally {
            if (image.authority == authority) context.contentResolver.delete(image, null, null)
        }
        id
    }

    /** Writes [bitmap] to [file] as a JPEG, and deletes [file] again if that fails. */
    private fun save(bitmap: Bitmap, file: File) {
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) { "Cannot save the image" } }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** The scan's image. It stays in the cache until the scan is discarded, so a process death does not lose it. */
    fun file(id: String) = File(dir, "${UUID.fromString(id)}.jpg")

    /**
     * The OCR and parse of scan [id], started on the first call and shared by later ones, so that rotation doesn't redo it.
     * A photo whose text is sideways or upside down is turned in place first, so that it reads top to bottom.
     */
    fun read(id: String): Deferred<Scan> = reads.computeIfAbsent(id) { scope.async { recognize(file(id)) } }

    fun discard(id: String) {
        reads.remove(id)?.cancel()
        file(id).delete()
    }

    private suspend fun recognize(image: File): Scan {
        var lines = ocr(image)
        val turns = uprightTurns(lines)
        if (turns != 0) lines = readTurned(image, turns, lines) ?: lines
        return Scan(parseReceipt(lines), OcrLine.format(lines))
    }

    /**
     * Turns [image] by [turns] quarter turns clockwise, so that its text reads top to bottom, and reads
     * it again: the new lines have the positions of the turned image. Null, with [image] as it was, if
     * the turned image reads worse than the lines [before] or turning fails: it is an improvement
     * to the scan, never a reason to lose it.
     */
    private suspend fun readTurned(image: File, turns: Int, before: List<OcrLine>): List<OcrLine>? {
        val turnedFile = File(image.path + ".turned")
        try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(image)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val turned = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(90f * turns) }, true)
            bitmap.recycle()
            try {
                save(turned, turnedFile)
            } finally {
                turned.recycle()
            }
            val lines = ocr(turnedFile)
            if (readableCharacters(lines) < readableCharacters(before)) return null
            Files.move(turnedFile.toPath(), image.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return lines
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        } finally {
            turnedFile.delete()
        }
    }

    private suspend fun ocr(image: File): List<OcrLine> {
        val result = ParcelFileDescriptor.open(image, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            withOcrService(context) { it.recognize(fd) }
        }
        return result.lines.map {
            OcrLine(it.text.replace(LINE_BREAKS, " "), Box(it.left, it.top, it.right, it.bottom), it.angle)
        }
    }

    companion object {
        const val MAX_EDGE = 4096
        private const val JPEG_QUALITY = 90
        private const val STALE_MILLIS = 24 * 60 * 60 * 1000L
    }
}
