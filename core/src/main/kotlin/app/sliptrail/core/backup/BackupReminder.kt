package app.sliptrail.core.backup

import java.time.Duration
import java.time.Instant

/** How long after the last backup the accounts screen reminds of the next one; [days] is null for never. */
enum class ReminderInterval(val days: Int?) {
    NEVER(null),
    WEEK(7),
    MONTH(30),
    QUARTER(90),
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

/** How old the last backup is, as the reminder says it: none, today, yesterday or [days] days ago (at least 2). */
sealed interface BackupAge {
    data object None : BackupAge

    data object Today : BackupAge

    data object Yesterday : BackupAge

    data class DaysAgo(val days: Int) : BackupAge
}

/** What the reminder says about the [lastBackup] as of [now]. */
fun backupAge(now: Instant, lastBackup: Instant?): BackupAge {
    if (lastBackup == null) return BackupAge.None
    return when (val days = Duration.between(lastBackup, now).toDays()) {
        0L -> BackupAge.Today
        1L -> BackupAge.Yesterday
        else -> BackupAge.DaysAgo(days.toInt())
    }
}
