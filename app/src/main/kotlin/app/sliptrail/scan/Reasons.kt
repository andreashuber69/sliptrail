package app.sliptrail.scan

import app.sliptrail.R
import app.sliptrail.core.parser.Reason
import app.sliptrail.core.parser.Reason.Key
import app.sliptrail.text.UiText
import app.sliptrail.text.uiPlural
import app.sliptrail.text.uiText

/** The parser's reason in the language of the app: each key is a resource, and a reason among the arguments is one too. */
fun Reason.uiText(): UiText {
    val args = args.map { (it as? Reason)?.uiText() ?: it }
    val id = resource(key)
    return if (key.counts) uiPlural(id, args.first() as Int, *args.drop(1).toTypedArray()) else uiText(id, *args.toTypedArray())
}

/** The string resource of [key], or the plural resource of a key that counts something. */
private fun resource(key: Key): Int = when (key) {
    Key.AND -> R.string.reason_and
    Key.ON_PAGE -> R.string.reason_on_page
    Key.LIST -> R.string.reason_list
    Key.ONLY_DATE -> R.string.reason_only_date
    Key.ONLY_TIME -> R.string.reason_only_time
    Key.BEST_PLACED_DATES -> R.plurals.reason_best_placed_dates
    Key.BEST_PLACED_TIMES -> R.plurals.reason_best_placed_times
    Key.LATEST_DATES -> R.plurals.reason_latest_dates
    Key.LATEST_TIMES -> R.plurals.reason_latest_times
    Key.OTHER_YEAR_CUT_OFF -> R.string.reason_other_year_cut_off
    Key.YEAR_CUT_OFF -> R.string.reason_year_cut_off
    Key.MONTH_LOST_ONE -> R.string.reason_month_lost_one
    Key.DAY_LOST_ONE -> R.string.reason_day_lost_one
    Key.TIME_DIGIT_MISREAD -> R.string.reason_time_digit_misread
    Key.ALL_DATES_FUTURE -> R.string.reason_all_dates_future
    Key.PLACED_DATE_FUTURE -> R.string.reason_placed_date_future
    Key.ONLY_DATE_UP_TO_TODAY -> R.string.reason_only_date_up_to_today
    Key.LABELED -> R.string.reason_labeled
    Key.MATCHES -> R.string.reason_matches
    Key.IGNORING -> R.string.reason_ignoring
    Key.CASH_PAID -> R.string.reason_cash_paid
    Key.CASH_MINUS_CHANGE -> R.string.reason_cash_minus_change
    Key.CARD_PAYMENT -> R.string.reason_card_payment
    Key.SUBTOTAL -> R.string.reason_subtotal
    Key.ITEMS_SUM -> R.plurals.reason_items_sum
    Key.SECOND_TOTAL_ROW -> R.string.reason_second_total_row
    Key.NO_TOTAL_ROW -> R.string.reason_no_total_row
    Key.CASH_PAID_MINUS_CHANGE -> R.string.reason_cash_paid_minus_change
    Key.LARGEST_AMOUNT -> R.string.reason_largest_amount
    Key.THREE_DECIMALS -> R.string.reason_three_decimals
    Key.KR_SWEDISH -> R.string.reason_kr_swedish
    Key.KR_NORWEGIAN -> R.string.reason_kr_norwegian
    Key.KR_DANISH -> R.string.reason_kr_danish
    Key.KR_ICELANDIC -> R.string.reason_kr_icelandic
    Key.CURRENCIES -> R.string.reason_currencies
    Key.SIGN_ON_TOTAL -> R.string.reason_sign_on_total
    Key.SIGN_ON_ROWS -> R.plurals.reason_sign_on_rows
    Key.NO_SIGN -> R.string.reason_no_sign
    Key.NAME_FIRST_LINE -> R.string.reason_name_first_line
    Key.NAME_TILTED -> R.string.reason_name_tilted
    Key.NAME_LINE_ABOVE -> R.string.reason_name_line_above
    Key.NAME_SMALL_BESIDE -> R.string.reason_name_small_beside
    Key.NAME_LARGEST -> R.string.reason_name_largest
    Key.NAME_AS_LARGE -> R.string.reason_name_as_large
    Key.NAME_PAYEE -> R.string.reason_name_payee
    Key.PAGES_DATES -> R.plurals.reason_pages_dates
    Key.PAGES_TIMES -> R.plurals.reason_pages_times
    Key.PAGE_LARGER_AMOUNT -> R.string.reason_page_larger_amount
    Key.PAGE_SURER_AMOUNT -> R.string.reason_page_surer_amount
    Key.PAGE_UNREAD -> R.string.reason_page_unread
    Key.PAGES_CURRENCIES -> R.string.reason_pages_currencies
}
