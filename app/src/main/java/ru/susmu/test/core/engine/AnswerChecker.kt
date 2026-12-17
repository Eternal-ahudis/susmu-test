package ru.susmu.test.core.engine

import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionCheckResult
import ru.susmu.test.core.model.QuestionType

/**
 * Ответ студента на отдельный вопрос любого типа.
 */
data class StudentAnswer(
    val questionId: String,
    val selectedOptionIds: Set<String> = emptySet(),
    val orderedOptionIds: List<String> = emptyList(),
    val matchedPairs: Map<String, String> = emptyMap(),
    val textAnswer: String? = null
)

/**
 * Проверяет ответ студента на вопрос любого поддерживаемого [QuestionType].
 */
class AnswerChecker(
    private val textMatcher: TextAnswerMatcher = TextAnswerMatcher(),
    private val numberMatcher: NumberAnswerMatcher = NumberAnswerMatcher()
) {

    fun check(
        question: Question,
        answer: StudentAnswer?,
        allowTypos: Boolean = true
    ): QuestionCheckResult {
        val maxPoints = question.points.coerceAtLeast(1)
        if (answer == null) {
            return QuestionCheckResult(
                questionId = question.id,
                isCorrect = false,
                earnedPoints = 0,
                maxPoints = maxPoints,
                matchReason = "Ответ не дан",
                questionText = question.text
            )
        }

        return when (question.type) {
            QuestionType.SINGLE_CHOICE -> {
                val correctIds = question.options.filter { it.isCorrect }.map { it.id }.toSet()
                val correct = correctIds.size == 1 && answer.selectedOptionIds == correctIds
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = correct,
                    earnedPoints = if (correct) maxPoints else 0,
                    maxPoints = maxPoints,
                    matchReason = if (correct) "SINGLE_CHOICE" else "NO_MATCH"
                )
            }

            QuestionType.MULTIPLE_CHOICE -> {
                val correctIds = question.options.filter { it.isCorrect }.map { it.id }.toSet()
                val correct = correctIds.isNotEmpty() && answer.selectedOptionIds == correctIds
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = correct,
                    earnedPoints = if (correct) maxPoints else 0,
                    maxPoints = maxPoints,
                    matchReason = if (correct) "MULTIPLE_CHOICE" else "NO_MATCH"
                )
            }

                QuestionType.TEXT_INPUT -> {
                val textResult = textMatcher.match(
                    studentInput = answer.textAnswer.orEmpty(),
                    correctAnswers = question.correctTextAnswers,
                    autoSynonyms = question.autoSynonyms,
                    allowTypos = allowTypos
                )
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = textResult.isMatch,
                    earnedPoints = if (textResult.isMatch) maxPoints else 0,
                    maxPoints = maxPoints,
                    needsManualReview = textResult.needsManualReview,
                    matchReason = textResult.matchType.name,
                    matchedReference = textResult.matchedReference ?: question.correctTextAnswers.firstOrNull(),
                    questionText = question.text,
                    studentAnswer = answer.textAnswer
                )
            }

            QuestionType.NUMBER_INPUT -> {
                val numResult = numberMatcher.match(
                    studentInput = answer.textAnswer.orEmpty(),
                    expectedRange = question.numberRange
                )
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = numResult.isMatch,
                    earnedPoints = if (numResult.isMatch) maxPoints else 0,
                    maxPoints = maxPoints,
                    matchReason = if (numResult.isMatch) "NUMBER_RANGE" else "NO_MATCH"
                )
            }

            QuestionType.ORDERING -> {
                val expectedOrder = question.options.map { it.id }
                val correct = expectedOrder.isNotEmpty() && answer.orderedOptionIds == expectedOrder
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = correct,
                    earnedPoints = if (correct) maxPoints else 0,
                    maxPoints = maxPoints,
                    matchReason = if (correct) "ORDERING" else "NO_MATCH"
                )
            }

            QuestionType.MATCHING -> {
                val expectedPairs = question.matchingPairs.associate { it.id to it.id }
                val correct = expectedPairs.isNotEmpty() && answer.matchedPairs == expectedPairs
                QuestionCheckResult(
                    questionId = question.id,
                    isCorrect = correct,
                    earnedPoints = if (correct) maxPoints else 0,
                    maxPoints = maxPoints,
                    matchReason = if (correct) "MATCHING" else "NO_MATCH"
                )
            }
        }
    }

    fun isCorrect(
        question: Question,
        answer: StudentAnswer,
        allowTypos: Boolean = true
    ): Boolean = check(question, answer, allowTypos).isCorrect
}
