package ru.susmu.test.core.model.api

import kotlinx.serialization.Serializable
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.ViolationEvent
import kotlin.random.Random

/**
 * Базовая информация о локальном сервере преподавателя (GET /api/v1/info).
 */
@Serializable
data class ServerInfoDto(
    val serverName: String,
    val university: String = "ЮУГМУ",
    val activeTestTitle: String? = null,
    val protocolVersion: Int = 1,
    val port: Int = 8080
)

@Serializable
data class ApiErrorDto(
    val code: String,
    val message: String
)

/**
 * Запрос студента на подключение к сессии (POST /api/v1/session/join).
 */
@Serializable
data class JoinSessionRequest(
    val studentName: String,
    val studentGroup: String,
    val deviceId: String,
    val pinCode: String? = null,
    val clientPlatform: ClientPlatform = ClientPlatform.ANDROID_APK,
    val attemptToken: String? = null
)

/**
 * Ответ сервера на подключение студента (POST /api/v1/session/join).
 */
@Serializable
data class JoinSessionResponse(
    val sessionId: String,
    val attemptId: String,
    val attemptToken: String,
    val testId: String,
    val testTitle: String,
    val subject: String,
    val mode: TestMode,
    val timeLimitSeconds: Int? = null,
    val questionCount: Int
)

/**
 * Вариант ответа в составе билета студента (без флага правильности).
 */
@Serializable
data class StudentAnswerOptionDto(
    val id: String,
    val text: String,
    val pinToBottom: Boolean = false
)

/**
 * Элемент левой или правой колонки для задания на соответствие (MATCHING) без раскрытия пар.
 */
@Serializable
data class StudentMatchingItemDto(
    val id: String,
    val text: String
)

/**
 * Вопрос для клиента студента (не содержит ключей правильных ответов).
 */
@Serializable
data class StudentQuestionDto(
    val id: String,
    val type: QuestionType,
    val text: String,
    val mediaUrl: String? = null,
    val points: Int = 1,
    val options: List<StudentAnswerOptionDto> = emptyList(),
    val matchingLeft: List<StudentMatchingItemDto> = emptyList(),
    val matchingRight: List<StudentMatchingItemDto> = emptyList()
)

/**
 * Ключи самопроверки, передаваемые клиенту ТОЛЬКО в режиме свободного обучения [TestMode.FREE].
 */
@Serializable
data class StudentAnswerKeyDto(
    val questionId: String,
    val correctOptionIds: List<String> = emptyList(),
    val correctTextAnswers: List<String> = emptyList(),
    val numberRange: NumberRange? = null,
    val correctMatchingPairs: Map<String, String> = emptyMap(),
    val explanation: String? = null
)

/**
 * Пакет тестовых заданий для студента (GET /api/v1/session/test).
 * В режиме [TestMode.EXAM] поле [answerKeys] всегда равно null.
 */
@Serializable
data class StudentTestPayload(
    val sessionId: String,
    val attemptId: String,
    val testId: String,
    val title: String,
    val subject: String,
    val mode: TestMode,
    val timeLimitSeconds: Int? = null,
    val questions: List<StudentQuestionDto>,
    val answerKeys: List<StudentAnswerKeyDto>? = null
)

/**
 * Ответ студента на отдельный вопрос при отправке попытки.
 */
@Serializable
data class SubmittedAnswerDto(
    val questionId: String,
    val selectedOptionIds: List<String> = emptyList(),
    val orderedOptionIds: List<String> = emptyList(),
    val matchedPairs: Map<String, String> = emptyMap(),
    val textAnswer: String? = null
)

/**
 * Запрос завершения и отправки попытки (POST /api/v1/session/submit).
 */
@Serializable
data class SubmitSessionRequest(
    val sessionId: String,
    val attemptId: String,
    val answers: List<SubmittedAnswerDto>,
    val violations: List<ViolationEvent> = emptyList(),
    val submittedAt: Long = System.currentTimeMillis(),
    val attemptToken: String? = null
)

/**
 * Результат по отдельному вопросу в ответе сервера.
 */
@Serializable
data class QuestionOutcomeDto(
    val questionId: String,
    val isCorrect: Boolean,
    val earnedPoints: Int,
    val maxPoints: Int,
    val needsManualReview: Boolean = false
)

/**
 * Ответ сервера после проверки попытки (POST /api/v1/session/submit).
 */
@Serializable
data class SubmitSessionResponse(
    val attemptId: String,
    val earnedPoints: Int,
    val maxPoints: Int,
    val percentage: Double,
    val grade: Int,
    val passed: Boolean,
    val hasManualReviewItems: Boolean = false,
    val questionOutcomes: List<QuestionOutcomeDto> = emptyList()
)

/**
 * Преобразует [TestDocument] в безопасный DTO-пакет [StudentTestPayload] для выдачи студенту.
 * В режиме [TestMode.EXAM] ключи правильных ответов полностью исключаются.
 */
fun TestDocument.toStudentPayload(
    sessionId: String,
    attemptId: String,
    validQuestions: List<Question>,
    random: Random = Random.Default
): StudentTestPayload {
    val preparedQuestions = if (settings.shuffleQuestions) {
        validQuestions.shuffled(random)
    } else {
        validQuestions
    }.let { list ->
        val limit = settings.questionLimit
        if (limit != null && limit > 0) list.take(limit) else list
    }

    val studentQuestions = preparedQuestions.map { question ->
        val displayText = if (settings.useRephrasedQuestions && question.rephrasedVariants.isNotEmpty()) {
            question.rephrasedVariants.random(random)
        } else {
            question.text
        }

        val preparedOptions = when (question.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE -> {
                if (settings.shuffleAnswers) {
                    val pinned = question.options.filter { it.pinToBottom }
                    val unpinned = question.options.filterNot { it.pinToBottom }.shuffled(random)
                    unpinned + pinned
                } else {
                    question.options
                }
            }

            QuestionType.ORDERING -> question.options.shuffled(random)
            else -> question.options
        }.map { option ->
            StudentAnswerOptionDto(
                id = option.id,
                text = option.text,
                pinToBottom = option.pinToBottom
            )
        }

        val leftItems = if (question.type == QuestionType.MATCHING) {
            question.matchingPairs.map { StudentMatchingItemDto(id = it.id, text = it.left) }
        } else {
            emptyList()
        }

        val rightItems = if (question.type == QuestionType.MATCHING) {
            question.matchingPairs
                .map { StudentMatchingItemDto(id = it.id, text = it.right) }
                .shuffled(random)
        } else {
            emptyList()
        }

        StudentQuestionDto(
            id = question.id,
            type = question.type,
            text = displayText,
            mediaUrl = question.mediaFileName?.let { "/api/v1/media/$it" },
            points = question.points,
            options = preparedOptions,
            matchingLeft = leftItems,
            matchingRight = rightItems
        )
    }

    val keys = if (settings.mode == TestMode.FREE) {
        preparedQuestions.map { question ->
            StudentAnswerKeyDto(
                questionId = question.id,
                correctOptionIds = when (question.type) {
                    QuestionType.ORDERING -> question.options.map { it.id }
                    else -> question.options.filter { it.isCorrect }.map { it.id }
                },
                correctTextAnswers = question.correctTextAnswers,
                numberRange = question.numberRange,
                correctMatchingPairs = question.matchingPairs.associate { it.id to it.id },
                explanation = question.explanation
            )
        }
    } else {
        null
    }

    return StudentTestPayload(
        sessionId = sessionId,
        attemptId = attemptId,
        testId = id,
        title = title,
        subject = subject,
        mode = settings.mode,
        timeLimitSeconds = settings.timeLimitSeconds,
        questions = studentQuestions,
        answerKeys = keys
    )
}
