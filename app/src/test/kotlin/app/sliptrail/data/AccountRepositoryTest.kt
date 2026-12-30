package app.sliptrail.data

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountRepositoryTest {
    private val db = testDatabase()
    private val filesDir = Files.createTempDirectory("files").toFile()
    private val repository = AccountRepository(db.accounts(), filesDir)

    @After
    fun deleteFiles() {
        filesDir.deleteRecursively()
    }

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
    fun deletesTheReportsAndPaybacksOfAnAccountWithIt() = runTest {
        db.addSampleData()
        db.addSampleReimbursements()

        repository.delete(1)

        val rows = db.rows()
        assertEquals(listOf("2"), rows.getValue("SubmittedReport").map { it["id"] })
        assertEquals(emptyList<Any>(), rows.getValue("Payback") + rows.getValue("PaybackExpense"))
        assertEquals(listOf("1", "2"), rows.getValue("Person").map { it["id"] })
    }

    @Test
    fun deletesAnAccountWithItsExpensesAndPhotosOnly() = runTest {
        val doomed = db.newAccount("Doomed")
        val kept = db.newAccount("Kept")
        File(filesDir, "photos").mkdirs()
        val gone = File(filesDir, "photos/a.jpg").apply { writeText("jpeg") }
        val other = File(filesDir, "photos/b.jpg").apply { writeText("jpeg") }
        val third = File(filesDir, "photos/c.jpg").apply { writeText("jpeg") }
        db.expenses().insertWithPhotos(expense(doomed), pages("photos/a.jpg", "photos/c.jpg"))
        db.expenses().insertWithPhotos(expense(doomed), pages("photos/missing.jpg"))
        db.expenses().insert(expense(doomed))
        db.expenses().insertWithPhotos(expense(kept), pages("photos/b.jpg"))

        assertEquals(3, repository.expenseCount(doomed.id))
        repository.delete(doomed.id)

        assertEquals(listOf(kept), repository.accounts.first())
        assertEquals(0, repository.expenseCount(doomed.id))
        assertEquals(1, repository.expenseCount(kept.id))
        assertFalse(gone.exists())
        assertFalse(third.exists())
        assertTrue(other.exists())
    }

    @Test
    fun deletesAnEmptyAccount() = runTest {
        val account = db.newAccount()
        repository.delete(account.id)
        assertEquals(emptyList<Account>(), repository.accounts.first())
    }

    @Test
    fun keepsAFileOutsideTheFilesDirectory() = runTest {
        val outside = File(filesDir.parentFile, "outside-${filesDir.name}.db").apply { writeText("db") }
        val account = db.newAccount()
        db.expenses().insertWithPhotos(expense(account), pages("../${outside.name}"))

        repository.delete(account.id)

        assertTrue(outside.exists())
        outside.delete()
    }
}
