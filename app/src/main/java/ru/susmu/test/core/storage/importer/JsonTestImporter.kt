package ru.susmu.test.core.storage.importer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import java.io.File
import java.io.InputStream
import java.util.UUID

/**
 * Импортёр тестов из JSON:
 * 1) нативная схема [TestDocument],
 * 2) гибкий fallback для простых JSON-массивов / объектов с `{question, options, answer}`.
 */
class JsonTestImporter(
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true },
    private val validator: QuestionValidator = QuestionValidator()
) : TestFormatImporter {

    override fun supports(extension: String): Boolean =
        extension.equals("json", ignoreCase = true)

    override suspend fun import(
        inputStream: InputStream,
        fileName: String,
        mediaDir: File
    ): ImportReport = withContext(Dispatchers.IO) {
        val bytes = inputStream.readBytes()
        val (text, _) = EncodingDetector.decodeText(bytes)
        val warnings = mutableListOf<String>()

        // 1. Попытка разобрать нашу нативную схему TestDocument
        val native = runCatching { json.decodeFromString<TestDocument>(text) }.getOrNull()
        if (native != null && (native.questions.isNotEmpty() || native.title.isNotBlank())) {
            return@withContext buildImportReport(native, validator)
        }

        // 2. Fallback для простых JSON-массивов или { "questions": [...] }
        val root = json.parseToJsonElement(text)
        val array = when (root) {
            is JsonArray -> root
            is JsonObject -> root["questions"]?.jsonArray
                ?: root["items"]?.jsonArray
                ?: throw IllegalArgumentException("JSON не содержит массива вопросов")
            else -> throw IllegalArgumentException("Некорректный формат JSON")
        }

        warnings += "Импортирован упрощённый JSON-формат (fallback)."

        val title = (root as? JsonObject)?.get("title")?.jsonPrimitive?.contentOrNull
            ?: fileName.stripExtension()
        val subject = (root as? JsonObject)?.get("subject")?.jsonPrimitive?.contentOrNull
            ?: "Без предмета"

        val questions = array.mapIndexed { idx, element ->
            parseSimpleQuestion(element.jsonObject, idx)
        }

        val testDoc = TestDocument(
            id = "test_${UUID.randomUUID().toString().take(8)}",
            title = title,
            subject = subject,
            questions = questions
        )
        buildImportReport(testDoc, validator, warnings)
    }

    private fun parseSimpleQuestion(obj: JsonObject, index: Int): Question {
        val qText = obj["question"]?.jsonPrimitive?.contentOrNull
            ?: obj["text"]?.jsonPrimitive?.contentOrNull
            ?: obj["prompt"]?.jsonPrimitive?.contentOrNull
            ?: ""

        val rawOptions = obj["options"] as? JsonArray ?: obj["answers"] as? JsonArray
        val answerElement = obj["answer"] ?: obj["correct"] ?: obj["correctAnswer"]

        if (rawOptions == null || rawOptions.isEmpty()) {
            val correctTexts = extractStringList(answerElement)
            return Question(
                id = "q_${index + 1}",
                type = QuestionType.TEXT_INPUT,
                text = qText,
                correctTextAnswers = correctTexts
            )
        }

        val parsedOptions = rawOptions.mapIndexed { optIdx, item ->
            when (item) {
                is JsonPrimitive -> AnswerOption(
                    id = "opt_${optIdx + 1}",
                    text = item.content,
                    isCorrect = false
                )
                is JsonObject -> {
                    val optText = item["text"]?.jsonPrimitive?.contentOrNull
                        ?: item["label"]?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val optCorrect = item["isCorrect"]?.jsonPrimitive?.booleanOrNull
                        ?: item["correct"]?.jsonPrimitive?.booleanOrNull
                        ?: false
                    AnswerOption(
                        id = item["id"]?.jsonPrimitive?.contentOrNull ?: "opt_${optIdx + 1}",
                        text = optText,
                        isCorrect = optCorrect
                    )
                }
                else -> AnswerOption(id = "opt_${optIdx + 1}", text = item.toString())
            }
        }.toMutableList()

        // Если правильные ответы заданы отдельным полем answer / correct
        applyAnswerField(parsedOptions, answerElement)

        val correctCount = parsedOptions.count { it.isCorrect }
        val qType = if (correctCount > 1) QuestionType.MULTIPLE_CHOICE else QuestionType.SINGLE_CHOICE

        return Question(
            id = "q_${index + 1}",
            type = qType,
            text = qText,
            options = parsedOptions
        )
    }

    private fun applyAnswerField(options: MutableList<AnswerOption>, answerElement: JsonElement?) {
        if (answerElement == null) return
        val tokens = when (answerElement) {
            is JsonArray -> answerElement.mapNotNull { it.jsonPrimitive.contentOrNull ?: it.jsonPrimitive.intOrNull?.toString() }
            is JsonPrimitive -> listOfNotNull(answerElement.contentOrNull ?: answerElement.intOrNull?.toString())
            else -> emptyList()
        }

        for (token in tokens) {
            val trimmed = token.trim()
            val idxMatch = trimmed.toIntOrNull()
            if (idxMatch != null) {
                // Поддерживаем как 0-based, так и 1-based, если совпадает с текстом, сначала проверяем текст
                val byText = options.indexOfFirst { it.text.equals(trimmed, ignoreCase = true) }
                if (byText >= 0) {
                    options[byText] = options[byText].copy(isCorrect = true)
                    continue
                }
                if (idxMatch in options.indices) {
                    options[idxMatch] = options[idxMatch].copy(isCorrect = true)
                    continue
                }
                val oneBased = idxMatch - 1
                if (oneBased in options.indices) {
                    options[oneBased] = options[oneBased].copy(isCorrect = true)
                }
            } else {
                val byText = options.indexOfFirst { it.text.equals(trimmed, ignoreCase = true) }
                if (byText >= 0) {
                    options[byText] = options[byText].copy(isCorrect = true)
                }
            }
        }
    }

    private fun extractStringList(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.mapNotNull { it.jsonPrimitive.contentOrNull }.filter { it.isNotBlank() }
        is JsonPrimitive -> listOfNotNull(element.contentOrNull).filter { it.isNotBlank() }
        else -> emptyList()
    }
}
