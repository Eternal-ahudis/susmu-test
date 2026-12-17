package ru.susmu.test.core.storage.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.ValidationResult
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.storage.db.dao.QuestionDao
import ru.susmu.test.core.storage.db.dao.TestDao
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.storage.mapper.ValidatedQuestion

/**
 * Репозиторий управления тестами и вопросами.
 * При каждом сохранении/обновлении вопроса автоматически прогоняет его через [QuestionValidator],
 * обновляет `isValid`, `validationErrorsJson` и пересчитывает `validQuestionCount` / `invalidQuestionCount` у теста.
 */
class TestRepository(
    private val testDao: TestDao,
    private val questionDao: QuestionDao,
    private val questionValidator: QuestionValidator,
    private val mappers: StorageMappers
) {

    fun observeAllTests(): Flow<List<TestSummary>> =
        testDao.observeAllTests().map { entities ->
            entities.map(mappers::toTestSummary)
        }

    fun observeTestDocument(testId: String): Flow<TestDocument?> =
        combine(
            testDao.observeTestById(testId),
            questionDao.observeQuestionsForTest(testId)
        ) { testEntity, questionEntities ->
            testEntity?.let { mappers.toTestDocument(it, questionEntities) }
        }

    fun observeQuestions(
        testId: String,
        onlyInvalid: Boolean = false
    ): Flow<List<ValidatedQuestion>> {
        val source = if (onlyInvalid) {
            questionDao.observeInvalidQuestionsForTest(testId)
        } else {
            questionDao.observeQuestionsForTest(testId)
        }
        return source.map { entities -> entities.map(mappers::toValidatedQuestion) }
    }

    suspend fun getTestDocument(testId: String): TestDocument? {
        val testEntity = testDao.getTestById(testId) ?: return null
        val questionEntities = questionDao.getQuestionsForTest(testId)
        return mappers.toTestDocument(testEntity, questionEntities)
    }

    suspend fun saveTestDocument(document: TestDocument) {
        val validatedPairs = document.questions.mapIndexed { index, question ->
            val validation = questionValidator.validate(question)
            mappers.toQuestionEntity(
                testId = document.id,
                question = question,
                orderIndex = index,
                validationResult = validation
            )
        }
        val validCount = validatedPairs.count { it.isValid }
        val invalidCount = validatedPairs.size - validCount

        testDao.upsertTest(
            mappers.toTestEntity(
                document = document,
                validQuestionCount = validCount,
                invalidQuestionCount = invalidCount
            )
        )
        questionDao.deleteQuestionsForTest(document.id)
        if (validatedPairs.isNotEmpty()) {
            questionDao.upsertQuestions(validatedPairs)
        }
    }

    suspend fun saveQuestion(
        testId: String,
        question: Question,
        orderIndex: Int? = null,
        updatedAt: Long = System.currentTimeMillis()
    ): ValidationResult {
        val validation = questionValidator.validate(question)
        val resolvedOrderIndex = orderIndex
            ?: questionDao.getQuestionById(question.id)?.orderIndex
            ?: questionDao.getQuestionsForTest(testId).size

        val entity = mappers.toQuestionEntity(
            testId = testId,
            question = question,
            orderIndex = resolvedOrderIndex,
            validationResult = validation
        )
        questionDao.upsertQuestion(entity)
        recalculateQuestionCounts(testId = testId, updatedAt = updatedAt)
        return validation
    }

    suspend fun deleteQuestion(
        testId: String,
        questionId: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        questionDao.deleteQuestionById(questionId)
        recalculateQuestionCounts(testId = testId, updatedAt = updatedAt)
    }

    suspend fun deleteTest(testId: String) {
        testDao.deleteTestById(testId)
    }

    suspend fun recalculateQuestionCounts(
        testId: String,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val validCount = questionDao.countValidQuestions(testId)
        val invalidCount = questionDao.countInvalidQuestions(testId)
        testDao.updateQuestionCounts(
            testId = testId,
            validCount = validCount,
            invalidCount = invalidCount,
            updatedAt = updatedAt
        )
    }
}
