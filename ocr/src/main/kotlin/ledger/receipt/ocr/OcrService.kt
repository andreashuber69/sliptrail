package ledger.receipt.ocr

import android.app.Application
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.os.IBinder
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Runs ML Kit text recognition in the OCR helper app, which has no INTERNET permission and so can't
 * open network sockets. Only apps signed with the same key may bind it (see the manifest), and
 * images arrive as file descriptors.
 * It must never log recognized text: its warnings and errors end up in the shareable self-test report.
 */
class OcrService : Service() {
    private val recognizerDelegate = lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val recognizer by recognizerDelegate

    override fun onBind(intent: Intent): IBinder = object : IOcrService.Stub() {
        override fun recognize(image: ParcelFileDescriptor): OcrResult = reportingFailures {
            val bytes = ParcelFileDescriptor.AutoCloseInputStream(image).use { it.readBytes() }
            val bitmap = decode(bytes)
            val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0)), 1, TimeUnit.MINUTES)
            OcrResult().apply {
                width = bitmap.width
                height = bitmap.height
                lines = text.textBlocks.flatMap { it.lines }.mapNotNull(::recognizedLine).toTypedArray()
            }
        }

        override fun processName(): String = Application.getProcessName()

        override fun connectionError(): String? =
            try {
                Socket().use { it.connect(InetSocketAddress(PROBE_ADDRESS, 443), 2_000) }
                null
            } catch (e: Exception) {
                e.message ?: e.toString()
            }

        override fun exitSince(since: Long): String? = reportingFailures { lastExit(this@OcrService, since) }
    }

    override fun onDestroy() {
        if (recognizerDelegate.isInitialized()) recognizer.close()
    }
}

/** The line with its box and angle, or null if ML Kit gives it no box: the parser can't place such a line. */
private fun recognizedLine(line: Text.Line): RecognizedLine? {
    val box = line.boundingBox ?: return null
    return RecognizedLine().apply {
        text = line.text
        left = box.left
        top = box.top
        right = box.right
        bottom = box.bottom
        angle = line.angle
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

/**
 * Rethrows any exception as IllegalStateException, which Binder passes to the caller, message
 * included. An Error ends the process instead of leaving it, and ML Kit in it, broken for the next call.
 */
private inline fun <T> reportingFailures(block: () -> T): T =
    try {
        block()
    } catch (e: Exception) {
        throw IllegalStateException(describe(e))
    }

/** The cause chain of [e], and where its root cause was thrown. */
private fun describe(e: Throwable): String {
    val chain = generateSequence(e) { it.cause }.filter { it !is ExecutionException }.toList().ifEmpty { listOf(e) }
    return chain.joinToString(" <- ") { "${it.javaClass.simpleName}: ${it.message}" } +
        chain.last().stackTrace.take(6).joinToString("") { "\n  at $it" }
}
