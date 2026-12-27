package org.fot.psalter.domain

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalendarEngineTest {
    @Test
    fun matchesEveryDatedReadingInTheGoFixture() {
        val fixture = checkNotNull(javaClass.getResourceAsStream("/calendar-parity.csv"))
        val schedules = fixture.bufferedReader().useLines { lines ->
            lines.drop(1).map { line ->
                val (monthText, offset, reader, nextOffset, kathismas) = line.split(',')
                val month = YearMonth.parse(monthText)
                val scenario = Scenario(month.year, offset.toInt(), reader.toInt(), nextOffset.toInt())
                val entries = kathismas.split(' ').mapIndexed { index, kathisma ->
                    ScheduleEntry(month.atDay(index + 1), kathisma.toInt())
                }
                scenario to entries
            }.toList().groupBy({ it.first }, { it.second })
        }
        check(schedules.isNotEmpty())

        for ((scenario, months) in schedules) {
            val (year, offset, reader, nextOffset) = scenario
            val expected = months.flatten()
            val actual = CalendarEngine.build(year, offset, reader)
            assertEquals("$scenario length", expected.size, actual.size)
            expected.forEachIndexed { index, entry ->
                assertEquals("$scenario on ${entry.date}", entry, actual[index])
            }
            assertEquals("$scenario next year", nextOffset, CalendarEngine.offsetForYear(year, offset, year + 1))
            if (reader == 1) {
                assertEquals("$scenario rollover", nextOffset, CalendarEngine.nextStartOffset(actual))
            }
        }
    }

    @Test
    fun pausesTheCycleFromEasterMinusThreeThroughPlusSix() {
        val entries = CalendarEngine.build(2027, 3, 1)
        val easter = LocalDate.of(2027, 5, 2)
        val noReading = (-3L..6L).map { day -> easter.plusDays(day) }

        assertEquals(noReading, entries.filter { it.kathisma == 0 }.map { it.date })
        assertEquals(20, entries.single { it.date == easter.minusDays(4) }.kathisma)
        assertEquals(1, entries.single { it.date == easter.plusDays(7) }.kathisma)
    }

    @Test
    fun carriesAReadersCycleFromAnOpornyYearAcrossLeapAndCommonYears() {
        val offsets = listOf(5, 1, 16, 11)
        val schedules = offsets.mapIndexed { index, offset ->
            val year = 2024 + index
            assertEquals(offset, CalendarEngine.offsetForYear(2024, 5, year))
            CalendarEngine.build(year, offset, 20)
        }
        assertEquals(366, schedules.first().size)
        assertEquals(LocalDate.of(2024, 2, 29), schedules.first()[59].date)
        assertEquals(365, schedules[1].size)
        for ((lastYear, nextYear) in schedules.zipWithNext()) {
            val last = lastYear.last()
            val next = nextYear.first()
            assertEquals(last.date.plusDays(1), next.date)
            assertEquals(last.kathisma % 20 + 1, next.kathisma)
        }
    }

    @Test
    fun usesTheLatestActualReadingAndWrapsToOne() {
        val day = LocalDate.of(2025, 1, 1)
        val noReading = ScheduleEntry(day.plusDays(2), 0)
        val unordered = listOf(ScheduleEntry(day.plusDays(1), 20), noReading, ScheduleEntry(day, 19))
        assertEquals(1, CalendarEngine.nextStartOffset(unordered))
        assertEquals(1, CalendarEngine.nextStartOffset(listOf(noReading)))
        assertEquals(1, CalendarEngine.nextStartOffset(emptyList()))
    }

    @Test
    fun rejectsOutOfRangeInputs() {
        for (invalid in listOf(-1, 0, 21)) {
            assertThrows(IllegalArgumentException::class.java) { CalendarEngine.build(2025, invalid, 1) }
            assertThrows(IllegalArgumentException::class.java) { CalendarEngine.build(2025, 1, invalid) }
            assertThrows(IllegalArgumentException::class.java) { CalendarEngine.offsetForYear(2025, invalid, 2025) }
        }
        assertThrows(IllegalArgumentException::class.java) { CalendarEngine.build(0, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { CalendarEngine.build(10000, 1, 1) }
        assertThrows(IllegalArgumentException::class.java) { CalendarEngine.offsetForYear(2025, 1, 2024) }
    }

    private data class Scenario(val year: Int, val offset: Int, val reader: Int, val nextOffset: Int)
}
