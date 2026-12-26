package app.sliptrail.backup

import android.net.Uri
import app.sliptrail.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How a backup or a restore ended. */
sealed interface BackupOutcome {
    /** [message] says what was done, or what went wrong; [encrypted] that a backup was saved with a password, which is then no longer needed. */
    data class Done(val message: UiText, val encrypted: Boolean = false) : BackupOutcome

    /** The backup at [uri] is encrypted and needs its password; [wrong] if the one given did not open it. */
    data class NeedsPassword(val uri: Uri, val wrong: Boolean) : BackupOutcome
}

/** Whether a backup or restore runs, and how the last one ended, until the backup screen has taken that. */
data class BackupState(val busy: Boolean = false, val outcome: BackupOutcome? = null)

/**
 * Runs backups and restores for the backup screen and keeps their state. It lives as long as the process: turning the phone
 * makes a new screen, while the task goes on.
 */
class BackupRunner(private val scope: CoroutineScope) {
    private val current = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = current

    fun start(task: suspend () -> BackupOutcome) {
        current.value = BackupState(busy = true)
        scope.launch { current.value = BackupState(outcome = task()) }
    }

    /** The screen has shown or acted on the outcome. */
    fun taken() = current.update { it.copy(outcome = null) }
}
