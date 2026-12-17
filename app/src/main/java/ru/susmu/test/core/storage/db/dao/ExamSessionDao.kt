package ru.susmu.test.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import ru.susmu.test.core.storage.db.entity.ExamSessionEntity

/**
 * DAO для управления экзаменационными и тренировочными сессиями.
 */
@Dao
interface ExamSessionDao {

    @Query("SELECT * FROM exam_sessions ORDER BY startedAt DESC")
    fun observeAllSessions(): Flow<List<ExamSessionEntity>>

    @Query("SELECT * FROM exam_sessions WHERE isActive = 1 ORDER BY startedAt DESC")
    fun observeActiveSessions(): Flow<List<ExamSessionEntity>>

    @Query("SELECT * FROM exam_sessions WHERE testId = :testId ORDER BY startedAt DESC")
    fun observeSessionsForTest(testId: String): Flow<List<ExamSessionEntity>>

    @Query("SELECT * FROM exam_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ExamSessionEntity?

    @Upsert
    suspend fun upsertSession(session: ExamSessionEntity)

    @Query(
        """
        UPDATE exam_sessions
        SET isActive = 0,
            finishedAt = :finishedAt
        WHERE id = :sessionId
        """
    )
    suspend fun finishSession(sessionId: String, finishedAt: Long)

    @Query("DELETE FROM exam_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: String)
}
