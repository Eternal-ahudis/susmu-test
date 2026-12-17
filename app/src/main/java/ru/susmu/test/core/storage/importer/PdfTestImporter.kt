package ru.susmu.test.core.storage.importer

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.TestDocument
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Результат извлечения текстового слоя из PDF-документа.
 */
data class ExtractedPdfContent(
    val text: String,
    val pageCount: Int
)

/**
 * Абстракция извлечения текста из PDF (для продакшн-реализации через PDFBox и изолированных JVM-тестов).
 */
fun interface PdfTextExtractor {
    fun extract(pdfBytes: ByteArray): ExtractedPdfContent
}

/**
 * Реализация [PdfTextExtractor] на базе `com.tom-roush:pdfbox-android`.
 */
class PdfBoxTextExtractor : PdfTextExtractor {
    override fun extract(pdfBytes: ByteArray): ExtractedPdfContent {
        return PDDocument.load(ByteArrayInputStream(pdfBytes)).use { document ->
            val pages = document.numberOfPages.coerceAtLeast(1)
            val text = PDFTextStripper().getText(document).orEmpty()
            ExtractedPdfContent(text = text, pageCount = pages)
        }
    }
}

/**
 * Импортёр PDF-тестов на базе `com.tom-roush:pdfbox-android`.
 * Извлекает текстовый слой и предупреждает, если PDF является сканированным изображением.
 */
class PdfTestImporter(
    private val heuristicParser: HeuristicTextTestParser = HeuristicTextTestParser(),
    private val validator: QuestionValidator = QuestionValidator(),
    private val pdfTextExtractor: PdfTextExtractor = PdfBoxTextExtractor()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("pdf", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val warnings = mutableListOf<String>()

        val extracted = pdfTextExtractor.extract(bytes)
        val pageCount = extracted.pageCount.coerceAtLeast(1)
        val nonWhitespaceCount = extracted.text.count { !it.isWhitespace() }

        if (nonWhitespaceCount < pageCount * MIN_CHARS_PER_PAGE) {
            warnings += "В PDF слишком мало текстового слоя ($nonWhitespaceCount симв. на $pageCount стр.): вероятно, это сканированный PDF без OCR."
        }

        val parsed = heuristicParser.parsePlainText(extracted.text, fileName)
        warnings += parsed.warnings

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = fileName.stripExtension(),
            subject = "Без предмета",
            questions = parsed.questions
        )
        buildImportReport(testDoc, validator, warnings)
    }

    private companion object {
        const val MIN_CHARS_PER_PAGE = 25
    }
}
