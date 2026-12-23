package app.sliptrail.ui

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.core.Share
import app.sliptrail.core.convertMinor
import app.sliptrail.core.formatMoney
import app.sliptrail.core.parser.OcrLine
import app.sliptrail.core.report.Entered
import app.sliptrail.core.report.misreadReport
import app.sliptrail.data.Account
import app.sliptrail.data.AccountRepository
import app.sliptrail.data.CategoryRepository
import app.sliptrail.data.Expense
import app.sliptrail.data.ExpenseDetails
import app.sliptrail.data.ExpenseEdit
import app.sliptrail.data.ExpenseRepository
import app.sliptrail.data.NewPage
import app.sliptrail.data.ScanRecord
import app.sliptrail.data.TagRepository
import app.sliptrail.scan.Draft
import app.sliptrail.scan.Part
import app.sliptrail.scan.photosDeletedNote
import app.sliptrail.scan.scanDiscardNote
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How long the merchant must stay as typed before its default category is looked up. */
private const val MERCHANT_SETTLE_MILLIS = 600L

private class Loaded(val expenses: List<ExpenseDetails>)

/**
 * Shows the expense [expenseId] for editing, or an empty form for a new one when it is null. A saved expense is one
 * page of the account's expenses, in the order of the list, and the user swipes to the others. [onCopied] is told what
 * to say about a copy that was just made, and leaves the screen.
 */
@Composable
fun ExpenseEditScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    accountId: Long,
    expenseId: Long?,
    onBack: () -> Unit,
    onCopied: (String) -> Unit,
) {
    val accountList by accounts.accounts.collectAsState(null)
    // Read once, so that the pages do not shift under the user while an expense is edited.
    val loaded by produceState<Loaded?>(null, accountId, expenseId) {
        value = Loaded(if (expenseId == null) emptyList() else expenses.observeByAccount(accountId).first())
    }
    val list = accountList
    val siblings = loaded?.expenses
    when {
        list == null || siblings == null -> Unit
        expenseId == null -> ExpenseForm(list, null, accountId, expenses, categories, tags, onBack)
        siblings.none { it.expense.id == expenseId } -> LaunchedEffect(Unit) { onBack() }
        else -> ExpensePager(list, siblings, siblings.indexOfFirst { it.expense.id == expenseId }, accountId, expenses, categories, tags, onBack, onCopied)
    }
}

/** A page of [ExpenseForm] for each of [siblings], opened at [start]. */
@Composable
private fun ExpensePager(
    accounts: List<Account>,
    siblings: List<ExpenseDetails>,
    start: Int,
    accountId: Long,
    repository: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    onBack: () -> Unit,
    onCopied: (String) -> Unit,
) {
    val pager = rememberPagerState(start) { siblings.size }
    // Swiping on is blocked while this page has edits that are not saved, so that they are not left behind.
    var unsaved by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        // A page that does not scroll leaves its horizontal drags alone, so this hears the swipe that was blocked.
        val blocked = Modifier.pointerInput(unsaved) {
            if (unsaved) {
                detectHorizontalDragGestures(
                    onDragStart = { if (snackbar.currentSnackbarData == null) scope.launch { snackbar.showSnackbar("Swiping is off while there are unsaved changes") } },
                    onHorizontalDrag = { _, _ -> },
                )
            }
        }
        HorizontalPager(pager, blocked, userScrollEnabled = !unsaved, key = { siblings[it].expense.id }) { page ->
            ExpenseForm(
                accounts, siblings[page], accountId, repository, categories, tags, onBack,
                place = page + 1 to siblings.size, onUnsaved = { unsaved = it }, onCopied = onCopied,
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
    }
}

/**
 * A scanned receipt to review as a new expense: the photo of each of its [pages] with the lines recognized on it, what
 * was read from all of them as a [draft], the [scan] record to keep with the expense, that of its page [scanPage]
 * (counted from 1; the first unless that could not be read), and why something was not read, if that is so.
 */
class Review(val pages: List<NewPage>, val draft: Draft, val scan: ScanRecord?, val scanPage: Int, val problem: String?)

/**
 * The form for a new expense, an edit of the expense of [saved], or a new expense read from a photo for [review], all in
 * the account [accountId]. [place] is the number of the saved expense among the expenses that can be swiped through,
 * and their count; [onUnsaved] hears whether the form has changes that are not saved. [onCopied] is told what to say
 * about the copy of the saved expense that was made in another account, and leaves the form.
 */
@Composable
internal fun ExpenseForm(
    accounts: List<Account>,
    saved: ExpenseDetails?,
    accountId: Long,
    repository: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    onBack: () -> Unit,
    review: Review? = null,
    place: Pair<Int, Int>? = null,
    onUnsaved: (Boolean) -> Unit = {},
    onCopied: (String) -> Unit = {},
) {
    val original = saved?.expense
    val scope = rememberCoroutineScope()
    val locale = AppLocale.current()
    val draft = review?.draft
    var date by rememberSaveable { mutableStateOf(original?.date ?: draft?.date ?: LocalDate.now()) }
    var time by rememberSaveable { mutableStateOf(original?.time ?: draft?.time) }
    var amount by rememberSaveable {
        mutableStateOf(
            (original?.let { amountText(it.amountMinor, it.currency) } ?: draft?.let { d -> d.amountMinor?.let { amountText(it, d.currency) } })
                .orEmpty(),
        )
    }
    var currency by rememberSaveable {
        mutableStateOf(original?.currency ?: draft?.currency ?: accounts.first { it.id == accountId }.currency)
    }
    // The share is kept as the text of the fraction, which saves and restores without a custom saver.
    var shareText by rememberSaveable { mutableStateOf((original?.share ?: Share.ALL).toString()) }
    var customShare by rememberSaveable { mutableStateOf(original?.share?.let { it !in listOf(Share.ALL) + Share.PRESETS } == true) }
    var comment by rememberSaveable { mutableStateOf(original?.comment.orEmpty()) }
    var merchant by rememberSaveable { mutableStateOf(original?.merchant ?: draft?.merchant.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(original?.categoryId) }
    // True once the user chose a category, or the form is for a saved expense: the merchant's default then leaves it alone.
    var categoryPicked by rememberSaveable { mutableStateOf(original != null) }
    var typedMerchant by remember { mutableStateOf(false) }
    var addingCategory by rememberSaveable { mutableStateOf(false) }
    var tagIds by rememberSaveable { mutableStateOf(saved?.tags?.mapTo(LinkedHashSet()) { it.id }.orEmpty()) }
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var rateField by rememberSaveable { mutableStateOf(original?.takeIf { it.rateManual }?.rate?.let(::rateText).orEmpty()) }
    // A part the user has edited no longer needs the draft's check.
    var edited by rememberSaveable { mutableStateOf(emptySet<Part>()) }
    var failure by remember { mutableStateOf<String?>(null) }
    // The earlier expense that this one would repeat, while the user is asked whether to save it anyway.
    var duplicate by remember { mutableStateOf<Expense?>(null) }
    val checks = draft?.checks.orEmpty().filterKeys { it !in edited }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var transferring by rememberSaveable { mutableStateOf<Transfer?>(null) }
    // The page whose misread report is shown, or that is being chosen for it.
    var reporting by rememberSaveable { mutableStateOf<Int?>(null) }
    var choosingReport by rememberSaveable { mutableStateOf(false) }
    // The page that the full-screen viewer was opened at.
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }

    val categoryList by categories.categories.collectAsState(emptyList())
    val tagList by tags.tags.collectAsState(null)
    // A tag that was deleted while the form is open is no longer one of the expense's.
    val chosenTags = existingTagIds(tagIds, tagList)
    val savedTagIds = existingTagIds(saved?.tags?.mapTo(LinkedHashSet()) { it.id }.orEmpty(), tagList)

    // The default category follows the merchant once it is settled: at once for a scanned one, a moment after typing.
    LaunchedEffect(merchant) {
        if (!categoryPicked) {
            if (typedMerchant) delay(MERCHANT_SETTLE_MILLIS)
            categoryId = categoryAfterLookup(categoryPicked, categoryId, repository.latestCategoryOf(merchant))
        }
    }

    val account = accounts.first { it.id == accountId }
    val others = accounts.filter { it.id != accountId }
    val title = when {
        review != null -> "Review receipt"
        original == null -> "New expense"
        place != null && place.second > 1 -> "Expense ${place.first} of ${place.second}"
        else -> "Expense"
    }
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    // The pages of the receipt, which a saved expense cannot add to.
    val pages = review?.pages ?: saved?.photos?.map { NewPage(File(context.filesDir, it.path), it.ocrText) }.orEmpty()
    val readPages = pages.indices.filter { pages[it].ocrText != null }
    val minor = parseMinor(amount, currency)
    val amountInvalid = amount.isNotBlank() && minor == null
    val share = Share.parse(shareText)
    val converts = currency != account.currency
    val typedRate = if (converts) parseRate(rateField) else null
    val rateInvalid = converts && rateField.isNotBlank() && typedRate == null
    val unsaved = original != null && hasChanges(original, date, time, amount, currency, share, comment, rateField, merchant, categoryId, chosenTags, savedTagIds)
    // A form for a new expense has something to lose once anything differs from the empty form; a scan always has its photo.
    val hasEntries = review != null || amount.isNotBlank() || merchant.isNotBlank() || categoryPicked || chosenTags.isNotEmpty() || comment.isNotBlank() || time != null || date != LocalDate.now() ||
        currency != account.currency || shareText != Share.ALL.toString() || rateField.isNotBlank()
    // Leaving asks first when something would be lost: a new expense with something entered, a scan, a saved expense with edits.
    val askBeforeLeaving = if (original == null) hasEntries else unsaved
    LaunchedEffect(unsaved) { onUnsaved(unsaved) }

    fun save(anyway: Boolean = false) = scope.launch {
        busy = true
        val text = comment.trim()
        val name = merchant.trim()
        try {
            val edit = original?.let { ExpenseEdit(it.id, account.id, date, time, minor!!, currency, share!!, text, name, categoryId) }
            val repeated = when {
                anyway -> null
                edit != null -> repository.duplicateAfter(edit)
                else -> repository.duplicateOf(account.id, date, time, minor!!, currency, name)
            }
            if (repeated != null) {
                duplicate = repeated
                busy = false
                return@launch
            }
            if (edit != null) {
                repository.updateWithRate(edit, typedRate, chosenTags)
            } else {
                val expense = Expense(
                    accountId = account.id, date = date, time = time, amountMinor = minor!!, currency = currency, share = share!!,
                    rate = typedRate, rateManual = typedRate != null, comment = text, scan = review?.scan, merchant = name,
                    // Looked up again, in case the user saves before the settled merchant's default was found.
                    categoryId = categoryAfterLookup(categoryPicked, categoryId, repository.latestCategoryOf(name)),
                )
                if (review != null) {
                    repository.addWithPhotos(expense, review.pages, chosenTags)
                } else {
                    repository.add(expense, chosenTags)
                }
            }
            onBack()
        } catch (e: IOException) {
            failure = "Cannot save the ${if (pages.size > 1) "photos" else "photo"}: ${e.message}"
            busy = false
        }
    }

    fun transfer(kind: Transfer, id: Long, target: Account) = scope.launch {
        busy = true
        try {
            when (kind) {
                Transfer.MOVE -> {
                    repository.move(id, target.id)
                    onBack()
                }
                Transfer.COPY -> if (repository.copy(id, target.id) != null) onCopied("Copied to ${target.name}") else onBack()
            }
        } catch (e: IOException) {
            failure = "Cannot copy the ${if (pages.size > 1) "photos" else "photo"}: ${e.message}"
            busy = false
        }
    }

    Scaffold(
        topBar = {
            LedgerTopAppBar(
                title = { Text(title) },
                navigationIcon = { BackButton(onClick = { if (askBeforeLeaving) confirmingDiscard = true else onBack() }, enabled = !busy) },
                actions = {
                    // A saved expense is saved again only when it has changes, and Copy and Move wait until it has none.
                    val saveable = (original == null || unsaved) && minor != null && share != null && !rateInvalid && !busy
                    BarTextButton(enabled = saveable, onClick = { save() }) { Text("Save") }
                    if (original != null) {
                        Box {
                            OverflowButton("More options") { menu = true }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (others.isNotEmpty()) {
                                    for (kind in Transfer.entries) {
                                        DropdownMenuItem(
                                            text = { Text("${kind.label} to account…") },
                                            enabled = !unsaved && !busy,
                                            onClick = { menu = false; transferring = kind },
                                        )
                                    }
                                }
                                DropdownMenuItem(text = { Text("Delete") }, enabled = !busy, onClick = { menu = false; confirmingDelete = true })
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).consumeWindowInsets(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            review?.problem?.let { Check(it) }
            when (pages.size) {
                0 -> Unit
                1 -> Photo(pages.single().photo, onClick = { viewing = 0 })
                else -> Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    pages.forEachIndexed { index, page ->
                        Thumbnail(page.photo, "Page ${index + 1} of ${pages.size}", onClick = { viewing = index }, Modifier.height(160.dp).widthIn(max = 120.dp))
                    }
                }
            }
            AccountLabel(account)
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it; typedMerchant = true; edited += Part.MERCHANT },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Merchant") },
                singleLine = true,
            )
            checks[Part.MERCHANT]?.let { Check("Merchant: $it") }
            CategoryField(categoryList, categoryId, onSelect = { categoryId = it; categoryPicked = true }, onAdd = { addingCategory = true }, Modifier.fillMaxWidth())
            TagField(tagList.orEmpty(), chosenTags, onToggle = { tagIds = if (it in chosenTags) chosenTags - it else chosenTags + it }, onAdd = { addingTag = true })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.weight(1f)) { Text(formatDate(date, locale)) }
                OutlinedButton(onClick = { pickingTime = true }, modifier = Modifier.weight(1f)) {
                    Text(time?.let { formatTime(it, locale) } ?: "No time")
                }
            }
            checks[Part.DATE]?.let { Check("Date: $it") }
            val receiptDates = listOfNotNull(draft?.date) + draft?.otherDates.orEmpty()
            if (receiptDates.size > 1) {
                Text("Dates on the receipt", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (other in receiptDates.filter { it != date }) {
                        AssistChip(
                            onClick = { date = other; edited += Part.DATE },
                            label = { Text(formatDate(other, locale)) },
                        )
                    }
                }
            }
            checks[Part.TIME]?.let { Check("Time: $it") }
            FieldPair(
                {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it; edited += Part.AMOUNT },
                        modifier = it,
                        label = { Text("Amount") },
                        singleLine = true,
                        isError = amountInvalid,
                        supportingText = { if (amountInvalid) Text("A positive amount that fits $currency") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                },
                { CurrencyField(currency, { currency = it; edited += Part.CURRENCY }, it) },
                secondWidth = 128.dp,
            )
            checks[Part.AMOUNT]?.let { Check("Amount: $it") }
            checks[Part.CURRENCY]?.let { Check("Currency: $it") }
            Text("Share of the receipt that counts", style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in listOf(Share.ALL) + Share.PRESETS) {
                    BrandFilterChip(
                        selected = !customShare && share == preset,
                        onClick = { shareText = preset.toString(); customShare = false },
                        label = { Text(preset.toString()) },
                    )
                }
                BrandFilterChip(selected = customShare, onClick = { customShare = true }, label = { Text("Custom") })
            }
            if (customShare) {
                OutlinedTextField(
                    value = shareText,
                    onValueChange = { shareText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Fraction, for example 2/5") },
                    singleLine = true,
                    isError = share == null,
                    supportingText = { if (share == null) Text("At most 1/1, with a denominator up to ${Share.MAX_DENOMINATOR}") },
                )
            }
            if (share != null && !share.isAll && minor != null) {
                Text("Counts ${formatMoney(share.of(minor), currency, locale)} of ${formatMoney(minor, currency, locale)}", style = MaterialTheme.typography.bodyMedium)
            }
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Comment") },
                minLines = 2,
            )
            if (converts) {
                OutlinedTextField(
                    value = rateField,
                    onValueChange = { rateField = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Rate: ${account.currency} per $currency (optional)") },
                    singleLine = true,
                    isError = rateInvalid,
                    supportingText = { Text(if (rateInvalid) "A positive number like 1.0710" else "Empty: the ECB rate is looked up. If the ECB has none for $currency, type one") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(rateNote(original, account, currency, date, minor, typedRate, share ?: Share.ALL, locale), style = MaterialTheme.typography.bodyMedium)
            }
            if (readPages.isNotEmpty()) {
                OutlinedButton(
                    onClick = { if (readPages.size == 1) reporting = readPages.single() else choosingReport = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Report misread") }
            }
            failure?.let { Check(it) }
        }
    }

    // The system Back does what the arrow does.
    BackHandler(enabled = askBeforeLeaving) { confirmingDiscard = true }
    viewing?.let { start -> if (pages.isNotEmpty()) PhotoViewer(pages.map { it.photo }, start, onClose = { viewing = null }) }
    if (addingCategory) {
        LabelDialog(stringResource(R.string.categories_new), stringResource(R.string.categories_name_taken), null, onDismiss = { addingCategory = false }) { name ->
            categories.create(name)?.also { categoryId = it; categoryPicked = true } != null
        }
    }
    if (addingTag) {
        // A name that is taken picks the tag that has it.
        LabelDialog(stringResource(R.string.tags_new), stringResource(R.string.tags_name_taken), null, onDismiss = { addingTag = false }) { name -> tags.idOf(name).let { tagIds = chosenTags + it }; true }
    }
    if (pickingDate) {
        DatePickerDialogFor(date, onPick = { date = it; edited += Part.DATE; pickingDate = false }, onDismiss = { pickingDate = false })
    }
    if (pickingTime) {
        TimePickerDialogFor(time, onPick = { time = it; edited += Part.TIME; pickingTime = false }, onDismiss = { pickingTime = false })
    }
    if (choosingReport) {
        AlertDialog(
            onDismissRequest = { choosingReport = false },
            title = { Text("Report misread") },
            text = {
                Column {
                    Text("Which page was misread?")
                    for (index in readPages) {
                        TextButton(onClick = { choosingReport = false; reporting = index }, Modifier.fillMaxWidth()) {
                            Text("Page ${index + 1} of ${pages.size}", Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosingReport = false }) { Text("Cancel") } },
        )
    }
    val reported = reporting
    val reportedText = reported?.let { pages.getOrNull(it)?.ocrText }
    if (reported != null && reportedText != null) {
        val report = remember(reported, reportedText, date, time, minor, currency) {
            misreadReport(
                OcrLine.parse(reportedText),
                Entered(date, time, minor?.let { amountText(it, currency) }, currency),
                scanSentence(review?.scan ?: original?.scan, appVersion(context), reported + 1, pages.size, review?.scanPage ?: 1),
            )
        }
        MisreadReportDialog(
            report,
            onCopy = {
                reporting = null
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Misread report", report))) }
            },
            onDismiss = { reporting = null },
        )
    }
    val kind = transferring
    if (kind != null && original != null) {
        AlertDialog(
            onDismissRequest = { transferring = null },
            title = { Text("${kind.label} to account") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    for (target in others) {
                        TextButton(onClick = { transferring = null; transfer(kind, original.id, target) }, Modifier.fillMaxWidth()) {
                            Text("${target.name} (${target.currency})", Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { transferring = null }) { Text("Cancel") } },
        )
    }
    duplicate?.let { earlier ->
        AlertDialog(
            onDismissRequest = { duplicate = null },
            title = { Text("Already saved?") },
            text = {
                val line = listOfNotNull(
                    earlier.merchant.takeIf { it.isNotBlank() },
                    formatMoney(earlier.amountMinor, earlier.currency, locale),
                    formatDate(earlier.date, locale) + earlier.time?.let { " ${formatTime(it, locale)}" }.orEmpty(),
                ).joinToString(" · ")
                Text("This account already has an expense with the same date, time, total, currency and merchant:\n$line")
            },
            confirmButton = { TextButton(onClick = { duplicate = null; save(anyway = true) }) { Text("Save anyway") } },
            dismissButton = { TextButton(onClick = { duplicate = null }) { Text("Cancel") } },
        )
    }
    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text(if (review != null) "Discard this scan?" else if (original != null) "Discard changes?" else "Discard this expense?") },
            text = {
                Text(
                    when {
                        review != null -> scanDiscardNote(pages.size)
                        original != null -> "Your changes to this expense are thrown away."
                        else -> "What you entered is thrown away."
                    },
                )
            },
            confirmButton = { TextButton(onClick = { confirmingDiscard = false; onBack() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text("Keep") } },
        )
    }
    if (confirmingDelete && original != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text("Delete this expense?") },
            text = { Text(photosDeletedNote(pages.size)) },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; scope.launch { repository.delete(original.id); onBack() } }) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text("Cancel") } },
        )
    }
}

/** What the menu of a saved expense can do with it in another account. */
private enum class Transfer(val label: String) { COPY("Copy"), MOVE("Move") }

/** Whether the fields of the form, as they stand, differ from what is saved in [expense]. */
internal fun hasChanges(
    expense: Expense,
    date: LocalDate,
    time: LocalTime?,
    amount: String,
    currency: String,
    share: Share?,
    comment: String,
    rateField: String,
    merchant: String,
    categoryId: Long?,
    tagIds: Set<Long>,
    savedTagIds: Set<Long>,
): Boolean {
    val typedRate = parseRate(rateField)
    val savedRate = expense.rate.takeIf { expense.rateManual }
    // Text that is no rate is a change, as it is no rate that could be saved.
    val rateChanged = if (rateField.isBlank()) savedRate != null else typedRate == null || savedRate == null || typedRate.compareTo(savedRate) != 0
    return date != expense.date || time != expense.time || currency != expense.currency ||
        parseMinor(amount, currency) != expense.amountMinor || share != expense.share || comment.trim() != expense.comment || rateChanged ||
        merchant.trim() != expense.merchant || categoryId != expense.categoryId || tagIds != savedTagIds
}

/**
 * The category that the form shows after the default for its merchant was looked up: the user's own [current] pick
 * stays, otherwise it is the [default], which is null when the merchant's latest expense has none or it is unknown.
 */
internal fun categoryAfterLookup(picked: Boolean, current: Long?, default: Long?): Long? = if (picked) current else default

/** A note about a part of the form that needs the user's attention. */
@Composable
private fun Check(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
}

/**
 * What the form says about the rate. A saved, fetched rate stays unless the edit changes what it converts, as
 * [app.sliptrail.data.ExpenseDao.update] decides; a typed rate is saved as it stands in the field.
 */
private fun rateNote(
    original: Expense?,
    account: Account,
    currency: String,
    date: LocalDate,
    minor: Long?,
    typedRate: BigDecimal?,
    share: Share,
    locale: Locale,
): String {
    val keepsRate = original != null && currency == original.currency && (date == original.date || original.rateManual)
    val fetchedRate = original?.takeIf { keepsRate && !it.rateManual }?.rate
    val rate = typedRate ?: fetchedRate
    return when {
        rate != null -> buildString {
            append("1 $currency = ${rateText(rate)} ${account.currency}")
            append(if (typedRate != null) " (typed)" else " (ECB)")
            if (minor != null) {
                append("\n= ${formatMoney(convertMinor(minor, currency, account.currency, rate, share), account.currency, locale)}")
                if (!share.isAll) append(" (share $share)")
            }
        }
        original == null || !keepsRate || original.rateManual -> "The rate is looked up after saving."
        else -> "Rate pending: it is looked up while the app is open. If the ECB has none for $currency, type one above."
    }
}
