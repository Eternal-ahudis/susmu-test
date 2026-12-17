package ru.susmu.test.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import ru.susmu.test.core.storage.db.entity.QuestionEntity

/**
 * DAO для работы с вопросами теста и фильтрации битых вопросов.
 */
@Dao
interface QuestionDao {

    @Query("SELECT * FROM questions WHERE testId = :testId ORDER BY orderIndex ASC")
    fun observeQuestionsForTest(testId: String): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE testId = :testId AND isValid = 0 ORDER BY orderIndex ASC")
    fun observeInvalidQuestionsForTest(testId: String): Flow<List<QuestionEntity>>

    @Query("SELECT * FROM questions WHERE testId = :testId ORDER BY orderIndex ASC")
    suspend fun getQuestionsForTest(testId: String): List<QuestionEntity>

    @Query("SELECT * FROM questions WHERE id = :questionId LIMIT 1")
    suspend fun getQuestionById(questionId: String): QuestionEntity?

    @Upsert
    suspend fun upsertQuestion(question: QuestionEntity)

    @Upsert
    suspend fun upsertQuestions(questions: List<QuestionEntity>)

    @Query("DELETE FROM questions WHERE id = :questionId")
    suspend fun deleteQuestionById(questionId: String)

    @Query("DELETE FROM questions WHERE testId = :testId")
    suspend fun deleteQuestionsForTest(testId: String)

    @Query("SELECT COUNT(*) FROM questions WHERE testId = :testId AND isValid = 1")
    suspend fun countValidQuestions(testId: String): Int

    @Query("SELECT COUNT(*) FROM questions WHERE testId = :testId AND isValid = 0")
    suspend fun countInvalidQuestions(testId: String): Int
}
