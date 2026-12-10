package ledger.receipt.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRepositoryTest {
    private val db = testDatabase()
    private val repository = AccountRepository(db.accounts())

    @Test
    fun createsAnAccountWithATrimmedName() = runTest {
        val id = repository.create("  Cash ", "CHF")!!
        assertEquals(Account(id, "Cash", "CHF"), repository.get(id))
        assertEquals(listOf(Account(id, "Cash", "CHF")), repository.accounts.first())
    }

    @Test
    fun rejectsABlankNameOrAnUnknownCurrency() = runTest {
        assertFailsWith<IllegalArgumentException> { repository.create(" ", "EUR") }
        assertFailsWith<IllegalArgumentException> { repository.create("Cash", "EURO") }
        assertFailsWith<IllegalArgumentException> { repository.create("Cash", "eur") }
        val id = repository.create("Cash", "EUR")!!
        assertFailsWith<IllegalArgumentException> { repository.rename(id, "") }
        assertEquals(listOf("Cash"), repository.accounts.first().map { it.name })
    }

    @Test
    fun renamesAnAccount() = runTest {
        val id = repository.create("Cash", "EUR")!!
        assertTrue(repository.rename(id, " Wallet "))
        assertEquals("Wallet", repository.get(id)!!.name)
    }

    @Test
    fun reportsATakenNameInsteadOfFailing() = runTest {
        val cash = repository.create("Cash", "EUR")!!
        val wallet = repository.create("Wallet", "CHF")!!

        assertNull(repository.create(" cash ", "CHF"))
        assertFalse(repository.rename(wallet, "CASH"))
        assertEquals(listOf("Cash", "Wallet"), repository.accounts.first().map { it.name })
        assertTrue(repository.rename(cash, "CASH"))
    }

    @Test
    fun deletesAnAccountOnlyWhileItHasNoExpenses() = runTest {
        val account = db.newAccount()
        val expenseId = db.expenses().insert(expense(account))

        assertFalse(repository.delete(account.id))
        db.expenses().delete(expenseId)
        assertTrue(repository.delete(account.id))
        assertEquals(emptyList<Account>(), repository.accounts.first())
    }
}
