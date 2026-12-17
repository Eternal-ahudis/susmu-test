package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Импортёр текстовых тестов `.txt` с автоопределением кодировки (UTF-8 / Windows-1251)
 * и эвристическим разбором через [HeuristicTextTestParser].
 */
class TxtTestImporter(
    private val heuristicParser: HeuristicTextTestParser = HeuristicTextTestParser(),
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("txt", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val (text, _) = EncodingDetector.decodeText(bytes)
        val parsed = heuristicParser.parsePlainText(text, fileName)

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = fileName.stripExtension(),
            subject = "Без предмета",
            questions = parsed.questions
        )
        buildImportReport(testDoc, validator, parsed.warnings)
    }
}
