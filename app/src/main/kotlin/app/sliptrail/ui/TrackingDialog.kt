package app.sliptrail.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.sliptrail.R
import app.sliptrail.data.Account
import app.sliptrail.data.Tracking

/** Asks whether [account] keeps track of who has to be paid back; [save] gets the choice. */
@Composable
internal fun TrackingDialog(account: Account, onDismiss: () -> Unit, save: (Tracking) -> Unit) {
    var tracking by rememberSaveable { mutableStateOf(account.tracking) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.accounts_track_title)) },
        text = {
            DialogBody(spacing = 8.dp) {
                Text(stringResource(R.string.accounts_track_body, account.name))
                Column(Modifier.selectableGroup()) {
                    Choice(tracking == Tracking.OFF, stringResource(R.string.accounts_track_off), stringResource(R.string.accounts_track_off_hint, account.name)) {
                        tracking = Tracking.OFF
                    }
                    Choice(tracking == Tracking.USER_PAYS, stringResource(R.string.accounts_track_user_pays), stringResource(R.string.accounts_track_user_pays_hint)) {
                        tracking = Tracking.USER_PAYS
                    }
                    Choice(tracking == Tracking.ACCOUNT_PAYS, stringResource(R.string.accounts_track_account_pays), stringResource(R.string.accounts_track_account_pays_hint)) {
                        tracking = Tracking.ACCOUNT_PAYS
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(tracking); onDismiss() }) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** A radio button with what it stands for, and a line on when to pick it. */
@Composable
private fun Choice(selected: Boolean, title: String, hint: String, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
