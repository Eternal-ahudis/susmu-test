package ru.susmu.test.core.storage.mapper

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.susmu.test.core.engine.ValidationResult
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.AttemptResult
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.ExamSession
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionCheckResult
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.storage.db.entity.AttemptEntity
import ru.susmu.test.core.storage.db.entity.ExamSessionEntity
import ru.susmu.test.core.storage.db.entity.QuestionEntity
import ru.susmu.test.core.storage.db.entity.TestEntity
import kotlin.math.roundToInt

/**
 * Сериализуемый payload вариантов и ключей вопроса для колонки `payloadJson` в Room.
 */
@Serializable
data class QuestionPayload(
    val options: List<AnswerOption> = emptyList(),
    val correctTextAnswers: List<String> = emptyList(),
    val autoSynonyms: List<String> = emptyList(),
    val numberRange: NumberRange? = null,
    val matchingPairs: List<MatchingPair> = emptyList(),
    val explanation: String? = null
)

/**
 * Краткая сводка по тесту для списков и админ-панели.
 */
data class TestSummary(
    val id: String,
    val title: String,
    val subject: String,
    val description: String,
    val settings: TestSettings,
    val createdAt: Long,
    val updatedAt: Long,
    val validQuestionCount: Int,
    val invalidQuestionCount: Int
)

/**
 * Доменный вопрос вместе с индексом сортировки и результатом валидации из БД.
 */
data class ValidatedQuestion(
    val question: Question,
    val orderIndex: Int,
    val isValid: Boolean,
    val validationErrors: List<String>
)

/**
 * Попытка студента, привязанная к сессии и платформе клиента.
 */
data class AttemptRecord(
    val sessionId: String,
    val clientPlatform: ClientPlatform,
    val result: AttemptResult
)

/**
 * Мапперы Entity <-> Domain для всех таблиц локальной базы данных.
 */
class StorageMappers(
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) {

    fun toTestSummary(entity: TestEntity): TestSummary = TestSummary(
        id = entity.id,
        title = entity.title,
        subject = entity.subject,
        description = entity.description,
        settings = json.decodeFromString<TestSettings>(entity.settingsJson),
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt,
        validQuestionCount = entity.validQuestionCount,
        invalidQuestionCount = entity.invalidQuestionCount
    )

    fun toTestDocument(
        entity: TestEntity,
        questionEntities: List<QuestionEntity>
    ): TestDocument = TestDocument(
        id = entity.id,
        title = entity.title,
        subject = entity.subject,
        description = entity.description,
        settings = json.decodeFromString<TestSettings>(entity.settingsJson),
        questions = questionEntities
            .sortedBy { it.orderIndex }
            .map { toQuestion(it) },
        createdAt = entity.createdAt,
        updatedAt = entity.updatedAt
    )

    fun toTestEntity(
        document: TestDocument,
        validQuestionCount: Int,
        invalidQuestionCount: Int
    ): TestEntity = TestEntity(
        id = document.id,
        title = document.title,
        subject = document.subject,
        description = document.description,
        settingsJson = json.encodeToString(document.settings),
        createdAt = document.createdAt,
        updatedAt = document.updatedAt,
        validQuestionCount = validQuestionCount,
        invalidQuestionCount = invalidQuestionCount
    )

    fun toQuestion(entity: QuestionEntity): Question {
        val rephrased = json.decodeFromString<List<String>>(entity.rephrasedVariantsJson)
        val payload = json.decodeFromString<QuestionPayload>(entity.payloadJson)
        return Question(
            id = entity.id,
            type = QuestionType.valueOf(entity.type),
            text = entity.text,
            rephrasedVariants = rephrased,
            mediaFileName = entity.mediaFileName,
            pool = QuestionPool.valueOf(entity.pool),
            points = entity.points,
            options = payload.options,
            correctTextAnswers = payload.correctTextAnswers,
            autoSynonyms = payload.autoSynonyms,
            numberRange = payload.numberRange,
            matchingPairs = payload.matchingPairs,
            explanation = payload.explanation
        )
    }

    fun toValidatedQuestion(entity: QuestionEntity): ValidatedQuestion = ValidatedQuestion(
        question = toQuestion(entity),
        orderIndex = entity.orderIndex,
        isValid = entity.isValid,
        validationErrors = json.decodeFromString<List<String>>(entity.validationErrorsJson)
    )

    fun toQuestionEntity(
        testId: String,
        question: Question,
        orderIndex: Int,
        validationResult: ValidationResult
    ): QuestionEntity {
        val payload = QuestionPayload(
            options = question.options,
            correctTextAnswers = question.correctTextAnswers,
            autoSynonyms = question.autoSynonyms,
            numberRange = question.numberRange,
            matchingPairs = question.matchingPairs,
            explanation = question.explanation
        )
        return QuestionEntity(
            id = question.id,
            testId = testId,
            orderIndex = orderIndex,
            type = question.type.name,
            text = question.text,
            rephrasedVariantsJson = json.encodeToString(question.rephrasedVariants),
            mediaFileName = question.mediaFileName,
            pool = question.pool.name,
            points = question.points,
            payloadJson = json.encodeToString(payload),
            isValid = validationResult.isValid,
            validationErrorsJson = json.encodeToString(validationResult.reasons)
        )
    }

    fun toExamSession(entity: ExamSessionEntity): ExamSession = ExamSession(
        id = entity.id,
        testId = entity.testId,
        mode = TestMode.valueOf(entity.mode),
        pinCode = entity.pinCode,
        startedAt = entity.startedAt,
        finishedAt = entity.finishedAt,
        isActive = entity.isActive
    )

    fun toExamSessionEntity(session: ExamSession): ExamSessionEntity = ExamSessionEntity(
        id = session.id,
        testId = session.testId,
        mode = session.mode.name,
        pinCode = session.pinCode,
        startedAt = session.startedAt,
        finishedAt = session.finishedAt,
        isActive = session.isActive
    )

    fun toAttemptRecord(
        entity: AttemptEntity,
        testId: String = ""
    ): AttemptRecord {
        val questionResults = json.decodeFromString<List<QuestionCheckResult>>(entity.answersJson)
        val violations = json.decodeFromString<List<ViolationEvent>>(entity.violationsJson)
        val percentage = if (entity.maxScore == 0) {
            0.0
        } else {
            ((entity.score.toDouble() / entity.maxScore.toDouble()) * 1000.0).roundToInt() / 10.0
        }

        return AttemptRecord(
            sessionId = entity.sessionId,
            clientPlatform = ClientPlatform.valueOf(entity.clientPlatform),
            result = AttemptResult(
                attemptId = entity.id,
                testId = testId,
                studentName = entity.studentName,
                studentGroup = entity.studentGroup,
                startedAt = entity.startedAt,
                finishedAt = entity.finishedAt,
                earnedPoints = entity.score,
                maxPoints = entity.maxScore,
                percentage = percentage,
                grade = entity.grade,
                passed = entity.grade >= 3,
                questionResults = questionResults,
                violations = violations
            )
        )
    }

    fun toAttemptEntity(record: AttemptRecord): AttemptEntity = AttemptEntity(
        id = record.result.attemptId,
        sessionId = record.sessionId,
        studentName = record.result.studentName,
        studentGroup = record.result.studentGroup,
        clientPlatform = record.clientPlatform.name,
        startedAt = record.result.startedAt,
        finishedAt = record.result.finishedAt,
        score = record.result.earnedPoints,
        maxScore = record.result.maxPoints,
        grade = record.result.grade,
        answersJson = json.encodeToString(record.result.questionResults),
        violationsJson = json.encodeToString(record.result.violations),
        needsManualReview = record.result.hasManualReviewItems
    )
}
