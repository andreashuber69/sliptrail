package app.sliptrail.scan

import android.content.Context

/**
 * The multi-shot scan (packages 4.9 and 4.11). The in-app camera takes [count] photos back to back for one scan, and
 * [ReceiptScanner.read] keeps the one that reads best. The count is kept in the preferences.
 */
class MultiShot(context: Context) {
    private val preferences = context.getSharedPreferences("multishot", Context.MODE_PRIVATE)

    var count: Int
        get() = preferences.getInt(COUNT, DEFAULT_COUNT).takeIf { it in COUNTS } ?: DEFAULT_COUNT
        set(value) = preferences.edit().putInt(COUNT, value).apply()

    companion object {
        val COUNTS = 1..6
        private const val DEFAULT_COUNT = 2
        private const val COUNT = "count"
    }
}
