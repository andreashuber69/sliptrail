package app.sliptrail.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import app.sliptrail.R
import app.sliptrail.text.UiText
import app.sliptrail.text.asString

/**
 * Asks before something is deleted. [prompt] words the title and the body for the number of expenses that
 * [expenseCount] finds for [id], and the delete waits for that number. [onDelete] must not run in the dialog's scope,
 * which goes when [onDismiss] closes it.
 */
@Composable
internal fun DeleteDialog(
    id: Long,
    expenseCount: suspend (Long) -> Int,
    prompt: (Int) -> Pair<UiText, UiText?>,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    val count by produceState<Int?>(null, id) { value = expenseCount(id) }
    val (title, body) = prompt(count ?: 0)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title.asString()) },
        text = body?.let { { DialogBody { Text(it.asString()) } } },
        confirmButton = {
            TextButton(enabled = count != null, onClick = { onDismiss(); onDelete() }) { Text(stringResource(R.string.action_delete)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
