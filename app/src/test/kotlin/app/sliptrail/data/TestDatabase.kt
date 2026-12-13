package app.sliptrail.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.core.Share
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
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

inline fun <reified T : Throwable> assertFailsWith(block: () -> Unit) {
    val failure = runCatching { block() }.exceptionOrNull()
    assertTrue("Expected ${T::class.simpleName}, got $failure", failure is T)
}

/** How a receipt was scanned, for tests. */
val sampleScan = ScanRecord(Instant.parse("2026-12-01T17:22:41Z"), "0.5.0", 50, 2, 2)

/** Two accounts with expenses of every kind (typed and fetched rates, a share, a scan with photo and text) and a cached rate. */
suspend fun LedgerDatabase.addSampleData(photoPath: String? = null) {
    val cash = newAccount("Cash", "EUR")
    val visa = newAccount("Visa", "CHF")
    val date = LocalDate.of(2026, 12, 1)
    expenses().insert(
        expense(cash, date).copy(time = LocalTime.of(18, 22), comment = "Lunch with Ä", photoPath = photoPath, ocrText = "SUMME 12,50\n01.12.2026", scan = sampleScan),
    )
    expenses().insert(expense(visa, date, currency = "EUR").copy(rate = BigDecimal("0.9312"), share = Share.of(1, 3)!!))
    expenses().insert(expense(visa, date, currency = "GBP").copy(rate = BigDecimal("1.1"), rateManual = true))
    expenses().insert(expense(visa, date, currency = "EUR"))
    exchangeRates().put(ExchangeRate(date, "EUR", "CHF", BigDecimal("0.9312")))
}

/** All rows, for comparing two databases. */
suspend fun LedgerDatabase.content(): List<Any?> {
    val accounts = accounts().observeAll().first()
    return listOf(accounts) + accounts.map { expenses().observeByAccount(it.id).first() } +
        listOf(exchangeRates().find(LocalDate.of(2026, 12, 1), "EUR", "CHF"))
}
