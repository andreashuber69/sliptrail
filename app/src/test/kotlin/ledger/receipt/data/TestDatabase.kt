package ledger.receipt.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.time.LocalDate
import org.junit.Assert.assertTrue

/** A fresh in-memory database on the JVM, so that the tests need no emulator. */
fun testDatabase(): LedgerDatabase =
    Room.inMemoryDatabaseBuilder<LedgerDatabase>().setDriver(BundledSQLiteDriver()).build()

suspend fun LedgerDatabase.newAccount(name: String = "Cash", currency: String = "EUR"): Account =
    Account(accounts().insert(Account(name = name, currency = currency)), name, currency)

fun expense(
    account: Account,
    date: LocalDate = LocalDate.of(2026, 12, 1),
    currency: String = account.currency,
) = Expense(accountId = account.id, date = date, amountMinor = 1250, currency = currency)

suspend inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit) {
    val failure = runCatching { block() }.exceptionOrNull()
    assertTrue("Expected ${T::class.simpleName}, got $failure", failure is T)
}
