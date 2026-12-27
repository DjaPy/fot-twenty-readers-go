package org.fot.psalter.reminder

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime
import java.time.ZonedDateTime

class ReminderTimeTest {
    @Test fun picksTodayWhenTheChosenTimeIsStillAhead() {
        val now = ZonedDateTime.parse("2026-12-08T07:59+03:00[Europe/Moscow]")
        assertEquals(now.plusMinutes(1), nextReminderTime(now, LocalTime.of(8, 0)))
    }

    @Test fun missesTheDayWhenTheChosenTimeHasPassed() {
        val now = ZonedDateTime.parse("2026-12-08T08:02+03:00[Europe/Moscow]")
        val expected = ZonedDateTime.parse("2026-12-09T08:00+03:00[Europe/Moscow]")
        assertEquals(expected, nextReminderTime(now, LocalTime.of(8, 0)))
    }

    @Test fun keepsLocalHourAcrossDaylightSavingChange() {
        val now = ZonedDateTime.parse("2026-03-28T11:00+01:00[Europe/Berlin]")
        val expected = ZonedDateTime.parse("2026-03-29T08:00+02:00[Europe/Berlin]")
        assertEquals(expected, nextReminderTime(now, LocalTime.of(8, 0)))
    }
}
