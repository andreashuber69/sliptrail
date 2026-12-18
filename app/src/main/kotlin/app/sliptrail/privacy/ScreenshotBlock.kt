package app.sliptrail.privacy

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Whether screenshots and screen recordings of the app are blocked (package 7.7), kept in the app's preferences. It is
 * off by default. The activity sets `FLAG_SECURE` on its window while it is on, which also blanks the recent-apps view.
 * Compose's dialogs and menus take the flag over from the window they open from, the photo viewer among them.
 */
class ScreenshotBlock(context: Context) {
    private val preferences = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(preferences.getBoolean(BLOCKED, false))

    val blocked: StateFlow<Boolean> = state

    fun block(blocked: Boolean) {
        preferences.edit().putBoolean(BLOCKED, blocked).apply()
        state.value = blocked
    }

    private companion object {
        const val BLOCKED = "block_screenshots"
    }
}
