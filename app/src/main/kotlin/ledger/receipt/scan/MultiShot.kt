package ledger.receipt.scan

import android.content.Context
import java.io.File
import java.io.IOException

/**
 * The multi-shot experiment (package 4.9). The in-app camera takes [count] photos for one scan, each at least
 * [intervalMillis] after the start of the one before, and [ReceiptScanner.read] keeps the one that reads best.
 * Both settings are kept in the preferences, so that experiments with other values need no other build.
 * The log says how the shots of each scan read, to go into the misread report; it holds nothing from the receipts.
 */
class MultiShot(context: Context) {
    private val preferences = context.getSharedPreferences("multishot", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "multishot.log")

    var count: Int
        get() = preferences.getInt(COUNT, DEFAULT_COUNT).takeIf { it in COUNTS } ?: DEFAULT_COUNT
        set(value) = preferences.edit().putInt(COUNT, value).apply()

    var intervalMillis: Long
        get() = preferences.getLong(INTERVAL, DEFAULT_INTERVAL).takeIf { it in INTERVALS } ?: DEFAULT_INTERVAL
        set(value) = preferences.edit().putLong(INTERVAL, value).apply()

    /** Adds [line] to the log, which keeps the last [LOG_LINES]. A log that can't be written is no reason to lose a scan. */
    @Synchronized
    fun add(line: String) {
        try {
            file.writeText((lines() + line).takeLast(LOG_LINES).joinToString("\n", postfix = "\n"))
        } catch (e: IOException) {
            // Nothing to do.
        }
    }

    /** The log, oldest first. */
    @Synchronized
    fun lines(): List<String> = if (file.isFile) file.readLines().takeLast(LOG_LINES) else emptyList()

    companion object {
        val COUNTS = 1..6
        val INTERVALS = listOf(0L, 250L, 500L, 750L, 1000L, 1500L, 2000L)
        private const val DEFAULT_COUNT = 3
        private const val DEFAULT_INTERVAL = 500L
        private const val LOG_LINES = 50
        private const val COUNT = "count"
        private const val INTERVAL = "interval"
    }
}
