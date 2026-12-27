package app.sliptrail.backup

import app.sliptrail.R
import app.sliptrail.text.uiText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupRunnerTest {
    private val done = BackupOutcome.Done(uiText(R.string.backup_title), encrypted = true)

    @Test
    fun aTaskIsBusyUntilItEndsAndItsOutcomeWaitsUntilItIsTaken() = runTest {
        val runner = BackupRunner(this)
        val gate = CompletableDeferred<Unit>()
        runner.start { gate.await(); done }
        runCurrent()
        // A screen that turning the phone made now sees the task run.
        assertEquals(BackupState(busy = true), runner.state.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals(BackupState(outcome = done), runner.state.value)

        runner.taken()
        assertEquals(BackupState(), runner.state.value)
    }

    @Test
    fun aNewTaskDropsTheOutcomeOfTheOneBefore() = runTest {
        val runner = BackupRunner(this)
        runner.start { done }
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        runner.start { gate.await(); done }
        assertEquals(BackupState(busy = true), runner.state.value)
        gate.complete(Unit)
    }
}
