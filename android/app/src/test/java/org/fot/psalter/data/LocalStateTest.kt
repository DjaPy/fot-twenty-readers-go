package org.fot.psalter.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalStateTest {
    @Test
    fun newGroupBecomesActiveAndCanBeSwitchedOrDeleted() {
        val first = LocalState().createGroup(" Первая ", 2026, 20, 1)
        val firstId = requireNotNull(first.activeGroup).id
        val both = first.createGroup("Вторая", 2027, 1, 20)
        assertEquals("Вторая", both.activeGroup?.name)
        val switched = both.selectGroup(firstId)
        assertEquals("Первая", switched.activeGroup?.name)
        val remaining = switched.deleteGroup(firstId)
        assertEquals("Вторая", remaining.activeGroup?.name)
        assertNull(remaining.deleteGroup(requireNotNull(remaining.activeGroup).id).activeGroup)
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroIsNotAReaderNumber() {
        LocalState().createGroup("Группа", 2026, 1, 0)
    }
}
