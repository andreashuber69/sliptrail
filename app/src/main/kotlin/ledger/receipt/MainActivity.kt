package ledger.receipt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import ledger.receipt.ui.LedgerApp
import ledger.receipt.ui.LedgerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LedgerApplication
        // Rates are looked up only while the app is on screen; there is no background work.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { app.rates.keepFetching(app.expenses.observePendingRate()) }
        }
        setContent { LedgerTheme { LedgerApp(app) } }
    }
}
