package org.fot.psalter.reminder

import java.time.LocalTime
import java.time.ZonedDateTime

/** The next occurrence in the current time zone, not a fixed 24-hour interval. */
internal fun nextReminderTime(now: ZonedDateTime, time: LocalTime): ZonedDateTime {
    val today = now.toLocalDate().atTime(time).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(time).atZone(now.zone)
}
