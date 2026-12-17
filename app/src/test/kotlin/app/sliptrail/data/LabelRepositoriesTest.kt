package app.sliptrail.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelRepositoriesTest {
    private val db = testDatabase()
    private val categories = CategoryRepository(db.categories())
    private val tags = TagRepository(db.tags())

    @Test
    fun categoryNamesAreUniqueIgnoringCaseAndTrimmed() = runTest {
        assertNull(categories.create("meals"))
        val gifts = categories.create(" Gifts ")!!
        assertEquals(listOf("Gifts", "Lodging", "Meals", "Other", "Transport"), categories.categories.first().map { it.name })

        assertFalse(categories.rename(gifts, "OTHER"))
        assertTrue(categories.rename(gifts, "GIFTS"))
        assertTrue(categories.rename(gifts, "Presents"))
        assertFalse(categories.rename(gifts + 100, "Unknown"))
        assertEquals(listOf("Lodging", "Meals", "Other", "Presents", "Transport"), categories.categories.first().map { it.name })
        assertFailsWith<IllegalArgumentException> { categories.create("  ") }
    }

    @Test
    fun tagNamesAreUniqueIgnoringCaseAndTrimmed() = runTest {
        val trip = tags.create(" Trip ")!!
        assertNull(tags.create("TRIP"))
        val q4 = tags.create("Q4")!!

        assertFalse(tags.rename(q4, "trip"))
        assertTrue(tags.rename(q4, "q4"))
        assertEquals(listOf("q4", "Trip"), tags.tags.first().map { it.name })
        assertFailsWith<IllegalArgumentException> { tags.idOf(" ") }
    }

    @Test
    fun categoryNamesDifferingOnlyInCaseOfANonAsciiLetterAreOneName() = runTest {
        val arzte = categories.create("Ärzte")!!
        val gifts = categories.create("Gifts")!!

        assertNull(categories.create("ärzte"))
        assertNull(categories.create(" ÄRZTE "))
        assertFalse(categories.rename(gifts, "ärzte"))
        assertTrue(categories.rename(arzte, "ärzte"))
        assertEquals(listOf("Gifts", "Lodging", "Meals", "Other", "Transport", "ärzte"), categories.categories.first().map { it.name })
    }

    @Test
    fun tagNamesDifferingOnlyInCaseOfANonAsciiLetterAreOneName() = runTest {
        val arzte = tags.create("Ärzte")!!
        val trip = tags.create("Trip")!!

        assertNull(tags.create("ärzte"))
        assertNull(tags.create(" ÄRZTE "))
        assertFalse(tags.rename(trip, "ärzte"))
        assertTrue(tags.rename(arzte, "ärzte"))
        assertEquals(listOf("Trip", "ärzte"), tags.tags.first().map { it.name })
    }

    @Test
    fun aTagIsFoundByNameAndCreatedOnlyOnce() = runTest {
        val trip = tags.create("Trip")!!

        assertEquals(trip, tags.idOf(" trip"))
        val bern = tags.idOf("Bern")
        assertEquals(bern, tags.idOf("BERN"))
        assertEquals(listOf("Bern", "Trip"), tags.tags.first().map { it.name })
    }

    @Test
    fun aTypedTagNameFindsTheTagAlsoWhenOnlyANonAsciiLetterDiffersInCase() = runTest {
        val bar = tags.idOf("Bäckerei")

        assertEquals(bar, tags.idOf("BÄCKEREI"))
        assertEquals(1, tags.tags.first().size)
    }

    @Test
    fun countsTheExpensesOfACategoryAndATag() = runTest {
        val account = db.newAccount()
        val gifts = categories.create("Gifts")!!
        val trip = tags.create("Trip")!!
        db.expenses().insertWithPhotos(expense(account).copy(categoryId = gifts), emptyList(), listOf(trip))
        db.expenses().insertWithPhotos(expense(account).copy(categoryId = gifts), emptyList(), emptyList())
        db.expenses().insertWithPhotos(expense(account), emptyList(), listOf(trip))

        assertEquals(2, categories.expenseCount(gifts))
        assertEquals(2, tags.expenseCount(trip))

        categories.delete(gifts)
        tags.delete(trip)
        assertEquals(3, db.expenses().count())
        assertTrue(db.expenses().expensesOf(account.id).all { it.categoryId == null })
        assertEquals(0, tags.expenseCount(trip))
    }
}
