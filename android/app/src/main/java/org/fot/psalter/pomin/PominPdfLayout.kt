package org.fot.psalter.pomin

import java.text.Normalizer

internal const val PominPdfPageCount = 4
internal const val PominPdfPageTextLimit = 32 * 1024
internal const val PominPdfLimitError = "Превышен допустимый размер PDF или его текста."
internal const val PominPdfLayoutError = "Структура PDF не соответствует шаблону полного помина."
internal const val PominPdfMissingTextError = "В каждой странице PDF должен быть доступен текст. Скан не поддерживается."

/** Parses the four-page, text-layer template in PDFBox content-stream order. No OCR or reordering. */
internal fun decodePages(pages: List<String>, title: String): PominDocument {
    checkPdfLayout(pages.size == PominPdfPageCount)
    require(pages.all { it.length <= PominPdfPageTextLimit }) { PominPdfLimitError }
    require(pages.none { it.isBlank() }) { PominPdfMissingTextError }
    checkPdfLayout(pages.none { page -> page.any { (it.isISOControl() && it !in "\r\n\t") || it == '\uFFFD' } })
    val lines = pages.map { it.lineSequence().map(String::trim).filter(String::isNotEmpty).toList() }
    // These are PDFBox line counts, not PDFKit line counts: PDFBox merges a few short lines
    // in the first Slava but keeps all of its words in source order.
    checkPdfLayout(lines.map(List<String>::size) == listOf(32, 20, 34, 21))
    val (one, two, three, four) = lines

    val (openingPrayer, openingNames) = splitPdfHeading(one[0])
    checkPdfLayout(pdfFold(openingPrayer).startsWith("1. спаси господи ") && openingNames.isNotEmpty())
    checkPdfLayout(pdfFold(one[5]).endsWith(" со сродниками и чадами их.") && pdfFold(one[15]) == "аминь.")
    checkPdfLayout(pdfFold(one[16]) == "2. о здравии и спасении рабов твоих:")
    checkPdfLayout(pdfFold(three[0]).startsWith("2.1 спаси господи и помилуй всех православных христиан,"))
    checkPdfLayout(pdfFold(three[9]) == "3. упокой, господи, души усопших раб твоих:")
    checkPdfLayout(pdfFold(four[18]).startsWith("и всех православных христиан, даруя им ") &&
        pdfFold(four[20]).endsWith(" (поклон)"))

    // Verify the complete marker layout, even outside the three reader lists. The fourth and
    // twentieth entries, for example, must never be inferred from a visual row/column index.
    checkPdfMarkers(one, (17..20).associateWith { row ->
        ((row - 17) * 5 + 1..(row - 16) * 5).map { "$it." }
    } + mapOf(0 to listOf("1."), 16 to listOf("2."), 31 to listOf("1.")))
    checkPdfMarkers(two, (0..18).associateWith { listOf("${it + 2}.") })
    checkPdfMarkers(three, mapOf(9 to listOf("3.")) + (31..33).associateWith { listOf("${it - 30}.") })
    checkPdfMarkers(four, (0..16).associateWith { listOf("${it + 4}.") })

    val roster = pdfSlots(one.subList(17, 21))
    checkPdfLayout(roster.all { it.isNotBlank() })
    val health = pdfSlots(one.drop(31) + two)
    val repose = pdfSlots(three.drop(31) + four.take(18))
    val healthNames = one.subList(21, 31)
    val reposeNames = three.subList(10, 31)
    checkPdfLayout(healthNames.none { ':' in it } &&
        reposeNames.indices.filter { ':' in reposeNames[it] } == listOf(10, 14, 15, 16, 18))

    val result = PominDocument(
        title = title,
        sections = listOf(
            PominSection(1, listOf(
                PominBlock.Text("opening", openingPrayer),
                PominBlock.Names("opening-names", (listOf(openingNames) + one.subList(1, 5)).joinToString("\n")),
                PominBlock.Text("opening-prayers", one.subList(5, 16).joinToString("\n")),
            )),
            PominSection(2, listOf(
                PominBlock.Text("health-prayer", one[16]),
                PominBlock.Slots("reader-roster", PominList.Roster),
                PominBlock.Names("other-health-0", healthNames.joinToString("\n")),
                PominBlock.Slots("reader-health", PominList.Health),
                PominBlock.Text("part-2-1", three.take(9).joinToString("\n")),
            )),
            PominSection(3, listOf(PominBlock.Text("repose-prayer", three[9])) +
                pdfFreeNames("other-repose", reposeNames) + listOf(
                    PominBlock.Slots("reader-repose", PominList.Repose),
                    PominBlock.Text("closing-prayer", four.drop(18).joinToString("\n")),
                )),
        ),
        readerNames = PominReaderNumbers.associateWith { PominReaderNames(roster[it - 1], health[it - 1], repose[it - 1]) },
    )
    checkPdfLayout(pdfReadingText(result).pdfSingleSpaces() == lines.flatten().joinToString(" ").pdfSingleSpaces())
    return result
}

private val pdfSpace = Regex("[\\s\\p{Z}]+")
// Match numbered slots, not dotted dates or the independently validated 2.1 heading.
private val pdfNumber = Regex("(?<![^\\s\\p{Z}])\\p{Nd}+\\.(?=[\\s\\p{Z}]|$)")

private fun checkPdfLayout(condition: Boolean) = require(condition) { PominPdfLayoutError }

private fun String.pdfSingleSpaces() = replace(pdfSpace, " ").trim()

private fun pdfFold(text: String) = Normalizer.normalize(
    Normalizer.normalize(text, Normalizer.Form.NFD).filterNot { it in "\u0300\u0301" }.lowercase(),
    Normalizer.Form.NFC,
).pdfSingleSpaces()

private fun splitPdfHeading(line: String): Pair<String, String> {
    val colon = line.indexOf(':')
    checkPdfLayout(colon > 0 && colon == line.lastIndexOf(':'))
    return line.substring(0, colon + 1) to line.substring(colon + 1).trim()
}

private fun checkPdfMarkers(lines: List<String>, expected: Map<Int, List<String>>) {
    lines.forEachIndexed { row, line ->
        // A new reader can start mid-line after a continuation of the previous entry.
        checkPdfLayout(pdfNumber.findAll(line).map { it.value }.toList() == expected[row].orEmpty())
    }
}

private fun pdfSlots(lines: List<String>): List<String> {
    val text = lines.joinToString("\n")
    val marks = pdfNumber.findAll(text).toList()
    checkPdfLayout(marks.map { it.value } == PominReaderNumbers.map { "$it." } && marks.first().range.first == 0)
    return marks.mapIndexed { index, mark ->
        text.substring(mark.range.last + 1, marks.getOrNull(index + 1)?.range?.first ?: text.length).trim()
    }
}

private fun pdfFreeNames(prefix: String, lines: List<String>): List<PominBlock> = buildList {
    val pending = mutableListOf<String>()
    for (line in lines) {
        if (':' in line) {
            val (heading, names) = splitPdfHeading(line)
            if (pending.isNotEmpty()) add(PominBlock.Names("$prefix-$size", pending.joinToString("\n")))
            pending.clear()
            add(PominBlock.Text("$prefix-$size", heading))
            if (names.isNotEmpty()) pending.add(names)
        } else {
            pending.add(line)
        }
    }
    if (pending.isNotEmpty()) add(PominBlock.Names("$prefix-$size", pending.joinToString("\n")))
}

private fun pdfReadingText(document: PominDocument) = document.sections.flatMap { it.blocks }.joinToString(" ") { block ->
    when (block) {
        is PominBlock.Text -> block.text
        is PominBlock.Names -> block.text
        is PominBlock.Slots -> PominReaderNumbers.joinToString(" ") { "$it. ${document.readerAt(it).line(block.list)}" }
    }
}
