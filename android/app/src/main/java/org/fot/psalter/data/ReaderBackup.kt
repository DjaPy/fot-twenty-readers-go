package org.fot.psalter.data

import org.fot.psalter.pomin.PominJson
import org.fot.psalter.pomin.PominDocument
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal interface BackupStore {
    fun exportDocument(groupId: String): PominDocument?
    fun save(groupId: String, document: PominDocument)
    fun pdfFile(groupId: String): File
    fun attachPdf(groupId: String, input: InputStream)
    fun remove(groupId: String)
}

// Stage each entry under a fresh ID. Publish groups only after validating the final manifest.
internal class ReaderBackup(private val store: BackupStore) {
    fun write(state: LocalState, output: OutputStream) {
        require(state.groups.size in 1..MAX_GROUPS)
        val groups = JSONArray()
        ZipOutputStream(output.buffered()).use { zip ->
            state.groups.forEachIndexed { index, group ->
                val document = store.exportDocument(group.id)
                val pdf = store.pdfFile(group.id)
                groups.put(JSONObject().apply {
                    put("name", group.name)
                    put("year", group.baseYear)
                    put("offset", group.startOffset)
                    put("reader", group.readerNumber)
                    put("document", document != null)
                    put("pdf", pdf.isFile)
                })
                if (document != null) {
                    zip.putNextEntry(ZipEntry("$index.json"))
                    val data = PominJson.encode(document).toByteArray()
                    require(data.size <= MAX_JSON)
                    zip.write(data)
                }
                if (pdf.isFile) {
                    zip.putNextEntry(ZipEntry("$index.pdf"))
                    pdf.inputStream().use { it.copyTo(zip) }
                }
            }
            val metadata = JSONObject().apply {
                put("groups", groups)
                put("active", state.groups.indexOf(state.activeGroup))
                put("hour", state.reminder.hour)
                put("minute", state.reminder.minute)
                put("enabled", state.reminder.enabled)
            }
            zip.putNextEntry(ZipEntry("psalter-v1.json"))
            zip.write(metadata.toString().toByteArray())
        }
    }

    fun read(input: InputStream): LocalState {
        val ids = mutableMapOf<Int, String>()
        val documents = mutableSetOf<Int>()
        val attachments = mutableSetOf<Int>()
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val name = requireNotNull(zip.nextEntry).name
                    if (name == "psalter-v1.json") break
                    val index = name.substringBefore('.').toInt()
                    require(index in 0 until MAX_GROUPS)
                    val id = ids.getOrPut(index) { UUID.randomUUID().toString() }
                    when (name) {
                        "$index.json" -> {
                            require(documents.add(index))
                            store.save(id, PominJson.decode(zip.jsonText()))
                        }
                        "$index.pdf" -> {
                            require(attachments.add(index))
                            store.attachPdf(id, zip)
                        }
                        else -> error("Неизвестная запись")
                    }
                }
                val metadata = JSONObject(zip.jsonText())
                require(zip.nextEntry == null)
                val array = metadata.getJSONArray("groups")
                require(array.length() in 1..MAX_GROUPS && ids.keys.all { it < array.length() })
                val groups = List(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    require(item.getBoolean("document") == (index in documents))
                    require(item.getBoolean("pdf") == (index in attachments))
                    LocalGroup(
                        ids[index] ?: UUID.randomUUID().toString(), item.getString("name"),
                        item.getInt("year"), item.getInt("offset"), item.getInt("reader"),
                    )
                }
                val reminder = ReminderSettings(
                    metadata.getBoolean("enabled"), metadata.getInt("hour"), metadata.getInt("minute"),
                )
                return LocalState(groups, groups[metadata.getInt("active")].id, reminder)
            }
        } catch (failure: Exception) {
            ids.values.forEach(store::remove)
            throw failure
        }
    }

    private fun ZipInputStream.jsonText(): String {
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            require(data.size() + count <= MAX_JSON)
            data.write(buffer, 0, count)
        }
        return data.toString("UTF-8")
    }

    private companion object {
        const val MAX_JSON = 2 * 1024 * 1024
        const val MAX_GROUPS = 100
    }
}
