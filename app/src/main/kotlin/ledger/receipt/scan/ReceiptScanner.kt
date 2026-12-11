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
import ledger.receipt.core.parser.bestShot
import ledger.receipt.core.parser.disagreements
import ledger.receipt.core.parser.parseReceipt
import ledger.receipt.core.parser.readableCharacters
import ledger.receipt.core.parser.scoreOf
import ledger.receipt.core.parser.shotLogLine
import ledger.receipt.core.parser.uprightTurns
import ledger.receipt.ocr.withOcrService

/** A line break in a recognized line would break [OcrLine.format]'s one-line-per-line form. */
private val LINE_BREAKS = Regex("[\r\n]+")

/** What reading a receipt image found. [lines] is the recognized text in [OcrLine.format] form, kept for the misread export. */
class Scan(val parsed: ParsedReceipt, val lines: String)

/** A photo from the in-app camera, and the receipt's outline that the camera showed as it was taken (null if none). */
class Shot(val image: Uri, val outline: Quad? = null)

/**
 * Turns an image from anywhere into a scan: [import] takes Uris, which is the only way in, so that
 * the system camera, the photo picker and the in-app camera all end up here.
 * A scan is an upright JPEG of at most [MAX_EDGE] pixels in the cache, named by a UUID, until the user
 * either saves the expense (which copies it to the photo store) or [discard]s it.
 * The in-app camera may take several photos of one receipt: [read] reads them all and keeps the one that reads best.
 */
class ReceiptScanner(private val context: Context, val multiShot: MultiShot) {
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
     * Decodes each of the [shots] here, since the OCR helper may not manage every format (HEIC), applies its
     * EXIF rotation and downscales it. With a shot's outline, the receipt's outline that the camera showed as
     * the photo was taken, the receipt is also cut out and straightened if it is found at about that
     * place; otherwise the whole image is kept. A shot that can't be decoded is left out, and the import fails
     * only if none can be. Returns the scan's id.
     */
    suspend fun import(shots: List<Shot>): String = withContext(Dispatchers.IO) {
        dir.mkdirs()
        // Leftovers of a scan or camera photo that was never imported or reviewed.
        val cutoff = System.currentTimeMillis() - STALE_MILLIS
        for (old in listOf(dir, captures).flatMap { it.listFiles().orEmpty().asList() }) {
            if (old.lastModified() < cutoff) old.delete()
        }

        val id = UUID.randomUUID().toString()
        try {
            var failure: Exception? = null
            var saved = 0
            for (shot in shots) {
                try {
                    importShot(shot, if (saved == 0) file(id) else extra(id, saved))
                    saved++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure = failure ?: e
                }
            }
            if (saved == 0) throw failure ?: IllegalArgumentException("No image")
        } catch (e: Throwable) {
            deleteFiles(id)
            throw e
        } finally {
            for (shot in shots) {
                if (shot.image.authority == authority) context.contentResolver.delete(shot.image, null, null)
            }
        }
        id
    }

    private fun importShot(shot: Shot, target: File) {
        val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, shot.image)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) + MAX_EDGE - 1) / MAX_EDGE)
        }
        // Cutting out the receipt is a convenience: if it fails, the whole photo is kept.
        val flat = shot.outline?.let { try { flattenReceipt(decoded, it) } catch (e: Exception) { null } }
        val bitmap = flat ?: decoded
        if (flat != null) decoded.recycle()
        try {
            save(bitmap, target)
        } finally {
            bitmap.recycle()
        }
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

    /** The image of the scan's shot number [n], counted from 1: the camera's other photos of the receipt, until [read] has chosen one. */
    private fun extra(id: String, n: Int) = File(dir, "${UUID.fromString(id)}.$n.jpg")

    /** The images of scan [id]: its own, then the other shots, as far as they are still there. */
    private fun shotFiles(id: String): List<File> =
        listOf(file(id)) + generateSequence(1) { it + 1 }.map { extra(id, it) }.takeWhile { it.exists() }

    private fun deleteFiles(id: String) {
        val name = UUID.fromString(id).toString()
        for (file in dir.listFiles().orEmpty()) if (file.name.startsWith(name)) file.delete()
    }

    /**
     * The OCR and parse of scan [id], started on the first call and shared by later ones, so that rotation doesn't redo it.
     * A photo whose text is sideways or upside down is turned in place first, so that it reads top to bottom.
     * If the camera took several photos, the one that reads best becomes the scan's image and the others are deleted.
     */
    fun read(id: String): Deferred<Scan> = reads.computeIfAbsent(id) { scope.async { recognizeShots(id) } }

    fun discard(id: String) {
        reads.remove(id)?.cancel()
        deleteFiles(id)
    }

    /** Reads every shot of scan [id] and keeps the best (see [bestShot]); a shot that can't be read is left out, and the scan fails only if none can be. */
    private suspend fun recognizeShots(id: String): Scan {
        val files = shotFiles(id)
        if (files.size == 1) return recognize(files.single())

        val kept = mutableListOf<File>()
        val scans = mutableListOf<Scan>()
        var failure: Exception? = null
        for (file in files) {
            try {
                scans += recognize(file)
                kept += file
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = failure ?: e
            }
        }
        if (scans.isEmpty()) throw failure!!

        val scores = scans.map { scoreOf(it.parsed) }
        val best = bestShot(scores)
        multiShot.add(shotLogLine(scores, disagreements(scans.map { it.parsed }, best), best, multiShot.intervalMillis))
        if (kept[best] != files.first()) Files.move(kept[best].toPath(), files.first().toPath(), StandardCopyOption.ATOMIC_MOVE)
        for (other in files.drop(1)) other.delete()
        return scans[best]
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
