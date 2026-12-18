package app.sliptrail

import android.os.Bundle
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.sliptrail.ui.LedgerApp
import app.sliptrail.ui.LedgerTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LedgerApplication
        // Rates are looked up only while the app is on screen; there is no background work.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.rates.keepFetching(app.expenses.observePendingRate()) }
        }
        // The first value is set at once, as the activity is created, so that not even its first frame can be captured.
        lifecycleScope.launch { app.screenshots.blocked.collect(::setSecure) }
        setContent { LedgerTheme { LedgerApp(app) } }
    }

    private fun setSecure(secure: Boolean) = if (secure) window.addFlags(FLAG_SECURE) else window.clearFlags(FLAG_SECURE)
}
