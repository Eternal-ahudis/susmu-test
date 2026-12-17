package ru.susmu.test.feature.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.storage.db.dao.QuestionDao
import ru.susmu.test.core.storage.db.dao.TestDao
import ru.susmu.test.core.storage.db.entity.QuestionEntity
import ru.susmu.test.core.storage.db.entity.TestEntity
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.repository.TestRepository
import ru.susmu.test.feature.editor.questionedit.QuestionEditViewModel

@OptIn(ExperimentalCoroutinesApi::class)
class QuestionEditViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeTestDao : TestDao {
        private val items = MutableStateFlow<Map<String, TestEntity>>(emptyMap())
        override fun observeAllTests(): Flow<List<TestEntity>> = items.map { it.values.toList() }
        override fun observeTestById(testId: String): Flow<TestEntity?> = items.map { it[testId] }
        override suspend fun getTestById(testId: String): TestEntity? = items.value[testId]
        override suspend fun upsertTest(test: TestEntity) { items.value = items.value + (test.id to test) }
        override suspend fun updateQuestionCounts(testId: String, validCount: Int, invalidCount: Int, updatedAt: Long) {
            val cur = items.value[testId] ?: return
            items.value = items.value + (testId to cur.copy(validQuestionCount = validCount, invalidQuestionCount = invalidCount, updatedAt = updatedAt))
        }
        override suspend fun deleteTestById(testId: String) { items.value = items.value - testId }
    }

    private class FakeQuestionDao : QuestionDao {
        private val items = MutableStateFlow<Map<String, QuestionEntity>>(emptyMap())
        override fun observeQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            items.map { m -> m.values.filter { it.testId == testId }.sortedBy { it.orderIndex } }
        override fun observeInvalidQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            items.map { m -> m.values.filter { it.testId == testId && !it.isValid }.sortedBy { it.orderIndex } }
        override suspend fun getQuestionsForTest(testId: String): List<QuestionEntity> =
            items.value.values.filter { it.testId == testId }.sortedBy { it.orderIndex }
        override suspend fun getQuestionById(questionId: String): QuestionEntity? = items.value[questionId]
        override suspend fun upsertQuestion(question: QuestionEntity) { items.value = items.value + (question.id to question) }
        override suspend fun upsertQuestions(questions: List<QuestionEntity>) {
            val next = items.value.toMutableMap()
            questions.forEach { next[it.id] = it }
            items.value = next
        }
        override suspend fun deleteQuestionById(questionId: String) { items.value = items.value - questionId }
        override suspend fun deleteQuestionsForTest(testId: String) { items.value = items.value.filterValues { it.testId != testId } }
        override suspend fun countValidQuestions(testId: String): Int = items.value.values.count { it.testId == testId && it.isValid }
        override suspend fun countInvalidQuestions(testId: String): Int = items.value.values.count { it.testId == testId && !it.isValid }
    }

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `saves TEXT_INPUT with autoSynonyms and SINGLE_CHOICE with pinToBottom to repository`() = runTest(testDispatcher) {
        val repository = TestRepository(
            testDao = FakeTestDao(),
            questionDao = FakeQuestionDao(),
            questionValidator = QuestionValidator(),
            mappers = StorageMappers()
        )
        repository.saveTestDocument(
            TestDocument(id = "t1", title = "Терапия", subject = "Внутренние болезни")
        )

        // 1. Создаём текстовый вопрос с авто-синонимами
        val vmText = QuestionEditViewModel(
            testId = "t1",
            questionId = null,
            testRepository = repository,
            questionValidator = QuestionValidator(),
            mediaStorage = null
        )
        vmText.onTypeSelected(QuestionType.TEXT_INPUT)
        vmText.onPoolSelected(QuestionPool.EXAM_ONLY)
        vmText.onTextChanged("Основной дыхательный пигмент крови?")
        vmText.onCorrectTextAnswersChanged("Гемоглобин")
        vmText.onAutoSynonymsChanged("Hb")
        vmText.onExplanationChanged("Гемоглобин переносит кислород от лёгких к тканям")

        var savedCount = 0
        vmText.saveQuestion { savedCount++ }
        advanceUntilIdle()

        // 2. Создаём вопрос с выбором и закреплённым нижним вариантом
        val vmChoice = QuestionEditViewModel(
            testId = "t1",
            questionId = null,
            testRepository = repository,
            questionValidator = QuestionValidator(),
            mediaStorage = null
        )
        vmChoice.onTextChanged("Признаки воспаления:")
        val opt1 = vmChoice.uiState.value.options[0].id
        val opt2 = vmChoice.uiState.value.options[1].id
        vmChoice.onOptionTextChanged(opt1, "Гиперемия")
        vmChoice.onOptionTextChanged(opt2, "Все вышеперечисленные")
        vmChoice.onOptionPinBottomToggled(opt2)
        vmChoice.saveQuestion { savedCount++ }
        advanceUntilIdle()

        assertEquals(2, savedCount)
        val summary = repository.observeAllTests().first().single()
        assertEquals(2, summary.validQuestionCount)
        assertEquals(0, summary.invalidQuestionCount)

        val doc = repository.getTestDocument("t1")!!
        assertEquals(listOf("Hb"), doc.questions[0].autoSynonyms)
        assertEquals(QuestionPool.EXAM_ONLY, doc.questions[0].pool)
        assertTrue(doc.questions[1].options[1].pinToBottom)
    }
}
