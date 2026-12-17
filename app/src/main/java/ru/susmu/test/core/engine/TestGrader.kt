package ru.susmu.test.core.engine

import ru.susmu.test.core.model.AttemptResult
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.ViolationEvent
import kotlin.math.roundToInt

/**
 * Вычисляет итоговую оценку, процент выполнения и формирует [AttemptResult].
 */
class TestGrader(
    private val answerChecker: AnswerChecker = AnswerChecker()
) {

    fun grade(
        test: TestDocument,
        answers: Map<String, StudentAnswer>,
        attemptId: String,
        studentName: String,
        studentGroup: String = "",
        startedAt: Long = 0L,
        finishedAt: Long = startedAt,
        questionsToGrade: List<Question> = test.questions,
        violations: List<ViolationEvent> = emptyList()
    ): AttemptResult {
        val questionResults = questionsToGrade.map { question ->
            answerChecker.check(
                question = question,
                answer = answers[question.id],
                allowTypos = test.settings.allowTypos
            )
        }

        val maxPoints = questionResults.sumOf { it.maxPoints }
        val earnedPoints = questionResults.sumOf { it.earnedPoints }
        val percentage = if (maxPoints == 0) {
            0.0
        } else {
            ((earnedPoints.toDouble() / maxPoints.toDouble()) * 1000.0).roundToInt() / 10.0
        }
        val grade = test.settings.gradeScale.gradeFor(percentage)

        return AttemptResult(
            attemptId = attemptId,
            testId = test.id,
            studentName = studentName,
            studentGroup = studentGroup,
            startedAt = startedAt,
            finishedAt = finishedAt,
            earnedPoints = earnedPoints,
            maxPoints = maxPoints,
            percentage = percentage,
            grade = grade,
            passed = grade >= 3,
            questionResults = questionResults,
            violations = violations
        )
    }
}
