package app.sliptrail.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import app.sliptrail.strings.EnglishResources
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class StarterCategoriesTest {
    @Test
    fun theEnglishFileNamesFourCategories() {
        assertEquals(listOf("Meals", "Lodging", "Transport", "Other"), starterCategoryNames(EnglishResources))
    }

    @Test
    fun aNewDatabaseGetsTheNamesItIsGivenWhateverTheyHold() = runTest {
        val names = listOf("Repas", "L'hôtel", "\"Transports\"; DROP TABLE Category; --")
        val db = Room.inMemoryDatabaseBuilder<LedgerDatabase>().setDriver(BundledSQLiteDriver()).withFirstRows(names).build()

        assertEquals(names.sortedWith(String.CASE_INSENSITIVE_ORDER), db.categories().observeAll().first().map { it.name })
        assertEquals(listOf(mapOf("id" to "$USER_ID", "name" to "")), db.rows().getValue("Person"))
        db.close()
    }
}
