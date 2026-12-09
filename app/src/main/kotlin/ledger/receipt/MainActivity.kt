package ledger.receipt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ledger.receipt.ui.LedgerApp
import ledger.receipt.ui.LedgerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LedgerTheme { LedgerApp(application as LedgerApplication) } }
    }
}
