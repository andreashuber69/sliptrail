package app.sliptrail.scan

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.net.Uri
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.os.SharedMemory
import androidx.annotation.StringRes
import app.sliptrail.R
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.pdf.PageRect
import app.sliptrail.core.pdf.TextRun
import app.sliptrail.core.pdf.textLayerLines
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** A file from another app is copied only up to this size: a receipt is a few pages, and the rest could fill the cache. */
const val MAX_FILE_BYTES = 50L * 1024 * 1024

/** Why a PDF or image cannot be used: the [text] for the user, which is turned into words only when it is shown. */
class ImportProblem(val text: UiText, cause: Throwable? = null) : Exception(cause) {
    constructor(@StringRes id: Int, cause: Throwable? = null) : this(uiText(id), cause)
}

/** A page of a PDF drawn to [image], and the lines of its text layer if it has one that reads as text, which stand in for OCR. */
class PdfPage(val image: Bitmap, val lines: List<OcrLine>?)

/**
 * Copies the file that [uri] names to [target], at most [limit] bytes, and deletes [target] again if that fails. The other
 * app's access to the file may end at any time, and [PdfRenderer] needs a file it can seek in.
 */
fun copyFile(resolver: ContentResolver, uri: Uri, target: File, limit: Long = MAX_FILE_BYTES) {
    try {
        val input = resolver.openInputStream(uri) ?: throw ImportProblem(R.string.import_cannot_open)
        input.use { source ->
            target.parentFile?.mkdirs()
            target.outputStream().use { sink ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > limit) throw ImportProblem(uiText(R.string.import_too_large, limit / (1024 * 1024)))
                    sink.write(buffer, 0, read)
                }
            }
        }
    } catch (e: Throwable) {
        target.delete()
        throw if (e is IOException || e is SecurityException) ImportProblem(R.string.import_cannot_read, e) else e
    }
}

/**
 * The pages of the PDF file [file], drawn one at a time by [PdfRenderService] in a process of its own, which gets only the
 * file and gives back pixels and text. What it gives back is checked and not trusted: a PDF that took the renderer over could
 * send anything. A renderer that dies is an [ImportProblem] and not a crash of the app. Close it when done.
 */
class PdfPages(private val context: Context, file: File) : AutoCloseable {
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            connected.complete(IPdfRenderService.Stub.asInterface(binder))
        }

        override fun onServiceDisconnected(name: ComponentName) {
            connected.completeExceptionally(ImportProblem(R.string.import_pdf_cannot_read))
        }

        override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)

        override fun onNullBinding(name: ComponentName) = onServiceDisconnected(name)
    }
    private val connected = CompletableFuture<IPdfRenderService>()
    private val service: IPdfRenderService
    private var bound = false

    /** Runs the calls to the renderer, so that one that never returns can be given up. */
    private val calls = Executors.newSingleThreadExecutor()

    /** The number of pages. */
    val count: Int

    init {
        // A new process for every PDF: nothing that one PDF did to its renderer is there for the next.
        val name = "pdf_${UUID.randomUUID().toString().replace('-', '_')}"
        bound = context.bindIsolatedService(Intent(context, PdfRenderService::class.java), Context.BIND_AUTO_CREATE, name, Runnable::run, connection)
        try {
            if (!bound) throw ImportProblem(R.string.import_pdf_cannot_read)
            service = try {
                connected.get(START_SECONDS, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                throw e.cause as? ImportProblem ?: ImportProblem(R.string.import_pdf_cannot_read, e)
            } catch (e: TimeoutException) {
                throw ImportProblem(R.string.import_pdf_cannot_read, e)
            }
            count = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                try {
                    call(START_SECONDS) { service.open(descriptor) }
                } catch (e: SecurityException) {
                    throw ImportProblem(R.string.import_pdf_password, e)
                } catch (e: IllegalArgumentException) {
                    throw ImportProblem(R.string.import_pdf_damaged, e)
                } catch (e: RuntimeException) {
                    throw ImportProblem(R.string.import_pdf_cannot_read, e)
                } catch (e: RemoteException) {
                    throw ImportProblem(R.string.import_pdf_cannot_read, e)
                }
            }
            if (count < 0) throw ImportProblem(R.string.import_pdf_cannot_read)
        } catch (e: Throwable) {
            unbind()
            throw e
        }
    }

    /**
     * Draws page [index] (from 0) on white at 150 dpi, at most [maxEdge] pixels along its longer side, with its text layer
     * where the phone offers one. The caller recycles the image.
     */
    fun draw(index: Int, maxEdge: Int): PdfPage {
        val page = try {
            call(PAGE_SECONDS) { service.draw(index, maxEdge) }
        } catch (e: RemoteException) {
            throw ImportProblem(R.string.import_pdf_cannot_read, e)
        } catch (e: RuntimeException) {
            throw ImportProblem(R.string.import_page_cannot_draw, e)
        }
        val memory = page.pixels
        try {
            val width = page.width
            val height = page.height
            if (width !in 1..maxEdge || height !in 1..maxEdge || memory == null || memory.size < width.toLong() * height * 4) {
                throw ImportProblem(R.string.import_page_cannot_draw)
            }
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val buffer = memory.mapReadOnly()
                try {
                    buffer.limit(width * height * 4)
                    image.copyPixelsFromBuffer(buffer)
                } finally {
                    SharedMemory.unmap(buffer)
                }
                val scale = width / page.pageWidth.toFloat()
                val scaleY = height / page.pageHeight.toFloat()
                // A text layer is an improvement on OCR, never a reason to lose the page.
                val lines = if (page.hasTextLayer && page.pageWidth > 0 && page.pageHeight > 0) {
                    try { textLayerLines(runsOf(page), scale, scaleY, width, height) } catch (e: Exception) { null }
                } else {
                    null
                }
                return PdfPage(image, lines)
            } catch (e: Throwable) {
                image.recycle()
                throw e
            }
        } finally {
            memory?.close()
        }
    }

    override fun close() {
        try {
            call(CLOSE_SECONDS) { service.close() }
        } catch (e: Exception) {
            // The renderer may be gone already.
        }
        unbind()
    }

    /**
     * Calls the renderer and waits [seconds] for it. A renderer that does not answer is given up by unbinding it, which ends its
     * process, and the call is an [ImportProblem]. Exceptions of the call are thrown as they are, and an error is an
     * [ImportProblem]: a reply can make one, such as an array whose length Android 13 and 14 allocate before they read it.
     */
    private fun <T> call(seconds: Long, block: () -> T): T {
        val task = calls.submit(Callable(block))
        try {
            return task.get(seconds, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            task.cancel(true)
            unbind()
            throw ImportProblem(R.string.import_pdf_too_slow, e)
        } catch (e: ExecutionException) {
            throw e.cause as? Exception ?: ImportProblem(R.string.import_pdf_cannot_read, e.cause)
        }
    }

    private fun unbind() {
        calls.shutdown()
        if (bound) context.unbindService(connection)
        bound = false
    }

    /** The runs of [page]'s text layer. A layer cut short would read worse than OCR, so one with too many runs is refused. */
    private fun runsOf(page: RenderedPage): List<TextRun> {
        check(page.textRuns.size <= MAX_RUNS) { "${page.textRuns.size} text runs" }
        return page.textRuns.map { run ->
            val bounds = run.bounds ?: floatArrayOf()
            TextRun(run.text.orEmpty(), (0 until bounds.size / 4).map { PageRect(bounds[4 * it], bounds[4 * it + 1], bounds[4 * it + 2], bounds[4 * it + 3]) })
        }
    }

    private companion object {
        /** How long the renderer may take to start, and to open a PDF. */
        const val START_SECONDS = 20L

        /** … to draw a page, and to close. */
        const val PAGE_SECONDS = 60L
        const val CLOSE_SECONDS = 5L

        /** A page whose text layer has more runs than this is read by OCR: a receipt has a few hundred. */
        const val MAX_RUNS = 20_000
    }
}
