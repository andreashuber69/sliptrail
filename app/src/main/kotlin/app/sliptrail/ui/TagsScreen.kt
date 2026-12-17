package app.sliptrail.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.sliptrail.data.TagRepository
import kotlinx.coroutines.launch

/** The tags that expenses can have: add, rename and delete them. They are the same for every account. */
@Composable
fun TagsScreen(repository: TagRepository, onBack: () -> Unit) {
    val tags by repository.tags.collectAsState(null)
    val scope = rememberCoroutineScope()
    var creating by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val list = tags.orEmpty()

    Scaffold(
        topBar = { LedgerTopAppBar(title = { Text("Tags") }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { creating = true }) { Text("New tag") } },
    ) { padding ->
        if (tags?.isEmpty() == true) {
            Text("No tags yet. Add some to mark expenses, for example by trip or project.", Modifier.padding(padding).padding(16.dp))
        }
        LazyColumn(Modifier.padding(padding), contentPadding = PaddingValues(bottom = 88.dp)) {
            items(list, key = { it.id }) { tag -> LabelRow(tag.name, onRename = { renaming = tag.id }, onDelete = { deleting = tag.id }) }
        }
    }

    if (creating) LabelDialog("New tag", "tag", null, onDismiss = { creating = false }) { repository.create(it) != null }
    list.firstOrNull { it.id == renaming }?.let { tag ->
        LabelDialog("Rename tag", "tag", tag.name, onDismiss = { renaming = null }) { repository.rename(tag.id, it) }
    }
    list.firstOrNull { it.id == deleting }?.let { tag ->
        val count by produceState<Int?>(null, tag.id) { value = repository.expenseCount(tag.id) }
        val (title, body) = deleteTagPrompt(tag.name, count ?: 0)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(title) },
            text = body?.let { { Text(it) } },
            confirmButton = {
                TextButton(enabled = count != null, onClick = { deleting = null; scope.launch { repository.delete(tag.id) } }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

/** The title and the body of the confirmation: expenses, which are kept without the tag, are named only when there are some. */
internal fun deleteTagPrompt(name: String, expenses: Int): Pair<String, String?> =
    if (expenses == 0) {
        "Delete $name?" to null
    } else {
        "Delete $name?" to "${if (expenses == 1) "1 expense has" else "$expenses expenses have"} this tag. " +
            "${if (expenses == 1) "It is" else "They are"} kept, without the tag."
    }
