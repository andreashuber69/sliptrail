package app.sliptrail.ui

import app.sliptrail.R
import app.sliptrail.core.backup.BackupProblem
import app.sliptrail.text.UiText
import app.sliptrail.text.uiText

/** What the backup screen says about a backup that was refused or could not be made. */
internal fun BackupProblem.text(): UiText = uiText(
    when (this) {
        BackupProblem.NOT_A_BACKUP -> R.string.backup_problem_not_a_backup
        BackupProblem.OLDER -> R.string.backup_problem_older
        BackupProblem.NEWER -> R.string.backup_problem_newer
        BackupProblem.DAMAGED -> R.string.backup_problem_damaged
        BackupProblem.PASSWORD_REQUIRED -> R.string.backup_problem_password_required
        BackupProblem.WRONG_PASSWORD -> R.string.backup_problem_wrong_password
        BackupProblem.PASSWORD_LOST -> R.string.backup_problem_password_lost
    },
)
