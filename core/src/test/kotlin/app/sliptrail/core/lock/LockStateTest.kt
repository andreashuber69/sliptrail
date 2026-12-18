package app.sliptrail.core.lock

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LockStateTest {
    private val minute = 60_000L
    private val on = LockState(enabled = true).unlocked()

    @Test
    fun aProcessThatStartsAnewStartsLockedWhileTheLockIsOn() {
        assertTrue(LockState(enabled = true).locked)
        assertFalse(LockState(enabled = false).locked)
    }

    @Test
    fun theFirstStartKeepsItLocked() {
        assertTrue(LockState(enabled = true).started(now = 5 * minute, available = true).locked)
    }

    @Test
    fun unlockingOpensTheAppUntilItIsAwayForTooLong() {
        val state = LockState(enabled = true).unlocked()
        assertFalse(state.locked)
        assertTrue(state.enabled)
        assertTrue(state.stopped(0).started(minute + 1, available = true).locked)
    }

    @Test
    fun aMinuteAwayDoesNotLockButMoreDoes() {
        assertFalse(on.stopped(0).started(minute, available = true).locked)
        assertTrue(on.stopped(0).started(minute + 1, available = true).locked)
    }

    @Test
    fun comingBackQuicklyAfterwardsNeverAddsUp() {
        var state = on
        var now = 0L
        repeat(5) {
            state = state.stopped(now).started(now + 50_000, available = true)
            now += 50_000
        }
        assertFalse(state.locked)
    }

    @Test
    fun aLockedAppStaysLockedWhateverTheTime() {
        val locked = on.stopped(0).started(2 * minute, available = true)
        assertTrue(locked.locked)
        assertTrue(locked.stopped(3 * minute).started(3 * minute + 1, available = true).locked)
    }

    @Test
    fun aStartIsMeasuredFromTheLastStop() {
        val state = on.stopped(0).started(10_000, available = true).stopped(5 * minute).started(5 * minute + 10_000, available = true)
        assertFalse(state.locked)
    }

    @Test
    fun anAppThatIsOffNeverLocks() {
        val off = LockState()
        assertFalse(off.stopped(0).started(10 * minute, available = true).locked)
    }

    @Test
    fun theLockSwitchesItselfOffWhenThePhoneLosesItsScreenLock() {
        val locked = LockState(enabled = true)
        assertEquals(LockState(), locked.started(0, available = false))
        assertEquals(LockState(), on.stopped(0).started(minute / 2, available = false))
    }

    @Test
    fun switchingTheLockOnLeavesTheAppOpen() {
        val state = LockState().enabled(true)
        assertTrue(state.enabled)
        assertFalse(state.locked)
        assertFalse(state.enabled(false).enabled)
    }
}
