package app.sliptrail

import android.content.Intent
import android.os.Bundle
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
        // A share that started this activity is taken once: after the activity was recreated, its intent is the old one again.
        if (savedInstanceState == null) app.shares.accept(intent)
        setContent { LedgerTheme { LedgerApp(app) } }
    }

    // The activity is a single task, so a share that arrives while the app is open comes here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        (application as LedgerApplication).shares.accept(intent)
    }
}
