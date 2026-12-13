package app.sliptrail.data

import app.sliptrail.core.Share
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.nio.file.Files
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseRepositoryTest {
    private val db = testDatabase()
    private val filesDir = Files.createTempDirectory("files").toFile()
    private val repository = ExpenseRepository(db.expenses(), filesDir)

    @After
    fun deleteFiles() {
        filesDir.deleteRecursively()
    }

    @Test
    fun addsAndEditsAnExpense() = runTest {
        val account = db.newAccount()
        val id = repository.add(expense(account))
        val saved = repository.get(id)!!

        repository.update(ExpenseEdit(id, account.id, saved.date, null, 500, "CHF", Share.ALL, "tea"))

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
            repository.update(ExpenseEdit(id, account.id, saved.date, null, 1, "chf", Share.ALL, ""))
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
    fun rejectsATypedRateThatIsNotPositiveOnEdit() = runTest {
        val account = db.newAccount()
        val saved = repository.get(repository.add(expense(account, currency = "CHF")))!!
        val edit = ExpenseEdit(saved.id, account.id, saved.date, null, 500, "CHF", Share.ALL, "")

        for (bad in listOf(BigDecimal.ZERO, BigDecimal("-1.1"))) {
            assertFailsWith<IllegalArgumentException> { repository.updateWithRate(edit, bad) }
        }
        assertEquals(saved, repository.get(saved.id))

        repository.updateWithRate(edit, BigDecimal("1.1"))
        assertEquals(saved.copy(amountMinor = 500, rate = BigDecimal("1.1"), rateManual = true), repository.get(saved.id))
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

    @Test
    fun deletesThePhotoWithItsExpense() = runTest {
        val account = db.newAccount()
        File(filesDir, "photos").mkdirs()
        val photo = File(filesDir, "photos/a.jpg").apply { writeText("jpeg") }
        val other = File(filesDir, "photos/b.jpg").apply { writeText("jpeg") }
        val id = repository.add(expense(account).copy(photoPath = "photos/a.jpg"))
        val keep = repository.add(expense(account).copy(photoPath = "photos/b.jpg"))

        repository.delete(id)

        assertFalse(photo.exists())
        assertTrue(other.exists())
        assertEquals(listOf(keep), repository.observeByAccount(account.id).first().map { it.id })
    }

    @Test
    fun addsAnExpenseWithACopyOfThePhotoUnderAUuidName() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        val id = repository.addWithPhoto(expense(account), scan)

        val path = repository.get(id)!!.photoPath!!
        assertTrue(Regex("photos/[0-9a-f-]{36}\\.jpg").matches(path))
        assertEquals("jpeg", File(filesDir, path).readText())
        assertTrue(scan.exists())
        repository.delete(id)
        assertFalse(File(filesDir, path).exists())
        assertTrue(scan.exists())
    }

    @Test
    fun removesTheCopyWhenTheExpenseIsRejected() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        assertFailsWith<IllegalArgumentException> { repository.addWithPhoto(expense(account, currency = "XYZ"), scan) }

        assertEquals(emptyList<String>(), File(filesDir, "photos").list()!!.toList())
        assertTrue(scan.exists())
        assertEquals(emptyList<Expense>(), repository.observeByAccount(account.id).first())
    }

    @Test
    fun keepsTheExpenseAndItsPhotoWhenTheCallerLeavesMidway() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        val caller = launch(start = CoroutineStart.UNDISPATCHED) { repository.addWithPhoto(expense(account), scan) }
        caller.cancel()
        caller.join()

        val saved = repository.observeByAccount(account.id).first().single()
        assertEquals("jpeg", File(filesDir, saved.photoPath!!).readText())
    }

    @Test
    fun movesAnExpenseAndLeavesItsPhotoAlone() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhoto(expense(first), scan)
        val path = repository.get(id)!!.photoPath!!

        repository.move(id, second.id)

        assertEquals(emptyList<Expense>(), repository.observeByAccount(first.id).first())
        assertEquals(path, repository.observeByAccount(second.id).first().single().photoPath)
        assertEquals("jpeg", File(filesDir, path).readText())
    }

    @Test
    fun copiesAnExpenseWithAPhotoOfItsOwn() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhoto(expense(first).copy(comment = "tea", scan = sampleScan), scan)
        val original = repository.get(id)!!

        val copyId = repository.copy(id, second.id)!!

        val copy = repository.get(copyId)!!
        assertEquals(original.copy(id = copyId, accountId = second.id, photoPath = copy.photoPath), copy)
        assertTrue(Regex("photos/[0-9a-f-]{36}\\.jpg").matches(copy.photoPath!!))
        assertTrue(copy.photoPath != original.photoPath)
        assertEquals("jpeg", File(filesDir, copy.photoPath!!).readText())
        assertEquals(original, repository.get(id))
    }

    @Test
    fun deletingAnExpenseLeavesThePhotoOfItsCopy() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhoto(expense(first), scan)
        val copyId = repository.copy(id, second.id)!!
        val original = File(filesDir, repository.get(id)!!.photoPath!!)
        val copy = File(filesDir, repository.get(copyId)!!.photoPath!!)

        repository.delete(id)
        assertFalse(original.exists())
        assertTrue(copy.exists())

        val again = repository.copy(copyId, first.id)!!
        repository.delete(copyId)
        assertFalse(copy.exists())
        assertTrue(File(filesDir, repository.get(again)!!.photoPath!!).exists())
    }

    @Test
    fun copiesAnExpenseWithoutAPhotoWithoutOne() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val id = repository.add(expense(first))

        val copyId = repository.copy(id, second.id)!!

        assertEquals(null, repository.get(copyId)!!.photoPath)
        assertEquals(false, File(filesDir, "photos").exists())
    }

    @Test
    fun copyOfAMissingExpenseAddsNothing() = runTest {
        val account = db.newAccount()

        assertEquals(null, repository.copy(1, account.id))

        assertEquals(emptyList<Expense>(), repository.observeByAccount(account.id).first())
    }

    @Test
    fun copyRemovesItsPhotoWhenTheExpenseCannotBeAdded() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhoto(expense(account), scan)

        assertFailsWith<Exception> { repository.copy(id, account.id + 1) }

        assertEquals(1, File(filesDir, "photos").list()!!.size)
        assertEquals(listOf(id), repository.observeByAccount(account.id).first().map { it.id })
    }

    @Test
    fun copyFailsWithAnIoErrorWhenThePhotoIsMissing() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val id = repository.add(expense(first).copy(photoPath = "photos/gone.jpg"))

        assertFailsWith<IOException> { repository.copy(id, second.id) }

        assertEquals(emptyList<Expense>(), repository.observeByAccount(second.id).first())
    }

    @Test
    fun copyRefusesAPhotoOutsideTheFilesDirectory() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val outside = File(filesDir.parentFile, "outside-${filesDir.name}.db").apply { writeText("db") }
        val id = repository.add(expense(first).copy(photoPath = "../${outside.name}"))

        assertFailsWith<IOException> { repository.copy(id, second.id) }

        assertEquals(emptyList<Expense>(), repository.observeByAccount(second.id).first())
        assertFalse(File(filesDir, "photos").exists())
        outside.delete()
    }

    @Test
    fun keepsAFileOutsideTheFilesDirectory() = runTest {
        val outside = File(filesDir.parentFile, "outside-${filesDir.name}.db").apply { writeText("db") }
        val id = repository.add(expense(db.newAccount()).copy(photoPath = "../${outside.name}"))

        repository.delete(id)

        assertTrue(outside.exists())
        outside.delete()
    }
}
