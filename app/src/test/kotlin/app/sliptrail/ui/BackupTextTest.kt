package app.sliptrail.ui

import app.sliptrail.core.backup.BackupAge
import app.sliptrail.core.backup.BackupProblem
import app.sliptrail.core.backup.ReminderInterval
import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTextTest {
    @Test
    fun everyProblemOfABackupHasItsOwnMessage() {
        val messages = mapOf(
            BackupProblem.NOT_A_BACKUP to "This is not a SlipTrail backup, or it is damaged.",
            BackupProblem.OLDER to "This backup was made by an older version of the app, which this version cannot restore.",
            BackupProblem.NEWER to "This backup was made by a newer version of the app. Update the app first.",
            BackupProblem.DAMAGED to "This encrypted backup is damaged or cut off.",
            BackupProblem.PASSWORD_REQUIRED to "This backup is encrypted. Enter its password.",
            BackupProblem.WRONG_PASSWORD to "Wrong password, or the backup is damaged.",
            BackupProblem.PASSWORD_LOST to "The password was lost. Create the backup again.",
        )
        assertEquals(BackupProblem.entries.toSet(), messages.keys)
        for ((problem, message) in messages) assertEquals(problem.name, message, problem.text().english())
    }

    @Test
    fun theReminderSaysHowOldTheLastBackupIs() {
        assertEquals("No backup yet", BackupAge.None.text().english())
        assertEquals("Last backup today", BackupAge.Today.text().english())
        assertEquals("Last backup yesterday", BackupAge.Yesterday.text().english())
        assertEquals("Last backup 2 days ago", BackupAge.DaysAgo(2).text().english())
        assertEquals("Last backup 45 days ago", BackupAge.DaysAgo(45).text().english())
    }

    @Test
    fun theIntervalsOfTheReminderReadAsAfterSoManyDaysOrNever() {
        assertEquals(
            listOf("Never", "After 7 days", "After 30 days", "After 90 days"),
            ReminderInterval.entries.map { it.text().english() },
        )
    }
}
