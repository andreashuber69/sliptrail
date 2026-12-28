package app.sliptrail.backup

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * What was typed into the password fields of the backup screen. It is kept here so that a new screen, as turning the
 * phone makes one, still has it, also when that happens while the file picker is open. It is only in memory, never in
 * the screen's saved state, so it is gone with the process.
 */
class TypedPasswords {
    var password by mutableStateOf("")
    var repeat by mutableStateOf("")

    /** For the encrypted backup that is to be restored. */
    var unlock by mutableStateOf("")

    fun forget() {
        password = ""
        repeat = ""
        unlock = ""
    }
}

/**
 * Runs backups and restores for the backup screen and keeps their state. It lives as long as the process: turning the phone
 * makes a new screen, while the task goes on.
 */
class BackupRunner(private val scope: CoroutineScope) {
    val typed = TypedPasswords()
    private val current = MutableStateFlow(BackupState())
    val state: StateFlow<BackupState> = current

    fun start(task: suspend () -> BackupOutcome) {
        current.value = BackupState(busy = true)
        scope.launch { current.value = BackupState(outcome = task()) }
    }

    /** The screen has shown or acted on the outcome. */
    fun taken() = current.update { it.copy(outcome = null) }
}
