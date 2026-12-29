package app.sliptrail.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.core.Share
import app.sliptrail.strings.EnglishResources
import java.io.File
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertTrue

/** A fresh in-memory database on the JVM, so that the tests need no emulator. It has the starter categories, as in the app. */
fun testDatabase(): LedgerDatabase =
    Room.inMemoryDatabaseBuilder<LedgerDatabase>().setDriver(BundledSQLiteDriver()).withStarterCategories(starterCategoryNames(EnglishResources)).build()

/** Room's builder for the database in [file], as the restore of a backup needs it. */
fun databaseFile(file: File) = Room.databaseBuilder<LedgerDatabase>(file.path)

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

/** The photos of pages with [paths], each with lines of its own. */
fun pages(vararg paths: String) = paths.mapIndexed { index, path -> ExpensePhoto(path = path, ocrText = "SUMME 12,50\n01.12.2026\nPage ${index + 1}") }

/**
 * Two accounts with expenses of every kind (typed and fetched rates, a share, a scan with a merchant, a category, two
 * tags and the photos [photoPaths] as its pages, another expense with a tag), a category and two tags of the user's
 * own, a deleted starter category and a cached rate.
 */
suspend fun LedgerDatabase.addSampleData(vararg photoPaths: String) {
    val cash = newAccount("Cash", "EUR")
    val visa = newAccount("Visa", "CHF")
    val date = LocalDate.of(2026, 12, 1)
    categories().delete(categories().observeAll().first().first { it.name == "Transport" }.id)
    val gifts = categories().insert(Category(name = "Gifts"))
    val trip = tags().insert(Tag(name = "Trip to Bern"))
    val q4 = tags().insert(Tag(name = "Q4"))
    expenses().insertWithPhotos(
        expense(cash, date).copy(time = LocalTime.of(18, 22), comment = "Lunch with Ä", merchant = "Café Ö", categoryId = gifts, scan = sampleScan),
        pages(*photoPaths),
        listOf(trip, q4),
    )
    expenses().insertWithPhotos(expense(visa, date, currency = "EUR").copy(rate = BigDecimal("0.9312"), share = Share.of(1, 3)!!), emptyList(), listOf(trip))
    expenses().insert(expense(visa, date, currency = "GBP").copy(rate = BigDecimal("1.1"), rateManual = true))
    expenses().insert(expense(visa, date, currency = "EUR"))
    exchangeRates().put(ExchangeRate(date, "EUR", "CHF", BigDecimal("0.9312")))
}

/** All rows, for comparing two databases. */
suspend fun LedgerDatabase.content(): List<Any?> {
    val accounts = accounts().observeAll().first()
    return listOf(accounts, categories().observeAll().first(), tags().observeAll().first()) +
        accounts.map { expenses().observeByAccount(it.id).first() } +
        listOf(exchangeRates().find(LocalDate.of(2026, 12, 1), "EUR", "CHF"))
}

/** The account's expenses without what other tables hold for them, newest first. */
suspend fun ExpenseDao.expensesOf(accountId: Long): List<Expense> = observeByAccount(accountId).first().map { it.expense }

/** The account's expenses without what other tables hold for them, newest first. */
suspend fun ExpenseRepository.expensesOf(accountId: Long): List<Expense> = observeByAccount(accountId).first().map { it.expense }
