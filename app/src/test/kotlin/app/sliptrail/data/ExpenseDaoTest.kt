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

    private fun Expense.edit() = ExpenseEdit(id, accountId, date, time, amountMinor, currency, share, comment, merchant, categoryId, paidById)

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
            merchant = "Café Ö",
            categoryId = db.categories().insert(Category(name = "Gifts")),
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

        assertEquals(listOf(sameAgain, evening, morning, noTime, oldest), dao.expensesOf(cash.id))
    }

    @Test
    fun observesWhetherAnyAccountHoldsAnExpense() = runTest {
        val account = db.newAccount()
        assertFalse(dao.observeAny().first())
        val saved = save(expense(account))
        assertTrue(dao.observeAny().first())
        dao.delete(saved.id)
        assertFalse(dao.observeAny().first())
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
        val saved = save(expense(db.newAccount(), currency = "CHF").copy(merchant = "Shop"))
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
        val full = fullExpense(first)
        val typed = save(expense(first, currency = "CHF").copy(rate = rate, rateManual = true))
        val details = dao.observeByAccount(first.id).first().single { it.expense.id == full.id }

        dao.move(full.id, second.id)
        dao.move(typed.id, second.id)

        assertEquals(full.copy(accountId = second.id), dao.get(full.id))
        assertEquals(typed.copy(accountId = second.id), dao.get(typed.id))
        assertEquals(emptyList<Expense>(), dao.expensesOf(first.id))
        // The pages and tags go along.
        assertEquals(details.copy(expense = full.copy(accountId = second.id)), dao.observeByAccount(second.id).first().single { it.expense.id == full.id })
    }

    /** An expense in [account] with every field set, two tags and three pages. */
    private suspend fun fullExpense(account: Account): Expense {
        val category = db.categories().insert(Category(name = "Gifts"))
        val tags = listOf(db.tags().insert(Tag(name = "b")), db.tags().insert(Tag(name = "A")))
        val full = expense(account, currency = "CHF").copy(
            time = LocalTime.of(9, 5), share = third(2), rate = rate, comment = "Lunch", merchant = "Shop", categoryId = category, scan = sampleScan,
        )
        return full.copy(id = dao.insertWithPhotos(full, pages("photos/1.jpg", "photos/2.jpg", "photos/3.jpg"), tags))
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

        assertEquals(listOf(saved), dao.expensesOf(first.id))
        assertEquals(emptyList<Expense>(), dao.expensesOf(second.id))
    }

    @Test
    fun copiesAnExpenseWithEveryFieldAndItsTagsAndPagesButTheIdAndTheFiles() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val full = fullExpense(first)
        val original = dao.observeByAccount(first.id).first().single()

        val id = dao.copy(full.id, second.id, listOf("photos/a.jpg", "photos/b.jpg", "photos/c.jpg"))!!

        val copy = dao.observeByAccount(second.id).first().single()
        val photos = pages("photos/a.jpg", "photos/b.jpg", "photos/c.jpg").mapIndexed { position, photo -> photo.copy(expenseId = id, position = position) }
        assertEquals(original.copy(expense = full.copy(id = id, accountId = second.id), photos = photos), copy)
        assertEquals(listOf("A", "b"), copy.tags.map { it.name })
        assertEquals(listOf(original), dao.observeByAccount(first.id).first())
    }

    @Test
    fun copyNeedsAFileForEveryPage() = runTest {
        val first = db.newAccount("First", "EUR")
        val full = fullExpense(first)

        assertFailsWith<IllegalArgumentException> { dao.copy(full.id, first.id, listOf("photos/a.jpg")) }

        assertEquals(listOf(full), dao.expensesOf(first.id))
    }

    @Test
    fun copyKeepsAFetchedOrTypedRateInAnAccountOfTheSameCurrency() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val fetched = save(expense(first, currency = "CHF").copy(rate = rate))
        val typed = save(expense(first, currency = "CHF").copy(rate = rate, rateManual = true))

        val fetchedCopy = dao.copy(fetched.id, second.id, emptyList())!!
        val typedCopy = dao.copy(typed.id, first.id, emptyList())!!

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

        val fetchedCopy = dao.copy(fetched.id, pound.id, emptyList())!!
        val typedCopy = dao.copy(typed.id, pound.id, emptyList())!!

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

        val id = dao.copy(saved.id, franc.id, emptyList())!!

        assertEquals(saved.copy(id = id, accountId = franc.id, rate = null), dao.get(id))
        assertEquals(emptyList<PendingRate>(), dao.pendingRate())
    }

    @Test
    fun copyOfAMissingExpenseAddsNothing() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))

        assertNull(dao.copy(saved.id + 1, account.id, emptyList()))

        assertEquals(listOf(saved), dao.expensesOf(account.id))
    }

    @Test
    fun editOfAMissingExpenseChangesNothing() = runTest {
        val saved = save(expense(db.newAccount()))
        dao.update(saved.edit().copy(id = saved.id + 1, comment = "ghost"))
        assertEquals(listOf(saved), dao.expensesOf(saved.accountId))
    }

    @Test
    fun deletesAnExpense() = runTest {
        val account = db.newAccount()
        val keep = save(expense(account))
        dao.delete(save(expense(account)).id)
        assertEquals(listOf(keep), dao.expensesOf(account.id))
    }

    @Test
    fun deletingAnExpenseTakesItsPagesAndTagsButLeavesTheTagsAndTheCategory() = runTest {
        val account = db.newAccount()
        val doomed = fullExpense(account)
        val kept = dao.insertWithPhotos(expense(account), pages("photos/k.jpg"), dao.tagIds(doomed.id))

        dao.delete(doomed.id)

        assertEquals(listOf("photos/k.jpg"), dao.photoPaths())
        assertEquals(emptyList<ExpensePhoto>(), dao.photos(doomed.id))
        assertEquals(emptyList<Long>(), dao.tagIds(doomed.id))
        assertEquals(2, dao.tagIds(kept).size)
        assertEquals(listOf("A", "b"), db.tags().observeAll().first().map { it.name })
        assertTrue(db.categories().observeAll().first().any { it.id == doomed.categoryId })
    }

    @Test
    fun listsTheDetailsInOrder() = runTest {
        val account = db.newAccount()
        val full = fullExpense(account)
        val plain = save(expense(account, date = full.date.minusDays(1)))

        val (first, second) = dao.observeByAccount(account.id).first()

        assertEquals(full, first.expense)
        assertEquals("Gifts", first.category?.name)
        assertEquals(listOf("A", "b"), first.tags.map { it.name })
        assertEquals(listOf("photos/1.jpg", "photos/2.jpg", "photos/3.jpg"), first.photos.map { it.path })
        assertEquals(listOf(0, 1, 2), first.photos.map { it.position })
        assertEquals("Page 2", first.photos[1].ocrText!!.lines().last())
        assertEquals(ExpenseDetails(plain, null, emptyList(), emptyList(), emptyList(), null), second)
        assertEquals(first.photos, dao.photos(full.id))
    }

    @Test
    fun setsTheTagsOfAnExpense() = runTest {
        val saved = save(expense(db.newAccount()))
        val (a, b, c) = listOf("a", "b", "c").map { db.tags().insert(Tag(name = it)) }

        dao.setTags(saved.id, listOf(a, b, a))
        assertEquals(setOf(a, b), dao.tagIds(saved.id).toSet())
        dao.setTags(saved.id, listOf(c))
        assertEquals(listOf(c), dao.tagIds(saved.id))
        dao.setTags(saved.id, emptyList())
        assertEquals(emptyList<Long>(), dao.tagIds(saved.id))
    }

    @Test
    fun aTagDeletedWhileAFormWasOpenIsLeftOut() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))
        val (a, b, gone) = listOf("a", "b", "gone").map { db.tags().insert(Tag(name = it)) }
        db.tags().delete(gone)

        dao.setTags(saved.id, listOf(a, gone))
        assertEquals(listOf(a), dao.tagIds(saved.id))
        val added = dao.insertWithPhotos(expense(account), pages("photos/a.jpg"), listOf(b, gone, b))
        assertEquals(listOf(b), dao.tagIds(added))
        assertEquals(listOf("photos/a.jpg"), dao.photoPaths())
        dao.updateWithRate(saved.edit().copy(comment = "edited"), null, listOf(gone, b))
        assertEquals(listOf(b), dao.tagIds(saved.id))
        assertEquals("edited", dao.get(saved.id)!!.comment)
    }

    @Test
    fun anEditAndItsTagsLandTogether() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))
        val (a, b) = listOf("a", "b").map { db.tags().insert(Tag(name = it)) }
        dao.setTags(saved.id, listOf(a))

        dao.updateWithRate(saved.edit().copy(comment = "edited"), rate, listOf(b))

        assertEquals(listOf(b), dao.tagIds(saved.id))
        assertEquals(saved.copy(comment = "edited", rate = rate, rateManual = true), dao.get(saved.id))
    }

    @Test
    fun aFailedEditLeavesTheTagsAsTheyWere() = runTest {
        val saved = save(expense(db.newAccount()))
        val (a, b) = listOf("a", "b").map { db.tags().insert(Tag(name = it)) }
        dao.setTags(saved.id, listOf(a))

        // The account does not exist, so that the edit fails after the tags were set.
        assertFailsWith<Exception> { dao.updateWithRate(saved.edit().copy(accountId = 999, comment = "edited"), null, listOf(b)) }

        assertEquals(listOf(a), dao.tagIds(saved.id))
        assertEquals(saved, dao.get(saved.id))
        // Positive control: the same edit in a real account works.
        dao.updateWithRate(saved.edit().copy(comment = "edited"), null, listOf(b))
        assertEquals(listOf(b), dao.tagIds(saved.id))
    }

    @Test
    fun editingAMissingExpenseSetsNoTags() = runTest {
        val saved = save(expense(db.newAccount()))
        val tag = db.tags().insert(Tag(name = "a"))
        dao.delete(saved.id)

        dao.updateWithRate(saved.edit(), null, listOf(tag))

        assertEquals(emptyList<Long>(), dao.tagIds(saved.id))
        assertEquals(0, dao.count())
    }

    @Test
    fun anEditKeepsThePagesAndTagsAndChangesMerchantAndCategory() = runTest {
        val account = db.newAccount()
        val full = fullExpense(account)
        val before = dao.observeByAccount(account.id).first().single()
        val meals = db.categories().observeAll().first().first { it.name == "Meals" }

        dao.update(full.edit().copy(merchant = "Other shop", categoryId = meals.id))
        dao.update(full.edit().copy(merchant = "Other shop", categoryId = meals.id, comment = "x"))

        val after = dao.observeByAccount(account.id).first().single()
        assertEquals(full.copy(merchant = "Other shop", categoryId = meals.id, comment = "x"), after.expense)
        assertEquals(meals, after.category)
        assertEquals(before.tags, after.tags)
        assertEquals(before.photos, after.photos)
        dao.update(full.edit().copy(categoryId = null))
        assertNull(dao.get(full.id)!!.categoryId)
    }

    @Test
    fun findsTheLatestExpenseOfAMerchant() = runTest {
        val account = db.newAccount()
        val (meals, lodging) = db.categories().observeAll().first().let { all -> listOf("Meals", "Lodging").map { name -> all.first { it.name == name }.id } }
        val day = LocalDate.of(2026, 12, 1)
        save(expense(account, day).copy(merchant = "Hotel Alpenblick", categoryId = lodging))
        save(expense(account, day.minusDays(3)).copy(merchant = "Hotel Alpenblick", categoryId = meals))
        save(expense(account, day.plusDays(1)).copy(merchant = "Café", categoryId = meals))
        save(expense(account, day.plusDays(2)).copy(merchant = "Café"))
        save(expense(account, day.plusDays(2)).copy(categoryId = lodging))

        save(expense(account, day).copy(merchant = "BÄCKEREI MÜLLER ", categoryId = meals))
        assertEquals(MerchantCategory("Hotel Alpenblick", lodging), dao.latestOf("hotel alpenblick"))
        // Letters beyond A to Z, accents, OCR's 0 for O and the spaces around the name count as the same name.
        assertEquals(MerchantCategory("BÄCKEREI MÜLLER ", meals), dao.latestOf(" Bäckerei Müller"))
        assertEquals(meals, dao.latestOf("Backerei Muller")?.categoryId)
        assertEquals(lodging, dao.latestOf("H0TEL ALPENBLICK")?.categoryId)
        // The latest expense of the merchant has no category.
        assertEquals(MerchantCategory("Café", null), dao.latestOf("Cafe"))
        assertNull(dao.latestOf("Bakery"))
        // An empty merchant is no merchant.
        assertNull(dao.latestOf(""))
        assertNull(dao.latestOf("  "))
    }

    @Test
    fun deletingACategoryLeavesItsExpensesWithoutOne() = runTest {
        val account = db.newAccount()
        val full = fullExpense(account)
        val other = save(expense(account).copy(categoryId = full.categoryId))

        db.categories().delete(full.categoryId!!)

        assertEquals(listOf(full.copy(categoryId = null), other.copy(categoryId = null)).toSet(), dao.expensesOf(account.id).toSet())
    }

    @Test
    fun aCategoryDeletedWhileAFormWasOpenCountsAsNone() = runTest {
        val account = db.newAccount()
        val meals = db.categories().observeAll().first().first { it.name == "Meals" }
        val saved = save(expense(account).copy(merchant = "Shop", categoryId = meals.id))
        db.categories().delete(meals.id)

        val added = dao.insertWithPhotos(expense(account).copy(merchant = "Kiosk", categoryId = meals.id), emptyList())
        dao.update(saved.edit().copy(comment = "edited", categoryId = meals.id))

        assertNull(dao.get(added)!!.categoryId)
        assertEquals(saved.copy(comment = "edited", categoryId = null), dao.get(saved.id))
        // Positive control: a category that exists is kept.
        val lodging = db.categories().observeAll().first().first { it.name == "Lodging" }.id
        dao.update(saved.edit().copy(categoryId = lodging))
        assertEquals(lodging, dao.get(saved.id)!!.categoryId)
    }

    @Test
    fun moveKeepsMerchantAndCategory() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "EUR")
        val full = fullExpense(first)

        dao.move(full.id, second.id)

        assertEquals(full.copy(accountId = second.id), dao.get(full.id))
        assertEquals("Shop", dao.get(full.id)!!.merchant)
        assertEquals(full.categoryId, dao.get(full.id)!!.categoryId)
    }

    @Test
    fun moveKeepsTheTags() = runTest {
        val first = db.newAccount("First", "EUR")
        val second = db.newAccount("Second", "CHF")
        val full = fullExpense(first)
        val before = dao.tagIds(full.id).toSet()

        dao.move(full.id, second.id)

        assertEquals(before, dao.tagIds(full.id).toSet())
        assertEquals(listOf("A", "b"), dao.observeByAccount(second.id).first().single().tags.map { it.name })
    }

    @Test
    fun deletingATagTakesItFromEveryExpense() = runTest {
        val account = db.newAccount()
        val full = fullExpense(account)
        val other = dao.insertWithPhotos(expense(account), emptyList(), dao.tagIds(full.id))
        val doomed = db.tags().observeAll().first().first { it.name == "A" }

        db.tags().delete(doomed.id)

        assertEquals(listOf("b"), dao.observeByAccount(account.id).first().map { details -> details.tags.single().name }.distinct())
        assertEquals(1, dao.tagIds(other).size)
    }

    @Test
    fun enforcesTheForeignKeysOfPagesTagsAndCategories() = runTest {
        val saved = save(expense(db.newAccount()))
        val tag = db.tags().insert(Tag(name = "t"))
        // Positive control: these work.
        dao.insertWithPhotos(expense(db.newAccount("Other")), pages("photos/x.jpg"), listOf(tag))

        assertFailsWith<Exception> { save(expense(db.newAccount("Third")).copy(categoryId = 999)) }
        assertFailsWith<Exception> { dao.setTags(saved.id + 100, listOf(tag)) }
        assertEquals(1, dao.photoPaths().size)
    }

    private suspend fun ExpenseDao.duplicateOf(of: Expense, exceptId: Long = 0) =
        duplicateOf(of.accountId, of.date, of.time, of.amountMinor, of.currency, of.merchant, exceptId)

    @Test
    fun aReceiptWithTheSameDateTimeTotalCurrencyAndMerchantIsADuplicate() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account).copy(time = LocalTime.of(18, 22), merchant = "Café Ö"))

        assertEquals(saved, dao.duplicateOf(saved.copy(id = 0)))
    }

    @Test
    fun aDifferentDateTimeTotalCurrencyMerchantOrAccountIsNoDuplicate() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account).copy(time = LocalTime.of(18, 22), merchant = "Café Ö"))
        val same = saved.copy(id = 0)
        assertEquals(saved, dao.duplicateOf(same))

        assertNull(dao.duplicateOf(same.copy(date = same.date.plusDays(1))))
        assertNull(dao.duplicateOf(same.copy(time = LocalTime.of(18, 23))))
        assertNull(dao.duplicateOf(same.copy(time = null)))
        assertNull(dao.duplicateOf(same.copy(amountMinor = 1251)))
        assertNull(dao.duplicateOf(same.copy(currency = "CHF")))
        assertNull(dao.duplicateOf(same.copy(merchant = "Café")))
        assertNull(dao.duplicateOf(same.copy(merchant = "")))
        assertNull(dao.duplicateOf(same.copy(accountId = db.newAccount("Other").id)))
    }

    @Test
    fun noTimeEqualsNoTimeAndNoMerchantEqualsNoMerchant() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))

        assertEquals(saved, dao.duplicateOf(expense(account)))
        assertEquals(saved, dao.duplicateOf(expense(account).copy(merchant = "  ")))
        assertNull(dao.duplicateOf(expense(account).copy(time = LocalTime.MIDNIGHT)))
    }

    @Test
    fun theMerchantIgnoresCaseAccentsAndTheSpacesAround() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account).copy(merchant = "BÄCKEREI Müller"))

        assertEquals(saved, dao.duplicateOf(expense(account).copy(merchant = "bäckerei müller")))
        assertEquals(saved, dao.duplicateOf(expense(account).copy(merchant = " Backerei Muller ")))
        assertNull(dao.duplicateOf(expense(account).copy(merchant = "Bäckerei Mueller")))
    }

    @Test
    fun aDuplicateIsNamedByTheEarliestOfSeveral() = runTest {
        val account = db.newAccount()
        val first = save(expense(account).copy(comment = "first"))
        save(expense(account).copy(comment = "second"))

        assertEquals(first, dao.duplicateOf(expense(account)))
        assertEquals(first.id + 1, dao.duplicateOf(expense(account), exceptId = first.id)?.id)
    }

    @Test
    fun anExpenseIsNotItsOwnDuplicate() = runTest {
        val account = db.newAccount()
        val saved = save(expense(account))

        assertNull(dao.duplicateOf(saved, exceptId = saved.id))
    }
}
