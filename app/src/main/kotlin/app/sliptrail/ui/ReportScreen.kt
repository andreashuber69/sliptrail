package app.sliptrail.ui

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.report.CsvDelimiter
import app.sliptrail.core.report.ExpenseReport
import app.sliptrail.core.report.Margins
import app.sliptrail.core.report.PaperSize
import app.sliptrail.core.report.ReportPeriod
import app.sliptrail.core.report.buildReport
import app.sliptrail.core.report.writeCsv
import app.sliptrail.core.report.writeCsvZip
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.toReportExpense
import app.sliptrail.report.PdfReport
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.joinedText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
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

private enum class PeriodKind(@StringRes val label: Int) { MONTH(R.string.report_month), YEAR(R.string.report_year), CUSTOM(R.string.report_custom) }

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
private const val LANGUAGE = "language"

/** The paper chosen last time, or the usual one where the user lives. */
private fun SharedPreferences.paper(locale: Locale) =
    PaperSize.entries.firstOrNull { it.name == getString(PAPER, null) } ?: PaperSize.defaultFor(locale)

/** The language of the report chosen last time, or null for the app's own. */
private fun SharedPreferences.language() = Language.entries.firstOrNull { it.tag == getString(LANGUAGE, null) }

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
    val locale = AppLocale.current()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val expenses by remember(account.id) { repository.observeByAccount(account.id) }.collectAsState(null)
    var kind by rememberSaveable { mutableStateOf(PeriodKind.MONTH) }
    var month by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var from by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var to by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by rememberSaveable { mutableStateOf<Edge?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    val preferences = remember { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    var paper by rememberSaveable { mutableStateOf(preferences.paper(locale)) }
    // Null while the paper's usual margin applies, so that it follows a change of paper; only another margin is kept.
    var horizontal by rememberSaveable { mutableStateOf(preferences.margin(HORIZONTAL)) }
    var vertical by rememberSaveable { mutableStateOf(preferences.margin(VERTICAL)) }
    val margins = Margins(horizontal ?: paper.defaultMargin, vertical ?: paper.defaultMargin)
    var delimiter by rememberSaveable { mutableStateOf(preferences.delimiter()) }
    var reportLanguage by rememberSaveable { mutableStateOf(preferences.language()) }
    val words = reportWords(reportLanguage, locale)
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
        val chosenWords = words
        scope.launch {
            busy = true
            val message = try {
                when (output) {
                    Output.PDF -> {
                        val (pages, size) = saveFile(context, uri) { PdfReport(context.filesDir, chosenWords.locale, chosenWords.texts).write(report, chosenPaper, chosenMargins, photos, LocalDate.now(), it) }
                        saved(context, uiPlural(R.plurals.count_pages, pages), size)
                    }
                    Output.CSV -> {
                        val (_, size) = saveFile(context, uri) { writeCsv(report, chosenDelimiter, it, chosenWords.texts) }
                        saved(context, uiPlural(R.plurals.count_expenses, report.rows.size), size)
                    }
                    Output.ZIP -> {
                        val (contents, size) = saveFile(context, uri) { writeCsvZip(report, chosenDelimiter, context.filesDir, it, chosenWords.texts) }
                        val expenses = uiPlural(R.plurals.count_expenses, report.rows.size)
                        val photoCount = uiPlural(R.plurals.count_photos, contents.photos)
                        saved(
                            context,
                            if (contents.missingPhotos > 0) uiText(R.string.report_saved_zip_missing, expenses, photoCount, contents.missingPhotos) else uiText(R.string.report_saved_zip, expenses, photoCount),
                            size,
                        )
                    }
                }
            } catch (e: OutOfMemoryError) {
                uiText(R.string.report_no_memory)
            } catch (e: Exception) {
                uiText(R.string.report_failed, output.extension.uppercase(), e.message.toString())
            }
            busy = false
            snackbar.showSnackbar(message.resolve(resources))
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
                    title = { Text(stringResource(R.string.report_title)) },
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
            DropdownField(stringResource(R.string.report_period), kind, PeriodKind.entries, { stringResource(it.label) }, { kind = it })
            when (kind) {
                PeriodKind.MONTH ->
                    if (shownMonth == null) {
                        Text(stringResource(R.string.report_no_expenses))
                    } else {
                        DropdownField(stringResource(R.string.report_month), shownMonth, months, { formatMonth(it, locale) }, { month = it })
                    }
                PeriodKind.YEAR ->
                    if (shownYear == null) {
                        Text(stringResource(R.string.report_no_expenses))
                    } else {
                        DropdownField(stringResource(R.string.report_year), shownYear, years, { it.toString() }, { year = it })
                    }
                PeriodKind.CUSTOM -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { picking = Edge.FROM }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.report_from, formatDate(start, locale))) }
                        OutlinedButton(onClick = { picking = Edge.TO }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.report_to, formatDate(end, locale))) }
                    }
                    if (period == null) Text(stringResource(R.string.report_end_before_start), color = MaterialTheme.colorScheme.error)
                }
            }
            if (tags.isNotEmpty()) DropdownField(stringResource(R.string.report_tag), shownTag, listOf(null) + tags, { it ?: stringResource(R.string.report_all_expenses) }, { tag = it })
            DropdownField(stringResource(R.string.report_language), reportLanguage, listOf(null) + Language.entries, { it?.let { stringResource(it.label) } ?: stringResource(R.string.report_language_app) }, {
                reportLanguage = it
                preferences.edit().apply { if (it == null) remove(LANGUAGE) else putString(LANGUAGE, it.tag) }.apply()
            })
            DropdownField(stringResource(R.string.report_paper), paper, PaperSize.entries, { it.name }, {
                paper = it
                preferences.edit().putString(PAPER, it.name).apply()
            })
            val keep = { key: String, margin: Float ->
                margin.takeIf { it != paper.defaultMargin }.also { preferences.edit().putMargin(key, it).apply() }
            }
            FieldPair(
                { MarginField(stringResource(R.string.report_margin_sides), paper, margins.horizontal, it) { margin -> horizontal = keep(HORIZONTAL, margin) } },
                { MarginField(stringResource(R.string.report_margin_top_bottom), paper, margins.vertical, it) { margin -> vertical = keep(VERTICAL, margin) } },
            )
            Row(
                Modifier.fillMaxWidth().toggleable(withPhotos, role = Role.Checkbox, onValueChange = { withPhotos = it }),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(withPhotos, onCheckedChange = null)
                Text(stringResource(R.string.report_with_photos))
            }
            DropdownField(stringResource(R.string.report_csv_separator), delimiter, CsvDelimiter.entries, { stringResource(it.labelRes()) }, {
                delimiter = it
                preferences.edit().putString(DELIMITER, it.name).apply()
            })
            if (report != null) Text(summary(report, withPhotos).asString(), style = MaterialTheme.typography.bodyMedium)
            val ready = report != null && report.rows.isNotEmpty() && !busy
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrandButton(onClick = { pick(Output.PDF) }, enabled = ready, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.report_create_pdf)) }
                OutlinedButton(onClick = { pick(if (withPhotos) Output.ZIP else Output.CSV) }, enabled = ready, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.report_create_csv)) }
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
    val locale = AppLocale.current()
    DropdownField(label, margin, options, { paper.marginText(it, locale) }, onSelect, modifier)
}

private fun summary(report: ExpenseReport, withPhotos: Boolean): UiText {
    val rows = report.rows
    val parts = buildList {
        add(uiPlural(R.plurals.count_expenses, rows.size))
        if (report.pendingCount > 0) add(uiText(R.string.report_without_rate, report.pendingCount))
        if (withPhotos) add(uiPlural(R.plurals.count_photos, rows.sumOf { it.expense.pages.size }))
    }
    val listed = joinedText(parts, ", ")!!
    return if (withPhotos) uiText(R.string.report_summary_zip, listed) else listed
}

/** What was saved, and how big the file is if its provider tells it. */
private fun saved(context: Context, what: UiText, size: Long?): UiText =
    if (size == null) uiText(R.string.report_saved, what) else uiText(R.string.report_saved_size, what, Formatter.formatShortFileSize(context, size))

private fun CsvDelimiter.labelRes() = if (this == CsvDelimiter.COMMA) R.string.report_csv_comma else R.string.report_csv_semicolon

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
