package app.sliptrail

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import app.sliptrail.ui.LedgerTheme
import kotlinx.coroutines.launch

/**
 * Where other apps' Share menu sends images and PDFs. It copies the files while it shows progress, since the sender's
 * access to them belongs to it, and then opens the app as its icon does. The app's task thus comes forward as it was, with
 * the camera, pickers and prompts that it has open: a launch mode of [MainActivity] would close them instead.
 */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LedgerTheme { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() } } }
        // The task is not kept in Recents, but if it comes back from there or after a process death, nothing is shared any more.
        if (savedInstanceState != null || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return finish()
        lifecycleScope.launch {
            if ((application as LedgerApplication).shares.accept(intent)) {
                packageManager.getLaunchIntentForPackage(packageName)?.let(::startActivity)
            } else {
                Toast.makeText(this@ShareActivity, "SlipTrail could not read what was shared", Toast.LENGTH_LONG).show()
            }
            finish()
        }
    }
}
