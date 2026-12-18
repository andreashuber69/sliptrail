package app.sliptrail.core.lock

import java.time.Duration

/** How long the app may be out of sight before it locks: more than this. */
val LOCK_AFTER: Duration = Duration.ofMinutes(1)

/**
 * The app lock (package 7.8): whether it is [enabled], whether the app is [locked] right now, and when the app left the
 * screen ([leftAt], in milliseconds of a clock that keeps running while the phone sleeps). A process that starts
 * anew starts locked, since [locked] follows [enabled] until the first unlock. The lock is a gate on the screens: it
 * knows nothing of the data behind them.
 */
data class LockState(val enabled: Boolean = false, val locked: Boolean = enabled, val leftAt: Long? = null) {
    /** The app left the screen at [now]. */
    fun stopped(now: Long) = copy(leftAt = now)

    /**
     * The app is back on the screen at [now]. It locks if it was away for more than [LOCK_AFTER]. If the phone has lost
     * its screen lock ([available] is false) there is nothing to unlock with, so the lock switches itself off.
     */
    fun started(now: Long, available: Boolean): LockState = when {
        !enabled -> this
        !available -> LockState()
        leftAt != null && now - leftAt > LOCK_AFTER.toMillis() -> copy(locked = true, leftAt = null)
        else -> copy(leftAt = null)
    }

    fun unlocked() = copy(locked = false)

    /** The switch in Settings: the app is in use, so it is unlocked either way. */
    fun enabled(on: Boolean) = LockState(enabled = on, locked = false)
}
