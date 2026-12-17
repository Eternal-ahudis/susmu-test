package ru.susmu.test.core.model

import kotlinx.serialization.Serializable

/**
 * Режим прохождения тестового документа.
 */
@Serializable
enum class TestMode {
    EXAM,
    FREE
}

/**
 * Пятибалльная шкала оценивания (пороги в процентах).
 */
@Serializable
data class GradeScale(
    val grade5MinPercent: Int = 85,
    val grade4MinPercent: Int = 70,
    val grade3MinPercent: Int = 55
) {
    fun gradeFor(percentage: Double): Int = when {
        percentage >= grade5MinPercent -> 5
        percentage >= grade4MinPercent -> 4
        percentage >= grade3MinPercent -> 3
        else -> 2
    }
}

/**
 * Настройки тестирования.
 */
@Serializable
data class TestSettings(
    val mode: TestMode = TestMode.EXAM,
    val timeLimitSeconds: Int? = null,
    val questionLimit: Int? = null,
    val shuffleQuestions: Boolean = true,
    val shuffleAnswers: Boolean = true,
    val allowTypos: Boolean = true,
    val useRephrasedQuestions: Boolean = false,
    val gradeScale: GradeScale = GradeScale()
)

/**
 * Поддерживаемые типы вопросов.
 */
@Serializable
enum class QuestionType {
    SINGLE_CHOICE,
    MULTIPLE_CHOICE,
    TEXT_INPUT,
    NUMBER_INPUT,
    ORDERING,
    MATCHING
}

/**
 * Пул доступности вопроса.
 */
@Serializable
enum class QuestionPool {
    BOTH,
    EXAM_ONLY,
    PRACTICE_ONLY
}

/**
 * Вариант ответа для вопросов с выбором или упорядочиванием.
 * [pinToBottom] фиксирует вариант (например, «Все вышеперечисленные») внизу списка при перемешивании.
 */
@Serializable
data class AnswerOption(
    val id: String,
    val text: String,
    val isCorrect: Boolean = false,
    val pinToBottom: Boolean = false
)

/**
 * Допустимый числовой диапазон (или точное значение при min == max).
 */
@Serializable
data class NumberRange(
    val min: Double? = null,
    val max: Double? = null
) {
    companion object {
        fun exact(value: Double): NumberRange = NumberRange(min = value, max = value)
        fun between(min: Double, max: Double): NumberRange = NumberRange(min = min, max = max)
    }
}

/**
 * Пара для задания на установление соответствия (MATCHING).
 */
@Serializable
data class MatchingPair(
    val id: String,
    val left: String,
    val right: String
)

/**
 * Доменная модель тестового вопроса.
 * Поле [text] содержит оригинальную формулировку преподавателя и никогда не перезаписывается синонимизатором.
 */
@Serializable
data class Question(
    val id: String,
    val type: QuestionType,
    val text: String,
    val rephrasedVariants: List<String> = emptyList(),
    val mediaFileName: String? = null,
    val pool: QuestionPool = QuestionPool.BOTH,
    val points: Int = 1,
    val options: List<AnswerOption> = emptyList(),
    val correctTextAnswers: List<String> = emptyList(),
    val autoSynonyms: List<String> = emptyList(),
    val numberRange: NumberRange? = null,
    val matchingPairs: List<MatchingPair> = emptyList(),
    val explanation: String? = null
)

/**
 * Документ теста, хранящийся в БД или передаваемый в контейнере `.mtest`.
 */
@Serializable
data class TestDocument(
    val id: String,
    val title: String,
    val subject: String,
    val description: String = "",
    val settings: TestSettings = TestSettings(),
    val questions: List<Question> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)
