package ledger.receipt.ocr

import android.app.Application
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.internal.CommonComponentRegistrar
import com.google.mlkit.common.sdkinternal.MlKitContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.common.internal.VisionCommonRegistrar
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.internal.TextRegistrar
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Runs ML Kit text recognition in an isolated process (see the manifest), which can neither
 * reach the network nor open the app's files, so images arrive as file descriptors.
 */
open class OcrService : Service() {
    /** Whether ML Kit may run in this process. */
    protected open fun mayRunMlKit() = Process.isIsolated()

    private val recognizerDelegate = lazy {
        check(mayRunMlKit()) { "ML Kit may only run in the isolated OCR process" }
        // ML Kit's own component discovery reads the manifest through PackageManager, which an
        // isolated process may not be allowed to query, so the registrars are listed here.
        MlKitContext.initializeIfNeeded(
            applicationContext,
            listOf(CommonComponentRegistrar(), VisionCommonRegistrar(), TextRegistrar()),
        )
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }
    private val recognizer by recognizerDelegate

    @Volatile
    private var uncaught: String? = null

    override fun onCreate() {
        // ML Kit's background threads, such as its usage logging, may fail in the sandbox. Keep the
        // process alive so that recognition can still finish, and let the self-test show the error.
        Thread.setDefaultUncaughtExceptionHandler { thread, e -> uncaught = "${thread.name}: ${describe(e)}" }
    }

    override fun onBind(intent: Intent): IBinder = object : IOcrService.Stub() {
        override fun recognize(image: ParcelFileDescriptor): String = reportingFailures {
            val bytes = ParcelFileDescriptor.AutoCloseInputStream(image).use { it.readBytes() }
            val task = recognizer.process(InputImage.fromBitmap(decode(bytes), 0))
            try {
                Tasks.await(task, 30, TimeUnit.SECONDS).text
            } catch (e: TimeoutException) {
                throw IllegalStateException("Text recognition timed out, uncaught: $uncaught", e)
            }
        }

        override fun processName(): String = Application.getProcessName()

        override fun isIsolated() = Process.isIsolated()

        override fun connectionError(): String? =
            try {
                Socket().use { it.connect(InetSocketAddress(PROBE_ADDRESS, 443), 2_000) }
                null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }

        override fun uncaughtError() = uncaught
    }

    override fun onDestroy() {
        if (recognizerDelegate.isInitialized()) recognizer.close()
    }
}

/** TEST-NET-1 (RFC 5737) is never routed, so even a connection attempt that is allowed reaches nobody. */
private const val PROBE_ADDRESS = "192.0.2.1"

private const val MAX_EDGE = 4096

/** Decodes with the EXIF rotation applied, downsampled so that the longer edge fits MAX_EDGE. */
private fun decode(bytes: ByteArray): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSampleSize((maxOf(info.size.width, info.size.height) + MAX_EDGE - 1) / MAX_EDGE)
    }

/** Rethrows any failure as IllegalStateException, which Binder passes to the caller, message included. */
private inline fun <T> reportingFailures(block: () -> T): T =
    try {
        block()
    } catch (e: Throwable) {
        throw IllegalStateException(describe(e))
    }

/** The cause chain of [e], and where its root cause was thrown. */
private fun describe(e: Throwable): String {
    val chain = generateSequence(e) { it.cause }.filter { it !is ExecutionException }.toList().ifEmpty { listOf(e) }
    return chain.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" } +
        chain.last().stackTrace.take(6).joinToString("") { "\n  at $it" }
}
