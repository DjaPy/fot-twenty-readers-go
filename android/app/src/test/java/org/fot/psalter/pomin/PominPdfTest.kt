package org.fot.psalter.pomin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PominPdfTest {
    @Test fun `retains every token and all three independently numbered lists`() {
        val pages = syntheticPages()
        val decoded = decodePages(pages, "Тест")
        assertEquals("Тест", decoded.title)
        assertEquals(listOf(1, 2, 3), decoded.sections.map { it.slava })
        assertEquals((1..20).toSet(), decoded.readerNames.keys)
        for (reader in 1..20) {
            assertEquals(PominReaderNames(
                "Чте́ц-$reader",
                "Проба-ж-$reader" + if (reader == 20) "\nЕщё-ж" else "",
                "Проба-у-$reader" + when (reader) {
                    10 -> "\nПеренос 02.01"
                    20 -> "\nЕщё-у"
                    else -> ""
                },
            ), decoded.readerAt(reader))
        }
        assertEquals(listOf(PominList.Roster, PominList.Health), decoded.sections[1].blocks.filterIsInstance<PominBlock.Slots>().map { it.list })
        assertEquals(listOf(PominList.Repose), decoded.sections[2].blocks.filterIsInstance<PominBlock.Slots>().map { it.list })
        val allBlocks = decoded.sections.flatMap { it.blocks }
        val reconstructed = allBlocks.joinToString(" ") { block ->
            when (block) {
                is PominBlock.Text -> block.text
                is PominBlock.Names -> block.text
                is PominBlock.Slots -> (1..20).joinToString(" ") { "$it. ${decoded.readerAt(it).line(block.list)}" }
            }
        }
        fun compact(text: String) = text.replace(Regex("[\\s\\p{Z}]+"), " ").trim()
        assertEquals(compact(pages.joinToString(" ")), compact(reconstructed))
        assertEquals("1. Спаси́ Господи учебный текст:", allBlocks.first().let { (it as PominBlock.Text).text })
        assertTrue(allBlocks.filterIsInstance<PominBlock.Text>().any { it.text.startsWith("2.1 Спаси Господи") })
        val editable = decoded.sections[2].blocks.filterIsInstance<PominBlock.Names>().first { "Вставка-10" in it.text }
        val edited = decoded.editFreeNames(3, editable.id, "Заме́на")
        assertFalse(edited.sections[2].blocks.filterIsInstance<PominBlock.Names>().any { "Вставка-10" in it.text })
        assertTrue(edited.sections[2].blocks.filterIsInstance<PominBlock.Text>().any { it.text == "Учебная рубрика:" })
        assertEquals(decoded.readerNames, edited.readerNames)
    }

    @Test fun `rejects duplicate missing reordered or disguised reader numbers`() {
        val pages = syntheticPages()
        val broken = listOf(
            pages.replaceLine(0, 17, "1. Чтец 3. Чтец 2. Чтец 4. Чтец 5. Чтец"),
            pages.replaceLine(1, 0, "1. Повтор"),
            pages.replaceLine(2, 32, "Пропуск номера"),
            pages.replaceLine(3, 7, "11. Лишний 21. Номер"),
            pages.replaceLine(3, 7, "11. Лишний ２１. Номер"),
            pages.replaceLine(0, 31, "Начало 1. Смешано"),
            pages.replaceLine(0, 29, "1. Ложное начало списка"),
        )
        broken.forEach { assertEquals(PominPdfLayoutError, assertThrows(IllegalArgumentException::class.java) {
            decodePages(it, "Тест")
        }.message) }
    }

    @Test fun `rejects scan oversized text and unknown layout`() {
        val pages = syntheticPages()
        assertEquals(PominPdfMissingTextError, assertThrows(IllegalArgumentException::class.java) {
            decodePages(List(4) { "\n\t " }, "Тест")
        }.message)
        assertEquals(PominPdfLimitError, assertThrows(IllegalArgumentException::class.java) {
            decodePages(pages.replaceLine(0, 1, " ".repeat(PominPdfPageTextLimit + 1)), "Тест")
        }.message)
        listOf(
            pages.dropLast(1),
            listOf(pages[0], pages[2], pages[1], pages[3]),
            pages.replaceLine(0, 16, "2. Чужой раздел:"),
            pages.replaceLine(2, 0, "2.2 Спаси Господи и помилуй всех православных христиан, учебный текст"),
            pages.replaceLine(3, 18, "Постороннее завершение"),
            pages.replaceLine(0, 6, "Символ без Юникода: \uFFFD"),
            pages.replaceLine(2, 20, "Нераспознанный блок без границы"),
        ).forEach { assertEquals(PominPdfLayoutError, assertThrows(IllegalArgumentException::class.java) {
            decodePages(it, "Тест")
        }.message) }
    }

    private fun List<String>.replaceLine(page: Int, row: Int, replacement: String) = toMutableList().apply {
        this[page] = this[page].lines().toMutableList().apply { this[row] = replacement }.joinToString("\n")
    }

    private fun syntheticPages(): List<String> = listOf(
        buildList {
            add("1. Спаси́ Господи учебный текст: Проба-А")
            repeat(4) { add("Проба-А-$it") }
            add("Учебная молитва со сродниками и чадами их.")
            repeat(9) { add("Строка первой молитвы №$it") }
            add("Аминь.")
            add("2. О здравии и спасении рабов Твои́х:")
            addAll((1..20).chunked(5).map { row -> row.joinToString("\u00a0 ") { "$it.\u00a0Чте́ц-$it" } })
            repeat(10) { add("Проба-З-$it") }
            add("1. Проба-ж-1")
        },
        (2..20).map { "$it. Проба-ж-$it" } + "Ещё-ж",
        buildList {
            add("2.1 Спаси Господи и помилуй всех православных христиан, учебный текст")
            repeat(8) { add("Строка второй молитвы №$it") }
            add("3. Упокои\u0306, Господи, души усопших раб Твоих:")
            repeat(21) { add(if (it in setOf(10, 14, 15, 16, 18)) "Учебная рубрика: Вставка-$it" else "Проба-У-$it") }
            addAll((1..3).map { "$it. Проба-у-$it" })
        },
        (4..20).map { (if (it == 11) "Перенос 02.01 " else "") + "$it. Проба-у-$it" } + listOf(
            "Ещё-у",
            "и всех православных христиан, даруя им учебный текст",
            "Граница заключительной молитвы",
            "наслаждение. (Поклон)",
        ),
    ).map { it.joinToString("\n") }
}
