package ledger.receipt.selftest

import android.app.ActivityManager
import android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
import android.app.ApplicationExitInfo.REASON_OTHER
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import ledger.receipt.ocr.ComparisonOcrService
import ledger.receipt.ocr.OcrService
import ledger.receipt.ocr.withOcrService
import java.io.File
import java.net.Socket
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The outcome of one check. [summary] is safe to share; [text] may hold recognized text. */
data class Outcome(val passed: Boolean, val summary: String, val text: String = "")

/** Checks that OCR works in the isolated process and that this process can't reach the network. */
class SelfTest(private val context: Context) {
    suspend fun process() = outcome {
        val (name, isolated) = withOcrService(context) { it.processName() to it.isIsolated() }
        Outcome(isolated, "$name is ${if (isolated) "isolated" else "NOT isolated"}")
    }

    suspend fun network() = outcome {
        val error = withOcrService(context) { it.connectionError() }
        when {
            error == null -> Outcome(false, "The OCR process connected to the network")
            !SOCKET_DENIED.containsMatchIn(error) ->
                Outcome(false, "The connection failed, but not for lack of permission: $error")
            !mainProcessCanOpenSockets() ->
                Outcome(false, "Inconclusive, the app has no network access: allow it and rerun ($error)")
            else -> Outcome(true, "Blocked: $error")
        }
    }

    suspend fun sample() = outcome {
        recognize(openSample()) { SAMPLE_TOTAL.containsMatchIn(it) }
    }

    suspend fun photo(uri: Uri) = outcome {
        val image = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Cannot open the photo")
        recognize(image) { it.isNotBlank() }
    }

    /** Diagnostic only: OCR of the sample in a normal process, which needs the app's network turned off. */
    suspend fun comparison() = outcome {
        if (mainProcessCanOpenSockets()) {
            Outcome(false, "Not run: turn off the app's Network permission first")
        } else {
            recognize(openSample(), ComparisonOcrService::class.java) { SAMPLE_TOTAL.containsMatchIn(it) }
        }
    }

    private fun openSample(): ParcelFileDescriptor {
        val file = File(context.cacheDir, SAMPLE)
        context.assets.open(SAMPLE).use { input -> file.outputStream().use { input.copyTo(it) } }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private suspend fun recognize(
        image: ParcelFileDescriptor,
        service: Class<out OcrService> = OcrService::class.java,
        isExpected: (String) -> Boolean,
    ): Outcome {
        val start = SystemClock.elapsedRealtime()
        val (text, uncaught) = image.use { fd -> withOcrService(context, service) { it.recognize(fd) to it.uncaughtError() } }
        val millis = SystemClock.elapsedRealtime() - start
        val summary = "${text.lines().size} lines in $millis ms, service start included"
        return Outcome(isExpected(text), summary + uncaught?.let { "; uncaught in OCR process: $it" }.orEmpty(), text)
    }

    /** Opens and closes a socket without connecting, which needs the app's network access. */
    private fun mainProcessCanOpenSockets() = runCatching { Socket().use { it.bind(null) } }.isSuccess

    private suspend fun outcome(check: suspend () -> Outcome): Outcome = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            check()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome(false, listOfNotNull(e.message ?: e.toString(), ocrProcessDeath(start)).joinToString("; "))
        }
    }

    /** Describes how the OCR process died since [since], if it did, from the system's exit records. */
    private suspend fun ocrProcessDeath(since: Long): String? {
        delay(1_000) // The system records an exit shortly after the process dies.
        return context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 0)
            // REASON_OTHER is the system stopping the process after the last unbind.
            .firstOrNull { ":ocr" in it.processName && it.timestamp >= since && it.reason != REASON_OTHER }
            ?.run {
                val tombstone = if (reason != REASON_CRASH_NATIVE) null else traceInputStream?.use {
                    runCatching { summarizeTombstone(it.readBytes()) }.getOrElse { e -> "unreadable crash record: $e" }
                }
                "the OCR process died: exit reason $reason, status $status, $description" + tombstone?.let { "\n$it" }.orEmpty()
            }
    }

    private companion object {
        const val SAMPLE = "sample-receipt.png"
        val SAMPLE_TOTAL = Regex("""23[,.] ?45""")
        // Isolation shows as socket creation failing. A connect() refused with EPERM or EACCES can
        // also come from firewall rules (Doze, Battery Saver, VPN lockdown) for a process that has
        // network access.
        val SOCKET_DENIED = Regex("socket failed: (EACCES|EPERM)")
    }
}
