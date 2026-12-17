package ru.susmu.test.core.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType

class QuestionValidatorTest {

    private val validator = QuestionValidator()

    @Test
    fun `rejects empty question text, missing correct option, and fewer than two options`() {
        val invalid = Question(
            id = "q_invalid",
            type = QuestionType.SINGLE_CHOICE,
            text = "   ",
            options = listOf(AnswerOption("a", "Единственный вариант", isCorrect = false))
        )

        val result = validator.validate(invalid)
        assertEquals(ValidationStatus.INVALID, result.status)
        assertFalse(result.isValid)
        assertTrue(result.reasons.contains("Пустой текст вопроса"))
        assertTrue(result.reasons.contains("Меньше двух вариантов ответа"))
        assertTrue(result.reasons.contains("Не отмечен правильный ответ"))
    }

    @Test
    fun `validates all six question types when properly formed`() {
        val questions = listOf(
            Question(
                id = "q1",
                type = QuestionType.SINGLE_CHOICE,
                text = "Нормальная температура тела?",
                options = listOf(
                    AnswerOption("a", "36.6", isCorrect = true),
                    AnswerOption("b", "39.0", isCorrect = false)
                )
            ),
            Question(
                id = "q2",
                type = QuestionType.MULTIPLE_CHOICE,
                text = "Артерии большого круга",
                options = listOf(
                    AnswerOption("a", "Аорта", isCorrect = true),
                    AnswerOption("b", "Сонная артерия", isCorrect = true),
                    AnswerOption("c", "Все вышеперечисленные", isCorrect = false, pinToBottom = true)
                )
            ),
            Question(
                id = "q3",
                type = QuestionType.TEXT_INPUT,
                text = "Крупнейший сосуд",
                correctTextAnswers = listOf("аорта")
            ),
            Question(
                id = "q4",
                type = QuestionType.NUMBER_INPUT,
                text = "Норма ЧСС у взрослого в покое",
                numberRange = NumberRange.between(60.0, 90.0)
            ),
            Question(
                id = "q5",
                type = QuestionType.ORDERING,
                text = "Упорядочите отделы позвоночника",
                options = listOf(
                    AnswerOption("1", "Шейный"),
                    AnswerOption("2", "Грудной"),
                    AnswerOption("3", "Поясничный")
                )
            ),
            Question(
                id = "q6",
                type = QuestionType.MATCHING,
                text = "Сопоставьте орган и функцию",
                matchingPairs = listOf(
                    MatchingPair("p1", "Сердце", "Кровообращение"),
                    MatchingPair("p2", "Лёгкие", "Газообмен")
                )
            )
        )

        questions.forEach { q ->
            val res = validator.validate(q)
            assertTrue(res.isValid, "Expected ${q.id} to be valid, reasons=${res.reasons}")
        }
    }

    @Test
    fun `rejects invalid number range and empty matching pairs`() {
        val badNumber = Question(
            id = "qn",
            type = QuestionType.NUMBER_INPUT,
            text = "Введите число",
            numberRange = NumberRange(min = 100.0, max = 50.0)
        )
        val badMatching = Question(
            id = "qm",
            type = QuestionType.MATCHING,
            text = "Сопоставьте",
            matchingPairs = listOf(MatchingPair("1", "Лево", ""))
        )

        assertFalse(validator.validate(badNumber).isValid)
        assertFalse(validator.validate(badMatching).isValid)
    }

    @Test
    fun `filterValidForExam excludes invalid questions and filters by pool`() {
        val validBoth = Question(
            id = "q_both",
            type = QuestionType.TEXT_INPUT,
            text = "Что такое АТФ?",
            pool = QuestionPool.BOTH,
            correctTextAnswers = listOf("Аденозинтрифосфат")
        )
        val validExamOnly = Question(
            id = "q_exam",
            type = QuestionType.TEXT_INPUT,
            text = "Главный дыхательный пигмент крови?",
            pool = QuestionPool.EXAM_ONLY,
            correctTextAnswers = listOf("Гемоглобин")
        )
        val validPracticeOnly = Question(
            id = "q_practice",
            type = QuestionType.TEXT_INPUT,
            text = "Тренировочный вопрос",
            pool = QuestionPool.PRACTICE_ONLY,
            correctTextAnswers = listOf("ответ")
        )
        val brokenExam = Question(
            id = "q_broken",
            type = QuestionType.SINGLE_CHOICE,
            text = "Битый вопрос",
            pool = QuestionPool.EXAM_ONLY,
            options = emptyList()
        )

        val filteredExam = validator.filterValidForExam(
            questions = listOf(validBoth, validExamOnly, validPracticeOnly, brokenExam),
            pool = QuestionPool.EXAM_ONLY
        )
        assertEquals(listOf("q_both", "q_exam"), filteredExam.map { it.id })

        val filteredPractice = validator.filterValidForExam(
            questions = listOf(validBoth, validExamOnly, validPracticeOnly, brokenExam),
            pool = QuestionPool.PRACTICE_ONLY
        )
        assertEquals(listOf("q_both", "q_practice"), filteredPractice.map { it.id })
    }
}
