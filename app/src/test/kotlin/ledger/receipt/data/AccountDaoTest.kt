package ledger.receipt.data

import androidx.room3.useWriterConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccountDaoTest {
    private val db = testDatabase()
    private val dao = db.accounts()

    @Test
    fun listsAccountsByNameIgnoringCase() = runTest {
        db.newAccount("visa")
        db.newAccount("Cash")
        db.newAccount("amex")
        assertEquals(listOf("amex", "Cash", "visa"), dao.observeAll().first().map { it.name })
    }

    @Test
    fun ignoresDuplicateNamesIgnoringCase() = runTest {
        val cash = db.newAccount("Cash")
        assertEquals(-1, dao.insert(Account(name = "CASH", currency = "CHF")))
        assertEquals(listOf(cash), dao.observeAll().first())
    }

    @Test
    fun renameIgnoresATakenName() = runTest {
        val cash = db.newAccount("Cash")
        val wallet = db.newAccount("Wallet")
        assertEquals(0, dao.rename(wallet.id, "cash"))
        assertEquals(wallet, dao.get(wallet.id))
        assertEquals(1, dao.rename(cash.id, "CASH"))
        assertEquals("CASH", dao.get(cash.id)!!.name)
    }

    @Test
    fun renamesAndKeepsTheCurrency() = runTest {
        val account = db.newAccount("Cash", "CHF")
        dao.rename(account.id, "Wallet")
        assertEquals(Account(account.id, "Wallet", "CHF"), dao.get(account.id))
    }

    @Test
    fun deletesAnEmptyAccountOnly() = runTest {
        val empty = db.newAccount("Empty")
        val used = db.newAccount("Used")
        db.expenses().insert(expense(used))

        assertEquals(1, dao.deleteIfEmpty(empty.id))
        assertNull(dao.get(empty.id))
        assertEquals(0, dao.deleteIfEmpty(used.id))
        assertEquals(used, dao.get(used.id))
    }

    @Test
    fun enforcesTheForeignKeyOfExpenses() = runTest {
        val account = db.newAccount()
        assertFailsWith<Exception> { db.expenses().insert(expense(account.copy(id = account.id + 1))) }
        db.expenses().insert(expense(account))
        assertFailsWith<Exception> { db.useWriterConnection { it.usePrepared("DELETE FROM Account") { statement -> statement.step() } } }
    }
}
