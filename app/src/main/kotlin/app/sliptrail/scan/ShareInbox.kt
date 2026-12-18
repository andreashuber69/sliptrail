package app.sliptrail.scan

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch

/**
 * The files from other apps' Share menu, between the activity that got them and the screen that asks for the account.
 * They are copied to the cache in this class's own scope, so that turning the phone meanwhile does not lose them.
 */
class ShareInbox(private val scanner: ReceiptScanner) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val waiting = MutableStateFlow<Staged?>(null)

    /** What was shared and has not been [taken] yet. */
    val staged: StateFlow<Staged?> = waiting

    /** Stages the files that [intent] shares, if it shares any. A second share before the first is taken replaces it. */
    fun accept(intent: Intent) {
        val uris = sharedUris(intent)
        if (uris.isEmpty()) return
        scope.launch {
            val staged = scanner.stage(uris)
            if (staged.ids.isEmpty()) return@launch
            waiting.getAndUpdate { staged }?.let { scanner.discardStaged(it.ids) }
        }
    }

    /** The screen has got what was shared. */
    fun taken() {
        waiting.value = null
    }
}

/** The Uris that [intent], a Share-menu action of an image or a PDF, carries, at most as many as the app can take; none for any other intent. */
fun sharedUris(intent: Intent): List<Uri> = try {
    when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        else -> emptyList()
    }
} catch (e: RuntimeException) {
    // Extras that another app wrapped in a class that we do not have fail to unpack.
    emptyList()
}
