package ledger.receipt.ocr

import android.app.ActivityManager
import android.app.ApplicationExitInfo.REASON_CRASH_NATIVE
import android.content.Context

/** Describes how this app's process last ended at or after [since], from the system's exit records. */
internal fun lastExit(context: Context, since: Long): String? =
    context.getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(null, 0, 0)
        .firstOrNull { it.timestamp >= since }
        ?.run {
            val crash = if (reason == REASON_CRASH_NATIVE) {
                // A crash record that can't be read must not hide the exit reason.
                runCatching { traceInputStream?.use { summarizeTombstone(it.readBytes()) } }
                    .getOrElse { "unreadable crash record: $it" }
            } else {
                null
            }
            "exit reason $reason, status $status, $description" + crash?.let { "\n$it" }.orEmpty()
        }
