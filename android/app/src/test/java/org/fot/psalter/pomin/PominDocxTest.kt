package org.fot.psalter.pomin

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PominDocxTest {
    @Test fun importsIndependentListsAndPreservesCellParagraphOrder() {
        val doc = PominDocx.decode(docx(), "Тестовый помин")
        assertEquals("Тестовый помин", doc.title)
        assertEquals(listOf(1, 2, 3), doc.sections.map { it.slava })
        assertEquals((1..20).toList(), doc.readerNames.keys.toList())
        assertEquals(listOf(PominList.Roster, PominList.Health, PominList.Repose), doc.sections.flatMap { section ->
            section.blocks.filterIsInstance<PominBlock.Slots>().map { it.list }
        })
        assertEquals("Синтетика-16", doc.readerAt(16).displayName)
        assertEquals("Здравие-16 Ж-16-А Ж-16-Б\nЖ-16-В Ж-16-Г Ж-16-Д", doc.readerAt(16).health)
        assertEquals("Упокоение-19 У-19-А У-19-Б У-19-В У-19-Г", doc.readerAt(19).repose)
        assertEquals("Здравие-20 Последнее-Ж", doc.readerAt(20).health)
        assertEquals("Упокоение-20 Последнее-У", doc.readerAt(20).repose)
        assertEquals("", doc.readerAt(2).repose) // Explicitly numbered empty record.
        assertEquals("1. Спаси́ Го́споди тестовых:", (doc.sections[0].blocks[0] as PominBlock.Text).text)
        assertEquals("Те́ст & Образец", (doc.sections[0].blocks[1] as PominBlock.Names).text)
        assertTrue((doc.sections[0].blocks[2] as PominBlock.Text).text.startsWith("со сро́дниками и ча́дами и́х.\n"))
        val nested = doc.sections[1].blocks.last() as PominBlock.Text
        assertEquals("part-2-1", nested.id)
        assertEquals("2.1 Спаси Господи — отдельное прошение.\nПродолжение\tпрошения.", nested.text)
        assertEquals("Фиксированное название категории усопших:", (doc.sections[2].blocks[2] as PominBlock.Text).text)
        assertEquals("Условное-Вместе Условное-Имя", (doc.sections[2].blocks[3] as PominBlock.Names).text)
        val changed = doc.editFreeNames(3, "other-repose-2", "Заменяемый текст")
        assertEquals(doc.sections[2].blocks[2], changed.sections[2].blocks[2])
        assertEquals("Заменяемый текст", (changed.sections[2].blocks[3] as PominBlock.Names).text)
    }

    @Test fun rejectsMissingDuplicateAndEmbeddedReaderMarkers() {
        for (document in listOf(
            document().replace("16. Здравие-16", "Здравие-16"),
            document().replace("16. Здравие-16", "15. Здравие-16"),
            document().replace("16. Здравие-16", "Лишний текст 16. Здравие-16"),
            document().replace("16. Здравие-16", "16. Здравие-16 17. Лишний текст"),
        )) expectRejected(docx(document))
    }

    @Test fun rejectsMissingListBoundaryAndTableWithMergedCells() {
        expectRejected(docx(document().replace("Метка:", "Метка")))
        expectRejected(docx(document().replaceFirst("<w:tc>", "<w:tc><w:tcPr><w:gridSpan w:val=\"2\"/></w:tcPr>")))
        expectRejected(docx(document().replaceFirst("<w:tbl>", "<w:tbl><w:tr/>")))
    }

    @Test fun rejectsWrongAutoNumberingAndIncompleteBody() {
        expectRejected(docx(numbering = numbering().replace("%1.%2", "%2.")))
        expectRejected(docx(document().replace("w:val=\"1\"/><w:numId", "w:val=\"0\"/><w:numId")))
        expectRejected(docx(document().replace(paragraph("Завершающая молитва."), "")))
        expectRejected(docx(document().replace("со сро́дниками и ча́дами и́х.", "Общая молитва заменена.")))
    }

    @Test fun rejectsInvalidZipAndBlockedOrMislabelledXml() {
        expectRejected("plain text".encodeToByteArray())
        expectRejected(docx().dropLast(22).toByteArray())
        expectRejected(docx("<!DOCTYPE w:document [<!ENTITY synthetic 'SYNTHETIC_VALUE'>]>" + document()))
        expectRejected(docx(document().replaceFirst("Те́ст &amp;", "&synthetic;")))
        expectRejected(docx(document().replace("Завершающая молитва.", "<SYNTHETIC_VALUE>")))
        expectRejected(docx(contentTypes = contentTypes().replace("document.main+xml", "macroEnabled.main+xml")))
        assertEquals("Тестовый", PominDocx.decode(docx(ignoredEntries = mapOf("word/settings.xml" to "not XML")), "Тестовый").title)
    }

    @Test fun boundsKnownPartsUnknownEntriesAggregateAndXmlDepth() {
        expectRejected(docx("<!--${"a".repeat(2 * 1024 * 1024)}-->" + document()))
        expectRejected(docx(ignoredEntries = mapOf("word/large.bin" to "a".repeat(8 * 1024 * 1024 + 1))))
        val fragment = "b".repeat(7 * 1024 * 1024)
        expectRejected(docx(ignoredEntries = (1..4).associate { "word/large-$it.bin" to fragment }))
        val deep = "<w:rPr>" + "<w:color>".repeat(65) + "</w:color>".repeat(65) + "</w:rPr>"
        expectRejected(docx(document().replaceFirst("<w:r>", "<w:r>$deep")))
    }

    private fun expectRejected(bytes: ByteArray) {
        try {
            PominDocx.decode(bytes, "Тестовый помин")
            throw AssertionError("Invalid DOCX accepted")
        } catch (e: IllegalArgumentException) {
            assertFalse(e.message.orEmpty().contains("SYNTHETIC_VALUE"))
            assertTrue(e.cause == null)
            assertTrue(e.message.orEmpty().isNotBlank())
        }
    }

    private fun document(): String {
        val health = MutableList(155) { "" }
        val repose = MutableList(160) { "" }
        for (n in 1..20) health[n - 1] = paragraph("$n. Синтетика-$n")
        health[20] = paragraph("Другие-Ж1") + paragraph("Другие-Ж2")
        health[21] = paragraph("Другие-Ж3")
        for (n in 1..20) {
            val start = 50 + (n - 1) * 5 + if (n in 16..18 || n == 20) 1 else 0
            health[start] = paragraph("$n. Здравие-$n")
        }
        listOf("А", "Б", "Г", "Д").forEachIndexed { i, s -> health[127 + i] = paragraph("Ж-16-$s") }
        health[128] += paragraph("Ж-16-В")
        health[154] = paragraph("Последнее-Ж")
        repose[0] = paragraph("Другие-У1") + paragraph("Другие-У2")
        repose[1] = paragraph("Другие-У3")
        listOf("Фиксированное", "название", "категории", "усопших: Условное-Вместе").forEachIndexed { i, s ->
            repose[5 + i] = paragraph(s)
        }
        repose[9] = paragraph("Условное-Имя")
        for (index in listOf(25, 31, 38, 45)) {
            repose[index] = paragraph("Метка:")
            repose[index + 1] = paragraph("Другие-У-$index")
        }
        for (n in 1..20) {
            val shift = when (n) { in 1..5 -> 0; in 6..11 -> 1; in 12..15 -> 2; in 16..18 -> 3; else -> 4 }
            val content = if (n == 2) "$n." else "$n. Упокоение-$n"
            repose[55 + (n - 1) * 5 + shift] = paragraph(content)
        }
        listOf("А", "Б", "В", "Г").forEachIndexed { i, s -> repose[150 + i] = paragraph("У-19-$s") }
        repose[159] = paragraph("Последнее-У")
        return """<w:document xmlns:w="$Word"><w:body>""" +
            paragraph("Спаси́ Го́споди тестовых: Те́ст &amp; Образец со сро́дниками и ча́дами и́х.", 0) +
            (1..5).joinToString("") { paragraph("Начальная молитва $it") } + "<w:p/>" +
            paragraph("О здра́вии тестовых:", 0) + table(health) + "<w:p/>" +
            paragraph("Спаси Господи — отдельное прошение.", 1) +
            "<w:p><w:r><w:t>Продолжение</w:t><w:tab/><w:t>прошения.</w:t></w:r></w:p>" +
            paragraph("Упоко́й, Го́споди, тестовых:", 0) + table(repose) + paragraph("Завершающая молитва.") +
            "<w:sectPr/></w:body></w:document>"
    }

    private fun paragraph(text: String, level: Int? = null): String {
        val numPr = if (level == null) "" else
            """<w:pPr><w:numPr><w:ilvl w:val="$level"/><w:numId w:val="7"/></w:numPr></w:pPr>"""
        return "<w:p>$numPr<w:r><w:t>$text</w:t></w:r></w:p>"
    }

    private fun table(cells: List<String>): String = "<w:tbl><w:tblGrid>${"<w:gridCol/>".repeat(5)}</w:tblGrid>" +
        cells.chunked(5).joinToString("") { cellsInRow ->
            "<w:tr>" + cellsInRow.joinToString("") { "<w:tc>${it.ifBlank { "<w:p/>" }}</w:tc>" } + "</w:tr>"
        } + "</w:tbl>"

    private fun numbering() = """<w:numbering xmlns:w="$Word">
        <w:abstractNum w:abstractNumId="12">
            <w:lvl w:ilvl="0"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1."/></w:lvl>
            <w:lvl w:ilvl="1"><w:start w:val="1"/><w:numFmt w:val="decimal"/><w:lvlText w:val="%1.%2"/></w:lvl>
        </w:abstractNum><w:num w:numId="7"><w:abstractNumId w:val="12"/></w:num></w:numbering>"""

    private fun contentTypes() = """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Override PartName="/word/document.xml" ContentType="${Mime}document.main+xml"/>
        <Override PartName="/word/numbering.xml" ContentType="${Mime}numbering+xml"/>
    </Types>"""

    private fun docx(
        document: String = document(),
        numbering: String = numbering(),
        contentTypes: String = contentTypes(),
        ignoredEntries: Map<String, String> = emptyMap(),
    ): ByteArray {
        val parts = mapOf("word/document.xml" to document, "word/numbering.xml" to numbering, "[Content_Types].xml" to contentTypes)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, content) in parts + ignoredEntries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.encodeToByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val Word = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
        const val Mime = "application/vnd.openxmlformats-officedocument.wordprocessingml."
    }
}
