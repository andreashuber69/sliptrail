package app.sliptrail.core.parser

import app.sliptrail.core.parser.Reason.Key
import kotlin.test.Test
import kotlin.test.assertEquals

class ReasonTest {
    @Test
    fun aKeyThatCountsTakesTheFormOfItsCount() {
        assertEquals("sum of 1 item", Reason(Key.ITEMS_SUM, listOf(1)).english)
        assertEquals("sum of 2 items", Reason(Key.ITEMS_SUM, listOf(2)).english)
        assertEquals("latest of 3 different dates", Reason(Key.LATEST_DATES, listOf(3)).english)
    }

    @Test
    fun aListIsItsItemsWithCommas() {
        assertEquals("CHF", listed(listOf("CHF")))
        assertEquals("matches CHF, EUR, USD", Reason(Key.MATCHES, listOf(listed(listOf("CHF", "EUR", "USD")))).english)
    }

    @Test
    fun clausesAreJoinedAndNameTheirPage() {
        val reason = (Reason(Key.NO_TOTAL_ROW) and Reason(Key.LARGEST_AMOUNT) and Reason(Key.PAGE_UNREAD, listOf(1))).onPage(2)
        assertEquals("no total row; largest amount; nothing could be read on page 1 (page 2)", reason.english)
    }
}
