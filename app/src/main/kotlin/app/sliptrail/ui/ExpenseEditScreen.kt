package app.sliptrail.ui

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.res.pluralStringResource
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
import app.sliptrail.data.PersonRepository
import app.sliptrail.data.ReimbursementRepository
import app.sliptrail.data.ReportState
import app.sliptrail.data.ScanRecord
import app.sliptrail.data.TagRepository
import app.sliptrail.data.Tracking
import app.sliptrail.scan.Draft
import app.sliptrail.scan.Part
import app.sliptrail.scan.photosDeletedNote
import app.sliptrail.scan.scanDiscardNote
import app.sliptrail.text.UiText
import app.sliptrail.text.asString
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText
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
 * page of the account's expenses, in the order of the list, and the user swipes to the others: from a hidden one to the
 * other hidden ones. [onCopied] is told what to say about a copy that was just made, and leaves the screen.
 */
@Composable
fun ExpenseEditScreen(
    accounts: AccountRepository,
    expenses: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    accountId: Long,
    expenseId: Long?,
    onBack: () -> Unit,
    onCopied: (UiText) -> Unit,
) {
    val accountList by accounts.accounts.collectAsState(null)
    // Read once, so that the pages do not shift under the user while an expense is edited, and again after the menu has
    // changed one.
    var reads by remember { mutableIntStateOf(0) }
    val loaded by produceState<Loaded?>(null, accountId, expenseId, reads) {
        value = Loaded(if (expenseId == null) emptyList() else expenses.observeByAccount(accountId).first())
    }
    val list = accountList
    val siblings = loaded?.expenses
    when {
        list == null || siblings == null -> Unit
        expenseId == null -> ExpenseForm(list, null, accountId, expenses, categories, tags, people, onBack)
        siblings.none { it.expense.id == expenseId } -> LaunchedEffect(Unit) { onBack() }
        else -> {
            val open = siblings.first { it.expense.id == expenseId }
            val swiped = swipedThrough(list.first { it.id == accountId }, siblings, open)
            ExpensePager(list, swiped, swiped.indexOf(open), accountId, expenses, categories, tags, people, reimbursements, onBack, onCopied, onChanged = { reads++ })
        }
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
    people: PersonRepository,
    reimbursements: ReimbursementRepository,
    onBack: () -> Unit,
    onCopied: (UiText) -> Unit,
    onChanged: () -> Unit,
) {
    val pager = rememberPagerState(start) { siblings.size }
    // Swiping on is blocked while this page has edits that are not saved, so that they are not left behind.
    var unsaved by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxSize()) {
        val blockedText = stringResource(R.string.form_swipe_blocked)
        // A page that does not scroll leaves its horizontal drags alone, so this hears the swipe that was blocked.
        val blocked = Modifier.pointerInput(unsaved) {
            if (unsaved) {
                detectHorizontalDragGestures(
                    onDragStart = { if (snackbar.currentSnackbarData == null) scope.launch { snackbar.showSnackbar(blockedText) } },
                    onHorizontalDrag = { _, _ -> },
                )
            }
        }
        HorizontalPager(pager, blocked, userScrollEnabled = !unsaved, key = { siblings[it].expense.id }) { page ->
            ExpenseForm(
                accounts, siblings[page], accountId, repository, categories, tags, people, onBack,
                place = page + 1 to siblings.size, onUnsaved = { unsaved = it }, onCopied = onCopied,
                onMark = { notReimbursed ->
                    scope.launch {
                        reimbursements.setNotReimbursed(siblings[page].expense.id, notReimbursed)
                        onChanged()
                    }
                },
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
class Review(val pages: List<NewPage>, val draft: Draft, val scan: ScanRecord?, val scanPage: Int, val problem: UiText?)

/**
 * The form for a new expense, an edit of the expense of [saved], or a new expense read from a photo for [review], all in
 * the account [accountId]. [place] is the number of the saved expense among the expenses that can be swiped through,
 * and their count; [onUnsaved] hears whether the form has changes that are not saved. [onCopied] is told what to say
 * about the copy of the saved expense that was made in another account, and leaves the form. [onMark] marks the saved
 * expense as not reimbursed, or takes that back, after which [saved] is read again.
 */
@Composable
internal fun ExpenseForm(
    accounts: List<Account>,
    saved: ExpenseDetails?,
    accountId: Long,
    repository: ExpenseRepository,
    categories: CategoryRepository,
    tags: TagRepository,
    people: PersonRepository,
    onBack: () -> Unit,
    review: Review? = null,
    place: Pair<Int, Int>? = null,
    onUnsaved: (Boolean) -> Unit = {},
    onCopied: (UiText) -> Unit = {},
    onMark: (Boolean) -> Unit = {},
) {
    val original = saved?.expense
    val scope = rememberCoroutineScope()
    val locale = AppLocale.current()
    val draft = review?.draft
    val account = accounts.first { it.id == accountId }
    var date by rememberSaveable { mutableStateOf(original?.date ?: draft?.date ?: LocalDate.now()) }
    var time by rememberSaveable { mutableStateOf(original?.time ?: draft?.time) }
    var amount by rememberSaveable {
        mutableStateOf(
            (original?.let { amountText(it.amountMinor, it.currency) } ?: draft?.let { d -> d.amountMinor?.let { amountText(it, d.currency) } })
                .orEmpty(),
        )
    }
    var currency by rememberSaveable {
        mutableStateOf(original?.currency ?: draft?.currency ?: account.currency)
    }
    // The share is kept as the text of the fraction, which saves and restores without a custom saver.
    var shareText by rememberSaveable { mutableStateOf((original?.share ?: Share.ALL).toString()) }
    var customShare by rememberSaveable { mutableStateOf(original?.share?.let { it !in listOf(Share.ALL) + Share.PRESETS } == true) }
    var comment by rememberSaveable { mutableStateOf(original?.comment.orEmpty()) }
    // Who paid, null for the account: a new expense starts with whoever usually does, which is the account while tracking is off.
    var paidById by rememberSaveable { mutableStateOf(if (original != null) original.paidById else account.tracking.usualPayer) }
    var merchant by rememberSaveable { mutableStateOf(original?.merchant ?: draft?.merchant.orEmpty()) }
    var categoryId by rememberSaveable { mutableStateOf(original?.categoryId) }
    // True once the user chose a category, or the form is for a saved expense: the merchant's default then leaves it alone.
    var categoryPicked by rememberSaveable { mutableStateOf(original != null) }
    var typedMerchant by remember { mutableStateOf(false) }
    var addingCategory by rememberSaveable { mutableStateOf(false) }
    var tagIds by rememberSaveable { mutableStateOf(saved?.tags?.mapTo(LinkedHashSet()) { it.id }.orEmpty()) }
    var addingTag by rememberSaveable { mutableStateOf(false) }
    var addingPerson by rememberSaveable { mutableStateOf(false) }
    var rateField by rememberSaveable { mutableStateOf(typedRateFor(original, currency)) }
    // A part the user has edited no longer needs the draft's check.
    var edited by rememberSaveable { mutableStateOf(emptySet<Part>()) }
    var failure by remember { mutableStateOf<UiText?>(null) }
    // The earlier expense that this one would repeat, while the user is asked whether to save it anyway.
    var duplicate by remember { mutableStateOf<Expense?>(null) }
    val checks = draft?.checks.orEmpty().filterKeys { it !in edited }
    val notes = draft?.notes.orEmpty().filterKeys { it !in edited }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by rememberSaveable { mutableStateOf(false) }
    var confirmingChange by rememberSaveable { mutableStateOf(false) }
    var confirmingUnmark by rememberSaveable { mutableStateOf(false) }
    // True from a tap on the mark until the expense is read again, so that a second tap cannot make a change that no longer fits.
    var marking by remember(saved) { mutableStateOf(false) }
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
    val otherPeople by people.others.collectAsState(emptyList())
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

    val others = accounts.filter { it.id != accountId }
    val title = when {
        review != null -> stringResource(R.string.review_title)
        original == null -> stringResource(R.string.form_title_new)
        place != null && place.second > 1 -> stringResource(R.string.form_title_of, place.first, place.second)
        else -> stringResource(R.string.form_title)
    }
    val reportClipLabel = stringResource(R.string.form_report_clip_label)
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    // The pages of the receipt, which a saved expense cannot add to.
    val pages = review?.pages ?: saved?.photos?.map { NewPage(File(context.filesDir, it.path), it.ocrText) }.orEmpty()
    // The photos to show: a hidden expense keeps its pages and their text, but its photos were deleted.
    val photos = pages.filterIndexed { index, _ -> saved?.photos?.get(index)?.removed != true }.map { it.photo }
    val removedPhotos = pages.size - photos.size
    val readPages = pages.indices.filter { pages[it].ocrText != null }
    val minor = parseMinor(amount, currency)
    val amountInvalid = amount.isNotBlank() && minor == null
    val share = Share.parse(shareText)
    val converts = currency != account.currency
    val typedRate = if (converts) parseRate(rateField) else null
    val rateInvalid = converts && rateField.isNotBlank() && typedRate == null
    val unsaved = original != null && hasChanges(original, date, time, amount, currency, share, comment, rateField, merchant, categoryId, paidById, chosenTags, savedTagIds)
    // A form for a new expense has something to lose once anything differs from the empty form; a scan always has its photo.
    val hasEntries = review != null || amount.isNotBlank() || merchant.isNotBlank() || categoryPicked || chosenTags.isNotEmpty() || comment.isNotBlank() || time != null || date != LocalDate.now() ||
        currency != account.currency || shareText != Share.ALL.toString() || rateField.isNotBlank() || paidById != account.tracking.usualPayer
    // Leaving asks first when something would be lost: a new expense with something entered, a scan, a saved expense with edits.
    val askBeforeLeaving = if (original == null) hasEntries else unsaved
    LaunchedEffect(unsaved) { onUnsaved(unsaved) }
    // A report that the user has handed in no longer matches once an expense of it is changed or deleted, which is said before.
    val submittedOn = saved?.report?.date?.takeIf { account.tracking != Tracking.OFF && saved.paid.isSubmitted }
    // The new account would not owe what is submitted or paid back, whether or not the account still tracks it.
    val staysInAccount = saved != null && (saved.paid.isSubmitted || saved.paybacks.isNotEmpty())
    val offeredMark = saved?.let { markOffered(account.tracking, it.paid) }
    fun mark(notReimbursed: Boolean) {
        marking = true
        onMark(notReimbursed)
    }

    fun save(anyway: Boolean = false) = scope.launch {
        busy = true
        val text = comment.trim()
        val name = merchant.trim()
        try {
            val edit = original?.let { ExpenseEdit(it.id, account.id, date, time, minor!!, currency, share!!, text, name, categoryId, paidById) }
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
                    rate = typedRate, rateManual = typedRate != null, comment = text, scan = review?.scan, merchant = name, paidById = paidById,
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
            failure = uiPlural(R.plurals.form_cannot_save, pages.size.coerceAtLeast(1), e.message.toString())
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
                Transfer.COPY -> if (repository.copy(id, target.id) != null) onCopied(uiText(R.string.form_copied, target.name)) else onBack()
            }
        } catch (e: IOException) {
            failure = uiPlural(R.plurals.form_cannot_copy, pages.size.coerceAtLeast(1), e.message.toString())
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
                    BarTextButton(enabled = saveable, onClick = { if (submittedOn != null) confirmingChange = true else save() }) {
                        Text(stringResource(R.string.action_save))
                    }
                    if (original != null) {
                        Box {
                            OverflowButton(stringResource(R.string.form_more_options)) { menu = true }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                if (others.isNotEmpty()) {
                                    for (kind in Transfer.entries) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(kind.menu)) },
                                            enabled = !unsaved && !busy && !(kind == Transfer.MOVE && staysInAccount),
                                            onClick = { menu = false; transferring = kind },
                                        )
                                    }
                                }
                                offeredMark?.let { notReimbursed ->
                                    DropdownMenuItem(
                                        text = { Text(stringResource(if (notReimbursed) R.string.form_mark_not_reimbursed else R.string.form_mark_reimbursable)) },
                                        enabled = !unsaved && !busy && !marking,
                                        onClick = {
                                            menu = false
                                            // It then leaves a report that is paid, which cannot be set back to open after that.
                                            if (!notReimbursed && saved?.report?.state == ReportState.PAID) confirmingUnmark = true else mark(notReimbursed)
                                        },
                                    )
                                }
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, enabled = !busy, onClick = { menu = false; confirmingDelete = true })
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
            review?.problem?.let { Check(it.asString()) }
            when (photos.size) {
                0 -> Unit
                1 -> Photo(photos.single(), onClick = { viewing = 0 })
                else -> Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                    photos.forEachIndexed { index, photo ->
                        Thumbnail(photo, stringResource(R.string.field_page_of, index + 1, photos.size), onClick = { viewing = index }, Modifier.height(160.dp).widthIn(max = 120.dp))
                    }
                }
            }
            if (removedPhotos > 0) Note(pluralStringResource(R.plurals.form_photos_removed, removedPhotos, removedPhotos))
            AccountLabel(account)
            if (account.tracking != Tracking.OFF) {
                PaidByField(
                    account,
                    otherPeople,
                    paidById,
                    onSelect = { paidById = it },
                    onAdd = { addingPerson = true },
                    modifier = Modifier.fillMaxWidth(),
                    // A payback would no longer add up if somebody else had paid the expense.
                    enabled = saved?.paybacks.isNullOrEmpty(),
                )
                // Gone as soon as the account is picked as the payer, which forgets it when saved.
                if (original?.notReimbursed == true && paidById != null) Note(stringResource(R.string.form_not_reimbursed, account.name))
            }
            OutlinedTextField(
                value = merchant,
                onValueChange = { merchant = it; typedMerchant = true; edited += Part.MERCHANT },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.form_merchant)) },
                singleLine = true,
            )
            checks[Part.MERCHANT]?.let { Check(stringResource(R.string.form_check_merchant, it.asString())) }
            notes[Part.MERCHANT]?.let { Note(stringResource(R.string.form_check_merchant, it.asString())) }
            CategoryField(categoryList, categoryId, onSelect = { categoryId = it; categoryPicked = true }, onAdd = { addingCategory = true }, Modifier.fillMaxWidth())
            TagField(tagList.orEmpty(), chosenTags, onToggle = { tagIds = if (it in chosenTags) chosenTags - it else chosenTags + it }, onAdd = { addingTag = true })
            FieldPair(
                { OutlinedButton(onClick = { pickingDate = true }, modifier = it) { Text(formatDate(date, locale)) } },
                { modifier ->
                    OutlinedButton(onClick = { pickingTime = true }, modifier = modifier) {
                        Text(time?.let { formatTime(it, locale) } ?: stringResource(R.string.field_time_none))
                    }
                },
                stackFrom = STACK_DATES_FROM_FONT_SCALE,
            )
            checks[Part.DATE]?.let { Check(stringResource(R.string.form_check_date, it.asString())) }
            val receiptDates = listOfNotNull(draft?.date) + draft?.otherDates.orEmpty()
            if (receiptDates.size > 1) {
                Text(stringResource(R.string.form_dates_on_receipt), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (other in receiptDates.filter { it != date }) {
                        AssistChip(
                            onClick = { date = other; edited += Part.DATE },
                            label = { Text(formatDate(other, locale)) },
                        )
                    }
                }
            }
            checks[Part.TIME]?.let { Check(stringResource(R.string.form_check_time, it.asString())) }
            FieldPair(
                {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it; edited += Part.AMOUNT },
                        modifier = it,
                        label = { Text(stringResource(R.string.form_amount)) },
                        singleLine = true,
                        isError = amountInvalid,
                        supportingText = { if (amountInvalid) Text(stringResource(R.string.form_amount_invalid, currency)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                },
                {
                    CurrencyField(currency, { picked ->
                        if (picked != currency) rateField = typedRateFor(original, picked)
                        currency = picked
                        edited += Part.CURRENCY
                    }, it)
                },
                secondWidth = 128.dp,
            )
            checks[Part.AMOUNT]?.let { Check(stringResource(R.string.form_check_amount, it.asString())) }
            checks[Part.CURRENCY]?.let { Check(stringResource(R.string.form_check_currency, it.asString())) }
            Text(stringResource(R.string.form_share), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (preset in listOf(Share.ALL) + Share.PRESETS) {
                    BrandFilterChip(
                        selected = !customShare && share == preset,
                        onClick = { shareText = preset.toString(); customShare = false },
                        label = { Text(preset.toString()) },
                    )
                }
                BrandFilterChip(selected = customShare, onClick = { customShare = true }, label = { Text(stringResource(R.string.form_share_custom)) })
            }
            if (customShare) {
                OutlinedTextField(
                    value = shareText,
                    onValueChange = { shareText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.form_share_fraction)) },
                    singleLine = true,
                    isError = share == null,
                    supportingText = { if (share == null) Text(stringResource(R.string.form_share_invalid, Share.MAX_DENOMINATOR)) },
                )
            }
            if (share != null && !share.isAll && minor != null) {
                Text(
                    stringResource(R.string.form_share_counts, formatMoney(share.of(minor), currency, locale), formatMoney(minor, currency, locale)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            OutlinedTextField(
                value = comment,
                onValueChange = { comment = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.form_comment)) },
                minLines = 2,
            )
            if (converts) {
                OutlinedTextField(
                    value = rateField,
                    onValueChange = { rateField = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.form_rate, account.currency, currency)) },
                    singleLine = true,
                    isError = rateInvalid,
                    supportingText = { Text(if (rateInvalid) stringResource(R.string.form_rate_invalid) else stringResource(R.string.form_rate_hint, currency)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Text(rateNote(original, account, currency, date, minor, typedRate, share ?: Share.ALL, locale).asString(), style = MaterialTheme.typography.bodyMedium)
            }
            if (readPages.isNotEmpty()) {
                OutlinedButton(
                    onClick = { if (readPages.size == 1) reporting = readPages.single() else choosingReport = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.form_report_misread)) }
            }
            failure?.let { Check(it.asString()) }
        }
    }

    // The system Back does what the arrow does.
    BackHandler(enabled = askBeforeLeaving) { confirmingDiscard = true }
    viewing?.let { start -> if (photos.isNotEmpty()) PhotoViewer(photos, start, onClose = { viewing = null }) }
    if (addingCategory) {
        LabelDialog(stringResource(R.string.categories_new), stringResource(R.string.categories_name_taken), null, onDismiss = { addingCategory = false }) { name ->
            categories.create(name)?.also { categoryId = it; categoryPicked = true } != null
        }
    }
    if (addingTag) {
        // A name that is taken picks the tag that has it.
        LabelDialog(stringResource(R.string.tags_new), stringResource(R.string.tags_name_taken), null, onDismiss = { addingTag = false }) { name -> tags.idOf(name).let { tagIds = chosenTags + it }; true }
    }
    if (addingPerson) {
        LabelDialog(stringResource(R.string.people_new), stringResource(R.string.people_name_taken), null, onDismiss = { addingPerson = false }) { name ->
            people.create(name)?.also { paidById = it } != null
        }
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
            title = { Text(stringResource(R.string.form_report_misread)) },
            text = {
                DialogBody {
                    Text(stringResource(R.string.form_report_which_page))
                    for (index in readPages) {
                        TextButton(onClick = { choosingReport = false; reporting = index }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.field_page_of, index + 1, pages.size), Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosingReport = false }) { Text(stringResource(R.string.action_cancel)) } },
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
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(reportClipLabel, report))) }
            },
            onDismiss = { reporting = null },
        )
    }
    val kind = transferring
    if (kind != null && original != null) {
        AlertDialog(
            onDismissRequest = { transferring = null },
            title = { Text(stringResource(kind.title)) },
            text = {
                DialogBody {
                    for (target in others) {
                        TextButton(onClick = { transferring = null; transfer(kind, original.id, target) }, Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.field_account_name_currency, target.name, target.currency), Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { transferring = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    duplicate?.let { earlier ->
        AlertDialog(
            onDismissRequest = { duplicate = null },
            title = { Text(stringResource(R.string.form_duplicate_title)) },
            text = {
                val line = listOfNotNull(
                    earlier.merchant.takeIf { it.isNotBlank() },
                    formatMoney(earlier.amountMinor, earlier.currency, locale),
                    formatDate(earlier.date, locale) + earlier.time?.let { " ${formatTime(it, locale)}" }.orEmpty(),
                ).joinToString(" · ")
                DialogBody { Text(stringResource(R.string.form_duplicate_body, line)) }
            },
            confirmButton = { TextButton(onClick = { duplicate = null; save(anyway = true) }) { Text(stringResource(R.string.form_save_anyway)) } },
            dismissButton = { TextButton(onClick = { duplicate = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = {
                Text(
                    stringResource(
                        when {
                            review != null -> R.string.form_discard_scan_title
                            original != null -> R.string.form_discard_changes_title
                            else -> R.string.form_discard_expense_title
                        },
                    ),
                )
            },
            text = {
                DialogBody {
                    Text(
                        when {
                            review != null -> scanDiscardNote(pages.size).asString()
                            original != null -> stringResource(R.string.form_discard_changes_body)
                            else -> stringResource(R.string.form_discard_entered_body)
                        },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { confirmingDiscard = false; onBack() }) { Text(stringResource(R.string.form_discard)) } },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text(stringResource(R.string.form_keep)) } },
        )
    }
    if (confirmingChange && submittedOn != null) {
        WideAlertDialog(
            onDismissRequest = { confirmingChange = false },
            title = { Text(stringResource(R.string.form_submitted_title)) },
            text = { DialogBody { Text(stringResource(R.string.form_submitted_body, formatDate(submittedOn, locale))) } },
            confirmButton = { TextButton(onClick = { confirmingChange = false; save() }) { Text(stringResource(R.string.form_submitted_change)) } },
            dismissButton = { TextButton(onClick = { confirmingChange = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    val paidReport = saved?.report
    if (confirmingUnmark && paidReport != null) {
        WideAlertDialog(
            onDismissRequest = { confirmingUnmark = false },
            title = { Text(stringResource(R.string.form_reimbursable_title)) },
            text = { DialogBody { Text(stringResource(R.string.form_reimbursable_body, formatDate(paidReport.date, locale))) } },
            confirmButton = { TextButton(onClick = { confirmingUnmark = false; mark(false) }) { Text(stringResource(R.string.form_reimbursable_confirm)) } },
            dismissButton = { TextButton(onClick = { confirmingUnmark = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
    if (confirmingDelete && original != null) {
        WideAlertDialog(
            onDismissRequest = { confirmingDelete = false },
            title = { Text(stringResource(R.string.form_delete_title)) },
            text = {
                DialogBody(spacing = 12.dp) {
                    Text(photosDeletedNote(photos.size).asString())
                    submittedOn?.let { Text(stringResource(R.string.form_submitted_body, formatDate(it, locale))) }
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmingDelete = false; scope.launch { repository.delete(original.id); onBack() } }) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** What the menu of a saved expense can do with it in another account. */
private enum class Transfer(@StringRes val menu: Int, @StringRes val title: Int) {
    COPY(R.string.form_copy_menu, R.string.form_copy_title),
    MOVE(R.string.form_move_menu, R.string.form_move_title),
}

/**
 * What the rate field holds for a receipt in [currency]: the rate that was typed for it in [saved], else nothing. A typed
 * rate belongs to the currency it was typed for, so another currency starts without one.
 */
internal fun typedRateFor(saved: Expense?, currency: String): String =
    saved?.takeIf { it.rateManual && it.currency == currency }?.rate?.let(::rateText).orEmpty()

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
    paidById: Long?,
    tagIds: Set<Long>,
    savedTagIds: Set<Long>,
): Boolean {
    val typedRate = parseRate(rateField)
    val savedRate = expense.rate.takeIf { expense.rateManual }
    // Text that is no rate is a change, as it is no rate that could be saved.
    val rateChanged = if (rateField.isBlank()) savedRate != null else typedRate == null || savedRate == null || typedRate.compareTo(savedRate) != 0
    return date != expense.date || time != expense.time || currency != expense.currency ||
        parseMinor(amount, currency) != expense.amountMinor || share != expense.share || comment.trim() != expense.comment || rateChanged ||
        merchant.trim() != expense.merchant || categoryId != expense.categoryId || paidById != expense.paidById || tagIds != savedTagIds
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

/** A note about a part of the form that the scan settled: it asks for nothing, so it is not red. */
@Composable
private fun Note(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
): UiText {
    val keepsRate = original != null && currency == original.currency && (date == original.date || original.rateManual)
    val fetchedRate = original?.takeIf { keepsRate && !it.rateManual }?.rate
    val rate = typedRate ?: fetchedRate
    return when {
        rate != null -> {
            val unit = uiText(if (typedRate != null) R.string.form_rate_typed else R.string.form_rate_ecb, currency, rateText(rate), account.currency)
            if (minor == null) {
                unit
            } else {
                val converted = formatMoney(convertMinor(minor, currency, account.currency, rate, share), account.currency, locale)
                uiText(
                    R.string.form_rate_lines, unit,
                    if (share.isAll) uiText(R.string.form_rate_converted, converted) else uiText(R.string.form_rate_converted_share, converted, share.toString()),
                )
            }
        }
        original == null || !keepsRate || original.rateManual -> uiText(R.string.form_rate_after_saving)
        else -> uiText(R.string.form_rate_pending, currency)
    }
}
