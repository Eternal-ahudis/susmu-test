package ru.susmu.test.core.engine

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.toStudentPayload
import kotlin.random.Random

class TestGraderTest {

    private val checker = AnswerChecker()
    private val grader = TestGrader(checker)

    @Test
    fun `grades all six question types and propagates manual review flag`() = runTest {
        val testDoc = TestDocument(
            id = "test_all",
            title = "Итоговый зачёт",
            subject = "Физиология",
            settings = TestSettings(mode = TestMode.EXAM, allowTypos = true),
            questions = listOf(
                Question(
                    id = "q_single",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Норма pH крови?",
                    options = listOf(
                        AnswerOption("a", "7.35–7.45", isCorrect = true),
                        AnswerOption("b", "6.80–7.00", isCorrect = false)
                    ),
                    points = 1
                ),
                Question(
                    id = "q_multi",
                    type = QuestionType.MULTIPLE_CHOICE,
                    text = "Форменные элементы крови",
                    options = listOf(
                        AnswerOption("a", "Эритроциты", isCorrect = true),
                        AnswerOption("b", "Тромбоциты", isCorrect = true),
                        AnswerOption("c", "Нефроны", isCorrect = false)
                    ),
                    points = 2
                ),
                Question(
                    id = "q_text",
                    type = QuestionType.TEXT_INPUT,
                    text = "Белок-переносчик кислорода",
                    correctTextAnswers = listOf("гемоглобин"),
                    autoSynonyms = listOf("Hb"),
                    points = 2
                ),
                Question(
                    id = "q_num",
                    type = QuestionType.NUMBER_INPUT,
                    text = "Норма СОЭ у женщин (мм/ч)",
                    numberRange = NumberRange.between(2.0, 15.0),
                    points = 1
                ),
                Question(
                    id = "q_order",
                    type = QuestionType.ORDERING,
                    text = "Фазы сердечного цикла",
                    options = listOf(
                        AnswerOption("o1", "Систола предсердий"),
                        AnswerOption("o2", "Систола желудочков"),
                        AnswerOption("o3", "Общая диастола")
                    ),
                    points = 2
                ),
                Question(
                    id = "q_match",
                    type = QuestionType.MATCHING,
                    text = "Сопоставьте отделы и функции",
                    matchingPairs = listOf(
                        MatchingPair("m1", "Мозжечок", "Координация движений"),
                        MatchingPair("m2", "Гипоталамус", "Терморегуляция")
                    ),
                    points = 2
                )
            )
        )

        val answers = mapOf(
            "q_single" to StudentAnswer("q_single", selectedOptionIds = setOf("a")),
            "q_multi" to StudentAnswer("q_multi", selectedOptionIds = setOf("a", "b")),
            // Использование автосинонима должно засчитаться, но поставить жёлтый флаг needsManualReview
            "q_text" to StudentAnswer("q_text", textAnswer = "Hb"),
            "q_num" to StudentAnswer("q_num", textAnswer = "12,5"),
            "q_order" to StudentAnswer("q_order", orderedOptionIds = listOf("o1", "o2", "o3")),
            "q_match" to StudentAnswer("q_match", matchedPairs = mapOf("m1" to "m1", "m2" to "m2"))
        )

        val result = grader.grade(
            test = testDoc,
            answers = answers,
            attemptId = "att_1",
            studentName = "Иванов И.И.",
            studentGroup = "201",
            startedAt = 1000L,
            finishedAt = 2000L
        )

        assertEquals(10, result.earnedPoints)
        assertEquals(10, result.maxPoints)
        assertEquals(100.0, result.percentage)
        assertEquals(5, result.grade)
        assertTrue(result.passed)
        assertTrue(result.hasManualReviewItems)
    }

    @Test
    fun `student test payload strips answer keys in EXAM mode and pins bottom options`() {
        val testDoc = TestDocument(
            id = "exam_1",
            title = "Экзамен",
            subject = "Анатомия",
            settings = TestSettings(
                mode = TestMode.EXAM,
                shuffleQuestions = false,
                shuffleAnswers = true,
                useRephrasedQuestions = true
            ),
            questions = listOf(
                Question(
                    id = "q1",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Оригинальный текст вопроса",
                    rephrasedVariants = listOf("Перефразированный текст вопроса"),
                    options = listOf(
                        AnswerOption("a", "Вариант 1", isCorrect = false),
                        AnswerOption("b", "Вариант 2", isCorrect = true),
                        AnswerOption("c", "Вариант 3", isCorrect = false),
                        AnswerOption("all", "Все вышеперечисленные", isCorrect = false, pinToBottom = true)
                    )
                )
            )
        )

        val examPayload = testDoc.toStudentPayload(
            sessionId = "s1",
            attemptId = "a1",
            validQuestions = testDoc.questions,
            random = Random(42)
        )

        // В режиме EXAM ключи отсутствуют, оригинальный текст в testDoc не перезаписан
        assertNull(examPayload.answerKeys)
        assertEquals("Перефразированный текст вопроса", examPayload.questions.first().text)
        assertEquals("Оригинальный текст вопроса", testDoc.questions.first().text)
        assertEquals("all", examPayload.questions.first().options.last().id)

        // В режиме FREE ключи присутствуют
        val freePayload = testDoc.copy(settings = testDoc.settings.copy(mode = TestMode.FREE))
            .toStudentPayload("s1", "a1", testDoc.questions, Random(42))
        assertEquals(listOf("b"), freePayload.answerKeys?.first()?.correctOptionIds)
    }

    @Test
    fun `websocket messages serialize and deserialize polymorphically`() {
        val json = Json { encodeDefaults = true }
        val alert: SessionWsMessage = SessionWsMessage.ViolationAlert(
            sessionId = "s1",
            attemptId = "a1",
            studentName = "Петров П.П.",
            event = ViolationEvent(
                type = ViolationType.APP_BACKGROUNDED,
                timestamp = 12345L,
                questionIndex = 2
            )
        )

        val raw = json.encodeToString(alert)
        val decoded = json.decodeFromString<SessionWsMessage>(raw)
        assertTrue(decoded is SessionWsMessage.ViolationAlert)
        assertEquals(ViolationType.APP_BACKGROUNDED, (decoded as SessionWsMessage.ViolationAlert).event.type)
        assertFalse(raw.isBlank())
    }
}
