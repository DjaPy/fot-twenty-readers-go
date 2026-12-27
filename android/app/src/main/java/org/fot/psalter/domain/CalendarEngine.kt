package org.fot.psalter.domain

import java.time.LocalDate
import java.time.Year

/** A civil date and its reading; a kathisma of 0 marks a day with no reading. */
data class ScheduleEntry(val date: LocalDate, val kathisma: Int)

object CalendarEngine {
    private const val KATHISMA_COUNT = 20
    private const val DAYS_BEFORE_EASTER = 3
    private const val DAYS_AFTER_EASTER = 6
    private const val DAYS_WITHOUT_READING = DAYS_BEFORE_EASTER + DAYS_AFTER_EASTER + 1
    private val civilYears = 1..9999
    private val kathismaNumbers = 1..KATHISMA_COUNT

    /** Returns one entry per date in [year] (1..9999), in chronological order. */
    fun build(year: Int, startOffset: Int, readerNumber: Int): List<ScheduleEntry> {
        require(year in civilYears) { "year must be in $civilYears" }
        require(startOffset in kathismaNumbers) { "startOffset must be in $kathismaNumbers" }
        require(readerNumber in kathismaNumbers) { "readerNumber must be in $kathismaNumbers" }

        val easter = orthodoxEaster(year)
        val noReading = easter.minusDays(DAYS_BEFORE_EASTER.toLong())..easter.plusDays(DAYS_AFTER_EASTER.toLong())
        val januaryFirst = LocalDate.of(year, 1, 1)
        var nextKathisma = advance(startOffset, readerNumber - 1)

        return List(januaryFirst.lengthOfYear()) { dayIndex ->
            val date = januaryFirst.plusDays(dayIndex.toLong())
            if (date in noReading) {
                ScheduleEntry(date, 0)
            } else {
                val entry = ScheduleEntry(date, nextKathisma)
                nextKathisma = advance(nextKathisma, 1)
                entry
            }
        }
    }

    /** Continues from reader one's latest reading, ignoring days marked 0. Defaults to 1. */
    fun nextStartOffset(previousReaderOneEntries: List<ScheduleEntry>): Int {
        val lastReading = previousReaderOneEntries.asSequence()
            .filter { it.kathisma != 0 }
            .maxByOrNull { it.date } ?: return 1
        require(lastReading.kathisma in kathismaNumbers) { "kathisma must be in $kathismaNumbers" }
        return advance(lastReading.kathisma, 1)
    }

    /** Carries reader one's cycle forward from [baseYear] to [targetYear] (both in 1..9999). */
    fun offsetForYear(baseYear: Int, baseStartOffset: Int, targetYear: Int): Int {
        require(baseYear in civilYears) { "baseYear must be in $civilYears" }
        require(targetYear in civilYears && targetYear >= baseYear) {
            "targetYear must be in $baseYear..${civilYears.last}"
        }
        require(baseStartOffset in kathismaNumbers) { "baseStartOffset must be in $kathismaNumbers" }

        var offset = baseStartOffset
        for (year in baseYear until targetYear) {
            val daysInYear = if (Year.isLeap(year.toLong())) 366 else 365
            offset = advance(offset, daysInYear - DAYS_WITHOUT_READING)
        }
        return offset
    }

    private fun advance(kathisma: Int, steps: Int): Int = (kathisma - 1 + steps) % KATHISMA_COUNT + 1

    // Julian computus and year-specific Gregorian shift, matching Go GetEasterDate.
    private fun orthodoxEaster(year: Int): LocalDate {
        val a = year % 4
        val b = year % 7
        val c = year % 19
        val d = (19 * c + 15) % 30
        val e = (2 * a + 4 * b - d + 34) % 7
        val month = (d + e + 114) / 31
        val day = (d + e + 114) % 31 + 1
        val calendarShift = year / 100 - year / 400 - 2
        return LocalDate.of(year, month, day).plusDays(calendarShift.toLong())
    }
}
