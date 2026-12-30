package app.sliptrail.ui

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.formatMoney
import app.sliptrail.core.report.Creditor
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
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.USER_ID
import app.sliptrail.data.toReportExpense
import app.sliptrail.report.PdfReport
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.joinedText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
import java.io.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.launch

/** What a report covers: days that the user picks, or what is not paid back yet, whatever its date. */
internal enum class PeriodKind { NOT_SUBMITTED, MONTH, YEAR, CUSTOM, OWED }

/** An entry of the list of periods; [owedTo] is the person of [PeriodKind.OWED], the user for "Owed to me". */
internal data class PeriodChoice(val kind: PeriodKind, val owedTo: Long? = null) : Serializable

private fun PeriodChoice.label(names: Map<Long, String>): UiText = when (kind) {
    PeriodKind.NOT_SUBMITTED -> uiText(R.string.report_not_submitted)
    PeriodKind.MONTH -> uiText(R.string.report_month)
    PeriodKind.YEAR -> uiText(R.string.report_year)
    PeriodKind.CUSTOM -> uiText(R.string.report_custom)
    PeriodKind.OWED -> owedToText(requireNotNull(owedTo), names)
}

private enum class Edge { FROM, TO }

/** What the report is saved as; a CSV with photos is a ZIP. */
private enum class Output(val extension: String, val mimeType: String) {
    PDF("pdf", "application/pdf"),
    CSV("csv", "text/csv"),
    ZIP("zip", "application/zip"),
}

/** A saved report that the screen asks about: what was saved, and what to keep if it is submitted. */
private data class Submission(val saved: String, val expenses: ArrayList<Long>, val totalMinor: Long) : Serializable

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

/**
 * Makes a PDF or a CSV of one account's expenses in a month, a year or a period of your own, and saves it through the file picker.
 * An account that tracks reimbursements also offers what is not paid back yet, and asks whether a saved report is submitted.
 * Its hidden expenses are in a report only if the user includes them.
 */
@Composable
fun ReportScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    accountId: Long,
    onBack: () -> Unit,
) {
    val accountList by accounts.accounts.collectAsState(null)
    accountList?.firstOrNull { it.id == accountId }?.let { ReportForm(it, expenses, people, reimbursements, onBack) }
}

@Composable
private fun ReportForm(
    account: Account,
    repository: ExpenseRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val locale = AppLocale.current()
    val appLocked = LocalAppLocked.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val expenses by remember(account.id) { repository.observeByAccount(account.id) }.collectAsState(null)
    val others by people.others.collectAsState(emptyList())
    val names = remember(others) { others.associate { it.id to it.name } }
    var picked by rememberSaveable { mutableStateOf<PeriodChoice?>(null) }
    var month by rememberSaveable { mutableStateOf<YearMonth?>(null) }
    var year by rememberSaveable { mutableStateOf<Int?>(null) }
    var from by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var to by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    var picking by rememberSaveable { mutableStateOf<Edge?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var includeHidden by rememberSaveable { mutableStateOf(false) }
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
    var submission by rememberSaveable { mutableStateOf<Submission?>(null) }

    val list = expenses
    val shown = remember(account, list) { shownExpenses(account, list.orEmpty()) }
    val hasHidden = shown.size < list.orEmpty().size
    // What a report picks from.
    val newestFirst = if (includeHidden) list.orEmpty() else shown
    val months = remember(newestFirst) { newestFirst.map { YearMonth.from(it.expense.date) }.distinct() }
    val years = remember(months) { months.map { it.year }.distinct() }
    val newest = newestFirst.firstOrNull()?.expense?.date ?: LocalDate.now()
    val start = from ?: newest.withDayOfMonth(1)
    val end = to ?: newest
    val shownMonth = month?.takeIf { it in months } ?: months.firstOrNull()
    val shownYear = year?.takeIf { it in years } ?: years.firstOrNull()
    val tags = remember(newestFirst) { newestFirst.flatMap { details -> details.tags.map { it.name } }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER) }
    val shownTag = tag?.takeIf { it in tags }
    val choices = remember(account, newestFirst, names) { periodChoices(account, newestFirst, names) }
    val choice = picked?.takeIf { it in choices } ?: choices.first()
    val held = remember(newestFirst, choice) { expensesFor(choice, newestFirst) }
    val period = when (choice.kind) {
        PeriodKind.NOT_SUBMITTED, PeriodKind.OWED -> daysOf(held)
        PeriodKind.MONTH -> shownMonth?.let { ReportPeriod.Month(it) }
        PeriodKind.YEAR -> shownYear?.let { ReportPeriod.Year(it) }
        PeriodKind.CUSTOM -> if (end.isBefore(start)) null else ReportPeriod.Custom(start, end)
    }
    val owedTo = choice.owedTo?.let { id -> if (id == USER_ID) Creditor(null) else names[id]?.let(::Creditor) }
    // A report of what is owed waits for the person's name, which its heading has.
    val named = choice.owedTo == null || owedTo != null
    val report = remember(account, list, held, period, shownTag, owedTo, named) {
        if (list == null || period == null || !named) null else buildReport(account.name, account.currency, period, held.map { it.toReportExpense() }, shownTag, owedTo)
    }

    fun export(uri: Uri, report: ExpenseReport, output: Output) {
        val photos = withPhotos
        val chosenPaper = paper
        val chosenMargins = margins
        val chosenDelimiter = delimiter
        val chosenWords = words
        val byId = list.orEmpty().associateBy { it.expense.id }
        val rows = report.rows.map { byId.getValue(it.expense.id) }
        val asks = asksAboutSubmitting(account, rows)
        scope.launch {
            busy = true
            val message: UiText? = try {
                val (what, size) = when (output) {
                    Output.PDF -> {
                        val (pages, size) = saveFile(context, uri) { PdfReport(context.filesDir, chosenWords.locale, chosenWords.texts).write(report, chosenPaper, chosenMargins, photos, LocalDate.now(), it) }
                        uiPlural(R.plurals.count_pages, pages) to size
                    }
                    Output.CSV -> {
                        val (_, size) = saveFile(context, uri) { writeCsv(report, chosenDelimiter, it, chosenWords.texts) }
                        uiPlural(R.plurals.count_expenses, report.rows.size) to size
                    }
                    Output.ZIP -> {
                        val (contents, size) = saveFile(context, uri) { writeCsvZip(report, chosenDelimiter, context.filesDir, it, chosenWords.texts) }
                        val expenses = uiPlural(R.plurals.count_expenses, report.rows.size)
                        val photoCount = uiPlural(R.plurals.count_photos, contents.photos)
                        val what = if (contents.missingPhotos > 0) {
                            uiText(R.string.report_saved_zip_missing, expenses, photoCount, contents.missingPhotos)
                        } else {
                            uiText(R.string.report_saved_zip, expenses, photoCount)
                        }
                        what to size
                    }
                }
                if (asks) {
                    val file = if (size == null) what else uiText(R.string.report_file_size, what, Formatter.formatShortFileSize(context, size))
                    submission = Submission(file.resolve(resources), ArrayList(rows.map { it.expense.id }), report.totalMinor)
                    null
                } else {
                    saved(context, what, size)
                }
            } catch (e: OutOfMemoryError) {
                uiText(R.string.report_no_memory)
            } catch (e: Exception) {
                uiText(R.string.report_failed, output.extension.uppercase(), e.message.toString())
            }
            busy = false
            message?.let { snackbar.showSnackbar(it.resolve(resources)) }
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
            DropdownField(stringResource(R.string.report_period), choice, choices, { it.label(names).asString() }, { picked = it })
            // Why there is no month or year to pick.
            val nothing = if (hasHidden) R.string.report_all_hidden else R.string.report_no_expenses
            when (choice.kind) {
                PeriodKind.NOT_SUBMITTED -> if (list != null && held.isEmpty()) Text(stringResource(R.string.report_nothing_to_submit))
                PeriodKind.OWED -> Unit
                PeriodKind.MONTH ->
                    if (shownMonth == null) {
                        Text(stringResource(nothing))
                    } else {
                        DropdownField(stringResource(R.string.report_month), shownMonth, months, { formatMonth(it, locale) }, { month = it })
                    }
                PeriodKind.YEAR ->
                    if (shownYear == null) {
                        Text(stringResource(nothing))
                    } else {
                        DropdownField(stringResource(R.string.report_year), shownYear, years, { it.toString() }, { year = it })
                    }
                PeriodKind.CUSTOM -> {
                    FieldPair(
                        { OutlinedButton(onClick = { picking = Edge.FROM }, modifier = it) { Text(stringResource(R.string.report_from, formatDate(start, locale))) } },
                        { OutlinedButton(onClick = { picking = Edge.TO }, modifier = it) { Text(stringResource(R.string.report_to, formatDate(end, locale))) } },
                        stackFrom = STACK_DATES_FROM_FONT_SCALE,
                    )
                    if (period == null) Text(stringResource(R.string.report_end_before_start), color = MaterialTheme.colorScheme.error)
                }
            }
            // The other periods hold what is still owed, which is never hidden.
            if (hasHidden && (choice.kind == PeriodKind.MONTH || choice.kind == PeriodKind.YEAR || choice.kind == PeriodKind.CUSTOM)) {
                CheckRow(includeHidden, stringResource(R.string.report_include_hidden)) { includeHidden = it }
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
            CheckRow(withPhotos, stringResource(R.string.report_with_photos)) { withPhotos = it }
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

    // A report saved while the app locked asks after the unlock: a dialog that opens by itself lies above the lock screen.
    submission?.takeIf { !appLocked }?.let { saved ->
        SubmitDialog(
            account,
            saved,
            onDismiss = { submission = null },
            onSubmit = {
                // Gone at once, so that a second tap cannot submit the report again.
                submission = null
                scope.launch { reimbursements.submit(account.id, saved.expenses, LocalDate.now(), saved.totalMinor) }
            },
        )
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

/** A checkbox with its label, which toggles it as well. */
@Composable
private fun CheckRow(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Checkbox(checked, onCheckedChange = null)
        Text(label)
    }
}

/** Says that the report is saved and asks whether it is being submitted, so that its expenses go into no further one. */
@Composable
private fun SubmitDialog(account: Account, report: Submission, onDismiss: () -> Unit, onSubmit: () -> Unit) {
    val total = formatMoney(report.totalMinor, account.currency, AppLocale.current())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.report_saved_title)) },
        text = {
            DialogBody(spacing = 12.dp) {
                Text(report.saved)
                Text(pluralStringResource(R.plurals.report_submit_question, report.expenses.size, report.expenses.size, total, account.name))
            }
        },
        confirmButton = { TextButton(onClick = onSubmit) { Text(stringResource(R.string.report_submit_yes)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.report_submit_no)) } },
    )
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
        if (withPhotos) add(uiPlural(R.plurals.count_photos, rows.sumOf { it.expense.pagesWithPhoto.size }))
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
