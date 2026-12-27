package org.fot.psalter.pomin

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream
import javax.xml.parsers.ParserConfigurationException
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

private const val MiB = 1024 * 1024
private const val MaxArchiveBytes = 8 * MiB
private const val MaxExpandedBytes = 24 * MiB
private const val MaxEntryBytes = 8 * MiB
private const val MaxPartBytes = 2 * MiB
private const val MaxEntries = 256
private const val MaxElements = 40_000
private const val MaxDepth = 64
private const val Word = "http://schemas.openxmlformats.org/wordprocessingml/2006/main"
private const val ContentTypes = "http://schemas.openxmlformats.org/package/2006/content-types"
private const val MimePrefix = "application/vnd.openxmlformats-officedocument.wordprocessingml."
private const val DocumentPart = "word/document.xml"
private const val NumberingPart = "word/numbering.xml"
private const val TypesPart = "[Content_Types].xml"

internal const val PominDocxLayoutError = "Структура DOCX не соответствует шаблону полного помина."
private const val PackageError = "Не удалось прочитать файл DOCX."
private const val SizeError = "Файл DOCX превышает допустимый размер."
private const val XmlError = "Файл DOCX содержит неподдерживаемый XML."

internal class PominDocxNode(val namespace: String, val name: String, private val attributes: Map<String, String>) {
    val children = mutableListOf<PominDocxNode>()
    val text = StringBuilder()

    fun isWord(name: String) = namespace == Word && this.name == name
    fun wordAttribute(name: String) = attributes[name]
    fun packageAttribute(name: String) = attributes[name]

    fun optionalWord(name: String): PominDocxNode? {
        val matches = children.filter { it.isWord(name) }
        require(matches.size <= 1) { PominDocxLayoutError }
        return matches.singleOrNull()
    }

    fun word(name: String) = requireNotNull(optionalWord(name)) { PominDocxLayoutError }
    fun words(name: String) = children.filter { it.isWord(name) }
    fun onlyWordChildren(vararg names: String) {
        require(children.all { it.namespace == Word && it.name in names }) { PominDocxLayoutError }
    }
}

internal object PominDocxPackage {
    fun read(bytes: ByteArray): Pair<PominDocxNode, PominDocxNode> {
        require(bytes.size <= MaxArchiveBytes) { SizeError }
        val parts = readParts(bytes)
        val types = parseXml(parts.getValue(TypesPart))
        require(types.namespace == ContentTypes && types.name == "Types") { PackageError }
        verifyType(types, DocumentPart, "document.main+xml")
        verifyType(types, NumberingPart, "numbering+xml")
        return parseXml(parts.getValue(DocumentPart)) to parseXml(parts.getValue(NumberingPart))
    }

    private fun verifyType(types: PominDocxNode, part: String, mime: String) {
        val overrides = types.children.filter {
            it.namespace == ContentTypes && it.name == "Override" && it.packageAttribute("PartName") == "/$part"
        }
        require(overrides.singleOrNull()?.packageAttribute("ContentType") == MimePrefix + mime) { PackageError }
    }

    private fun readParts(bytes: ByteArray): Map<String, ByteArray> {
        val expectedEntries = archiveEntryCount(bytes)
        require(expectedEntries <= MaxEntries) { SizeError }
        val wanted = setOf(TypesPart, DocumentPart, NumberingPart)
        val parts = mutableMapOf<String, ByteArray>()
        val seen = mutableSetOf<String>()
        val buffer = ByteArray(8192)
        var expanded = 0
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(seen.add(entry.name)) { PackageError }
                    require(seen.size <= expectedEntries) { PackageError }
                    val output = if (entry.name in wanted && !entry.isDirectory) ByteArrayOutputStream() else null
                    val limit = if (output == null) MaxEntryBytes else MaxPartBytes
                    if (entry.size > limit) throw ArchiveLimitException()
                    var entryBytes = 0
                    while (true) {
                        val count = zip.read(buffer)
                        if (count == -1) break
                        entryBytes += count
                        expanded += count
                        if (entryBytes > limit || expanded > MaxExpandedBytes) throw ArchiveLimitException()
                        output?.write(buffer, 0, count)
                    }
                    if (output != null) parts[entry.name] = output.toByteArray()
                }
            }
        } catch (_: IOException) {
            throw IllegalArgumentException(PackageError)
        } catch (_: IllegalArgumentException) {
            // Invalid encodings of attacker-controlled ZIP names can throw with provider-specific details.
            // Preserve only our own fixed diagnostics.
            throw IllegalArgumentException(PackageError)
        } catch (_: ArchiveLimitException) {
            throw IllegalArgumentException(SizeError)
        }
        require(seen.size == expectedEntries && parts.keys == wanted) { PackageError }
        return parts
    }

    // ZipInputStream alone accepts missing EOCD records. Match the entry count against a complete ordinary ZIP.
    private fun archiveEntryCount(bytes: ByteArray): Int {
        fun word(at: Int) = (bytes[at].toInt() and 255) or ((bytes[at + 1].toInt() and 255) shl 8)
        fun uint(at: Int) = (word(at).toLong() or (word(at + 2).toLong() shl 16))
        for (at in bytes.size - 22 downTo maxOf(0, bytes.size - 22 - 65535)) {
            if (uint(at) != 0x06054b50L || at + 22 + word(at + 20) != bytes.size) continue
            val entries = word(at + 10)
            val centralSize = uint(at + 12)
            val centralOffset = uint(at + 16)
            require(word(at + 4) == 0 && word(at + 6) == 0 && entries == word(at + 8) && entries > 0 &&
                centralOffset + centralSize == at.toLong() && centralSize >= 46L * entries &&
                uint(centralOffset.toInt()) == 0x02014b50L) { PackageError }
            return entries
        }
        throw IllegalArgumentException(PackageError)
    }

    private fun parseXml(bytes: ByteArray): PominDocxNode {
        // Force UTF-8 before the lexical DTD check; pass characters, not bytes, to SAX so no XML encoding
        // declaration can cause the platform parser to reinterpret them. This also works with Android Expat,
        // which does not expose the JDK's disallow-doctype-decl feature.
        try {
            val xml = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml) { XmlError }
            val handler = BoundedTree()
            val factory = SAXParserFactory.newInstance().apply {
                isNamespaceAware = true
                isValidating = false
            }
            factory.newSAXParser().xmlReader.apply {
                contentHandler = handler
                errorHandler = handler
                entityResolver = handler
                parse(InputSource(StringReader(xml)))
            }
            return requireNotNull(handler.root) { XmlError }
        } catch (_: SAXException) {
            throw IllegalArgumentException(XmlError)
        } catch (_: IOException) {
            throw IllegalArgumentException(XmlError)
        } catch (_: ParserConfigurationException) {
            throw IllegalArgumentException(XmlError)
        }
    }

    private class ArchiveLimitException : RuntimeException()

    private class BoundedTree : DefaultHandler() {
        private val stack = mutableListOf<PominDocxNode>()
        private var count = 0
        var root: PominDocxNode? = null
            private set

        override fun startElement(uri: String, localName: String, qName: String, attrs: Attributes) {
            if (++count > MaxElements || stack.size >= MaxDepth) throw SAXException()
            val keys = when (uri) {
                Word -> when (localName) {
                    "abstractNum" -> listOf("abstractNumId")
                    "num" -> listOf("numId")
                    "lvl" -> listOf("ilvl")
                    "numId", "ilvl", "abstractNumId", "start", "numFmt", "lvlText" -> listOf("val")
                    else -> emptyList()
                }
                ContentTypes -> if (localName == "Override") listOf("PartName", "ContentType") else emptyList()
                else -> emptyList()
            }
            val attributeNamespace = if (uri == Word) Word else ""
            val values = keys.mapNotNull { name -> attrs.getValue(attributeNamespace, name)?.let { name to it } }.toMap()
            val node = PominDocxNode(uri, localName, values)
            if (stack.isEmpty()) root = node else stack.last().children += node
            stack += node
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            stack.removeAt(stack.lastIndex)
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            val last = stack.lastOrNull()
            if (last?.isWord("t") == true) last.text.append(ch, start, length)
        }

        override fun error(e: SAXParseException): Nothing = throw e
        override fun fatalError(e: SAXParseException): Nothing = throw e
        override fun resolveEntity(publicId: String?, systemId: String?): Nothing = throw SAXException()
    }
}
