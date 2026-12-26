package app.sliptrail.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.sliptrail.R
import app.sliptrail.privacy.AppLock
import app.sliptrail.privacy.authenticate

/** Whether the app is locked, for the screens inside [Locked]. */
val LocalAppLocked = compositionLocalOf { false }

/**
 * Shows [content] and, while [lock] is locked, a screen of its own on top of it that asks to unlock. [content] stays in
 * the composition, so that a scan or an edit that was open comes back as it was, but it is not drawn, cannot be
 * reached by touch or screen reader, and the lock screen is a window above the dialogs and menus that are open already.
 * The lock window also holds the keyboard focus, which is what keeps keys away from the screens under it.
 *
 * A window that opens later lies above the lock screen, so no screen may open a dialog on its own while
 * [LocalAppLocked] is true, such as when a task of the screen ends; it waits for the unlock instead. For the same
 * reason an activity that starts locked, after a restart of the process or of the activity, composes [content] only
 * after the first unlock: the screens that load late would restore their dialogs, and those would open above the lock
 * screen. Their saved state waits for the unlock.
 */
@Composable
fun Locked(lock: AppLock, content: @Composable () -> Unit) {
    val locked = lock.state.collectAsState().value.locked
    var opened by remember { mutableStateOf(!locked) }
    if (!locked) SideEffect { opened = true }
    if (opened || !locked) CompositionLocalProvider(LocalAppLocked provides locked) {
        Box(Modifier.fillMaxSize().then(if (locked) Modifier.alpha(0f).clearAndSetSemantics {}.focusProperties { canFocus = false } else Modifier)) { content() }
    }
    if (locked) LockScreen(lock::unlocked)
}

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prompt = stringResource(R.string.lock_prompt)
    var attempt by remember { mutableIntStateOf(0) }
    // Android's prompt opens whenever the app is in front and closes when it leaves; "Unlock" opens it again after it was cancelled.
    LaunchedEffect(attempt) {
        (activity as LifecycleOwner).repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (authenticate(context, prompt)) onUnlocked()
        }
    }
    // Back leaves the app rather than the lock, and nothing outside the window counts as a click on it.
    Dialog(
        onDismissRequest = { activity?.moveTaskToBack(true) },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The icon's green, as the status bar icons stay light on every screen and would not show on the page colour in light mode.
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxSize(), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
            Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                Text(stringResource(R.string.lock_title), style = MaterialTheme.typography.titleLarge)
                OutlinedButton(
                    onClick = { attempt++ },
                    Modifier.padding(top = 24.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.onPrimaryContainer),
                    border = BorderStroke(1.dp, colors.onPrimaryContainer),
                ) { Text(stringResource(R.string.lock_unlock)) }
            }
        }
    }
}
