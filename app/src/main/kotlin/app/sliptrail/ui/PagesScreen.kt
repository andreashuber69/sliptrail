package app.sliptrail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.MAX_PAGES
import app.sliptrail.scan.PageList
import app.sliptrail.scan.PageSource
import app.sliptrail.scan.ReceiptScanner
import app.sliptrail.scan.Shot
import app.sliptrail.scan.cutPagesNote
import app.sliptrail.scan.gonePages
import app.sliptrail.scan.gonePhotosNote
import app.sliptrail.scan.scanDiscardNote
import app.sliptrail.scan.skippedImagesNote
import app.sliptrail.text.asString
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The pages of a new receipt so far, [first] of them to begin with, each read as soon as it was taken. The user can add
 * photos from the same [source] as the first, after saying that [skipped] images could not be read and that [cut] pages of a PDF did not fit, move and remove pages, and go on to the review with [onDone]. Leaving with
 * [onBack] asks first and throws the pages away.
 */
@Composable
fun PagesScreen(
    scanner: ReceiptScanner,
    first: List<String>,
    source: PageSource,
    skipped: Int,
    cut: Int,
    onDone: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    var pages by rememberSaveable { mutableStateOf(PageList(first)) }
    var viewing by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    var scanning by rememberSaveable { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val cannotRead = stringResource(R.string.list_cannot_read_image)

    fun add(imports: List<List<Shot>>) {
        scope.launch {
            importing = true
            try {
                val result = scanner.importPages(imports.take(pages.room))
                val added = result.ids
                // The screen was left while the batch finished: nobody will use its scans.
                if (!isActive) {
                    added.forEach(scanner::discard)
                    return@launch
                }
                pages = pages.add(added)
                added.filter { it !in pages.ids }.forEach(scanner::discard)
                if (added.isEmpty()) snackbar.showSnackbar(cannotRead)
                else skippedImagesNote(result.failed)?.let { snackbar.showSnackbar(it.resolve(resources)) }
            } catch (e: CancellationException) {
                throw e
            } finally {
                importing = false
            }
        }
    }

    // As the screen opens: the pages whose files the cache lost meanwhile (process death, the sweep) leave, and the images
    // that could not be imported are not on it.
    LaunchedEffect(Unit) {
        val gone = gonePages(pages.ids, scanner::file)
        if (gone.isNotEmpty()) {
            pages = pages.removeAll(gone)
            gone.forEach(scanner::discard)
        }
        listOfNotNull(skippedImagesNote(skipped), cutPagesNote(cut), gonePhotosNote(gone.size)).forEach { snackbar.showSnackbar(it.resolve(resources)) }
    }

    val capture = rememberCapture(
        scanner,
        pages.room,
        onImages = { _, uris -> add(uris.map { listOf(Shot(it)) }) },
        onFailed = { message, settings -> scope.launch { snackbar.showFailure(message, resources, settings) } },
    )

    if (scanning) {
        BackHandler { scanning = false }
        CameraScreen(
            multiShot = scanner.multiShot,
            newCapture = scanner::newCapture,
            onShots = { shots ->
                scanning = false
                add(listOf(shots))
            },
            onBack = { scanning = false },
        )
        return
    }

    val leave: () -> Unit = { if (pages.size > 0) confirmingDiscard = true else onBack() }
    BackHandler(onBack = leave)
    Scaffold(
        topBar = {
            Column {
                LedgerTopAppBar(title = { Text(stringResource(R.string.pages_title)) }, navigationIcon = { BackButton(leave) })
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (pages.size == 0) Text(stringResource(R.string.pages_none), Modifier.padding(16.dp))
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(pages.ids, key = { _, id -> id }) { index, id ->
                    PageRow(
                        scanner, id, index, pages.size,
                        onView = { viewing = index },
                        onUp = { pages = pages.moveUp(id) },
                        onDown = { pages = pages.moveDown(id) },
                        onRemove = {
                            pages = pages.remove(id)
                            // The page's file leaves the scan cache with it.
                            scanner.discard(id)
                        },
                    )
                }
            }
            Text(stringResource(R.string.pages_count, pages.size, MAX_PAGES), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            val addPhoto: () -> Unit = {
                when (source) {
                    PageSource.CAMERA_APP -> capture.takePhoto()
                    PageSource.PICKER -> capture.pickPhotos()
                    PageSource.IN_APP -> capture.withCamera { scanning = true }
                }
            }
            Box(Modifier.padding(16.dp)) {
                ButtonPair(
                    { OutlinedButton(onClick = addPhoto, it, enabled = pages.room > 0 && !importing) { Text(stringResource(R.string.pages_add_photo)) } },
                    { BrandButton(onClick = { onDone(pages.ids) }, it, enabled = pages.size > 0 && !importing) { Text(stringResource(R.string.pages_done)) } },
                )
            }
        }
    }

    val shown = viewing
    if (shown != null && shown in pages.ids.indices) {
        PhotoViewer(pages.ids.map(scanner::file), shown, onClose = { viewing = null })
    }
    if (confirmingDiscard) {
        WideAlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text(stringResource(R.string.pages_discard_title)) },
            text = { DialogBody { Text(scanDiscardNote(pages.size).asString()) } },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDiscard = false
                    pages.ids.forEach(scanner::discard)
                    onBack()
                }) { Text(stringResource(R.string.pages_discard)) }
            },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text(stringResource(R.string.pages_keep)) } },
        )
    }
}

@Composable
private fun PageRow(
    scanner: ReceiptScanner,
    id: String,
    index: Int,
    count: Int,
    onView: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onRemove: () -> Unit,
) {
    // Null while the page is being read, else how that went.
    val status by produceState<Int?>(null, id) {
        value = try {
            scanner.read(id).await()
            R.string.pages_read
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            R.string.pages_not_read
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(width = 88.dp, height = 120.dp), Alignment.Center) {
            Thumbnail(scanner.file(id), stringResource(R.string.pages_page, index + 1), onClick = onView, Modifier.fillMaxSize())
        }
        Column {
            Text(stringResource(R.string.pages_page, index + 1), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(status ?: R.string.pages_reading), style = MaterialTheme.typography.bodySmall)
            // A large font leaves no room for the three side by side.
            FlowRow {
                TextButton(onClick = onUp, enabled = index > 0) { Text(stringResource(R.string.pages_up)) }
                TextButton(onClick = onDown, enabled = index < count - 1) { Text(stringResource(R.string.pages_down)) }
                TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
            }
        }
    }
}
