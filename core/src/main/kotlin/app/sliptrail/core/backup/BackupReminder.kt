package app.sliptrail.core.backup

import java.time.Duration
import java.time.Instant

/** How long after the last backup the accounts screen reminds of the next one; [days] is null for never. */
enum class ReminderInterval(val days: Int?, val label: String) {
    NEVER(null, "Never"),
    WEEK(7, "After 7 days"),
    MONTH(30, "After 30 days"),
    QUARTER(90, "After 90 days"),
    ;

    companion object {
        val DEFAULT = MONTH
    }
}

/**
 * Whether the accounts screen reminds of a backup at [now]: there are expenses to lose, [interval] is not never, and the
 * [lastBackup] is more than the interval ago or there is none. A restore is no backup, so it does not move [lastBackup].
 */
fun backupDue(now: Instant, lastBackup: Instant?, interval: ReminderInterval, hasExpenses: Boolean): Boolean {
    val days = interval.days ?: return false
    return hasExpenses && (lastBackup == null || Duration.between(lastBackup, now) > Duration.ofDays(days.toLong()))
}

/** What the reminder says about the [lastBackup] as of [now]: "No backup yet", "Last backup today", "yesterday" or "N days ago". */
fun backupAge(now: Instant, lastBackup: Instant?): String {
    if (lastBackup == null) return "No backup yet"
    return when (val days = Duration.between(lastBackup, now).toDays()) {
        0L -> "Last backup today"
        1L -> "Last backup yesterday"
        else -> "Last backup $days days ago"
    }
}
