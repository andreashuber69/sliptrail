package app.sliptrail.data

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
    fun countsTheExpensesOfOneAccount() = runTest {
        val empty = db.newAccount("Empty")
        val used = db.newAccount("Used")
        val other = db.newAccount("Other")
        repeat(2) { db.expenses().insert(expense(used)) }
        db.expenses().insert(expense(other))

        assertEquals(0, dao.expenseCount(empty.id))
        assertEquals(2, dao.expenseCount(used.id))
        assertEquals(1, dao.expenseCount(other.id))
    }

    @Test
    fun deletesAnAccountWithItsExpensesAndReturnsTheirPhotos() = runTest {
        val doomed = db.newAccount("Doomed")
        val kept = db.newAccount("Kept")
        val expenses = db.expenses()
        val tag = db.tags().insert(Tag(name = "t"))
        expenses.insertWithPhotos(expense(doomed), pages("photos/a.jpg", "photos/a2.jpg"), listOf(tag))
        expenses.insert(expense(doomed))
        expenses.insertWithPhotos(expense(doomed), pages("photos/b.jpg"))
        val keptId = expenses.insertWithPhotos(expense(kept), pages("photos/c.jpg"), listOf(tag))

        assertEquals(listOf("photos/a.jpg", "photos/a2.jpg", "photos/b.jpg"), dao.deleteWithExpenses(doomed.id).sorted())
        assertEquals(listOf("photos/c.jpg"), expenses.photoPaths())
        assertEquals(listOf(tag), expenses.tagIds(keptId))

        assertNull(dao.get(doomed.id))
        assertEquals(0, dao.expenseCount(doomed.id))
        assertEquals(listOf(kept), dao.observeAll().first())
        assertEquals(listOf(keptId), expenses.expensesOf(kept.id).map { it.id })
    }

    @Test
    fun deletesAnEmptyAccountAndIgnoresAnUnknownOne() = runTest {
        val empty = db.newAccount("Empty")
        val other = db.newAccount("Other")

        assertEquals(emptyList<String>(), dao.deleteWithExpenses(empty.id))
        assertEquals(emptyList<String>(), dao.deleteWithExpenses(other.id + 1))

        assertEquals(listOf(other), dao.observeAll().first())
    }

    @Test
    fun keepsEverythingWhenTheAccountCannotBeDeleted() = runTest {
        val account = db.newAccount()
        db.expenses().insert(expense(account))
        db.expenses().insert(expense(account))
        db.useWriterConnection {
            it.usePrepared("CREATE TRIGGER nope BEFORE DELETE ON Account BEGIN SELECT RAISE(ABORT, 'nope'); END") { statement -> statement.step() }
        }

        assertFailsWith<Exception> { dao.deleteWithExpenses(account.id) }

        assertEquals(2, dao.expenseCount(account.id))
        assertEquals(account, dao.get(account.id))
    }

    @Test
    fun enforcesTheForeignKeyOfExpenses() = runTest {
        val account = db.newAccount()
        assertFailsWith<Exception> { db.expenses().insert(expense(account.copy(id = account.id + 1))) }
        db.expenses().insert(expense(account))
        assertFailsWith<Exception> { db.useWriterConnection { it.usePrepared("DELETE FROM Account") { statement -> statement.step() } } }
    }
}
