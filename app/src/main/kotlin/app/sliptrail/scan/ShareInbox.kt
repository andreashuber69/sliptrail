package app.sliptrail.scan

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate

/** The files from other apps' Share menu, between the activity that got them and the screen that asks for the account. */
class ShareInbox(private val scanner: ReceiptScanner) {
    private val waiting = MutableStateFlow<Staged?>(null)

    /** What was shared and has not been [taken] yet. */
    val staged: StateFlow<Staged?> = waiting

    /**
     * Copies the files that [intent] shares to the cache, and returns whether there were any that could be taken. A second
     * share before the first is taken replaces it.
     */
    suspend fun accept(intent: Intent): Boolean {
        val uris = sharedUris(intent)
        if (uris.isEmpty()) return false
        val staged = scanner.stage(uris)
        if (staged.ids.isEmpty()) return false
        waiting.getAndUpdate { staged }?.let { scanner.discardStaged(it.ids) }
        return true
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
