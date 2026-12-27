package app.sliptrail.scan

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import app.sliptrail.R
import app.sliptrail.core.outline.Quad
import app.sliptrail.core.parser.Box
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.parser.ParsedReceipt
import app.sliptrail.core.parser.bestShot
import app.sliptrail.core.parser.mayHaveLogo
import app.sliptrail.core.parser.parseReceipt
import app.sliptrail.core.parser.keepTurned
import app.sliptrail.core.parser.scoreOf
import app.sliptrail.core.parser.uprightTurns
import app.sliptrail.core.parser.withLogo
import app.sliptrail.core.pdf.hasPdfHeader
import app.sliptrail.core.pdf.pagesToRead
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.data.ScanRecord
import app.sliptrail.ocr.withOcrService
import app.sliptrail.text.uiPlural
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A line break in a recognized line would break [OcrLine.format]'s one-line-per-line form. */
private val LINE_BREAKS = Regex("[\r\n]+")

/** The first line of the text layer kept for a PDF's first page, the one that may have a logo; [OcrLine.parse] skips it. */
private const val FIRST_PAGE = "# first page"

/**
 * What reading a receipt image found. [lines] is the recognized text in [OcrLine.format] form, kept for the misread export,
 * and [record] says when and by which build it was read, and which photo was kept.
 */
class Scan(val parsed: ParsedReceipt, val lines: String, val record: ScanRecord)

/** What one photo reads as. */
private class Reading(val parsed: ParsedReceipt, val lines: String)

/** What [ReceiptScanner.importPages] made of the pictures it was given: the ids of the pages in their order, and how many could not be read. */
class PageImport(val ids: List<String>, val failed: Int)

/**
 * What [ReceiptScanner.importPdf] and [ReceiptScanner.importStaged] made of PDFs and images: the ids of their pages in their
 * order, how many pages or files could not be read, and how many pages were left out because the receipt has no more room.
 */
class FileImport(val ids: List<String>, val failed: Int, val cut: Int)

/**
 * Files that another app handed over, copied to the cache by [ReceiptScanner.stage]: their ids, how many could not be taken
 * ([skipped]) and how many were left out as more than a receipt has room for ([cut]).
 */
class Staged(val ids: List<String>, val skipped: Int, val cut: Int)

/** A photo from the in-app camera, and the receipt's outline that the camera showed as it was taken (null if none). */
class Shot(val image: Uri, val outline: Quad? = null)

/**
 * Turns an image from anywhere into a scan: [import] takes Uris, which is the only way in, so that
 * the system camera, the photo picker and the in-app camera all end up here.
 * A scan is an upright JPEG of at most [MAX_EDGE] pixels in the cache, named by a UUID, until the user
 * either saves the expense (which copies it to the photo store) or [discard]s it.
 * The in-app camera may take several photos of one page: [read] reads them all and keeps the one that reads best.
 * A receipt of several pages is one such scan for each page, which the caller keeps the ids of in their order.
 */
class ReceiptScanner(private val context: Context, val multiShot: MultiShot) {
    private val dir = File(context.cacheDir, "scans")
    private val captures = File(context.cacheDir, "captures")
    private val pdfs = File(context.cacheDir, "pdfs")
    private val shared = File(context.cacheDir, "shared")
    private val authority = "${context.packageName}.captures"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val reads = ConcurrentHashMap<String, Deferred<Scan>>()

    // A page is read as soon as it is taken, which may be while another is still being read: one at a time keeps the helper's memory in check.
    private val reading = Mutex()
    private val version by lazy { context.packageManager.getPackageInfo(context.packageName, PackageInfoFlags.of(0)) }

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
        sweep()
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

    /** Makes sure the cache folder exists and deletes the leftovers of a scan or camera photo that was never imported or reviewed. */
    private fun sweep() {
        dir.mkdirs()
        val cutoff = System.currentTimeMillis() - STALE_MILLIS
        for (old in listOf(dir, captures, pdfs, shared).flatMap { it.listFiles().orEmpty().asList() }) {
            if (old.lastModified() < cutoff) old.delete()
        }
    }

    /**
     * [import]s each of the [pages], the shots of one page each, as a scan of its own and starts reading it at once. A page
     * that can't be imported is left out and counted; the pages that were imported are in the order given.
     */
    suspend fun importPages(pages: List<List<Shot>>): PageImport {
        val ids = mutableListOf<String>()
        var failed = 0
        for (shots in pages) {
            try {
                ids += import(shots).also { read(it) }
            } catch (e: CancellationException) {
                ids.forEach(::discard)
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        return PageImport(ids, failed)
    }

    /**
     * Draws the pages of the PDF that [uri] names, the first [room] of them, as scans of their own, and starts reading each
     * at once: from its text layer where the PDF has one that reads as text, and otherwise by OCR like any photo. The PDF
     * is copied first, since the app that handed it over may stop sharing it. Throws an [ImportProblem] for a PDF that is
     * too large, protected by a password, damaged or empty, or none of whose pages can be drawn.
     */
    suspend fun importPdf(uri: Uri, room: Int): FileImport = withContext(Dispatchers.IO) {
        sweep()
        val copy = File(pdfs, "${UUID.randomUUID()}.pdf")
        try {
            copyFile(context.contentResolver, uri, copy)
            importPdfFile(copy, room)
        } finally {
            copy.delete()
        }
    }

    private suspend fun importPdfFile(file: File, room: Int): FileImport = PdfPages(context, file).use { pdf ->
        val count = pdf.count
        if (count == 0) throw ImportProblem(R.string.import_pdf_no_pages)
        val taken = pagesToRead(count, room)
        val ids = mutableListOf<String>()
        var failed = 0
        for (index in 0 until taken) {
            try {
                currentCoroutineContext().ensureActive()
                ids += savePdfPage(pdf.draw(index, MAX_EDGE), first = index == 0).also { read(it) }
            } catch (e: CancellationException) {
                ids.forEach(::discard)
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        if (ids.isEmpty() && taken > 0) throw ImportProblem(R.string.import_pdf_pages_cannot_draw)
        FileImport(ids, failed, count - taken)
    }

    /**
     * Copies the files that another app handed over, [uris], to the cache at once, since its access may end and nothing it
     * sends can be trusted: only `content` Uris, none of ours, at most [MAX_PAGES] files of [MAX_FILE_BYTES] each and
     * [MAX_STAGED_BYTES] together; files beyond [MAX_PAGES] are counted as cut, and files that cannot be taken as skipped.
     * Whether a file is a PDF or an image is found out when it is imported, from its content.
     */
    suspend fun stage(uris: List<Uri>): Staged = withContext(Dispatchers.IO) {
        sweep()
        shared.mkdirs()
        val ids = mutableListOf<String>()
        var skipped = 0
        var cut = 0
        var bytes = 0L
        try {
            for (uri in uris) {
                ensureActive()
                val id = UUID.randomUUID().toString()
                // A Uri of ours, or one that is not a content Uri, would let the sender make the app read its own private files.
                // A user id may come before the authority (`0@...`), which the content resolver strips.
                val owner = uri.authority.orEmpty().substringAfterLast('@')
                when {
                    ids.size >= MAX_PAGES -> cut++
                    uri.scheme != "content" || owner.isEmpty() || owner.startsWith(context.packageName) -> skipped++
                    else -> try {
                        copyFile(context.contentResolver, uri, stagedFile(id), minOf(MAX_FILE_BYTES, MAX_STAGED_BYTES - bytes))
                        bytes += stagedFile(id).length()
                        ids += id
                    } catch (e: Exception) {
                        skipped++
                    }
                }
            }
            ensureActive()
        } catch (e: CancellationException) {
            discardStaged(ids)
            throw e
        }
        Staged(ids, skipped, cut)
    }

    private fun stagedFile(id: String) = File(shared, UUID.fromString(id).toString())

    /** Deletes the staged files [ids]. */
    fun discardStaged(ids: List<String>) {
        ids.forEach { stagedFile(it).delete() }
    }

    /**
     * Imports the files staged as [ids], PDFs and images, as the pages of one receipt in their order, the first [room] pages
     * of them. The files stay until the caller has what it needs and calls [discardStaged]: when the import is canceled, as
     * by turning the phone, its pages are discarded and the files are still there to try again. When none can be read, the
     * problem of the first is thrown ([ImportProblem] with words for the user, or another exception).
     */
    suspend fun importStaged(ids: List<String>, room: Int): FileImport = withContext(Dispatchers.IO) {
        val pages = mutableListOf<String>()
        var failed = 0
        var cut = 0
        var problem: Exception? = null
        try {
            for (id in ids) {
                ensureActive()
                val file = stagedFile(id)
                val left = room - pages.size
                try {
                    if (!file.isFile) throw ImportProblem(R.string.import_gone)
                    when {
                        file.inputStream().use { hasPdfHeader(it.readNBytes(1024)) } -> importPdfFile(file, left).let {
                            pages += it.ids
                            failed += it.failed
                            cut += it.cut
                        }
                        left > 0 -> pages += import(listOf(Shot(Uri.fromFile(file)))).also { read(it) }
                        else -> cut++
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failed++
                    problem = problem ?: e
                }
            }
            ensureActive()
        } catch (e: CancellationException) {
            pages.forEach(::discard)
            throw e
        }
        if (pages.isEmpty()) throw (problem as? ImportProblem) ?: ImportProblem(uiPlural(R.plurals.import_cannot_read_files, ids.size), problem)
        FileImport(pages, failed, cut)
    }

    /**
     * Saves the drawn [page] as a scan, with its text layer next to it, which says whether it is the [first] of its PDF, and
     * recycles its image. Returns the scan's id.
     */
    private fun savePdfPage(page: PdfPage, first: Boolean): String {
        val id = UUID.randomUUID().toString()
        try {
            save(page.image, file(id))
            page.lines?.let { textFile(id).writeText((if (first) "$FIRST_PAGE\n" else "") + OcrLine.format(it)) }
        } catch (e: Throwable) {
            deleteFiles(id)
            throw e
        } finally {
            page.image.recycle()
        }
        return id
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

    /** The text layer of the scan [id]'s PDF page, which stands in for OCR; there is none for a photo or a page without text. */
    private fun textFile(id: String) = File(dir, "${UUID.fromString(id)}.text")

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
    fun read(id: String): Deferred<Scan> = reads.computeIfAbsent(id) { scope.async { reading.withLock { recognizeShots(id) } } }

    /** Forgets the scan [id]: its reading is canceled and its images are deleted from the cache. */
    fun discard(id: String) {
        reads.remove(id)?.cancel()
        deleteFiles(id)
    }

    /**
     * Reads every shot of scan [id] and keeps the best (see [bestShot]); a shot that can't be read is left out, and the scan
     * fails only if none can be.
     */
    private suspend fun recognizeShots(id: String): Scan {
        val time = Instant.now().truncatedTo(ChronoUnit.SECONDS)
        // In the order the photos were taken in, null where a photo could not be read.
        val files = shotFiles(id)
        var failure: Exception? = null
        val readings = files.map { file ->
            try {
                recognize(file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure = failure ?: e
                null
            }
        }
        val read = readings.indices.filter { readings[it] != null }
        if (read.isEmpty()) throw failure!!

        val best = read[bestShot(read.map { scoreOf(readings[it]!!.parsed) })]
        if (best != 0) Files.move(files[best].toPath(), files.first().toPath(), StandardCopyOption.ATOMIC_MOVE)
        for (other in files.drop(1)) other.delete()
        val kept = readings[best]!!
        return Scan(kept.parsed, kept.lines, ScanRecord(time, version.versionName.orEmpty(), version.longVersionCode, files.size, best + 1))
    }

    private suspend fun recognize(image: File): Reading {
        readLayer(image)?.let { return it }
        var lines = ocr(image)
        val turns = uprightTurns(lines)
        if (turns != 0) lines = readTurned(image, turns, lines) ?: lines
        return Reading(parseReceipt(lines), OcrLine.format(lines))
    }

    /**
     * What the text layer saved with a PDF page's [image] reads as, if there is one and it can be read: it is an improvement on
     * OCR, never a reason to lose the page.
     */
    private suspend fun readLayer(image: File): Reading? {
        val file = File(image.path.removeSuffix(".jpg") + ".text")
        if (!file.isFile) return null
        return try {
            val text = file.readText()
            val lines = OcrLine.parse(text).ifEmpty { return null }
            val parsed = parseReceipt(lines)
            val picture = if (text.startsWith(FIRST_PAGE) && parsed.mayHaveLogo) readPicture(image) else null
            Reading(picture?.let(parsed::withLogo) ?: parsed, OcrLine.format(lines))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** What OCR reads from a PDF page's [image], for the logo that its text lacks, or null if it cannot, as without the helper. */
    private suspend fun readPicture(image: File): ParsedReceipt? = try {
        parseReceipt(ocr(image))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * Turns [image] by [turns] quarter turns clockwise, so that its text reads top to bottom, and reads
     * it again: the new lines have the positions of the turned image. Null, with [image] as it was, if
     * the turned image is not kept over the lines [before] ([keepTurned]) or turning fails: it is an improvement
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
            if (!keepTurned(before, lines)) return null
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

        /** Everything that another app hands over at once. */
        const val MAX_STAGED_BYTES = 100L * 1024 * 1024
    }
}
