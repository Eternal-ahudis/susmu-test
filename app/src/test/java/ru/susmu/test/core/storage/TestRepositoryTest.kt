package ru.susmu.test.core.storage

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.storage.db.dao.QuestionDao
import ru.susmu.test.core.storage.db.dao.TestDao
import ru.susmu.test.core.storage.db.entity.QuestionEntity
import ru.susmu.test.core.storage.db.entity.TestEntity
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.repository.TestRepository

class TestRepositoryTest {

    private class FakeTestDao : TestDao {
        private val items = MutableStateFlow<Map<String, TestEntity>>(emptyMap())

        override fun observeAllTests(): Flow<List<TestEntity>> =
            items.map { map -> map.values.sortedByDescending { it.updatedAt } }

        override fun observeTestById(testId: String): Flow<TestEntity?> =
            items.map { it[testId] }

        override suspend fun getTestById(testId: String): TestEntity? = items.value[testId]

        override suspend fun upsertTest(test: TestEntity) {
            items.value = items.value + (test.id to test)
        }

        override suspend fun updateQuestionCounts(
            testId: String,
            validCount: Int,
            invalidCount: Int,
            updatedAt: Long
        ) {
            val current = items.value[testId] ?: return
            items.value = items.value + (
                testId to current.copy(
                    validQuestionCount = validCount,
                    invalidQuestionCount = invalidCount,
                    updatedAt = updatedAt
                )
            )
        }

        override suspend fun deleteTestById(testId: String) {
            items.value = items.value - testId
        }
    }

    private class FakeQuestionDao : QuestionDao {
        private val items = MutableStateFlow<Map<String, QuestionEntity>>(emptyMap())

        override fun observeQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            items.map { map ->
                map.values.filter { it.testId == testId }.sortedBy { it.orderIndex }
            }

        override fun observeInvalidQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            items.map { map ->
                map.values.filter { it.testId == testId && !it.isValid }.sortedBy { it.orderIndex }
            }

        override suspend fun getQuestionsForTest(testId: String): List<QuestionEntity> =
            items.value.values.filter { it.testId == testId }.sortedBy { it.orderIndex }

        override suspend fun getQuestionById(questionId: String): QuestionEntity? =
            items.value[questionId]

        override suspend fun upsertQuestion(question: QuestionEntity) {
            items.value = items.value + (question.id to question)
        }

        override suspend fun upsertQuestions(questions: List<QuestionEntity>) {
            val updated = items.value.toMutableMap()
            questions.forEach { updated[it.id] = it }
            items.value = updated
        }

        override suspend fun deleteQuestionById(questionId: String) {
            items.value = items.value - questionId
        }

        override suspend fun deleteQuestionsForTest(testId: String) {
            items.value = items.value.filterValues { it.testId != testId }
        }

        override suspend fun countValidQuestions(testId: String): Int =
            items.value.values.count { it.testId == testId && it.isValid }

        override suspend fun countInvalidQuestions(testId: String): Int =
            items.value.values.count { it.testId == testId && !it.isValid }
    }

    @Test
    fun `saveTestDocument and saveQuestion auto-validate questions and recalculate counts`() = runTest {
        val repository = TestRepository(
            testDao = FakeTestDao(),
            questionDao = FakeQuestionDao(),
            questionValidator = QuestionValidator(),
            mappers = StorageMappers()
        )

        val validQ = Question(
            id = "q1",
            type = QuestionType.SINGLE_CHOICE,
            text = "Валидный вопрос",
            options = listOf(
                AnswerOption("a", "Верно", isCorrect = true),
                AnswerOption("b", "Неверно", isCorrect = false)
            )
        )
        val brokenQ = Question(
            id = "q2",
            type = QuestionType.SINGLE_CHOICE,
            text = "Вопрос без ответа",
            options = listOf(AnswerOption("a", "Только 1 вариант", isCorrect = false))
        )

        val doc = TestDocument(
            id = "t1",
            title = "Анатомия",
            subject = "Анатомия человека",
            questions = listOf(validQ, brokenQ),
            createdAt = 100L,
            updatedAt = 100L
        )
        repository.saveTestDocument(doc)

        // После сохранения теста 1 валидный и 1 невалидный вопрос
        val summaryAfterInit = repository.observeAllTests().first().single()
        assertEquals(1, summaryAfterInit.validQuestionCount)
        assertEquals(1, summaryAfterInit.invalidQuestionCount)

        // Фильтр «только с ошибками» возвращает только q2 с причинами ошибок
        val invalidOnly = repository.observeQuestions("t1", onlyInvalid = true).first()
        assertEquals(1, invalidOnly.size)
        assertEquals("q2", invalidOnly.first().question.id)
        assertFalse(invalidOnly.first().isValid)
        assertTrue(invalidOnly.first().validationErrors.isNotEmpty())

        // Исправляем q2 через saveQuestion -> счётчики пересчитываются автоматически
        val fixedQ2 = brokenQ.copy(
            options = listOf(
                AnswerOption("a", "Вариант 1", isCorrect = true),
                AnswerOption("b", "Вариант 2", isCorrect = false)
            )
        )
        val validationAfterFix = repository.saveQuestion("t1", fixedQ2, updatedAt = 200L)
        assertTrue(validationAfterFix.isValid)

        val summaryAfterFix = repository.observeAllTests().first().single()
        assertEquals(2, summaryAfterFix.validQuestionCount)
        assertEquals(0, summaryAfterFix.invalidQuestionCount)
        assertTrue(repository.observeQuestions("t1", onlyInvalid = true).first().isEmpty())

        // Удаляем q1 -> остаётся 1 валидный
        repository.deleteQuestion("t1", "q1", updatedAt = 300L)
        val summaryAfterDelete = repository.observeAllTests().first().single()
        assertEquals(1, summaryAfterDelete.validQuestionCount)
        assertEquals(0, summaryAfterDelete.invalidQuestionCount)
    }
}
