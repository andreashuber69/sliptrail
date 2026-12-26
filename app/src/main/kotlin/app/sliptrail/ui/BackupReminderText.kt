package app.sliptrail.ui

import app.sliptrail.R
import app.sliptrail.core.backup.BackupAge
import app.sliptrail.core.backup.ReminderInterval
import app.sliptrail.text.UiText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText

/** What the accounts screen's reminder says about the last backup. */
internal fun BackupAge.text(): UiText = when (this) {
    BackupAge.None -> uiText(R.string.backup_age_none)
    BackupAge.Today -> uiText(R.string.backup_age_today)
    BackupAge.Yesterday -> uiText(R.string.backup_age_yesterday)
    is BackupAge.DaysAgo -> uiPlural(R.plurals.backup_age_days, days)
}

/** How a reminder interval reads in the list of them. */
internal fun ReminderInterval.text(): UiText = days?.let { uiPlural(R.plurals.backup_interval_days, it) } ?: uiText(R.string.backup_interval_never)
