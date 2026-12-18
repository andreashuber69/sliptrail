package app.sliptrail.backup

import android.content.Context
import app.sliptrail.core.backup.ReminderInterval
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * When the last backup was made and how long after it the accounts screen reminds of the next one, kept in the app's
 * preferences, and so not in backups. A restore is no backup and does not touch it. There are no notifications and no
 * background work: the reminder is a line on the accounts screen.
 */
class BackupReminder(context: Context) {
    private val preferences = context.getSharedPreferences("backup", Context.MODE_PRIVATE)
    private val last = MutableStateFlow(preferences.getLong(LAST, NONE).takeIf { it != NONE }?.let(Instant::ofEpochSecond))
    private val after = MutableStateFlow(ReminderInterval.entries.firstOrNull { it.name == preferences.getString(INTERVAL, null) } ?: ReminderInterval.DEFAULT)

    /** The time of the last backup that was saved, or null if there is none. */
    val lastBackup: StateFlow<Instant?> = last

    /** How long after a backup the reminder shows. */
    val interval: StateFlow<ReminderInterval> = after

    /** A backup was saved at [at]. */
    fun backedUp(at: Instant = Instant.now()) {
        preferences.edit().putLong(LAST, at.epochSecond).apply()
        last.value = Instant.ofEpochSecond(at.epochSecond)
    }

    fun remindAfter(interval: ReminderInterval) {
        preferences.edit().putString(INTERVAL, interval.name).apply()
        after.value = interval
    }

    private companion object {
        const val LAST = "last"
        const val INTERVAL = "interval"
        const val NONE = Long.MIN_VALUE
    }
}
