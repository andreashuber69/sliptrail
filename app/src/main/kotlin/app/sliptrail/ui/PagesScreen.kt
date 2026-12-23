package app.sliptrail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.unit.dp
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
                if (added.isEmpty()) snackbar.showSnackbar("Cannot read this image")
                else skippedImagesNote(result.failed)?.let { snackbar.showSnackbar(it) }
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
        listOfNotNull(skippedImagesNote(skipped), cutPagesNote(cut), gonePhotosNote(gone.size)).forEach { snackbar.showSnackbar(it) }
    }

    val capture = rememberCapture(
        scanner,
        pages.room,
        onImages = { _, uris -> add(uris.map { listOf(Shot(it)) }) },
        onFailed = { message, settings -> scope.launch { snackbar.showFailure(message, settings) } },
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
                LedgerTopAppBar(title = { Text("Pages") }, navigationIcon = { BackButton(leave) })
                if (importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (pages.size == 0) Text("No photos yet.", Modifier.padding(16.dp))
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
            Text("${pages.size} of $MAX_PAGES pages", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth().padding(16.dp), Arrangement.spacedBy(8.dp)) {
                val addPhoto: () -> Unit = {
                    when (source) {
                        PageSource.CAMERA_APP -> capture.takePhoto()
                        PageSource.PICKER -> capture.pickPhotos()
                        PageSource.IN_APP -> capture.withCamera { scanning = true }
                    }
                }
                OutlinedButton(onClick = addPhoto, Modifier.weight(1f), enabled = pages.room > 0 && !importing) { Text("Add photo") }
                BrandButton(onClick = { onDone(pages.ids) }, Modifier.weight(1f), enabled = pages.size > 0 && !importing) { Text("Done") }
            }
        }
    }

    val shown = viewing
    if (shown != null && shown in pages.ids.indices) {
        PhotoViewer(pages.ids.map(scanner::file), shown, onClose = { viewing = null })
    }
    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text("Discard these photos?") },
            text = { Text(scanDiscardNote(pages.size).asString()) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDiscard = false
                    pages.ids.forEach(scanner::discard)
                    onBack()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text("Keep") } },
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
    val status by produceState<String?>(null, id) {
        value = try {
            scanner.read(id).await()
            "Read"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Could not be read"
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(width = 88.dp, height = 120.dp), Alignment.Center) {
            Thumbnail(scanner.file(id), "Page ${index + 1}", onClick = onView, Modifier.fillMaxSize())
        }
        Column {
            Text("Page ${index + 1}", style = MaterialTheme.typography.titleSmall)
            Text(status ?: "Reading…", style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = onUp, enabled = index > 0) { Text("Up") }
                TextButton(onClick = onDown, enabled = index < count - 1) { Text("Down") }
                TextButton(onClick = onRemove) { Text("Remove") }
            }
        }
    }
}
