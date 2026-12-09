package ledger.receipt.data

import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseRepositoryTest {
    private val db = testDatabase()
    private val repository = ExpenseRepository(db.expenses())

    @Test
    fun addsAndEditsAnExpense() = runTest {
        val account = db.newAccount()
        val id = repository.add(expense(account))
        val saved = repository.get(id)!!

        repository.update(ExpenseEdit(id, account.id, saved.date, null, 500, "CHF", "tea"))

        val edited = saved.copy(amountMinor = 500, currency = "CHF", comment = "tea")
        assertEquals(edited, repository.observe(id).first())
        assertEquals(listOf(edited), repository.observeByAccount(account.id).first())
        assertEquals(listOf(PendingRate(id, saved.date, "CHF", "EUR")), repository.pendingRate())
    }

    @Test
    fun rejectsAnUnknownCurrency() = runTest {
        val account = db.newAccount()
        assertFailsWith<IllegalArgumentException> { repository.add(expense(account, currency = "XYZ")) }
        val id = repository.add(expense(account))
        val saved = repository.get(id)!!
        assertFailsWith<IllegalArgumentException> {
            repository.update(ExpenseEdit(id, account.id, saved.date, null, 1, "chf", ""))
        }
        assertEquals(saved, repository.get(id))
    }

    @Test
    fun rejectsATypedRateWithoutAValue() = runTest {
        val account = db.newAccount()
        val typed = expense(account, currency = "CHF").copy(rateManual = true)

        assertFailsWith<IllegalArgumentException> { repository.add(typed) }
        assertEquals(emptyList<Expense>(), repository.observeByAccount(account.id).first())
        repository.add(typed.copy(rate = BigDecimal("1.1")))
        assertEquals(1, repository.observeByAccount(account.id).first().size)
    }

    @Test
    fun reportsWhetherAFetchedRateWasStored() = runTest {
        val account = db.newAccount()
        val saved = repository.get(repository.add(expense(account, currency = "CHF")))!!
        val rate = BigDecimal("1.0710")

        assertFalse(repository.setFetchedRate(saved.id, saved.date.plusDays(1), "CHF", "EUR", rate))
        assertTrue(repository.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(rate, repository.get(saved.id)!!.rate)

        repository.clearRate(saved.id)
        repository.setManualRate(saved.id, BigDecimal("1.2"))
        assertFalse(repository.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(BigDecimal("1.2"), repository.get(saved.id)!!.rate)
    }

    @Test
    fun deletesAnExpense() = runTest {
        val account = db.newAccount()
        val id = repository.add(expense(account))
        repository.delete(id)
        assertEquals(emptyList<Expense>(), repository.observeByAccount(account.id).first())
    }
}
