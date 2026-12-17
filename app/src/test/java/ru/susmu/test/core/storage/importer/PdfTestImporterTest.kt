package ru.susmu.test.core.storage.importer

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class PdfTestImporterTest {

    @Test
    fun `warns when PDF has too little text layer relative to page count`(
        @TempDir tempDir: File
    ) = runTest {
        val pdfBytes = ByteArrayOutputStream().also { out ->
            PDDocument().use { doc ->
                doc.addPage(PDPage())
                doc.addPage(PDPage())
                doc.save(out)
            }
        }.toByteArray()

        // Проверяем реальную загрузку 2-страничного PDF через PDDocument.load и пустой текстовый слой
        val extractor = PdfTextExtractor { bytes ->
            val pages = PDDocument.load(ByteArrayInputStream(bytes)).use { it.numberOfPages }
            ExtractedPdfContent(text = "", pageCount = pages)
        }

        val report = PdfTestImporter(pdfTextExtractor = extractor).import(
            inputStream = ByteArrayInputStream(pdfBytes),
            fileName = "scanned_exam.pdf",
            mediaDir = tempDir
        )

        assertEquals(0, report.totalParsed)
        assertTrue(
            report.warnings.any { it.contains("сканированный PDF", ignoreCase = true) },
            "Expected scanned PDF warning, got: ${report.warnings}"
        )
    }

    @Test
    fun `parses questions from extracted PDF text layer without scanned warning`(
        @TempDir tempDir: File
    ) = runTest {
        val extractor = PdfTextExtractor {
            ExtractedPdfContent(
                text = """
                    1. Крупнейшая артерия большого круга кровообращения?
                    + а) Аорта
                    - б) Полая вена
                """.trimIndent(),
                pageCount = 1
            )
        }

        val report = PdfTestImporter(pdfTextExtractor = extractor).import(
            inputStream = ByteArrayInputStream(byteArrayOf(1, 2, 3)),
            fileName = "anatomy_text.pdf",
            mediaDir = tempDir
        )

        assertEquals(1, report.totalParsed)
        assertEquals(1, report.validCount)
        assertFalse(report.warnings.any { it.contains("сканированный PDF", ignoreCase = true) })
        assertTrue(report.test.questions.first().options.first().isCorrect)
    }
}
