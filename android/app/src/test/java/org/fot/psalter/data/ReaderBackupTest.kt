package org.fot.psalter.data

import org.fot.psalter.pomin.PominDocument
import org.fot.psalter.pomin.PominSection
import org.fot.psalter.pomin.PominReaderNames
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

class ReaderBackupTest {
    @get:Rule val directory = TemporaryFolder()
    private val docs = mutableMapOf<String, PominDocument>()
    private val store = object : BackupStore {
        override fun exportDocument(groupId: String) = docs[groupId]
        override fun save(groupId: String, document: PominDocument) { docs[groupId] = document }
        override fun pdfFile(groupId: String) = File(directory.root, "$groupId.pdf")
        override fun attachPdf(groupId: String, input: InputStream) = pdfFile(groupId).writeBytes(input.readBytes())
        override fun remove(groupId: String) {
            docs.remove(groupId)
            pdfFile(groupId).delete()
        }
    }

    @Test fun restoresOnlyCompleteBackupsUnderFreshIds() {
        val original = LocalState(reminder = ReminderSettings(true, 21, 15))
            .createGroup("Первая", 2025, 2, 3).createGroup("Вторая", 2026, 4, 5)
        val id = original.activeGroup!!.id
        val document = PominDocument("Тест", (1..3).map { PominSection(it, emptyList()) },
            mapOf(4 to PominReaderNames("А", "Ивана\nПетра", "Марии")))
        store.save(id, document)
        store.pdfFile(id).writeText("%PDF-test")
        val backup = ReaderBackup(store)
        val output = ByteArrayOutputStream()
        backup.write(original, output)
        val bytes = output.toByteArray()
        assertThrows(Exception::class.java) { backup.read(bytes.copyOf(bytes.size / 2).inputStream()) }
        assertEquals(setOf(id), docs.keys)
        assertEquals(1, directory.root.listFiles()!!.size)
        val restored = backup.read(bytes.inputStream())
        val newId = restored.activeGroup!!.id
        assertNotEquals(id, newId)
        assertEquals(original.activeGroup!!.copy(id = newId), restored.activeGroup)
        assertEquals(original.reminder, restored.reminder)
        assertEquals(2, restored.groups.size)
        assertEquals(document, docs[newId])
        assertEquals("%PDF-test", store.pdfFile(newId).readText())
    }
}
