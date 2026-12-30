package app.sliptrail.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.sliptrail.R

/** The menu at the end of a list's row, to rename and delete what is called [name], and for an account to [onTrack] reimbursements. */
@Composable
internal fun RowMenu(name: String, onRename: () -> Unit, onDelete: () -> Unit, onTrack: (() -> Unit)? = null) {
    var menu by remember { mutableStateOf(false) }
    Box {
        OverflowButton(stringResource(R.string.field_options_for, name)) { menu = true }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.action_rename)) }, onClick = { menu = false; onRename() })
            if (onTrack != null) DropdownMenuItem(text = { Text(stringResource(R.string.accounts_track_menu)) }, onClick = { menu = false; onTrack() })
            DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; onDelete() })
        }
    }
}
