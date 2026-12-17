package ru.susmu.test.core.storage.importer

import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream

/**
 * Итоговый отчёт об импорте теста из внешнего файла.
 */
data class ImportReport(
    val test: TestDocument,
    val totalParsed: Int,
    val validCount: Int,
    val invalidCount: Int,
    val warnings: List<String> = emptyList()
)

/**
 * Контракт нативного импортёра тестов конкретного формата.
 */
interface TestFormatImporter {
    fun supports(extension: String): Boolean

    suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport
}

/**
 * Опциональный контракт разбора нестандартных неструктурированных текстов через LLM.
 */
interface AiFallbackTestParser {
    val isAvailable: Boolean

    suspend fun parseUnstructuredText(
        rawText: String,
        sourceFileName: String
    ): List<Question>
}

/**
 * Офлайн-реализация [AiFallbackTestParser] по умолчанию (без сетевого LLM).
 */
class NoOpAiFallbackTestParser : AiFallbackTestParser {
    override val isAvailable: Boolean = false

    override suspend fun parseUnstructuredText(
        rawText: String,
        sourceFileName: String
    ): List<Question> = emptyList()
}
