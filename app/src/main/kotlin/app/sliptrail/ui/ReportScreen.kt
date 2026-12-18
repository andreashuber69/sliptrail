package app.sliptrail.ui

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.sliptrail.core.report.CsvDelimiter
import app.sliptrail.core.report.ExpenseReport
import app.sliptrail.core.report.Margins
import app.sliptrail.core.report.PaperSize
import app.sliptrail.core.report.PhotoPage
import app.sliptrail.core.report.ReportExpense
import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.core.report.buildReport
import app.sliptrail.core.report.writeCsv
import app.sliptrail.core.report.writeCsvZip
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.report.PdfReport
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PeriodKind(val label: String) { MONTH("Month"), YEAR("Year"), CUSTOM("Custom period") }

private enum class Edge { FROM, TO }

/** What the report is saved as; a CSV with photos is a ZIP. */
private enum class Output(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    CSV("csv", "text/csv"),
    ZIP("zip", "application/zip"),
}

private const val PREFERENCES = "report"
private const val PAPER = "paper"
private const val HORIZONTAL = "horizontal"
private const val VERTICAL = "vertical"
private const val DELIMITER = "delimiter"

/** The paper chosen last time, or the usual one where the user lives. */
private fun SharedPreferences.paper() =
    PaperSize.entries.firstOrNull { it.name == getString(PAPER, null) } ?: PaperSize.defaultFor(Locale.getDefault())

/** The CSV separator chosen last time, or the comma. */
private fun SharedPreferences.delimiter() = CsvDelimiter.entries.firstOrNull { it.name == getString(DELIMITER, null) } ?: CsvDelimiter.COMMA

/** The margin chosen last time, or null if the paper's usual one applies. */
private fun SharedPreferences.margin(key: String): Float? = if (contains(key)) getFloat(key, 0f) else null

private fun SharedPreferences.Editor.putMargin(key: String, margin: Float?) = if (margin == null) remove(key) else putFloat(key, margin)

/** Makes a PDF or a CSV of one account's expenses in a month, a year or a period of your own, and saves it through the file picker. */
@Composable
fun ReportScreen(accounts: AccountRepository, expenses: ExpenseRepository, accountId: Long, onBack: () -> Unit) {
    val accountList by accounts.accounts.collectAsState(null)
    accountList?.firstOrNull { it.id == accountId }?.let { ReportForm(it, expenses, onBack) }
}

@Composable
private fun ReportForm(account: Account, repository: ExpenseRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val expenses by remember(account.id) { repository.observeByAccount(account.id) }.collectAsState(null)
    var kind by rememberSaveable { mutableStateOf(PeriodKind.MONTH) }
    var month by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var from by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var to by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by rememberSaveable { mutableStateOf<Edge?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    val preferences = remember { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    var paper by rememberSaveable { mutableStateOf(preferences.paper()) }
    // Null while the paper's usual margin applies, so that it follows a change of paper; only another margin is kept.
    var horizontal by rememberSaveable { mutableStateOf(preferences.margin(HORIZONTAL)) }
    var vertical by rememberSaveable { mutableStateOf(preferences.margin(VERTICAL)) }
    val margins = Margins(horizontal ?: paper.defaultMargin, vertical ?: paper.defaultMargin)
    var delimiter by rememberSaveable { mutableStateOf(preferences.delimiter()) }
    var withPhotos by rememberSaveable { mutableStateOf(true) }
    // The picked file, kept as text so that it survives the app being ended while the picker is open, and what it is for.
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    var targetOutput by rememberSaveable { mutableStateOf(Output.PDF) }
    var busy by remember { mutableStateOf(false) }

    val list = expenses
    val newestFirst = list.orEmpty()
    val months = remember(list) { newestFirst.map { YearMonth.from(it.expense.date) }.distinct() }
    val years = remember(months) { months.map { it.year }.distinct() }
    val newest = newestFirst.firstOrNull()?.expense?.date ?: LocalDate.now()
    val start = from ?: newest.withDayOfMonth(1)
    val end = to ?: newest
    val shownMonth = month?.takeIf { it in months } ?: months.firstOrNull()
    val shownYear = year?.takeIf { it in years } ?: years.firstOrNull()
    val tags = remember(list) { newestFirst.flatMap { details -> details.tags.map { it.name } }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER) }
    val shownTag = tag?.takeIf { it in tags }
    val period = when (kind) {
        PeriodKind.MONTH -> shownMonth?.let { ReportPeriod.Month(it) }
        PeriodKind.YEAR -> shownYear?.let { ReportPeriod.Year(it) }
        PeriodKind.CUSTOM -> if (end.isBefore(start)) null else ReportPeriod.Custom(start, end)
    }
    val report = remember(account, list, period, shownTag) {
        if (list == null || period == null) null else buildReport(account.name, account.currency, period, list.map { it.toReportExpense() }, shownTag)
    }

    fun export(uri: Uri, report: ExpenseReport, output: Output) {
        val photos = withPhotos
        val chosenPaper = paper
        val chosenMargins = margins
        val chosenDelimiter = delimiter
        scope.launch {
            busy = true
            val message = try {
                when (output) {
                    Output.PDF -> {
                        val (pages, size) = saveFile(context, uri) { PdfReport(context.filesDir).write(report, chosenPaper, chosenMargins, photos, LocalDate.now(), it) }
                        "Saved $pages ${if (pages == 1) "page" else "pages"}" + size?.let { ", ${Formatter.formatShortFileSize(context, it)}" }.orEmpty()
                    }
                    Output.CSV -> {
                        val (_, size) = saveFile(context, uri) { writeCsv(report, chosenDelimiter, it) }
                        "Saved ${expenseCount(report)}" + size?.let { ", ${Formatter.formatShortFileSize(context, it)}" }.orEmpty()
                    }
                    Output.ZIP -> {
                        val (contents, size) = saveFile(context, uri) { writeCsvZip(report, chosenDelimiter, context.filesDir, it) }
                        "Saved ${expenseCount(report)} and ${contents.photos} ${if (contents.photos == 1) "photo" else "photos"}" +
                            (if (contents.missingPhotos > 0) " (${contents.missingPhotos} missing)" else "") +
                            size?.let { ", ${Formatter.formatShortFileSize(context, it)}" }.orEmpty()
                    }
                }
            } catch (e: OutOfMemoryError) {
                "Not enough memory for the photos: try a shorter period, or none"
            } catch (e: Exception) {
                "Cannot create the ${output.extension.uppercase()}: ${e.message}"
            }
            busy = false
            snackbar.showSnackbar(message)
        }
    }
    val pickers = Output.entries.associateWith { output ->
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(output.mimeType)) { uri ->
            if (uri != null) target = uri.toString()
        }
    }
    fun pick(output: Output) {
        val picked = period ?: return
        targetOutput = output
        pickers.getValue(output).launch(fileName(account, picked, output.extension))
    }
    LaunchedEffect(target, report) {
        val uri = target
        if (uri != null && report != null) {
            target = null
            export(Uri.parse(uri), report, targetOutput)
        }
    }

    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(
                    title = { Text("Report") },
                    navigationIcon = { BackButton(onBack) },
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AccountLabel(account)
            DropdownField("Period", kind, PeriodKind.entries, { it.label }, { kind = it })
            when (kind) {
                PeriodKind.MONTH ->
                    if (shownMonth == null) Text("No expenses yet.") else DropdownField("Month", shownMonth, months, ::formatMonth, { month = it })
                PeriodKind.YEAR ->
                    if (shownYear == null) Text("No expenses yet.") else DropdownField("Year", shownYear, years, { it.toString() }, { year = it })
                PeriodKind.CUSTOM -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { picking = Edge.FROM }, modifier = Modifier.weight(1f)) { Text("From ${formatDate(start)}") }
                        OutlinedButton(onClick = { picking = Edge.TO }, modifier = Modifier.weight(1f)) { Text("To ${formatDate(end)}") }
                    }
                    if (period == null) Text("The end is before the start.", color = MaterialTheme.colorScheme.error)
                }
            }
            if (tags.isNotEmpty()) DropdownField("Tag", shownTag, listOf(null) + tags, { it ?: "All expenses" }, { tag = it })
            DropdownField("Paper", paper, PaperSize.entries, { it.name }, {
                paper = it
                preferences.edit().putString(PAPER, it.name).apply()
            })
            val keep = { key: String, margin: Float ->
                margin.takeIf { it != paper.defaultMargin }.also { preferences.edit().putMargin(key, it).apply() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MarginField("Left and right", paper, margins.horizontal, Modifier.weight(1f)) { horizontal = keep(HORIZONTAL, it) }
                MarginField("Top and bottom", paper, margins.vertical, Modifier.weight(1f)) { vertical = keep(VERTICAL, it) }
            }
            Row(
                Modifier.fillMaxWidth().toggleable(withPhotos, role = Role.Checkbox, onValueChange = { withPhotos = it }),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(withPhotos, onCheckedChange = null)
                Text("Include the receipt photos")
            }
            DropdownField("CSV separator", delimiter, CsvDelimiter.entries, { it.label }, {
                delimiter = it
                preferences.edit().putString(DELIMITER, it.name).apply()
            })
            if (report != null) Text(summary(report, withPhotos), style = MaterialTheme.typography.bodyMedium)
            val ready = report != null && report.rows.isNotEmpty() && !busy
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandButton(onClick = { pick(Output.PDF) }, enabled = ready, modifier = Modifier.weight(1f)) { Text("Create PDF") }
                OutlinedButton(onClick = { pick(if (withPhotos) Output.ZIP else Output.CSV) }, enabled = ready, modifier = Modifier.weight(1f)) { Text("Create CSV") }
            }
        }
    }

    picking?.let { edge ->
        DatePickerDialogFor(
            if (edge == Edge.FROM) start else end,
            onPick = {
                if (edge == Edge.FROM) from = it else to = it
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

/** A margin to pick from the paper's choices, written in the paper's unit. One picked for the other paper stays in the list. */
@Composable
private fun MarginField(label: String, paper: PaperSize, margin: Float, modifier: Modifier, onSelect: (Float) -> Unit) {
    val options = (paper.marginChoices + margin).distinct().sorted()
    DropdownField(label, margin, options, { paper.marginText(it, Locale.getDefault()) }, onSelect, modifier)
}

/** The report shows every page of a receipt, with its merchant, category and tags. */
private fun ExpenseDetails.toReportExpense() = with(expense) {
    ReportExpense(
        id, date, time, amountMinor, currency, rate, rateManual, comment, photos.map { PhotoPage(it.path, it.ocrText) }, share, merchant, category?.name,
        tags.map { it.name },
    )
}

private fun summary(report: ExpenseReport, withPhotos: Boolean): String {
    val rows = report.rows
    val parts = buildList {
        add(if (rows.size == 1) "1 expense" else "${rows.size} expenses")
        if (report.pendingCount > 0) add("${report.pendingCount} without a rate yet, left out of the total")
        if (withPhotos) rows.sumOf { it.expense.pages.size }.let { add(if (it == 1) "1 photo" else "$it photos") }
    }
    return parts.joinToString(", ") + if (withPhotos) ". The CSV then comes as a ZIP with the photos." else ""
}

private fun expenseCount(report: ExpenseReport) = report.rows.size.let { if (it == 1) "1 expense" else "$it expenses" }

/** A name for the new file, without anything that a file picker might object to. */
private fun fileName(account: Account, period: ReportPeriod, extension: String) =
    "${account.name.replace(Regex("[^\\p{L}\\p{N}._-]+"), "_")}-${period.fileName}.$extension"

/**
 * Lets [write] fill the new document at [uri], and deletes the document if that fails. Returns what [write] returned and
 * the size of the file, if the file provider tells it. Runs to the end even if the screen is left, so that a file is
 * never left half written.
 */
private suspend fun <T> saveFile(context: Context, uri: Uri, write: (OutputStream) -> T): Pair<T, Long?> =
    withContext(Dispatchers.IO + NonCancellable) {
        val resolver = context.contentResolver
        try {
            // "wt" truncates: the picker can return an existing file, and the default mode leaves the end of a longer old one.
            val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open the file")
            val result = BufferedOutputStream(stream).use { write(it) }
            val size = resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
            result to size
        } catch (e: Throwable) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw e
        }
    }
