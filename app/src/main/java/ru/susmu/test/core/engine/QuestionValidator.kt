package ru.susmu.test.core.engine

import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType

/**
 * Статус валидации тестового вопроса.
 */
enum class ValidationStatus {
    VALID,
    INVALID
}

/**
 * Результат проверки корректности структуры вопроса.
 */
data class ValidationResult(
    val status: ValidationStatus,
    val reasons: List<String> = emptyList()
) {
    val isValid: Boolean
        get() = status == ValidationStatus.VALID
}

/**
 * Валидатор тестовых вопросов.
 * Гарантирует, что некорректно заполненные вопросы не попадут в экзаменационный билет.
 */
class QuestionValidator {

    fun validate(question: Question): ValidationResult {
        val reasons = mutableListOf<String>()

        if (question.text.isBlank()) {
            reasons += "Пустой текст вопроса"
        }
        if (question.points <= 0) {
            reasons += "Количество баллов должно быть больше 0"
        }

        when (question.type) {
            QuestionType.SINGLE_CHOICE -> {
                if (question.options.size < 2) {
                    reasons += "Меньше двух вариантов ответа"
                }
                if (question.options.any { it.text.isBlank() }) {
                    reasons += "Есть вариант ответа с пустым текстом"
                }
                val correctCount = question.options.count { it.isCorrect }
                when {
                    correctCount == 0 -> reasons += "Не отмечен правильный ответ"
                    correctCount > 1 -> reasons += "Для одиночного выбора должен быть ровно один правильный ответ"
                }
            }

            QuestionType.MULTIPLE_CHOICE -> {
                if (question.options.size < 2) {
                    reasons += "Меньше двух вариантов ответа"
                }
                if (question.options.any { it.text.isBlank() }) {
                    reasons += "Есть вариант ответа с пустым текстом"
                }
                if (question.options.none { it.isCorrect }) {
                    reasons += "Не отмечен правильный ответ"
                }
            }

            QuestionType.TEXT_INPUT -> {
                if (question.correctTextAnswers.none { it.isNotBlank() }) {
                    reasons += "Не указан ни один эталонный текстовый ответ"
                }
            }

            QuestionType.NUMBER_INPUT -> {
                val range = question.numberRange
                if (range == null || (range.min == null && range.max == null)) {
                    reasons += "Не задано ожидаемое число или числовой диапазон"
                } else if (range.min != null && range.max != null && range.min > range.max) {
                    reasons += "Нижняя граница диапазона больше верхней"
                } else if ((range.min != null && !range.min.isFinite()) ||
                    (range.max != null && !range.max.isFinite())
                ) {
                    reasons += "Границы числа должны быть конечными значениями"
                }
            }

            QuestionType.ORDERING -> {
                if (question.options.size < 2) {
                    reasons += "Для задания на упорядочивание нужно минимум 2 элемента"
                }
                if (question.options.any { it.text.isBlank() }) {
                    reasons += "Элементы последовательности не могут быть пустыми"
                }
            }

            QuestionType.MATCHING -> {
                if (question.matchingPairs.size < 2) {
                    reasons += "Для задания на соответствие нужно минимум 2 пары"
                }
                if (question.matchingPairs.any { it.left.isBlank() || it.right.isBlank() }) {
                    reasons += "Части пар соответствия не могут быть пустыми"
                }
            }
        }

        return ValidationResult(
            status = if (reasons.isEmpty()) ValidationStatus.VALID else ValidationStatus.INVALID,
            reasons = reasons
        )
    }

    /**
     * Отбирает только валидные вопросы, подходящие для выбранного пула [pool].
     * Битые вопросы никогда не попадают в итоговый список.
     */
    fun filterValidForExam(
        questions: List<Question>,
        pool: QuestionPool = QuestionPool.EXAM_ONLY
    ): List<Question> {
        return questions.filter { question ->
            val poolMatches = when (pool) {
                QuestionPool.BOTH -> true
                QuestionPool.EXAM_ONLY -> question.pool == QuestionPool.EXAM_ONLY || question.pool == QuestionPool.BOTH
                QuestionPool.PRACTICE_ONLY -> question.pool == QuestionPool.PRACTICE_ONLY || question.pool == QuestionPool.BOTH
            }
            poolMatches && validate(question).isValid
        }
    }
}
