package ru.susmu.test.core.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.AttemptResult
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.ExamSession
import ru.susmu.test.core.model.GradeScale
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
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.core.storage.mapper.StorageMappers

class StorageMappersTest {

    private val mappers = StorageMappers()
    private val validator = QuestionValidator()

    @Test
    fun `maps TestDocument and all QuestionTypes between Entity and Domain`() {
        val questions = listOf(
            Question(
                id = "q1",
                type = QuestionType.SINGLE_CHOICE,
                text = "Нормальный pH крови?",
                rephrasedVariants = listOf("Каково значение pH артериальной крови в норме?"),
                mediaFileName = "ph.png",
                pool = QuestionPool.EXAM_ONLY,
                points = 2,
                options = listOf(
                    AnswerOption("o1", "7.35–7.45", isCorrect = true),
                    AnswerOption("o2", "Все вышеперечисленные", isCorrect = false, pinToBottom = true)
                ),
                explanation = "Буферные системы удерживают pH около 7.4"
            ),
            Question(
                id = "q2",
                type = QuestionType.TEXT_INPUT,
                text = "Переносчик кислорода?",
                pool = QuestionPool.BOTH,
                points = 1,
                correctTextAnswers = listOf("гемоглобин"),
                autoSynonyms = listOf("Hb")
            ),
            Question(
                id = "q3",
                type = QuestionType.NUMBER_INPUT,
                text = "ЧСС в покое",
                pool = QuestionPool.PRACTICE_ONLY,
                points = 1,
                numberRange = NumberRange.between(60.0, 90.0)
            ),
            Question(
                id = "q4",
                type = QuestionType.MATCHING,
                text = "Сопоставьте орган и функцию",
                points = 3,
                matchingPairs = listOf(
                    MatchingPair("m1", "Сердце", "Насос"),
                    MatchingPair("m2", "Почки", "Фильтрация")
                )
            )
        )

        val document = TestDocument(
            id = "test_1",
            title = "Физиология крови",
            subject = "Нормальная физиология",
            description = "Итоговый рубежный контроль",
            settings = TestSettings(
                mode = TestMode.EXAM,
                timeLimitSeconds = 1200,
                questionLimit = 20,
                shuffleQuestions = true,
                shuffleAnswers = true,
                allowTypos = true,
                useRephrasedQuestions = false,
                gradeScale = GradeScale(85, 70, 55)
            ),
            questions = questions,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_100_000L
        )

        val testEntity = mappers.toTestEntity(
            document = document,
            validQuestionCount = 4,
            invalidQuestionCount = 0
        )
        val questionEntities = questions.mapIndexed { idx, q ->
            mappers.toQuestionEntity(
                testId = document.id,
                question = q,
                orderIndex = idx,
                validationResult = validator.validate(q)
            )
        }

        val summary = mappers.toTestSummary(testEntity)
        assertEquals(document.id, summary.id)
        assertEquals(4, summary.validQuestionCount)
        assertEquals(0, summary.invalidQuestionCount)
        assertEquals(document.settings, summary.settings)

        // Обратный порядок на входе должен отсортироваться по orderIndex
        val restoredDoc = mappers.toTestDocument(testEntity, questionEntities.reversed())
        assertEquals(document, restoredDoc)

        val validated = mappers.toValidatedQuestion(questionEntities.first())
        assertTrue(validated.isValid)
        assertTrue(validated.validationErrors.isEmpty())
        assertEquals(0, validated.orderIndex)
    }

    @Test
    fun `maps ExamSession and AttemptRecord across platforms with violations and manual review`() {
        val session = ExamSession(
            id = "sess_1",
            testId = "test_1",
            mode = TestMode.EXAM,
            pinCode = "4829",
            startedAt = 10_000L,
            finishedAt = null,
            isActive = true
        )
        val sessionEntity = mappers.toExamSessionEntity(session)
        assertEquals(session, mappers.toExamSession(sessionEntity))

        val attemptRecord = AttemptRecord(
            sessionId = "sess_1",
            clientPlatform = ClientPlatform.WEB_IOS,
            result = AttemptResult(
                attemptId = "att_ios_1",
                testId = "test_1",
                studentName = "Сидорова А.В.",
                studentGroup = "305",
                startedAt = 10_500L,
                finishedAt = 25_500L,
                earnedPoints = 8,
                maxPoints = 10,
                percentage = 80.0,
                grade = 4,
                passed = true,
                questionResults = listOf(
                    QuestionCheckResult(
                        questionId = "q2",
                        isCorrect = true,
                        earnedPoints = 2,
                        maxPoints = 2,
                        needsManualReview = true,
                        matchReason = "AUTO_SYNONYM",
                        matchedReference = "Hb"
                    )
                ),
                violations = listOf(
                    ViolationEvent(
                        type = ViolationType.TAB_SWITCHED,
                        timestamp = 15_000L,
                        questionIndex = 1
                    )
                )
            )
        )

        val attemptEntity = mappers.toAttemptEntity(attemptRecord)
        assertEquals("WEB_IOS", attemptEntity.clientPlatform)
        assertTrue(attemptEntity.needsManualReview)

        val restoredAttempt = mappers.toAttemptRecord(attemptEntity, testId = "test_1")
        assertEquals(attemptRecord, restoredAttempt)
    }
}
