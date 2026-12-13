package ledger.receipt.ui

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Runs the real Compose runtime, without a screen, to see what a screen that is closed and opened again remembers. */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscardedStateTest {
    private object NoApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    private val frames = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R = onFrame(0)
    }

    /** What a screen was left with after the user typed "edited" on it, then closed it and opened it again. */
    private fun textAfterReopening(activitySavesState: Boolean) = run {
        var result = ""
        runTest {
            val activity = SaveableStateRegistry(null) { true }
            var route by mutableStateOf("edit")
            lateinit var states: SaveableStateHolder
            var text: MutableState<String>? = null
            val recomposer = Recomposer(coroutineContext + frames)
            val running = launch(frames) { recomposer.runRecomposeAndApplyChanges() }
            val composition = Composition(NoApplier, recomposer)
            composition.setContent { Screens(activity, { route }, { states = it }, { text = it }) }
            advanceUntilIdle()

            text!!.value = "edited"
            if (activitySavesState) activity.performSave()
            states.discard("edit")
            route = "list"
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
            route = "edit"
            Snapshot.sendApplyNotifications()
            advanceUntilIdle()
            result = text!!.value

            composition.dispose()
            recomposer.cancel()
            running.cancel()
        }
        result
    }

    @Composable
    private fun Screens(
        activity: SaveableStateRegistry,
        route: () -> String,
        onStates: (SaveableStateHolder) -> Unit,
        onText: (MutableState<String>) -> Unit,
    ) {
        CompositionLocalProvider(LocalSaveableStateRegistry provides activity) {
            val states = rememberSaveableStateHolder()
            onStates(states)
            states.SaveableStateProvider(route()) {
                if (route() == "edit") onText(rememberSaveable { mutableStateOf("original") })
            }
        }
    }

    @Test
    fun aClosedScreenStartsOverWhenOpenedAgain() {
        assertEquals("original", textAfterReopening(activitySavesState = false))
    }

    @Test
    fun aClosedScreenStartsOverEvenIfTheActivitySavedItsStateWhileItWasShown() {
        assertEquals("original", textAfterReopening(activitySavesState = true))
    }
}
