package app.sliptrail.core.rates

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private val FRANKFURT = ZoneId.of("Europe/Berlin")

/** The ECB publishes around 16:00 CET; the hour after it leaves time for Frankfurter to catch up. */
private val PUBLISHED_AT = LocalTime.of(17, 0)

/** When the rate of [date] is settled. */
fun rateSettledAt(date: LocalDate): Instant = date.atTime(PUBLISHED_AT).atZone(FRANKFURT).toInstant()

/**
 * True when the rate of [date] is settled at [now]. Before that, the service may answer with the previous working
 * day's rate, which would then be stored for good under the wrong day.
 */
fun isRateSettled(date: LocalDate, now: Instant): Boolean = now >= rateSettledAt(date)
