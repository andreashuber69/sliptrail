package app.sliptrail.privacy

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import app.sliptrail.core.lock.LockState
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.suspendCancellableCoroutine

/** What unlocks the app: a fingerprint or face, or else the phone's own PIN, pattern or password. */
private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

/**
 * The app lock (package 7.8): whether it is on is kept in the app's preferences, and the rules for when it locks are in
 * [LockState]. The activity reports when it stops and starts. It is a gate on the screens and nothing more: the database and
 * photos are as they are.
 */
class AppLock(private val context: Context, private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private val preferences = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(LockState(enabled = preferences.getBoolean(LOCK, false)))
    private val possible = MutableStateFlow(canUnlock())

    val state: StateFlow<LockState> = current

    /** Whether the phone has a screen lock or a biometric to unlock with; the lock cannot be on without. */
    val available: StateFlow<Boolean> = possible

    /** The activity left the screen. */
    fun stopped() = current.update { it.stopped(clock()) }

    /** The activity is on the screen again: locks after a long absence, and switches itself off if the phone has no screen lock any more. */
    fun started() {
        possible.value = canUnlock()
        current.update { it.started(clock(), possible.value) }
        save()
    }

    fun unlocked() = current.update { it.unlocked() }

    /** Switches the lock on or off. Switching on is for the caller to confirm with [authenticate] first. */
    fun enable(on: Boolean) {
        current.value = current.value.enabled(on)
        save()
    }

    private fun save() = preferences.edit().putBoolean(LOCK, current.value.enabled).apply()

    private fun canUnlock() = context.getSystemService(BiometricManager::class.java)?.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    private companion object {
        const val LOCK = "app_lock"
    }
}

/** Asks with Android's own prompt, titled [title], and returns whether it was passed. Cancelling the coroutine closes the prompt. */
suspend fun authenticate(context: Context, title: String): Boolean = suspendCancellableCoroutine { continuation ->
    val signal = CancellationSignal()
    continuation.invokeOnCancellation { signal.cancel() }
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(AUTHENTICATORS)
        .setConfirmationRequired(false)
        .build()
        .authenticate(
            signal,
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    if (continuation.isActive) continuation.resume(false)
                }
            },
        )
}
