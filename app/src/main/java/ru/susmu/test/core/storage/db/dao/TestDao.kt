package ru.susmu.test.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import ru.susmu.test.core.storage.db.entity.TestEntity

/**
 * DAO для работы с тестами в локальной базе данных.
 */
@Dao
interface TestDao {

    @Query("SELECT * FROM tests ORDER BY updatedAt DESC")
    fun observeAllTests(): Flow<List<TestEntity>>

    @Query("SELECT * FROM tests WHERE id = :testId LIMIT 1")
    fun observeTestById(testId: String): Flow<TestEntity?>

    @Query("SELECT * FROM tests WHERE id = :testId LIMIT 1")
    suspend fun getTestById(testId: String): TestEntity?

    @Upsert
    suspend fun upsertTest(test: TestEntity)

    @Query(
        """
        UPDATE tests
        SET validQuestionCount = :validCount,
            invalidQuestionCount = :invalidCount,
            updatedAt = :updatedAt
        WHERE id = :testId
        """
    )
    suspend fun updateQuestionCounts(
        testId: String,
        validCount: Int,
        invalidCount: Int,
        updatedAt: Long
    )

    @Query("DELETE FROM tests WHERE id = :testId")
    suspend fun deleteTestById(testId: String)
}
