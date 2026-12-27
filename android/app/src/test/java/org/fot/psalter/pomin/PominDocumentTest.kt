package org.fot.psalter.pomin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class PominDocumentTest {
    private val document = PominDocument(
        title = "Синтетический помин",
        sections = listOf(
            PominSection(1, listOf(PominBlock.Names("names", "Список А, Список Б"))),
            PominSection(2, listOf(
                PominBlock.Text("heading", "2.1. Синтетический заголовок"),
                PominBlock.Names("names", "Запись А, Запись В, Запись А"),
                PominBlock.Text("prayer", "Текст второго блока."),
                PominBlock.Slots("health", PominList.Health),
            )),
            PominSection(3, listOf(PominBlock.Slots("repose", PominList.Repose))),
        ),
        readerNames = mapOf(
            5 to PominReaderNames("Старый чтец", "Запись здравия", "Запись упокоения"),
            20 to PominReaderNames("Другой чтец", "Другая запись о здравии", ""),
        ),
    )

    @Test
    fun `free name edit stays in its section and preserves order and punctuation`() {
        val text = "Запись В,\n  Запись А, Запись В,"
        val edited = document.editFreeNames(slava = 2, blockId = "names", text = text)

        assertEquals(document.sections[0], edited.sections[0]) // The same block ID in another Slava is not changed.
        assertEquals(document.sections[2], edited.sections[2])
        assertEquals(listOf("heading", "names", "prayer", "health"), edited.sections[1].blocks.map { it.id })
        assertEquals(PominBlock.Names("names", text), edited.sections[1].blocks[1])
        assertEquals(document.sections[1].blocks[0], edited.sections[1].blocks[0])
        assertEquals(document.sections[1].blocks[2], edited.sections[1].blocks[2])
        assertEquals(document.sections[1].blocks[3], edited.sections[1].blocks[3])
        assertSame(document.readerNames, edited.readerNames)
    }

    @Test
    fun `only free name blocks can be changed and they may be emptied`() {
        assertThrows(IllegalArgumentException::class.java) { document.editFreeNames(2, "prayer", "Другое") }
        assertThrows(IllegalArgumentException::class.java) { document.editFreeNames(2, "health", "Другое") }
        assertThrows(IllegalArgumentException::class.java) { document.editFreeNames(4, "names", "Другое") }
        val edited = document.editFreeNames(1, "names", "")
        assertEquals(listOf(PominBlock.Names("names", "")), edited.sections[0].blocks)
    }

    @Test
    fun `replacement changes a single reader number and both independent lines in one document`() {
        val updated = document.replaceReader(5, "Новый чтец", " Запись 1,\nЗапись 2 ", "Запись 3,")

        assertEquals(document.readerNames.keys, updated.readerNames.keys)
        assertEquals("Новый чтец", updated.readerAt(5).line(PominList.Roster))
        assertEquals(" Запись 1,\nЗапись 2 ", updated.readerAt(5).line(PominList.Health))
        assertEquals("Запись 3,", updated.readerAt(5).line(PominList.Repose))
        assertEquals(document.readerAt(20), updated.readerAt(20))
        assertEquals("Старый чтец", document.readerAt(5).displayName)
        assertSame(document.sections, updated.sections)
    }

    @Test
    fun `replacement requires answers to both lines but accepts intentionally empty answers`() {
        assertThrows(IllegalArgumentException::class.java) { document.replaceReader(5, "Имя", null, "Запись") }
        assertThrows(IllegalArgumentException::class.java) { document.replaceReader(5, "Имя", "Запись", null) }
        assertThrows(IllegalArgumentException::class.java) { document.replaceReader(5, "Имя", "Запись", "  ") }
        assertThrows(IllegalArgumentException::class.java) { document.replaceReader(5, "  ", "", "") }
        assertEquals(PominReaderNames("Имя", "", "Запись"), document.replaceReader(5, "Имя", "", "Запись").readerAt(5))
        assertEquals(PominReaderNames("Имя", "Запись", ""), document.replaceReader(5, "Имя", "Запись", "").readerAt(5))
        assertEquals(PominReaderNames("Имя", "", ""), document.replaceReader(5, "Имя", "", "").readerAt(5))
    }

    @Test
    fun `editing both prayer lines keeps the current reader and other slots`() {
        val updated = document.editReaderLines(5, "Другой список", "")
        assertEquals(PominReaderNames("Старый чтец", "Другой список", ""), updated.readerAt(5))
        assertEquals(document.readerAt(20), updated.readerAt(20))
        assertSame(document.sections, updated.sections)
    }

    @Test
    fun `sparse reader slots are rendered empty until filled and stay in the valid range`() {
        assertFalse(document.readerNames.containsKey(1))
        assertEquals(PominReaderNames("", "", ""), document.readerAt(1))
        val filled = document.replaceReader(1, "Имя", "", "")
        assertEquals(setOf(1, 5, 20), filled.readerNames.keys)
        assertThrows(IllegalArgumentException::class.java) { document.readerAt(0) }
        assertThrows(IllegalArgumentException::class.java) { document.replaceReader(21, "Имя", "", "") }
    }
}
