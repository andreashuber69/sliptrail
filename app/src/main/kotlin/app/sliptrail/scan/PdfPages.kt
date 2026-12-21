package app.sliptrail.scan

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.ext.SdkExtensions
import android.util.Log
import androidx.annotation.RequiresApi
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.pdf.PageRect
import app.sliptrail.core.pdf.TextRun
import app.sliptrail.core.pdf.renderSize
import app.sliptrail.core.pdf.textLayerLines
import java.io.File
import java.io.IOException

/** A file from another app is copied only up to this size: a receipt is a few pages, and the rest could fill the cache. */
const val MAX_FILE_BYTES = 50L * 1024 * 1024

/** Why a PDF or image cannot be used, in words for the user. */
class ImportProblem(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A page of a PDF drawn to [image], and the lines of its text layer if it has one that reads as text, which stand in for OCR. */
class PdfPage(val image: Bitmap, val lines: List<OcrLine>?)

/**
 * Copies the file that [uri] names to [target], at most [limit] bytes, and deletes [target] again if that fails. The other
 * app's access to the file may end at any time, and [PdfRenderer] needs a file it can seek in.
 */
fun copyFile(resolver: ContentResolver, uri: Uri, target: File, limit: Long = MAX_FILE_BYTES) {
    try {
        val input = resolver.openInputStream(uri) ?: throw ImportProblem("The file cannot be opened")
        input.use { source ->
            target.parentFile?.mkdirs()
            target.outputStream().use { sink ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > limit) throw ImportProblem("The file is larger than ${limit / (1024 * 1024)} MB")
                    sink.write(buffer, 0, read)
                }
            }
        }
    } catch (e: Throwable) {
        target.delete()
        throw if (e is IOException || e is SecurityException) ImportProblem("The file cannot be read", e) else e
    }
}

/** The pages of the PDF file [file], drawn one at a time. Close it when done. */
class PdfPages(file: File) : AutoCloseable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Throwable) {
        descriptor.close()
        throw when (e) {
            is SecurityException -> ImportProblem("The PDF is protected by a password", e)
            is IOException, is IllegalArgumentException -> ImportProblem("The PDF is damaged and cannot be opened", e)
            else -> e
        }
    }

    val count get() = renderer.pageCount

    /**
     * Draws page [index] (from 0) on white at 150 dpi, at most [maxEdge] pixels along its longer side, with its text layer
     * where the phone offers one. The caller recycles the image.
     */
    fun draw(index: Int, maxEdge: Int): PdfPage = renderer.openPage(index).use { page ->
        val size = renderSize(page.width, page.height, maxEdge)
        val scale = size.width / page.width.toFloat()
        val scaleY = size.height / page.height.toFloat()
        val image = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(Color.WHITE)
            page.render(image, null, Matrix().apply { setScale(scale, scaleY) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            val lines = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                // A text layer is an improvement on OCR, never a reason to lose the page.
                try { textLayerLines(runsOf(page), scale, scaleY, size.width, size.height) } catch (e: Exception) { null }
            } else {
                null
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) diagnose(page, scale, scaleY, size.width, size.height)
            PdfPage(image, lines)
        } catch (e: Throwable) {
            image.recycle()
            throw e
        }
    }

    override fun close() {
        renderer.close()
        descriptor.close()
    }

    /** Throwaway probe for #205: what the phone's text layer looks like. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun diagnose(page: PdfRenderer.Page, scale: Float, scaleY: Float, width: Int, height: Int) {
        val tag = "PdfDiag"
        try {
            Log.w(tag, "sdk=${Build.VERSION.SDK_INT} extR=${SdkExtensions.getExtensionVersion(Build.VERSION_CODES.R)} extS=${SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S)} page=${page.width}x${page.height}")
            val contents = page.textContents
            Log.w(tag, "runs=${contents.size}")
            contents.take(60).forEachIndexed { i, c ->
                val lines = c.text.split(Regex("[\r\n]+")).filter { it.isNotBlank() }.size
                val valid = c.bounds.count { it.width() > 0 && it.height() > 0 }
                Log.w(tag, "run $i chars=${c.text.length} lines=$lines bounds=${c.bounds.size} valid=$valid first=${c.bounds.firstOrNull()} text=${c.text.take(50).replace('\n', '|')}")
            }
            val runs = runsOf(page)
            val result = textLayerLines(runs, scale, scaleY, width, height)
            Log.w(tag, "textLayerLines=${result?.size}")
        } catch (t: Throwable) {
            Log.w(tag, "threw $t", t)
        }
    }

    /** Android 15 and later give a page's text with the rectangles it covers; earlier versions have no text layer. */
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    private fun runsOf(page: PdfRenderer.Page): List<TextRun> =
        page.textContents.map { content -> TextRun(content.text, content.bounds.map { PageRect(it.left, it.top, it.right, it.bottom) }) }
}
