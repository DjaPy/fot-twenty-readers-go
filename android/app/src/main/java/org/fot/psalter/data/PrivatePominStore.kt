package org.fot.psalter.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.AtomicFile
import androidx.core.content.FileProvider
import org.fot.psalter.pomin.PominDocument
import org.fot.psalter.pomin.PominDocx
import org.fot.psalter.pomin.PominJson
import org.fot.psalter.pomin.PominPdf
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.UUID

/** Pomins live only in app-private storage; only an explicitly opened PDF is shared with a viewer. */
internal class PrivatePominStore(private val context: Context) : BackupStore {
    private val prefs = context.getSharedPreferences("pomin_local", Context.MODE_PRIVATE)

    override fun exportDocument(groupId: String): PominDocument? =
        prefs.getString(key(groupId), null)?.let(PominJson::decode)

    fun load(groupId: String): PominDocument? = prefs.getString(key(groupId), null)?.let { raw ->
        runCatching { PominJson.decode(raw) }.getOrNull()
    }

    override fun save(groupId: String, document: PominDocument) {
        prefs.edit().putString(key(groupId), PominJson.encode(document)).apply()
    }

    fun readImport(uri: Uri): PominDocument {
        val resolver = context.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { it.readBounded(MAX_PDF_BYTES) }
            ?: error("Не удалось открыть файл")
        return when {
            bytes.hasHeader(PDF_HEADER) -> PominPdf.decode(context, bytes, titleFrom(uri))
            bytes.hasHeader(ZIP_HEADER) -> {
                require(bytes.size <= MAX_DOCX_BYTES) { "Файл слишком большой" }
                PominDocx.decode(bytes, titleFrom(uri))
            }
            else -> {
                require(bytes.size <= MAX_JSON_BYTES) { "Файл слишком большой" }
                val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                PominJson.decode(text)
            }
        }
    }

    private fun titleFrom(uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
        return name?.replace(SOURCE_EXTENSION, "")?.trim()?.take(120)?.takeIf { it.isNotBlank() } ?: "Помин"
    }

    private fun ByteArray.hasHeader(header: ByteArray): Boolean =
        size >= header.size && header.indices.all { this[it] == header[it] }

    fun attachPdf(groupId: String, uri: Uri) {
        val input = requireNotNull(context.contentResolver.openInputStream(uri))
        input.use { attachPdf(groupId, it) }
    }

    override fun attachPdf(groupId: String, input: InputStream) {
        val pdf = pdfFile(groupId)
        val bytes = input.readBounded(MAX_PDF_BYTES)
        require(bytes.hasHeader(PDF_HEADER)) { "Файл не похож на PDF" }
        check(requireNotNull(pdf.parentFile).let { it.isDirectory || it.mkdirs() })
        val atomic = AtomicFile(pdf)
        val output = atomic.startWrite()
        try {
            output.write(bytes)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }

    fun hasPdf(groupId: String): Boolean = pdfFile(groupId).isFile

    fun pdfUri(groupId: String): Uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.pomin-files",
        pdfFile(groupId),
    )

    override fun remove(groupId: String) {
        prefs.edit().remove(key(groupId)).apply()
        AtomicFile(pdfFile(groupId)).delete()
    }

    private fun key(groupId: String): String = UUID.fromString(groupId).toString()
    override fun pdfFile(groupId: String): File = File(context.filesDir, "pomin-pdf/${key(groupId)}.pdf")

    private fun InputStream.readBounded(maxLength: Int): ByteArray {
        val bytes = readNBytesCompat(maxLength + 1)
        require(bytes.size <= maxLength) { "Файл слишком большой" }
        return bytes
    }

    private fun InputStream.readNBytesCompat(maxLength: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (output.size() < maxLength) {
            val read = read(buffer, 0, minOf(buffer.size, maxLength - output.size()))
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object {
        const val MAX_JSON_BYTES = 512 * 1024
        const val MAX_DOCX_BYTES = 8 * 1024 * 1024
        const val MAX_PDF_BYTES = 10 * 1024 * 1024
        val PDF_HEADER = byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D)
        val ZIP_HEADER = byteArrayOf(0x50, 0x4B, 0x03, 0x04)
        val SOURCE_EXTENSION = Regex("(?i)\\.(pdf|docx)$")
    }
}
