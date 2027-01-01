package app.sliptrail.data

import app.sliptrail.core.Share
import java.io.File
import java.io.IOException
import java.math.BigDecimal
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpenseRepositoryTest {
    private val db = testDatabase()
    private val dao = db.expenses()
    private val filesDir = Files.createTempDirectory("files").toFile()
    private val repository = ExpenseRepository(dao, filesDir)

    @After
    fun deleteFiles() {
        filesDir.deleteRecursively()
    }

    @Test
    fun addsAndEditsAnExpense() = runTest {
        val account = db.newAccount()
        val id = repository.add(expense(account))
        val saved = dao.get(id)!!

        repository.updateWithRate(ExpenseEdit(id, account.id, saved.date, null, 500, "CHF", Share.ALL, "tea", "Shop", null, null), null, emptyList())

        val edited = saved.copy(amountMinor = 500, currency = "CHF", comment = "tea", merchant = "Shop")
        assertEquals(listOf(edited), repository.expensesOf(account.id))
        assertEquals(listOf(PendingRate(id, saved.date, "CHF", "EUR")), dao.pendingRate())
    }

    @Test
    fun rejectsAnUnknownCurrency() = runTest {
        val account = db.newAccount()
        assertFailsWith<IllegalArgumentException> { repository.add(expense(account, currency = "XYZ")) }
        val id = repository.add(expense(account))
        val saved = dao.get(id)!!
        assertFailsWith<IllegalArgumentException> {
            repository.updateWithRate(ExpenseEdit(id, account.id, saved.date, null, 1, "chf", Share.ALL, "", "", null, null), null, emptyList())
        }
        assertEquals(saved, dao.get(id))
    }

    @Test
    fun rejectsATypedRateWithoutAValue() = runTest {
        val account = db.newAccount()
        val typed = expense(account, currency = "CHF").copy(rateManual = true)

        assertFailsWith<IllegalArgumentException> { repository.add(typed) }
        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
        repository.add(typed.copy(rate = BigDecimal("1.1")))
        assertEquals(1, repository.expensesOf(account.id).size)
    }

    @Test
    fun rejectsATypedRateThatIsNotPositiveOnEdit() = runTest {
        val account = db.newAccount()
        val saved = dao.get(repository.add(expense(account, currency = "CHF")))!!
        val edit = ExpenseEdit(saved.id, account.id, saved.date, null, 500, "CHF", Share.ALL, "", "", null, null)

        for (bad in listOf(BigDecimal.ZERO, BigDecimal("-1.1"))) {
            assertFailsWith<IllegalArgumentException> { repository.updateWithRate(edit, bad, emptyList()) }
        }
        assertEquals(saved, dao.get(saved.id))

        repository.updateWithRate(edit, BigDecimal("1.1"), emptyList())
        assertEquals(saved.copy(amountMinor = 500, rate = BigDecimal("1.1"), rateManual = true), dao.get(saved.id))
    }

    @Test
    fun reportsWhetherAFetchedRateWasStored() = runTest {
        val account = db.newAccount()
        val saved = dao.get(repository.add(expense(account, currency = "CHF")))!!
        val rate = BigDecimal("1.0710")

        assertFalse(repository.setFetchedRate(saved.id, saved.date.plusDays(1), "CHF", "EUR", rate))
        assertTrue(repository.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(rate, dao.get(saved.id)!!.rate)

        dao.clearRate(saved.id)
        dao.setManualRate(saved.id, BigDecimal("1.2"))
        assertFalse(repository.setFetchedRate(saved.id, saved.date, "CHF", "EUR", rate))
        assertEquals(BigDecimal("1.2"), dao.get(saved.id)!!.rate)
    }

    @Test
    fun deletesAnExpense() = runTest {
        val account = db.newAccount()
        val id = repository.add(expense(account))
        repository.delete(id)
        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
    }

    @Test
    fun deletesThePhotoWithItsExpense() = runTest {
        val account = db.newAccount()
        File(filesDir, "photos").mkdirs()
        val photo = File(filesDir, "photos/a.jpg").apply { writeText("jpeg") }
        val other = File(filesDir, "photos/b.jpg").apply { writeText("jpeg") }
        val id = db.expenses().insertWithPhotos(expense(account), pages("photos/a.jpg", "photos/c.jpg"))
        val keep = db.expenses().insertWithPhotos(expense(account), pages("photos/b.jpg"))
        val third = File(filesDir, "photos/c.jpg").apply { writeText("jpeg") }

        repository.delete(id)

        assertFalse(photo.exists())
        assertFalse(third.exists())
        assertTrue(other.exists())
        assertEquals(listOf(keep), repository.expensesOf(account.id).map { it.id })
    }

    @Test
    fun addsAnExpenseWithACopyOfThePhotoUnderAUuidName() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        val second = File(filesDir, "scan2.jpg").apply { writeText("jpeg 2") }

        val id = repository.addWithPhotos(expense(account), listOf(NewPage(scan, "lines 1"), NewPage(second, null)))

        val photos = dao.photos(id)
        assertEquals(listOf("lines 1", null), photos.map { it.ocrText })
        for (photo in photos) assertTrue(Regex("photos/[0-9a-f-]{36}\\.jpg").matches(photo.path))
        assertEquals(listOf("jpeg", "jpeg 2"), photos.map { File(filesDir, it.path).readText() })
        assertTrue(scan.exists())
        repository.delete(id)
        for (photo in photos) assertFalse(File(filesDir, photo.path).exists())
        assertTrue(scan.exists())
        assertTrue(second.exists())
    }

    @Test
    fun removesTheCopyWhenTheExpenseIsRejected() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        assertFailsWith<IllegalArgumentException> { repository.addWithPhotos(expense(account, currency = "XYZ"), listOf(NewPage(scan, null), NewPage(scan, null))) }

        assertEquals(emptyList<String>(), File(filesDir, "photos").list()!!.toList())
        assertTrue(scan.exists())
        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
    }

    @Test
    fun removesTheCopiesWhenTheInsertFails() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val tag = db.tags().insert(Tag(name = "t"))

        assertFailsWith<Exception> { repository.addWithPhotos(expense(account).copy(accountId = 999), listOf(NewPage(scan, null)), listOf(tag)) }

        assertEquals(emptyList<String>(), File(filesDir, "photos").list()!!.toList())
        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
        assertEquals(emptyList<String>(), db.expenses().photoPaths())
    }

    @Test
    fun takesAtMostTenPages() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        assertFailsWith<IllegalArgumentException> { repository.addWithPhotos(expense(account), List(MAX_PAGES + 1) { NewPage(scan, null) }) }

        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
        val id = repository.addWithPhotos(expense(account), List(MAX_PAGES) { NewPage(scan, null) })
        assertEquals(MAX_PAGES, dao.photos(id).size)
    }

    @Test
    fun deletesThePhotosWhenTheCallerLeavesMidway() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhotos(expense(account), listOf(NewPage(scan, null)))
        val photo = File(filesDir, dao.photos(id).single().path)

        val caller = launch(start = CoroutineStart.UNDISPATCHED) { repository.delete(id) }
        caller.cancel()
        caller.join()

        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
        assertFalse(photo.exists())
    }

    @Test
    fun keepsTheExpenseAndItsPhotoWhenTheCallerLeavesMidway() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }

        val caller = launch(start = CoroutineStart.UNDISPATCHED) { repository.addWithPhotos(expense(account), listOf(NewPage(scan, null))) }
        caller.cancel()
        caller.join()

        val saved = repository.expensesOf(account.id).single()
        assertEquals("jpeg", File(filesDir, dao.photos(saved.id).single().path).readText())
    }

    @Test
    fun movesAnExpenseAndLeavesItsPhotoAlone() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhotos(expense(first), listOf(NewPage(scan, null)))
        val path = dao.photos(id).single().path

        repository.move(id, second.id)

        assertEquals(emptyList<Expense>(), repository.expensesOf(first.id))
        assertEquals(path, repository.observeByAccount(second.id).first().single().photos.single().path)
        assertEquals("jpeg", File(filesDir, path).readText())
    }

    @Test
    fun copiesAnExpenseWithAPhotoOfItsOwn() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val other = File(filesDir, "scan2.jpg").apply { writeText("jpeg 2") }
        val tag = db.tags().insert(Tag(name = "Trip"))
        val pages = listOf(NewPage(scan, "lines 1"), NewPage(other, "lines 2"))
        val id = repository.addWithPhotos(expense(first).copy(comment = "tea", merchant = "Shop", categoryId = 2, scan = sampleScan), pages, listOf(tag))
        val original = repository.observeByAccount(first.id).first().single()

        val copyId = repository.copy(id, second.id)!!

        val copy = repository.observeByAccount(second.id).first().single()
        assertEquals(original.expense.copy(id = copyId, accountId = second.id), copy.expense)
        assertEquals(original.tags, copy.tags)
        assertEquals(original.category, copy.category)
        assertEquals(listOf("lines 1", "lines 2"), copy.photos.map { it.ocrText })
        for ((mine, theirs) in copy.photos.zip(original.photos)) {
            assertTrue(Regex("photos/[0-9a-f-]{36}\\.jpg").matches(mine.path))
            assertTrue(mine.path != theirs.path)
            assertEquals(File(filesDir, theirs.path).readText(), File(filesDir, mine.path).readText())
        }
        assertEquals(original, repository.observeByAccount(first.id).first().single())
    }

    @Test
    fun aCopyStartsWithoutAReportAndAMoveLeavesIt() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val id = dao.insertWithPhotos(expense(first), pages("photos/a.jpg"))
        db.execute(
            "INSERT INTO SubmittedReport VALUES (1, ${first.id}, '2026-12-03', 1250, 'REJECTED', 0)",
            "UPDATE Expense SET reportId = 1, notReimbursed = 1, hidden = 1",
            "UPDATE ExpensePhoto SET removed = 1",
        )

        // The photo has no file any more, which does not stop the copy.
        val copy = dao.get(repository.copy(id, second.id)!!)!!
        assertEquals(listOf(null, false, false), listOf(copy.reportId, copy.notReimbursed, copy.hidden))
        assertEquals(listOf(true), dao.photos(copy.id).map { it.removed })

        // An edit in the same account keeps the report.
        repository.updateWithRate(dao.get(id)!!.edit().copy(comment = "tea"), null, emptyList())
        assertEquals(1L, dao.get(id)!!.reportId)
        repository.move(id, second.id)
        assertNull(dao.get(id)!!.reportId)
    }

    @Test
    fun aMerchantReadAgainIsSpelledAsItsLatestExpenseSpellsIt() = runTest {
        val account = db.newAccount()
        assertNull(repository.storedSpellingOf("Café Beispiel"))
        repository.add(expense(account, LocalDate.of(2026, 12, 1)).copy(merchant = "CAFE BEISPIEL"))
        repository.add(expense(account, LocalDate.of(2026, 12, 2)).copy(merchant = "Café Beispiel"))
        repository.add(expense(account, LocalDate.of(2026, 12, 3)).copy(merchant = "Bookshop Beispiel"))

        assertEquals("Café Beispiel", repository.storedSpellingOf("cAfe Beispiel"))
        assertEquals("Café Beispiel", repository.storedSpellingOf(" CAFE BEISPIEL "))
        assertEquals("Bookshop Beispiel", repository.storedSpellingOf("B00KSHOP BEISPIEL"))
        assertNull(repository.storedSpellingOf("Café"))
        assertNull(repository.storedSpellingOf(" "))
    }

    @Test
    fun aSecondReceiptOfTheSameMerchantGetsTheEarlierCategory() = runTest {
        val account = db.newAccount()
        val categories = CategoryRepository(db.categories())
        val travel = categories.create("Travel")!!
        repository.add(expense(account, LocalDate.of(2026, 12, 1)).copy(merchant = "Bahnhof Kiosk", categoryId = categories.create("Snacks")))
        assertNull(repository.latestCategoryOf("Other kiosk"))

        repository.add(expense(account, LocalDate.of(2026, 12, 2)).copy(merchant = "BAHNHOF KIOSK ", categoryId = travel))

        assertEquals(travel, repository.latestCategoryOf("bahnhof kiosk"))
        // Renaming the category changes nothing about which one it is; deleting it leaves the merchant without a default.
        categories.rename(travel, "Trains")
        assertEquals(travel, repository.latestCategoryOf("Bahnhof Kiosk"))
        categories.delete(travel)
        assertNull(repository.latestCategoryOf("Bahnhof Kiosk"))
    }

    @Test
    fun savingWithADeletedCategorySavesWithoutOne() = runTest {
        val account = db.newAccount()
        val categories = CategoryRepository(db.categories())
        val gone = categories.create("Gone")!!
        val id = repository.add(expense(account))
        categories.delete(gone)

        val added = repository.add(expense(account).copy(categoryId = gone))
        repository.updateWithRate(dao.get(id)!!.let { ExpenseEdit(id, it.accountId, it.date, null, 500, "EUR", Share.ALL, "", "Shop", gone, null) }, null, emptyList())

        assertNull(dao.get(added)!!.categoryId)
        assertEquals("Shop", dao.get(id)!!.merchant)
        assertNull(dao.get(id)!!.categoryId)
    }

    @Test
    fun deletingAnExpenseLeavesThePhotoOfItsCopy() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhotos(expense(first), listOf(NewPage(scan, null)))
        val copyId = repository.copy(id, second.id)!!
        val original = File(filesDir, dao.photos(id).single().path)
        val copy = File(filesDir, dao.photos(copyId).single().path)

        repository.delete(id)
        assertFalse(original.exists())
        assertTrue(copy.exists())

        val again = repository.copy(copyId, first.id)!!
        repository.delete(copyId)
        assertFalse(copy.exists())
        assertTrue(File(filesDir, dao.photos(again).single().path).exists())
    }

    @Test
    fun copiesAnExpenseWithoutAPhotoWithoutOne() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val id = repository.add(expense(first))

        val copyId = repository.copy(id, second.id)!!

        assertEquals(emptyList<ExpensePhoto>(), dao.photos(copyId))
        assertEquals(false, File(filesDir, "photos").exists())
    }

    @Test
    fun copyOfAMissingExpenseAddsNothing() = runTest {
        val account = db.newAccount()

        assertEquals(null, repository.copy(1, account.id))

        assertEquals(emptyList<Expense>(), repository.expensesOf(account.id))
    }

    @Test
    fun copyRemovesItsPhotoWhenTheExpenseCannotBeAdded() = runTest {
        val account = db.newAccount()
        val scan = File(filesDir, "scan.jpg").apply { writeText("jpeg") }
        val id = repository.addWithPhotos(expense(account), listOf(NewPage(scan, null), NewPage(scan, null)))

        assertFailsWith<Exception> { repository.copy(id, account.id + 1) }

        assertEquals(2, File(filesDir, "photos").list()!!.size)
        assertEquals(listOf(id), repository.expensesOf(account.id).map { it.id })
    }

    @Test
    fun copyFailsWithAnIoErrorWhenThePhotoIsMissing() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        File(filesDir, "photos").mkdirs()
        File(filesDir, "photos/here.jpg").writeText("jpeg")
        val id = db.expenses().insertWithPhotos(expense(first), pages("photos/here.jpg", "photos/gone.jpg"))

        assertFailsWith<IOException> { repository.copy(id, second.id) }

        assertEquals(emptyList<Expense>(), repository.expensesOf(second.id))
        // The copy of the first page is gone again.
        assertEquals(listOf("here.jpg"), File(filesDir, "photos").list()!!.toList())
    }

    @Test
    fun copyRefusesAPhotoOutsideTheFilesDirectory() = runTest {
        val first = db.newAccount("First")
        val second = db.newAccount("Second")
        val outside = File(filesDir.parentFile, "outside-${filesDir.name}.db").apply { writeText("db") }
        val id = db.expenses().insertWithPhotos(expense(first), pages("../${outside.name}"))

        assertFailsWith<IOException> { repository.copy(id, second.id) }

        assertEquals(emptyList<Expense>(), repository.expensesOf(second.id))
        assertFalse(File(filesDir, "photos").exists())
        outside.delete()
    }

    @Test
    fun keepsAFileOutsideTheFilesDirectory() = runTest {
        val outside = File(filesDir.parentFile, "outside-${filesDir.name}.db").apply { writeText("db") }
        val id = db.expenses().insertWithPhotos(expense(db.newAccount()), pages("../${outside.name}"))

        repository.delete(id)

        assertTrue(outside.exists())
        outside.delete()
    }

    private suspend fun Expense.edit() = ExpenseEdit(id, accountId, date, time, amountMinor, currency, share, comment, merchant, categoryId, paidById)

    @Test
    fun aNewExpenseOfTheSameReceiptIsFound() = runTest {
        val account = db.newAccount()
        val earlier = expense(account).copy(time = LocalTime.of(9, 5), merchant = "Shop")
        val id = repository.add(earlier)

        assertEquals(id, repository.duplicateOf(account.id, earlier.date, earlier.time, earlier.amountMinor, earlier.currency, "SHOP")?.id)
        assertNull(repository.duplicateOf(account.id, earlier.date, null, earlier.amountMinor, earlier.currency, "Shop"))
        assertNull(repository.duplicateOf(db.newAccount("Other").id, earlier.date, earlier.time, earlier.amountMinor, earlier.currency, "Shop"))
    }

    @Test
    fun anEditThatMakesADuplicateIsFoundWhicheverFieldItChanges() = runTest {
        val account = db.newAccount()
        val earlier = expense(account).copy(time = LocalTime.of(9, 5), merchant = "Shop")
        val earlierId = repository.add(earlier)
        // Each of these differs from the earlier expense in one field, so none is a duplicate of it yet.
        val nearby = listOf(
            earlier.copy(date = earlier.date.plusDays(1)),
            earlier.copy(time = null),
            earlier.copy(amountMinor = 99),
            earlier.copy(currency = "CHF"),
            earlier.copy(merchant = "Kiosk"),
        ).map { dao.get(repository.add(it))!! }

        for (expense in nearby) {
            assertNull(repository.duplicateAfter(expense.edit().copy(comment = "x", merchant = expense.merchant.uppercase())))
            val edit = expense.edit().copy(date = earlier.date, time = earlier.time, amountMinor = earlier.amountMinor, currency = earlier.currency, merchant = "SHOP")
            assertEquals(earlierId, repository.duplicateAfter(edit)?.id)
        }
    }

    @Test
    fun anEditThatChangesNoneOfTheFieldsOfTheMatchIsNotChecked() = runTest {
        val account = db.newAccount()
        repository.add(expense(account))
        val second = dao.get(repository.add(expense(account)))!!

        // The two are duplicates of each other already, but a comment, category or share is no reason to ask again.
        assertNull(repository.duplicateAfter(second.edit().copy(comment = "tea", categoryId = 1, share = Share.of(1, 2)!!)))
        // Nor is spaces in the place of an empty merchant.
        assertNull(repository.duplicateAfter(second.edit().copy(merchant = "  ")))
    }

    @Test
    fun anEditIsNotItsOwnDuplicateAndAGoneExpenseIsNotChecked() = runTest {
        val account = db.newAccount()
        val saved = dao.get(repository.add(expense(account)))!!

        assertNull(repository.duplicateAfter(saved.edit().copy(amountMinor = 7)))
        assertNull(repository.duplicateAfter(saved.edit().copy(id = saved.id + 1, amountMinor = 7)))
    }
}
