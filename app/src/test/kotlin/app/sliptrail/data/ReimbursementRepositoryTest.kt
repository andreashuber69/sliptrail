package app.sliptrail.data

import app.sliptrail.core.payback.Debt
import java.io.File
import java.math.BigDecimal
import java.nio.file.Files
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The rules of #321, each on the database as the screens will use it. */
class ReimbursementRepositoryTest {
    private val db = testDatabase()
    private val filesDir = Files.createTempDirectory("files").toFile()
    private val repository = ReimbursementRepository(db.reimbursements(), filesDir)
    private val expenses = ExpenseRepository(db.expenses(), filesDir)
    private val accounts = AccountRepository(db.accounts(), filesDir)
    private val people = PersonRepository(db.people())
    private val date = LocalDate.of(2026, 12, 3)
    private lateinit var work: Account
    private var spouse = 0L

    @Before
    fun setUp() = runTest {
        work = db.newAccount("Work", "CHF").also { accounts.setTracking(it.id, Tracking.USER_PAYS) }
        spouse = people.create("Spouse")!!
    }

    @After
    fun deleteFiles() {
        filesDir.deleteRecursively()
    }

    /** Adds an expense over [minor], paid by the user unless [paidBy] says otherwise. */
    private suspend fun add(minor: Long = 1250, paidBy: Long? = USER_ID, account: Account = work, currency: String = account.currency) =
        expenses.add(expense(account, currency = currency).copy(amountMinor = minor, paidById = paidBy))

    private suspend fun paid(id: Long): PaidExpense = db.reimbursements().expenses(listOf(id)).single()

    private suspend fun debt(id: Long): Debt? = paid(id).debt

    private suspend fun report(id: Long): SubmittedReport = db.reimbursements().report(id)!!

    private suspend fun submit(vararg ids: Long, total: Long = 0): Long = repository.submit(work.id, ids.toList(), date, total)

    /** Runs [block], which has to be refused, and checks that it changed nothing. */
    private suspend fun refused(block: suspend () -> Unit) {
        val before = db.rows()
        val failure = runCatching { block() }.exceptionOrNull()
        assertTrue("$failure", failure is IllegalStateException)
        assertEquals(before, db.rows())
    }

    @Test
    fun aSubmittedReportKeepsItsDateAndTotalAndItsExpensesKnowIt() = runTest {
        val first = add()
        val second = add(900)
        val later = add()
        assertTrue(paid(first).isNotSubmittedYet)

        val id = submit(first, second, total = 2150)

        assertEquals(listOf(SubmittedReport(id, work.id, date, 2150, ReportState.OPEN)), repository.reports(work.id).first())
        assertEquals(listOf(first, second), db.reimbursements().expensesOfReport(id).map { it.expense.id })
        // It is still owed, but the next report has only the one that came later.
        assertEquals(Debt(null, USER_ID), debt(first))
        assertEquals(listOf(false, false, true), listOf(first, second, later).map { paid(it).isNotSubmittedYet })
        assertTrue(paid(first).isSubmitted)
        // What it was submitted with stays.
        expenses.delete(second)
        assertEquals(2150L, report(id).totalMinor)
    }

    @Test
    fun paidSettlesTheReport() = runTest {
        val mine = add(1250)
        val byCard = add(500, paidBy = null)
        val declined = add(300)
        val id = submit(mine, byCard, declined)
        repository.setNotReimbursed(declined, true)

        repository.pay(id, date.plusDays(15))

        assertEquals(ReportState.PAID, report(id).state)
        // Neither what the account had paid itself nor what it refused is in the payback.
        val payback = repository.paybacks(work.id).first().single()
        assertEquals(Payback(payback.id, work.id, date.plusDays(15), null, USER_ID, 1250, id), payback)
        assertNull(debt(mine))
        assertEquals(listOf(true, false, false), listOf(mine, byCard, declined).map { paid(it).isPaidBack })
        refused { submit(mine) }
        refused { repository.pay(id, date) }
        refused { repository.reject(id) }

        // The account pays after all what it refused: the next report has it. What was paid stays in this one.
        repository.setNotReimbursed(declined, false)
        repository.setNotReimbursed(mine, false)
        assertTrue(paid(declined).isNotSubmittedYet)
        assertEquals(listOf(mine, byCard), db.reimbursements().expensesOfReport(id).map { it.expense.id })
        submit(declined)
        assertEquals(1250L, repository.paybacks(work.id).first().single().totalMinor)
        // Set back to open, the old report would have been submitted with an expense that is in the new one too.
        refused { repository.reopen(id) }
    }

    @Test
    fun nothingIsPaidWhileARateIsPending() = runTest {
        val mine = add(1000)
        val foreign = add(5000, currency = "EUR").also { db.expenses().setManualRate(it, BigDecimal("0.9")) }
        val id = submit(mine, foreign)
        // As after a change of the date, whose rate is not there yet.
        db.execute("UPDATE Expense SET rate = NULL, rateManual = 0 WHERE id = $foreign")
        refused { repository.pay(id, date) }
        repository.reject(id)
        refused { repository.payBack(work.id, listOf(mine, foreign), date, null, USER_ID) }

        db.expenses().setManualRate(foreign, BigDecimal("0.9"))
        repository.payBack(work.id, listOf(mine, foreign), date, null, USER_ID)
        assertEquals(5500L, repository.paybacks(work.id).first().single().totalMinor)
    }

    @Test
    fun aRejectedReportLeavesItsExpensesToTheNextOne() = runTest {
        val good = add(1000)
        val bad = add(35)
        val first = submit(good, bad, total = 1035)
        refused { submit(good) }

        repository.reject(first)

        assertEquals(ReportState.REJECTED, report(first).state)
        assertTrue(paid(good).isNotSubmittedYet && paid(bad).isNotSubmittedYet)
        repository.setNotReimbursed(bad, true)
        assertNull(debt(bad))
        assertFalse(paid(bad).isNotSubmittedYet)
        val second = submit(good, total = 1000)
        // The rejected one lists what was not submitted again.
        assertEquals(listOf(bad), db.reimbursements().expensesOfReport(first).map { it.expense.id })
        assertEquals(1035L, report(first).totalMinor)
        assertEquals(listOf(good), db.reimbursements().expensesOfReport(second).map { it.expense.id })
        // Taking the refusal back makes it owed again.
        repository.setNotReimbursed(bad, false)
        assertTrue(paid(bad).isNotSubmittedYet)
    }

    @Test
    fun aReportThatWasPaidOrRejectedByMistakeCanBeSetBackToOpen() = runTest {
        val mine = add()
        val id = submit(mine)
        refused { repository.reopen(id) }

        repository.pay(id, date)
        repository.reopen(id)
        assertEquals(ReportState.OPEN, report(id).state)
        assertEquals(emptyList<Payback>(), repository.paybacks(work.id).first())
        assertEquals(Debt(null, USER_ID), debt(mine))

        repository.reject(id)
        repository.reopen(id)
        assertEquals(ReportState.OPEN, report(id).state)
        assertTrue(paid(mine).isSubmitted)

        // Not once one of its expenses is in a new report.
        repository.reject(id)
        submit(mine)
        refused { repository.reopen(id) }
    }

    @Test
    fun onlyAnExpenseThatCanBePaidBackIsSubmitted() = runTest {
        val mine = add()
        val pending = add(currency = "EUR")
        val byCard = add(paidBy = null)
        val declined = add().also { repository.setNotReimbursed(it, true) }
        val hidden = add().also { repository.payBack(work.id, listOf(it), date, null, USER_ID); repository.hide(listOf(it)) }
        val submitted = add().also { submit(it) }
        val paidBack = add().also { repository.payBack(work.id, listOf(it), date, null, USER_ID) }
        // The account gave the user the money, who still owes it to the spouse.
        val passedOn = add(paidBy = spouse).also { repository.payBack(work.id, listOf(it), date, null, USER_ID) }
        val elsewhere = add(account = db.newAccount("Other", "CHF"))

        suspend fun problem(vararg ids: Long) = submitProblem(db.reimbursements().expenses(ids.toList()), work.currency)
        assertNull(problem(mine, byCard))
        assertEquals(SubmitProblem.NOTHING_OWED, problem())
        assertEquals(SubmitProblem.NOTHING_OWED, problem(byCard))
        assertEquals(SubmitProblem.SUBMITTED_ALREADY, problem(mine, submitted))
        assertEquals(SubmitProblem.NOT_REIMBURSED, problem(mine, declined))
        assertEquals(SubmitProblem.HIDDEN, problem(mine, hidden))
        assertEquals(SubmitProblem.PAID_ALREADY, problem(mine, paidBack))
        assertEquals(SubmitProblem.PAID_ALREADY, problem(mine, passedOn))
        assertEquals(SubmitProblem.RATE_PENDING, problem(mine, pending))
        for (other in listOf(pending, declined, hidden, submitted, paidBack, passedOn, elsewhere, 999L)) refused { submit(mine, other) }
        refused { submit() }
        refused { repository.setNotReimbursed(999, true) }
        refused { repository.setNotReimbursed(byCard, true) }
        refused { submit(byCard) }
    }

    @Test
    fun aSpouseWhoPaidIsPaidBackInEitherOrder() = runTest {
        val before = add(paidBy = spouse)
        val after = add(paidBy = spouse)
        val id = submit(before, after)

        // The employee pays the spouse while the report is open, then the employer pays the employee.
        repository.payBack(work.id, listOf(before), date, USER_ID, spouse)
        assertEquals(Debt(null, USER_ID), debt(before))
        repository.pay(id, date)
        assertNull(debt(before))

        // The employer paid the employee first, who then owes the spouse.
        assertEquals(Debt(USER_ID, spouse), debt(after))
        assertFalse(paid(after).isPaidBack)
        repository.hide(listOf(before, after))
        assertEquals(listOf(true, false), listOf(before, after).map { paid(it).expense.hidden })
        repository.payBack(work.id, listOf(after), date, USER_ID, spouse)
        assertNull(debt(after))

        // Setting the report back to open leaves what the two did between them.
        repository.reopen(id)
        assertEquals(listOf(Debt(null, USER_ID), Debt(null, USER_ID)), listOf(before, after).map { debt(it) })
        assertFalse(paid(before).expense.hidden)
        // The employer can also pay the spouse directly.
        val direct = add(paidBy = spouse)
        repository.pay(submit(direct), date, spouse)
        assertNull(debt(direct))
    }

    @Test
    fun aChildIsPaidByAParentWhoIsThenPaidByTheFamily() = runTest {
        val family = db.newAccount("Family", "EUR").also { accounts.setTracking(it.id, Tracking.ACCOUNT_PAYS) }
        val groceries = add(4000, paidBy = spouse, account = family)
        val rent = add(90000, paidBy = null, account = family)
        assertNull(debt(rent))
        assertEquals(Debt(null, spouse), debt(groceries))

        val cash = repository.payBack(family.id, listOf(groceries), date, USER_ID, spouse)
        assertEquals(Debt(null, USER_ID), debt(groceries))
        val transfer = repository.payBack(family.id, listOf(groceries), date.plusDays(1), null, USER_ID)
        assertNull(debt(groceries))

        assertEquals(
            listOf(Payback(transfer, family.id, date.plusDays(1), null, USER_ID, 4000), Payback(cash, family.id, date, USER_ID, spouse, 4000)),
            repository.paybacks(family.id).first(),
        )
        assertEquals(emptyList<Payback>(), repository.paybacks(work.id).first())
    }

    @Test
    fun aPaybackHasToPaySomethingThatIsOwed() = runTest {
        val mine = add()
        val theirs = add(paidBy = spouse)
        val byCard = add(paidBy = null)
        val other = db.newAccount("Other")
        refused { repository.payBack(work.id, emptyList(), date, null, USER_ID) }
        // The person who gets it from another one must be the one who is out of pocket, for every expense.
        refused { repository.payBack(work.id, listOf(mine, theirs), date, USER_ID, spouse) }
        refused { repository.payBack(work.id, listOf(mine), date, USER_ID, USER_ID) }
        refused { repository.payBack(work.id, listOf(byCard), date, null, USER_ID) }
        repository.payBack(work.id, listOf(mine), date, null, USER_ID)
        refused { repository.payBack(work.id, listOf(mine), date, null, USER_ID) }
        refused { repository.payBack(other.id, listOf(theirs), date, null, USER_ID) }
    }

    @Test
    fun aPaybackCountsTheShareInTheAccountsCurrency() = runTest {
        val shared = add(900).also { db.execute("UPDATE Expense SET share = '1/3' WHERE id = $it") }
        val foreign = add(1000, currency = "EUR").also { db.expenses().setManualRate(it, BigDecimal("0.95")) }
        repository.payBack(work.id, listOf(shared, foreign), date, null, USER_ID)
        assertEquals(1250L, repository.paybacks(work.id).first().single().totalMinor)
    }

    @Test
    fun onlyTheLatestPaybackOfAnExpenseCanBeDeleted() = runTest {
        val id = add(paidBy = spouse)
        val other = add(paidBy = spouse)
        val first = repository.payBack(work.id, listOf(id, other), date, USER_ID, spouse)
        val second = repository.payBack(work.id, listOf(id), date, null, USER_ID)
        repository.hide(listOf(id))
        assertTrue(paid(id).expense.hidden)

        assertFalse(repository.canDeletePayback(first))
        refused { repository.deletePayback(first) }
        assertTrue(repository.canDeletePayback(second))
        repository.deletePayback(second)
        assertEquals(Debt(null, USER_ID), debt(id))
        assertFalse(paid(id).expense.hidden)
        repository.deletePayback(first)
        assertEquals(listOf(Debt(null, spouse), Debt(null, spouse)), listOf(debt(id), debt(other)))

        // A report's goes when the report is set back to open.
        val report = submit(id)
        repository.pay(report, date)
        val payback = repository.paybacks(work.id).first().single().id
        assertFalse(repository.canDeletePayback(payback))
        refused { repository.deletePayback(payback) }
    }

    @Test
    fun hidingDeletesThePhotosOfWhatIsPaidBackAndNothingElse() = runTest {
        File(filesDir, "photos").mkdirs()
        suspend fun withPhoto(name: String, paidBy: Long? = USER_ID): Long {
            File(filesDir, "photos/$name.jpg").writeText("jpeg")
            return db.expenses().insertWithPhotos(expense(work).copy(paidById = paidBy), pages("photos/$name.jpg"))
        }
        val paidBack = withPhoto("paidBack").also { repository.payBack(work.id, listOf(it), date, null, USER_ID) }
        val asked = listOf(
            paidBack, withPhoto("owed"), withPhoto("byCard", null), withPhoto("refused").also { repository.setNotReimbursed(it, true) },
            withPhoto("owedBetweenPeople", spouse).also { repository.payBack(work.id, listOf(it), date, null, USER_ID) },
        )
        val notAsked = withPhoto("notAsked").also { repository.payBack(work.id, listOf(it), date, null, USER_ID) }

        repository.hide(asked)

        assertEquals(listOf("byCard.jpg", "notAsked.jpg", "owed.jpg", "owedBetweenPeople.jpg", "refused.jpg"), File(filesDir, "photos").list()!!.sorted())
        assertEquals(listOf(true, false, false, false, false, false), (asked + notAsked).map { paid(it).expense.hidden })
        val page = db.expenses().photos(paidBack).single()
        assertTrue(page.removed)
        // The text stays, so that the search still finds it, and so do the duplicate warning and the merchant's category.
        assertTrue(page.ocrText!!.isNotEmpty())
        assertFalse("photos/paidBack.jpg" in db.expenses().photoPaths())
        assertEquals(paidBack, db.expenses().duplicateOf(work.id, expense(work).date, null, 1250, "CHF", "")!!.id)
    }

    @Test
    fun anExpenseStaysInItsAccountWhileItIsSubmittedOrPaidBack() = runTest {
        val other = db.newAccount("Other", "CHF").also { accounts.setTracking(it.id, Tracking.ACCOUNT_PAYS) }
        val submitted = add()
        val report = submit(submitted)
        val paidBack = add(paidBy = spouse).also { repository.payBack(work.id, listOf(it), date, USER_ID, spouse) }
        assertFalse(expenses.move(submitted, other.id))
        assertFalse(expenses.move(paidBack, other.id))
        assertEquals(listOf(work.id, work.id), listOf(submitted, paidBack).map { paid(it).expense.accountId })

        // Out of a rejected report it can go, and leaves it. The other account has not refused it.
        repository.reject(report)
        repository.setNotReimbursed(submitted, true)
        assertTrue(expenses.move(submitted, other.id))
        assertEquals(listOf(other.id, null, false), paid(submitted).expense.let { listOf(it.accountId, it.reportId, it.notReimbursed) })
        assertEquals(Debt(null, USER_ID), debt(submitted))
    }

    @Test
    fun whoPaidIsFixedOnceTheExpenseHasAPayback() = runTest {
        val id = add(paidBy = spouse)
        suspend fun paidBy(person: Long?) = db.expenses().get(id)!!.run {
            expenses.updateWithRate(ExpenseEdit(id, accountId, date, time, amountMinor, currency, share, "edited", merchant, categoryId, person), null, emptyList())
        }
        paidBy(USER_ID)
        assertEquals(Debt(null, USER_ID), debt(id))
        paidBy(null)
        assertNull(debt(id))
        paidBy(spouse)
        repository.payBack(work.id, listOf(id), date, USER_ID, spouse)
        refused { paidBy(USER_ID) }
        paidBy(spouse)
        assertEquals("edited", paid(id).expense.comment)
    }

    @Test
    fun anExpenseThatTheAccountPaidAfterAllIsNoLongerNotReimbursed() = runTest {
        val id = add().also { repository.setNotReimbursed(it, true) }
        suspend fun paidBy(person: Long?) = db.expenses().get(id)!!.run {
            expenses.updateWithRate(ExpenseEdit(id, accountId, date, time, amountMinor, currency, share, comment, merchant, categoryId, person), null, emptyList())
        }
        paidBy(spouse)
        assertTrue(paid(id).expense.notReimbursed)
        paidBy(null)
        assertFalse(paid(id).expense.notReimbursed)
        paidBy(USER_ID)
        assertEquals(Debt(null, USER_ID), debt(id))
    }

    @Test
    fun whoPaidGoesWithAnExpenseBetweenAccountsThatTrackIt() = runTest {
        val family = db.newAccount("Family", "CHF").also { accounts.setTracking(it.id, Tracking.ACCOUNT_PAYS) }
        val own = db.newAccount("Own", "CHF")
        suspend fun copied(id: Long, to: Account) = paid(expenses.copy(id, to.id)!!).expense.paidById
        suspend fun moved(id: Long, to: Account) = id.also { assertTrue(expenses.move(it, to.id)) }.let { paid(it).expense.paidById }

        val theirs = add(paidBy = spouse)
        assertEquals(listOf(spouse, null), listOf(copied(theirs, family), copied(theirs, own)))
        // An account that does not track it knows no payer: its expenses get the usual one of the other account.
        val untracked = add(paidBy = null, account = own)
        assertEquals(listOf(USER_ID, null), listOf(copied(untracked, work), copied(untracked, family)))
        assertEquals(spouse, moved(theirs, family))
        assertNull(moved(theirs, own))
        assertEquals(USER_ID, moved(theirs, work))
        // Switched off, the account keeps what it had.
        accounts.setTracking(work.id, Tracking.OFF)
        assertEquals(USER_ID, paid(theirs).expense.paidById)
    }

    @Test
    fun whatPeoplePaidIsSeenOnlyWhereItIsTracked() = runTest {
        val id = add()
        val hidden = add().also { repository.payBack(work.id, listOf(it), date, null, USER_ID); repository.hide(listOf(it)) }
        add(paidBy = null)
        add(account = db.newAccount("Untracked"))
        assertEquals(listOf(id), repository.paid.first().map { it.expense.id })
        assertTrue(paid(hidden).isPaidBack)
        accounts.setTracking(work.id, Tracking.OFF)
        assertEquals(emptyList<PaidExpense>(), repository.paid.first())
    }

    @Test
    fun aPersonIsDeletedOnlyWhileNothingNamesThem() = runTest {
        val child = people.create(" Child ")!!
        assertNull(people.create("CHILD"))
        assertEquals(listOf("Child", "Spouse"), people.others.first().map { it.name })
        assertTrue(people.rename(child, "Kid"))
        assertFalse(people.rename(child, "spouse"))
        assertFailsWith<IllegalArgumentException> { people.rename(USER_ID, "Boss") }

        assertFalse(people.isNamed(child))
        val id = add(paidBy = child)
        assertTrue(people.isNamed(child))
        assertFalse(people.delete(child))
        repository.payBack(work.id, listOf(id), date, spouse, child)
        assertFalse(people.delete(spouse))
        assertFalse(people.delete(USER_ID))
        expenses.delete(id)
        // The payback outlives the expense and still names both.
        assertTrue(people.isNamed(child))
        assertTrue(people.isNamed(spouse))
        assertFalse(people.delete(child))
        assertEquals(listOf("Kid", "Spouse"), people.others.first().map { it.name })
        val unused = people.create("Nobody")!!
        assertTrue(people.delete(unused))
    }

    @Test
    fun aPersonDeletedWhileTheFormWasOpenCountsAsTheAccount() = runTest {
        val id = add(paidBy = 999)
        assertNull(paid(id).expense.paidById)
    }
}
