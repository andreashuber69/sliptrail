package app.sliptrail.core.backup

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupReminderTest {
    private val now = Instant.parse("2026-12-18T12:00:00Z")

    private fun daysAgo(days: Long, extraSeconds: Long = 0) = now.minusSeconds(days * 86_400 + extraSeconds)

    @Test
    fun remindsOfAnInstallWithExpensesAndNoBackup() {
        assertTrue(backupDue(now, null, ReminderInterval.MONTH, hasExpenses = true))
        assertTrue(backupDue(now, null, ReminderInterval.WEEK, hasExpenses = true))
    }

    @Test
    fun staysQuietWithoutExpensesOrWhenNever() {
        assertFalse(backupDue(now, null, ReminderInterval.MONTH, hasExpenses = false))
        assertFalse(backupDue(now, daysAgo(400), ReminderInterval.MONTH, hasExpenses = false))
        assertFalse(backupDue(now, null, ReminderInterval.NEVER, hasExpenses = true))
        assertFalse(backupDue(now, daysAgo(400), ReminderInterval.NEVER, hasExpenses = true))
    }

    @Test
    fun remindsOnlyOnceTheBackupIsOlderThanTheChosenDays() {
        for (interval in listOf(ReminderInterval.WEEK, ReminderInterval.MONTH, ReminderInterval.QUARTER)) {
            val days = interval.days!!.toLong()
            assertFalse(backupDue(now, daysAgo(0), interval, true), "$interval, today")
            assertFalse(backupDue(now, daysAgo(days - 1), interval, true), "$interval, a day before")
            assertFalse(backupDue(now, daysAgo(days), interval, true), "$interval, to the second")
            assertTrue(backupDue(now, daysAgo(days, 1), interval, true), "$interval, a second after")
            assertTrue(backupDue(now, daysAgo(days + 1), interval, true), "$interval, a day after")
        }
    }

    @Test
    fun aBackupInTheFutureIsNotOldEnough() {
        assertFalse(backupDue(now, now.plusSeconds(3600), ReminderInterval.WEEK, true))
    }

    @Test
    fun theIntervalsAreNeverAndSevenThirtyAndNinetyDaysWithThirtyAsTheDefault() {
        assertEquals(listOf(null, 7, 30, 90), ReminderInterval.entries.map { it.days })
        assertEquals(30, ReminderInterval.DEFAULT.days)
    }

    @Test
    fun saysHowOldTheLastBackupIs() {
        assertEquals("No backup yet", backupAge(now, null))
        assertEquals("Last backup today", backupAge(now, daysAgo(0, 3600)))
        assertEquals("Last backup yesterday", backupAge(now, daysAgo(1, 60)))
        assertEquals("Last backup 31 days ago", backupAge(now, daysAgo(31)))
        assertEquals("Last backup today", backupAge(now, now.plusSeconds(60)))
    }
}
