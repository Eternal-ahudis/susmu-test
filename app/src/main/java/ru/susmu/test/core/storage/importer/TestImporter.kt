package ru.susmu.test.core.storage.importer

import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.TestDocument
import java.io.InputStream
import java.nio.charset.StandardCharsets

/**
 * Базовый контракт импортёра тестов из внешних форматов.
 */
interface TestImporter {
    fun supportsExtension(extension: String): Boolean
    fun importFromStream(input: InputStream): TestDocument
}

/**
 * Импортёр тестов из JSON-файла стандарта SusmuTest.
 */
class JsonTestImporter(
    private val json: Json = Json { ignoreUnknownKeys = true }
) : TestImporter {

    override fun supportsExtension(extension: String): Boolean {
        return extension.equals("json", ignoreCase = true)
    }

    override fun importFromStream(input: InputStream): TestDocument {
        val text = input.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        return json.decodeFromString<TestDocument>(text)
    }
}
