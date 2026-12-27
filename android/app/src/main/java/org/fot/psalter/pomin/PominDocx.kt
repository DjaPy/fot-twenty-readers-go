package org.fot.psalter.pomin

import java.text.Normalizer

/** Offline importer for the structured Word template of the full Pomin, not a general Word reader. */
object PominDocx {
    fun decode(bytes: ByteArray, title: String): PominDocument {
        require(title.isNotBlank()) { "У помина должно быть название." }
        val (root, numbering) = PominDocxPackage.read(bytes)
        checkLayout(root.isWord("document"))
        val body = root.word("body")
        body.onlyWordChildren("p", "tbl", "sectPr")
        val section = body.optionalWord("sectPr")
        checkLayout(section == null || body.children.last() == section)
        val blocks = body.children.mapNotNull { node ->
            when {
                node.isWord("tbl") -> Table(node)
                node.isWord("p") -> paragraph(node).takeUnless { it.text.isBlank() && it.numbering == null }
                else -> null
            }
        }
        // The Word file uses blank paragraphs for page layout, not as reading content. Require the
        // remaining body structure rather than guessing which texts and tables belong to each Slava.
        checkLayout(blocks.size == 13)
        fun p(index: Int) = blocks[index] as? Paragraph ?: badLayout()
        fun t(index: Int) = (blocks[index] as? Table)?.node ?: badLayout()
        val opening = p(0)
        val openingContinuation = (1..5).map(::p)
        val health = p(6)
        val nested = p(8)
        val nestedContinuation = p(9)
        val repose = p(10)
        val closing = p(12)
        val headings = listOf(opening, health, nested, repose)
        checkLayout((openingContinuation + nestedContinuation + closing).all { it.numbering == null })
        val numId = opening.numbering?.id ?: badLayout()
        checkLayout(headings.map { it.numbering } == listOf(0, 0, 1, 0).map { Numbering(numId, it) })
        verifyNumbering(numbering, numId)

        val (openingPrayer, openingTail) = splitAtColon(opening.text)
        checkLayout(hasPrefix(openingPrayer, "спаси господи", allowComma = true))
        checkLayout(hasPrefix(health.text, "о здравии") && health.text.endsWith(':') && health.text.count { it == ':' } == 1)
        checkLayout(hasPrefix(nested.text, "спаси господи", allowComma = true))
        checkLayout(hasPrefix(repose.text, "упокой, господи", allowComma = true) &&
            repose.text.endsWith(':') && repose.text.count { it == ':' } == 1)
        val (openingNames, sharedPrayer) = splitOpeningTail(openingTail)

        val healthCells = tableCells(t(7), 31)
        val reposeCells = tableCells(t(11), 32)
        val roster = slots(healthCells.subList(0, 20), oneCellPerReader = true)
        val otherHealth = healthCells.subList(20, 50)
        checkLayout(otherHealth.none { slotMarks.containsMatchIn(it) || ':' in it })
        val readerHealth = slots(healthCells.drop(50))
        val otherRepose = reposeNames(reposeCells.take(55))
        val readerRepose = slots(reposeCells.drop(55))

        return PominDocument(
            title = title,
            sections = listOf(
                PominSection(1, listOf(
                    PominBlock.Text("opening", "1. $openingPrayer"),
                    PominBlock.Names("opening-names", openingNames),
                    PominBlock.Text("opening-prayers", (listOf(sharedPrayer) + openingContinuation.map { it.text }).joinToString("\n")),
                )),
                PominSection(2, listOf(
                    PominBlock.Text("health-prayer", "2. ${health.text}"),
                    PominBlock.Slots("reader-roster", PominList.Roster),
                    PominBlock.Names("other-health-0", namesByRow(otherHealth)),
                    PominBlock.Slots("reader-health", PominList.Health),
                    PominBlock.Text("part-2-1", "2.1 ${nested.text}\n${nestedContinuation.text}"),
                )),
                PominSection(3, listOf(PominBlock.Text("repose-prayer", "3. ${repose.text}")) + otherRepose + listOf(
                    PominBlock.Slots("reader-repose", PominList.Repose),
                    PominBlock.Text("closing-prayer", closing.text),
                )),
            ),
            readerNames = PominReaderNumbers.associateWith { PominReaderNames(roster[it - 1], readerHealth[it - 1], readerRepose[it - 1]) },
        )
    }

    private sealed interface BodyBlock
    private data class Paragraph(val text: String, val numbering: Numbering?) : BodyBlock
    private data class Table(val node: PominDocxNode) : BodyBlock
    private data class Numbering(val id: Int, val level: Int)

    private fun paragraph(node: PominDocxNode): Paragraph {
        node.onlyWordChildren("pPr", "r")
        val numbering = node.optionalWord("pPr")?.optionalWord("numPr")?.let { properties ->
            properties.onlyWordChildren("ilvl", "numId")
            Numbering(properties.word("numId").intValue(), properties.word("ilvl").intValue())
        }
        val text = buildString {
            for (run in node.words("r")) {
                run.onlyWordChildren("rPr", "t", "tab", "br", "cr", "noBreakHyphen", "softHyphen", "lastRenderedPageBreak")
                for (item in run.children) {
                    when (item.name) {
                        "t" -> {
                            checkLayout(item.children.isEmpty())
                            append(item.text)
                        }
                        "tab" -> append('\t')
                        "br", "cr" -> append('\n')
                        "noBreakHyphen" -> append('\u2011')
                        "softHyphen" -> append('\u00AD')
                    }
                }
            }
        }
        return Paragraph(text.trim(), numbering)
    }

    private fun verifyNumbering(numbering: PominDocxNode, id: Int) {
        checkLayout(numbering.isWord("numbering") && id > 0)
        val instance = numbering.words("num").singleOrNull { it.wordAttribute("numId")?.toIntOrNull() == id }
            ?: badLayout()
        instance.onlyWordChildren("abstractNumId") // No overrides or renumbering in this template.
        val abstractId = instance.word("abstractNumId").intValue()
        val definition = numbering.words("abstractNum").singleOrNull {
            it.wordAttribute("abstractNumId")?.toIntOrNull() == abstractId
        } ?: badLayout()
        listOf("%1.", "%1.%2").forEachIndexed { index, expected ->
            val level = definition.words("lvl").singleOrNull { it.wordAttribute("ilvl")?.toIntOrNull() == index }
                ?: badLayout()
            checkLayout(level.word("start").intValue() == 1 && level.word("numFmt").wordAttribute("val") == "decimal" &&
                level.word("lvlText").wordAttribute("val") == expected && level.optionalWord("lvlRestart") == null &&
                level.optionalWord("isLgl") == null)
        }
    }

    private fun PominDocxNode.intValue() = wordAttribute("val")?.toIntOrNull() ?: badLayout()

    private fun tableCells(table: PominDocxNode, rowCount: Int): List<String> {
        table.onlyWordChildren("tblPr", "tblGrid", "tr")
        checkLayout(table.optionalWord("tblPr")?.optionalWord("bidiVisual") == null)
        val grid = table.word("tblGrid")
        grid.onlyWordChildren("gridCol", "tblGridChange")
        checkLayout(grid.words("gridCol").size == 5)
        val rows = table.words("tr")
        checkLayout(rows.size == rowCount)
        return rows.flatMap { row ->
            row.onlyWordChildren("trPr", "tc")
            val rowProperties = row.optionalWord("trPr")
            checkLayout(rowProperties?.optionalWord("gridBefore") == null && rowProperties?.optionalWord("gridAfter") == null)
            val cells = row.words("tc")
            checkLayout(cells.size == 5)
            cells.map { cell ->
                cell.onlyWordChildren("tcPr", "p")
                val properties = cell.optionalWord("tcPr")
                checkLayout(listOf("gridSpan", "hMerge", "vMerge").all { properties?.optionalWord(it) == null })
                val paragraphs = cell.words("p").map(::paragraph)
                checkLayout(paragraphs.isNotEmpty() && paragraphs.all { it.numbering == null })
                paragraphs.map { it.text }.filter { it.isNotBlank() }.joinToString("\n")
            }
        }
    }

    private val slotMarks = Regex("(?<![^\\s\\p{Z}])([0-9]+)\\.(?=[\\s\\p{Z}]|$)")

    // There may be several cells in one record, or the next record can start mid-row. Never use
    // the row number to assign a record. Each number must appear once and at the start of its cell.
    private fun slots(cells: List<String>, oneCellPerReader: Boolean = false): List<String> {
        val starts = cells.mapIndexedNotNull { index, text ->
            val marks = slotMarks.findAll(text).toList()
            if (marks.isEmpty()) return@mapIndexedNotNull null
            val mark = marks.singleOrNull() ?: badLayout()
            checkLayout(mark.range.first == 0)
            val digits = mark.groupValues[1]
            val number = digits.toIntOrNull() ?: badLayout()
            checkLayout(digits == number.toString())
            SlotStart(index, number, mark.range.last + 1)
        }
        checkLayout(starts.map { it.number } == PominReaderNumbers.toList() && starts.first().cell == 0)
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1)?.cell ?: cells.size
            val first = cells[start.cell].substring(start.prefixLength).trim()
            if (oneCellPerReader) checkLayout(end == start.cell + 1 && first.isNotBlank())
            (listOf(first) + cells.subList(start.cell + 1, end)).filter { it.isNotBlank() }.joinToString(" ")
        }
    }

    private data class SlotStart(val cell: Int, val number: Int, val prefixLength: Int)

    private fun reposeNames(cells: List<String>): List<PominBlock> {
        checkLayout(cells.none { slotMarks.containsMatchIn(it) })
        // 0-based cell positions. The first fixed heading spans four cells in row 2; subsequent
        // headings are each in one cell. Validate the colons instead of guessing by word count.
        val headings = listOf(5..8, 25..25, 31..31, 38..38, 45..45)
        checkLayout(cells.indices.filter { ':' in cells[it] } == headings.map { it.last })
        return buildList {
            var cursor = 0
            var carry = ""
            for (heading in headings) {
                add(PominBlock.Names("other-repose-$size", namesByRow(cells.subList(cursor, heading.first), cursor, carry)))
                val text = cells.slice(heading).joinToString(" ")
                val (label, followingNames) = splitAtColon(text)
                add(PominBlock.Text("other-repose-$size", label))
                carry = followingNames
                cursor = heading.last + 1
            }
            add(PominBlock.Names("other-repose-$size", namesByRow(cells.drop(cursor), cursor, carry)))
        }
    }

    private fun namesByRow(cells: List<String>, offset: Int = 0, carry: String = ""): String {
        val pieces = cells.mapIndexed { index, text -> (offset + index) / 5 to text }
        val rows = (listOf((offset - 1) / 5 to carry) + pieces).filter { it.second.isNotBlank() }.groupBy { it.first }
        checkLayout(rows.isNotEmpty())
        return rows.values.joinToString("\n") { row -> row.joinToString(" ") { it.second } }
    }

    private fun splitAtColon(text: String): Pair<String, String> {
        val colon = text.indexOf(':')
        checkLayout(colon > 0 && colon == text.lastIndexOf(':'))
        return text.substring(0, colon + 1) to text.substring(colon + 1).trim()
    }

    private val whitespace = Regex("[\\s\\p{Z}]+")

    private fun hasPrefix(text: String, prefix: String, allowComma: Boolean = false): Boolean {
        val folded = Normalizer.normalize(text.lowercase().withoutStress(), Normalizer.Form.NFC)
            .replace(whitespace, " ")
        return folded.startsWith("$prefix ") || folded.startsWith("$prefix:") || (allowComma && folded.startsWith("$prefix,"))
    }

    private fun splitOpeningTail(text: String): Pair<String, String> {
        // The names and the shared prayer suffix live in the same paragraph, sometimes in the
        // same Word run. Locate the public liturgical phrase without slicing by any private name.
        val suffix = Regex("со[\\s\\p{Z}]+сродниками[\\s\\p{Z}]+и[\\s\\p{Z}]+чадами[\\s\\p{Z}]+их\\.$")
        val folded = text.map(Char::lowercaseChar).joinToString("").withoutStress()
        val match = suffix.find(folded) ?: badLayout()
        checkLayout(match.range.first > 0 && folded[match.range.first - 1].isWhitespace())
        var start = 0
        var index = 0
        while (index < match.range.first) {
            if (text[start++] !in "\u0300\u0301") index++
        }
        while (start < text.length && text[start] in "\u0300\u0301") start++
        return text.substring(0, start).trimEnd() to text.substring(start)
    }

    private fun String.withoutStress() = filterNot { it in "\u0300\u0301" }
    private fun checkLayout(condition: Boolean) { if (!condition) badLayout() }
    private fun badLayout(): Nothing = throw IllegalArgumentException(PominDocxLayoutError)
}
