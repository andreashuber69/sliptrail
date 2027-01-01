package app.sliptrail.selftest

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.ui.BackButton
import app.sliptrail.ui.BrandButton
import app.sliptrail.ui.LedgerTopAppBar
import kotlinx.coroutines.launch

private const val HELPER = "OCR runs in the helper app"
private const val NETWORK = "OCR process can't connect"
private const val SAMPLE = "OCR of the bundled sample"
private const val PHOTO = "OCR of a picked photo"
private val CHECKS = listOf(HELPER, NETWORK, SAMPLE, PHOTO)

/** The OCR self-test for Gate G0: runs on start, then on demand. */
@Composable
fun SelfTestScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val test = remember { SelfTest(context.applicationContext) }
    val outcomes = remember { mutableStateMapOf<String, Outcome>() }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun runChecks(vararg checks: Pair<String, suspend () -> Outcome>) {
        running = true
        for ((name, check) in checks) {
            outcomes.remove(name)
            outcomes[name] = check()
        }
        running = false
    }

    suspend fun runAll() = runChecks(HELPER to test::helper, NETWORK to test::network, SAMPLE to test::sample)
    val pickPhoto = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { runChecks(PHOTO to { test.photo(uri) }) }
    }
    LaunchedEffect(Unit) { runAll() }

    Scaffold(topBar = { LedgerTopAppBar(title = { Text(stringResource(R.string.selftest_title)) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.selftest_title), style = MaterialTheme.typography.headlineSmall)
            val passed = CHECKS.count { outcomes[it]?.passed == true }
            Text(if (running) stringResource(R.string.selftest_running) else stringResource(R.string.selftest_passed, passed, CHECKS.size))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandButton(onClick = { scope.launch { runAll() } }, enabled = !running) { Text(stringResource(R.string.selftest_run_again)) }
                BrandButton(
                    onClick = { pickPhoto.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
                    enabled = !running,
                ) { Text(stringResource(R.string.selftest_pick_photo)) }
                OutlinedButton(onClick = { copyReport(context, outcomes) }, enabled = !running) {
                    Text(stringResource(R.string.selftest_copy_report))
                }
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (name in CHECKS) OutcomeCard(name, outcomes[name])
                }
            }
        }
    }
}

@Composable
private fun OutcomeCard(name: String, outcome: Outcome?) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(outcome?.run { "${verdict(passed)}: $summary" } ?: stringResource(R.string.selftest_not_run))
            if (!outcome?.text.isNullOrEmpty()) {
                Text(outcome.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun verdict(passed: Boolean) = if (passed) "PASS" else "FAIL"

/** Copies a report for the phase PR; the picked photo's text stays out of it. */
private fun copyReport(context: Context, outcomes: Map<String, Outcome>) {
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    val report = buildString {
        appendLine("OCR self-test, app $version, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
        for (name in CHECKS) {
            appendLine("- $name: ${outcomes[name]?.run { "${verdict(passed)}, $summary" } ?: "not run"}")
        }
        outcomes[SAMPLE]?.let { append("\nSample text:\n${it.text}") }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("OCR self-test", report))
}
