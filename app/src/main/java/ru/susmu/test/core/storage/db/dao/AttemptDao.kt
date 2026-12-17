package ru.susmu.test.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import ru.susmu.test.core.storage.db.entity.AttemptEntity

/**
 * DAO для хранения и наблюдения за попытками студентов в рамках сессии.
 */
@Dao
interface AttemptDao {

    @Query("SELECT * FROM attempts WHERE sessionId = :sessionId ORDER BY finishedAt DESC")
    fun observeAttemptsForSession(sessionId: String): Flow<List<AttemptEntity>>

    @Query(
        """
        SELECT * FROM attempts
        WHERE sessionId = :sessionId AND needsManualReview = 1
        ORDER BY finishedAt DESC
        """
    )
    fun observeAttemptsNeedingReview(sessionId: String): Flow<List<AttemptEntity>>

    @Query("SELECT * FROM attempts WHERE id = :attemptId LIMIT 1")
    suspend fun getAttemptById(attemptId: String): AttemptEntity?

    @Upsert
    suspend fun upsertAttempt(attempt: AttemptEntity)

    @Query("DELETE FROM attempts WHERE id = :attemptId")
    suspend fun deleteAttemptById(attemptId: String)
}
