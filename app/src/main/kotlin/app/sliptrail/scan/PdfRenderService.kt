package app.sliptrail.scan

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SharedMemory
import android.system.OsConstants
import app.sliptrail.core.pdf.renderSize
import java.io.IOException

/**
 * Draws the pages of one PDF in a process of its own (`isolatedProcess` in the manifest): it has no permissions and cannot open
 * the app's files or database, so a PDF that exploits the renderer gets nothing, and a crash of the renderer ends only this
 * process. The PDF comes in as a file descriptor; a page goes out as pixels in shared memory, with its text layer.
 */
class PdfRenderService : Service() {
    private val renderer = Renderer()

    override fun onBind(intent: Intent): IBinder = renderer

    override fun onDestroy() {
        renderer.close()
    }

    private class Renderer : IPdfRenderService.Stub() {
        private var descriptor: ParcelFileDescriptor? = null
        private var pdf: PdfRenderer? = null
        private var last: SharedMemory? = null

        @Synchronized
        override fun open(pdf: ParcelFileDescriptor): Int = guarded {
            close()
            descriptor = pdf
            try {
                PdfRenderer(pdf).also { this.pdf = it }.pageCount
            } catch (e: IOException) {
                throw IllegalArgumentException("The PDF is damaged")
            }
        }

        @Synchronized
        override fun draw(index: Int, maxEdge: Int): RenderedPage = guarded {
            // The caller has had the last page's memory since it got the reply.
            last?.close()
            last = null
            val renderer = pdf ?: throw IllegalStateException("No PDF is open")
            renderer.openPage(index).use { page ->
                val size = renderSize(page.width, page.height, maxEdge)
                val scale = size.width / page.width.toFloat()
                val scaleY = size.height / page.height.toFloat()
                val image = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                try {
                    image.eraseColor(Color.WHITE)
                    page.render(image, null, Matrix().apply { setScale(scale, scaleY) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val memory = SharedMemory.create("pdf-page", image.byteCount)
                    val buffer = memory.mapReadWrite()
                    try {
                        image.copyPixelsToBuffer(buffer)
                    } finally {
                        SharedMemory.unmap(buffer)
                    }
                    memory.setProtect(OsConstants.PROT_READ)
                    last = memory
                    val runs = textRuns(page)
                    RenderedPage().also {
                        it.width = size.width
                        it.height = size.height
                        it.pageWidth = page.width
                        it.pageHeight = page.height
                        it.pixels = memory
                        it.hasTextLayer = runs != null
                        it.textRuns = runs ?: emptyArray()
                    }
                } finally {
                    image.recycle()
                }
            }
        }

        @Synchronized
        override fun close() {
            last?.close()
            last = null
            pdf?.close()
            pdf = null
            descriptor?.close()
            descriptor = null
        }

        /** Android 15 and later give a page's text with the rectangles it covers; earlier versions have no text layer. */
        private fun textRuns(page: PdfRenderer.Page): Array<PdfTextRun>? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return null
            // A text layer is an improvement on OCR, never a reason to lose the page.
            return try {
                page.textContents.map { content ->
                    PdfTextRun().also { run ->
                        run.text = content.text
                        run.bounds = content.bounds.flatMap { listOf(it.left, it.top, it.right, it.bottom) }.toFloatArray()
                    }
                }.toTypedArray()
            } catch (e: Exception) {
                null
            }
        }

        /** Only the exceptions that Binder can carry across leave this process: anything else would end it. */
        private fun <T> guarded(block: () -> T): T = try {
            block()
        } catch (e: SecurityException) {
            throw e
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException(e.javaClass.simpleName)
        }
    }
}
