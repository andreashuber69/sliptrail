package app.sliptrail.data

import app.sliptrail.core.Share
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseDaoTest {
    private val db = testDatabase()
    private val dao = db.expenses()
    private val rate = BigDecimal("1.0710")

    private suspend fun save(expense: Expense) = expense.copy(id = dao.insert(expense))

    private fun third(parts: Int) = Share.of(parts, 3)!!

    private fun Expense.edit() = ExpenseEdit(id, accountId, date, time, amountMinor, currency, share, comment)

    @Test
    fun storesEveryField() = runTest {
        val account = db.newAccount()
        val full = Expense(
            accountId = account.id,
            date = LocalDate.of(2026, 3, 29),
            time = LocalTime.of(9, 5),
            amountMinor = -1999,
            currency = "CHF",
            rate = BigDecimal("0.90"),
            rateManual = true,
            comment = "Lunch with Ä",
            photoPath = "photos/1.jpg",
            ocrText = "TOTAL CHF 19.99\n29.03.2026 09:05",
            scan = sampleScan,
        )
        val minimal = expense(account)

        assertEquals(full.copy(id = 1), save(full).also { assertEquals(it, dao.get(it.id)) })
        assertEquals(minimal.copy(id = 2), save(minimal).also { assertEquals(it, dao.get(it.id)) })
        assertNull(dao.get(2)!!.scan)
        assertEquals("2026-12-01T17:22:41Z", Converters().toText(sampleScan.time))
    }

    @Test
    fun anEditKeepsTheScanRecord() = runTest {
        val saved = save(expense(db.newAccount()).copy(scan = sampleScan))
        val other = db.newAccount("Other", "CHF")

        dao.updateWithRate(saved.edit().copy(accountId = other.id, date = saved.date.plusDays(1), amountMinor = 999, comment = "x"), rate)

        assertEquals(sampleScan, dao.get(saved.id)!!.scan)
    }

    @Test
    fun storesTheShareAsNumeratorAndDenominator() = runTest {
        val saved = save(expense(db.newAccount()).copy(share = third(2)))

        assertEquals(third(2), dao.get(saved.id)!!.share)
        assertEquals(Share.ALL, save(expense(db.newAccount("Other"))).let { dao.get(it.id)!!.share })
        assertEquals("2/3", Converters().toText(saved.share))
        assertFailsWith<IllegalArgumentException> { Converters().toShare("4/3") }
        assertFailsWith<IllegalArgumentException> { Converters().toShare("0.33") }
    }

    @Test
    fun anEditChangesTheShareAndKeepsTheRate() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF").copy(rate = rate))

        dao.update(saved.edit().copy(share = third(1)))

        assertEquals(saved.copy(share = third(1)), dao.get(saved.id))
        dao.update(saved.edit().copy(share = Share.ALL))
        assertEquals(saved, dao.get(saved.id))
    }

    @Test
    fun listsAnAccountsExpensesNewestFirst() = runTest {
        val cash = db.newAccount("Cash")
        val card = db.newAccount("Card")
        val oldest = save(expense(cash, LocalDate.of(2026, 11, 30)))
        val noTime = save(expense(cash, LocalDate.of(2026, 12, 1)))
        val morning = save(expense(cash, LocalDate.of(2026, 12, 1)).copy(time = LocalTime.of(9, 30)))
        val evening = save(expense(cash, LocalDate.of(2026, 12, 1)).copy(time = LocalTime.of(18, 0)))
        val sameAgain = save(expense(cash, LocalDate.of(2026, 12, 1)).copy(time = LocalTime.of(18, 0)))
        save(expense(card))

        assertEquals(listOf(sameAgain, evening, morning, noTime, oldest), dao.observeByAccount(cash.id).first())
    }

    @Test
    fun observesASingleExpense() = runTest {
        val saved = save(expense(db.newAccount()))
        assertEquals(saved, dao.observe(saved.id).first())
        dao.delete(saved.id)
        assertNull(dao.observe(saved.id).first())
    }

    @Test
    fun listsExpensesInAnotherCurrencyWithoutRateAsPending() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val franc = db.newAccount("Franc", "CHF")
        val pending = save(expense(euro, currency = "CHF"))
        val pendingLater = save(expense(franc, LocalDate.of(2026, 12, 2), "EUR"))
        save(expense(euro))
        save(expense(euro, currency = "CHF").copy(rate = rate))
        save(expense(euro, currency = "CHF").copy(rate = rate, rateManual = true))

        val expected = listOf(
            PendingRate(pending.id, pending.date, "CHF", "EUR"),
            PendingRate(pendingLater.id, pendingLater.date, "EUR", "CHF"),
        )
        assertEquals(expected, dao.pendingRate())
        assertTrue(pending.isRatePending("EUR"))
        assertFalse(pending.isRatePending("CHF"))
        assertFalse(pending.copy(rate = rate).isRatePending("EUR"))
    }

    @Test
    fun observesThePendingRatesAsTheyChange() = runTest {
        val account = db.newAccount()
        val flow = dao.observePendingRate()
        assertEquals(emptyList<PendingRate>(), flow.first())

        val saved = save(expense(account, currency = "CHF"))
        assertEquals(listOf(PendingRate(saved.id, saved.date, "CHF", "EUR")), flow.first())

        dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate)
        assertEquals(emptyList<PendingRate>(), flow.first())
    }

    @Test
    fun storesAFetchedRateOnlyWhileTheExpenseIsUnchangedAndNotTyped() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account, currency = "CHF"))

        assertEquals(0, dao.setFetchedRate(saved.id, saved.date.plusDays(1), "CHF", "EUR", rate))
        assertEquals(0, dao.setFetchedRate(saved.id, saved.date, "GBP", "EUR", rate))
        assertEquals(0, dao.setFetchedRate(saved.id, saved.date, "CHF", "GBP", rate))
        assertNull(dao.get(saved.id)!!.rate)

        assertEquals(1, dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(saved.copy(rate = rate), dao.get(saved.id))

        dao.setManualRate(saved.id, BigDecimal("1.1"))
        assertEquals(0, dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(saved.copy(rate = BigDecimal("1.1"), rateManual = true), dao.get(saved.id))
    }

    @Test
    fun dropsALookupThatFinishesAfterTheExpenseMovedToAnotherAccountCurrency() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val pound = db.newAccount("Pound", "GBP")
        val saved = save(expense(euro, currency = "CHF"))

        dao.update(saved.edit().copy(accountId = pound.id))

        assertEquals(0, dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertNull(dao.get(saved.id)!!.rate)
        assertEquals(1, dao.setFetchedRate(saved.id, saved.date, "CHF", "GBP", rate))
    }

    @Test
    fun clearsATypedRateBackToPending() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))
        dao.setManualRate(saved.id, rate)
        dao.clearRate(saved.id)
        assertEquals(saved, dao.get(saved.id))
    }

    @Test
    fun editKeepsTheRateWhenOnlyAmountTimeOrCommentChange() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF").copy(photoPath = "p.jpg", ocrText = "text"))
        dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate)

        val edit = saved.edit().copy(amountMinor = 99, time = LocalTime.NOON, comment = "fixed")
        dao.update(edit)

        val expected = saved.copy(amountMinor = 99, time = LocalTime.NOON, comment = "fixed", rate = rate)
        assertEquals(expected, dao.get(saved.id))
    }

    @Test
    fun editDropsAFetchedRateWhenTheDateChanges() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))
        dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate)

        val newDate = saved.date.minusDays(3)
        dao.update(saved.edit().copy(date = newDate))

        assertEquals(saved.copy(date = newDate), dao.get(saved.id))
    }

    @Test
    fun editKeepsATypedRateWhenTheDateChanges() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))
        dao.setManualRate(saved.id, rate)

        val newDate = saved.date.minusDays(3)
        dao.update(saved.edit().copy(date = newDate))

        assertEquals(saved.copy(date = newDate, rate = rate, rateManual = true), dao.get(saved.id))
    }

    @Test
    fun editWithATypedRateStoresItAsTyped() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))
        dao.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate)

        dao.updateWithRate(saved.edit().copy(comment = "typed"), BigDecimal("1.1"))

        assertEquals(saved.copy(comment = "typed", rate = BigDecimal("1.1"), rateManual = true), dao.get(saved.id))
    }

    @Test
    fun editWithATypedRateKeepsItAcrossACurrencyChange() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))

        dao.updateWithRate(saved.edit().copy(currency = "GBP"), BigDecimal("1.15"))

        assertEquals(saved.copy(currency = "GBP", rate = BigDecimal("1.15"), rateManual = true), dao.get(saved.id))
    }

    @Test
    fun editWithoutATypedRateDropsAnEarlierOneAndKeepsAFetchedOne() = runTest {
        val typed = save(expense(db.newAccount(), currency = "CHF"))
        dao.setManualRate(typed.id, rate)
        val fetched = save(expense(db.newAccount("Other"), currency = "CHF"))
        dao.setFetchedRate(fetched.id, fetched.date, "CHF", "EUR", rate)

        dao.updateWithRate(typed.edit().copy(comment = "emptied"), null)
        dao.updateWithRate(fetched.edit().copy(comment = "same"), null)

        assertEquals(typed.copy(comment = "emptied"), dao.get(typed.id))
        assertEquals(fetched.copy(comment = "same", rate = rate), dao.get(fetched.id))
    }

    @Test
    fun editDropsAnyRateWhenTheReceiptCurrencyChanges() = runTest {
        val saved = save(expense(db.newAccount(), currency = "CHF"))
        dao.setManualRate(saved.id, rate)

        dao.update(saved.edit().copy(currency = "GBP"))

        assertEquals(saved.copy(currency = "GBP"), dao.get(saved.id))
    }

    @Test
    fun editDropsAnyRateWhenTheExpenseMovesToAnAccountOfAnotherCurrency() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val pound = db.newAccount("Pound", "GBP")
        val saved = save(expense(euro, currency = "CHF"))
        dao.setManualRate(saved.id, rate)

        dao.update(saved.edit().copy(accountId = pound.id))

        assertEquals(saved.copy(accountId = pound.id), dao.get(saved.id))
    }

    @Test
    fun editKeepsATypedRateWhenTheExpenseMovesToAnAccountOfTheSameCurrency() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val saved = save(expense(first, currency = "CHF"))
        dao.setManualRate(saved.id, rate)

        dao.update(saved.edit().copy(accountId = second.id))

        assertEquals(saved.copy(accountId = second.id, rate = rate, rateManual = true), dao.get(saved.id))
    }

    @Test
    fun movesAnExpenseWithEveryFieldAndKeepsTheRateInAnAccountOfTheSameCurrency() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val full = save(
            expense(first, currency = "CHF").copy(
                time = LocalTime.of(9, 5), share = third(2), rate = rate, comment = "Lunch", photoPath = "photos/1.jpg", ocrText = "TOTAL", scan = sampleScan,
            ),
        )
        val typed = save(expense(first, currency = "CHF").copy(rate = rate, rateManual = true))

        dao.move(full.id, second.id)
        dao.move(typed.id, second.id)

        assertEquals(full.copy(accountId = second.id), dao.get(full.id))
        assertEquals(typed.copy(accountId = second.id), dao.get(typed.id))
        assertEquals(emptyList<Expense>(), dao.observeByAccount(first.id).first())
    }

    @Test
    fun movingToAnAccountOfAnotherCurrencyLooksTheRateUpAgain() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val pound = db.newAccount("Pound", "GBP")
        val fetched = save(expense(euro, currency = "CHF").copy(rate = rate))
        val typed = save(expense(euro, currency = "CHF").copy(rate = rate, rateManual = true))

        dao.move(fetched.id, pound.id)
        dao.move(typed.id, pound.id)

        assertEquals(fetched.copy(accountId = pound.id, rate = null), dao.get(fetched.id))
        assertEquals(typed.copy(accountId = pound.id, rate = null, rateManual = false), dao.get(typed.id))
        assertEquals(listOf(fetched.id, typed.id), dao.pendingRate().map { it.id })
    }

    @Test
    fun anExpenseMovedToAnAccountOfItsOwnCurrencyNeedsNoRate() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val franc = db.newAccount("Franc", "CHF")
        val saved = save(expense(euro, currency = "CHF").copy(rate = rate))

        dao.move(saved.id, franc.id)

        assertEquals(saved.copy(accountId = franc.id, rate = null), dao.get(saved.id))
        assertEquals(emptyList<PendingRate>(), dao.pendingRate())
    }

    @Test
    fun movingAMissingExpenseChangesNothing() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val saved = save(expense(first))

        dao.move(saved.id + 1, second.id)

        assertEquals(listOf(saved), dao.observeByAccount(first.id).first())
        assertEquals(emptyList<Expense>(), dao.observeByAccount(second.id).first())
    }

    @Test
    fun copiesAnExpenseWithEveryFieldButTheIdAndThePhoto() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val full = save(
            expense(first, currency = "CHF").copy(
                time = LocalTime.of(9, 5), share = third(2), rate = rate, comment = "Lunch", photoPath = "photos/1.jpg", ocrText = "TOTAL", scan = sampleScan,
            ),
        )

        val id = dao.copy(full.id, second.id, "photos/2.jpg")!!

        assertEquals(full.copy(id = id, accountId = second.id, photoPath = "photos/2.jpg"), dao.get(id))
        assertEquals(full, dao.get(full.id))
        assertEquals(listOf(full), dao.observeByAccount(first.id).first())
    }

    @Test
    fun copyKeepsAFetchedOrTypedRateInAnAccountOfTheSameCurrency() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val fetched = save(expense(first, currency = "CHF").copy(rate = rate))
        val typed = save(expense(first, currency = "CHF").copy(rate = rate, rateManual = true))

        val fetchedCopy = dao.copy(fetched.id, second.id, null)!!
        val typedCopy = dao.copy(typed.id, first.id, null)!!

        assertEquals(fetched.copy(id = fetchedCopy, accountId = second.id), dao.get(fetchedCopy))
        assertEquals(typed.copy(id = typedCopy), dao.get(typedCopy))
        assertEquals(emptyList<PendingRate>(), dao.pendingRate())
    }

    @Test
    fun copyToAnAccountOfAnotherCurrencyLooksTheRateUpAgain() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val pound = db.newAccount("Pound", "GBP")
        val fetched = save(expense(euro, currency = "CHF").copy(rate = rate))
        val typed = save(expense(euro, currency = "CHF").copy(rate = rate, rateManual = true))

        val fetchedCopy = dao.copy(fetched.id, pound.id, null)!!
        val typedCopy = dao.copy(typed.id, pound.id, null)!!

        assertEquals(fetched.copy(id = fetchedCopy, accountId = pound.id, rate = null), dao.get(fetchedCopy))
        assertEquals(typed.copy(id = typedCopy, accountId = pound.id, rate = null, rateManual = false), dao.get(typedCopy))
        assertEquals(listOf(fetchedCopy, typedCopy), dao.pendingRate().map { it.id })
        assertEquals(fetched, dao.get(fetched.id))
        assertEquals(typed, dao.get(typed.id))
    }

    @Test
    fun aCopyInAnAccountOfItsOwnCurrencyNeedsNoRate() = runTest {
        val euro = db.newAccount("Euro", "EUR")
        val franc = db.newAccount("Franc", "CHF")
        val saved = save(expense(euro, currency = "CHF").copy(rate = rate))

        val id = dao.copy(saved.id, franc.id, null)!!

        assertEquals(saved.copy(id = id, accountId = franc.id, rate = null), dao.get(id))
        assertEquals(emptyList<PendingRate>(), dao.pendingRate())
    }

    @Test
    fun copyOfAMissingExpenseAddsNothing() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))

        assertNull(dao.copy(saved.id + 1, account.id, null))

        assertEquals(listOf(saved), dao.observeByAccount(account.id).first())
    }

    @Test
    fun editOfAMissingExpenseChangesNothing() = runTest {
        val saved = save(expense(db.newAccount()))
        dao.update(saved.edit().copy(id = saved.id + 1, comment = "ghost"))
        assertEquals(listOf(saved), dao.observeByAccount(saved.accountId).first())
    }

    @Test
    fun deletesAnExpense() = runTest {
        val account = db.newAccount()
        val keep = save(expense(account))
        dao.delete(save(expense(account)).id)
        assertEquals(listOf(keep), dao.observeByAccount(account.id).first())
    }
}
