package app.sliptrail.text

import app.sliptrail.R
import app.sliptrail.strings.english
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UiTextTest {
    @Test
    fun fillsInItsArguments() {
        assertEquals("Delete Cash?", uiText(R.string.delete_title, "Cash").english())
        assertEquals("Account: Cash (EUR)", uiText(R.string.field_account, "Cash", "EUR").english())
    }

    @Test
    fun takesTheFormOfThePluralThatTheCountNeeds() {
        assertEquals("After 1 day", uiPlural(R.plurals.backup_interval_days, 1).english())
        assertEquals("After 7 days", uiPlural(R.plurals.backup_interval_days, 7).english())
        assertEquals("Delete Cash and its 2 expenses?", uiPlural(R.plurals.accounts_delete_title, 2, "Cash").english())
    }

    @Test
    fun anArgumentMayBeATextItself() {
        assertEquals("Delete Last backup today?", uiText(R.string.delete_title, uiText(R.string.backup_age_today)).english())
    }

    @Test
    fun textsThatAreJoinedReadOneAfterTheOther() {
        val joined = joinedText(listOf(uiText(R.string.backup_age_today), uiText(R.string.backup_age_yesterday)))

        assertEquals("Last backup today Last backup yesterday", joined?.english())
        assertEquals(joinedText(listOf(uiText(R.string.backup_age_today))), joinedText(listOf(uiText(R.string.backup_age_today))))
        assertNull(joinedText(emptyList()))
    }

    @Test
    fun twoTextsWithTheSameResourceAndArgumentsAreEqual() {
        assertEquals(uiText(R.string.delete_title, "Cash"), uiText(R.string.delete_title, "Cash"))
        assertNotEquals(uiText(R.string.delete_title, "Cash"), uiText(R.string.delete_title, "Bank"))
        assertEquals(uiPlural(R.plurals.backup_interval_days, 7), uiPlural(R.plurals.backup_interval_days, 7))
        assertNotEquals(uiPlural(R.plurals.backup_interval_days, 7), uiPlural(R.plurals.backup_interval_days, 30))
    }
}
