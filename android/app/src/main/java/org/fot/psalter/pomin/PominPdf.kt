package org.fot.psalter.pomin

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.Writer

/** Locally extracts the text layer of the supported four-page full Pomin PDF. */
object PominPdf {
    fun decode(context: Context, bytes: ByteArray, title: String): PominDocument {
        require(bytes.size <= MaxPdfBytes) { PominPdfLimitError }
        val pages = try {
            PDFBoxResourceLoader.init(context.applicationContext)
            val scratch = MemoryUsageSetting.setupMainMemoryOnly(MaxPdfScratchBytes)
            PDDocument.load(bytes.inputStream(), scratch).use { document ->
                if (document.isEncrypted) throw UnsupportedEncryption()
                if (document.numberOfPages != PominPdfPageCount) throw UnsupportedPageCount()
                val writer = PageTextWriter()
                BoundedStripper(writer).writeText(document, writer)
                writer.pages.toList()
            }
        } catch (_: InvalidPasswordException) {
            throw IllegalArgumentException(EncryptedPdfError)
        } catch (_: UnsupportedEncryption) {
            throw IllegalArgumentException(EncryptedPdfError)
        } catch (_: UnsupportedPageCount) {
            throw IllegalArgumentException(PominPdfLayoutError)
        } catch (_: PdfTextLimitExceeded) {
            throw IllegalArgumentException(PominPdfLimitError)
        } catch (_: Exception) {
            // PDFs can contain private names both in the text and in library exceptions.
            throw IllegalArgumentException("Не удалось прочитать PDF.")
        }
        require(pages.size == PominPdfPageCount) { PominPdfMissingTextError }
        return decodePages(pages, title)
    }

    private class UnsupportedPageCount : Exception()
    private class UnsupportedEncryption : Exception()
    private class PdfTextLimitExceeded : RuntimeException()

    private class BoundedStripper(private val writer: PageTextWriter) : PDFTextStripper() {
        private var textLength = 0

        init {
            // Position sorting mixes the table cells on pages 1 and 3 of this template.
            setSortByPosition(false)
            setLineSeparator("\n")
            setPageEnd("")
        }

        override fun startPage(page: PDPage) {
            if (writer.pages.size >= PominPdfPageCount) throw UnsupportedPageCount()
            textLength = 0
        }

        override fun processTextPosition(text: TextPosition) {
            // Bound the intermediate glyph buffer before writeText emits any output.
            val length = maxOf(text.unicode.length, 1)
            if (length > PominPdfPageTextLimit - textLength) throw PdfTextLimitExceeded()
            textLength += length
            super.processTextPosition(text)
        }

        override fun endPage(page: PDPage) = writer.finishPage()
    }

    private class PageTextWriter : Writer() {
        val pages = ArrayList<String>(PominPdfPageCount)
        private val current = StringBuilder()

        override fun write(chars: CharArray, offset: Int, length: Int) {
            if (length > PominPdfPageTextLimit - current.length) throw PdfTextLimitExceeded()
            current.append(chars, offset, length)
        }

        fun finishPage() {
            pages.add(current.toString())
            current.clear()
        }

        override fun flush() = Unit
        override fun close() = Unit
    }

    private const val EncryptedPdfError = "PDF с шифрованием не поддерживается."
    private const val MaxPdfBytes = 10 * 1024 * 1024
    private const val MaxPdfScratchBytes = 32L * 1024 * 1024
}
