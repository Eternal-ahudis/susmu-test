package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Универсальный фасад импорта тестов:
 * определяет формат по сигнатуре (magic bytes) и расширению файла, делегирует профильному импортёру
 * и прогоняет итоговый [ru.susmu.test.core.model.TestDocument] через [QuestionValidator].
 */
class UniversalTestImporter(
    private val importers: List<TestFormatImporter>,
    private val validator: QuestionValidator = QuestionValidator()
) {

    suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val detectedExtension = detectFormatExtension(bytes, fileName)

        val importer = importers.firstOrNull { it.supports(detectedExtension) }
            ?: importers.firstOrNull { it.supports(fileName.substringAfterLast('.', "")) }
            ?: throw IllegalArgumentException("Неподдерживаемый формат файла теста: $fileName")

        val rawReport = importer.import(
            inputStream = ByteArrayInputStream(bytes),
            fileName = fileName,
            mediaDir = mediaDir
        )

        // Финальный аудит всех вопросов через QuestionValidator
        buildImportReport(
            test = rawReport.test,
            validator = validator,
            warnings = rawReport.warnings
        )
    }

    private fun detectFormatExtension(bytes: ByteArray, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()

        // 1. PDF signature: %PDF-
        if (bytes.size >= 5 &&
            bytes[0] == '%'.code.toByte() &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[4] == '-'.code.toByte()
        ) {
            return "pdf"
        }

        // 2. ZIP container: .mtest vs .docx
        if (bytes.size >= 4 &&
            bytes[0] == 0x50.toByte() &&
            bytes[1] == 0x4B.toByte()
        ) {
            val zipKind = inspectZipContainer(bytes)
            if (zipKind != null) return zipKind
        }

        // 2.5. MyTestX 10.x binary container (.mtf)
        if (MtfImporter.isMtfSignature(bytes)) {
            return "mtf"
        }

        // 3. Textual signatures (JSON / Moodle XML)
        val headText = EncodingDetector.decodeText(bytes.copyOfRange(0, minOf(bytes.size, 512)))
            .first
            .trimStart()
        if (headText.startsWith("{") || headText.startsWith("[")) {
            return "json"
        }
        if (headText.startsWith("<") && (headText.contains("<quiz") || headText.contains("<?xml"))) {
            return "xml"
        }

        return ext.ifBlank { "txt" }
    }

    private fun inspectZipContainer(bytes: ByteArray): String? {
        return runCatching {
            var hasMtestManifest = false
            var hasDocxBody = false
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    when (entry.name) {
                        "manifest.json", "test.json" -> hasMtestManifest = true
                        "word/document.xml" -> hasDocxBody = true
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
            when {
                hasMtestManifest -> "mtest"
                hasDocxBody -> "docx"
                else -> null
            }
        }.getOrNull()
    }
}
