package ru.susmu.test.core.storage.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.susmu.test.core.model.ExamSession
import ru.susmu.test.core.storage.db.dao.AttemptDao
import ru.susmu.test.core.storage.db.dao.ExamSessionDao
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.core.storage.mapper.StorageMappers

/**
 * Репозиторий экзаменационных сессий и попыток студентов.
 */
class SessionRepository(
    private val examSessionDao: ExamSessionDao,
    private val attemptDao: AttemptDao,
    private val mappers: StorageMappers
) {

    fun observeAllSessions(): Flow<List<ExamSession>> =
        examSessionDao.observeAllSessions().map { it.map(mappers::toExamSession) }

    fun observeActiveSessions(): Flow<List<ExamSession>> =
        examSessionDao.observeActiveSessions().map { it.map(mappers::toExamSession) }

    fun observeSessionsForTest(testId: String): Flow<List<ExamSession>> =
        examSessionDao.observeSessionsForTest(testId).map { it.map(mappers::toExamSession) }

    fun observeAttemptsForSession(
        sessionId: String,
        onlyNeedsManualReview: Boolean = false
    ): Flow<List<AttemptRecord>> {
        val source = if (onlyNeedsManualReview) {
            attemptDao.observeAttemptsNeedingReview(sessionId)
        } else {
            attemptDao.observeAttemptsForSession(sessionId)
        }
        return source.map { entities ->
            entities.map { entity -> mappers.toAttemptRecord(entity) }
        }
    }

    suspend fun getSession(sessionId: String): ExamSession? =
        examSessionDao.getSessionById(sessionId)?.let(mappers::toExamSession)

    suspend fun saveSession(session: ExamSession) {
        examSessionDao.upsertSession(mappers.toExamSessionEntity(session))
    }

    suspend fun finishSession(
        sessionId: String,
        finishedAt: Long = System.currentTimeMillis()
    ) {
        examSessionDao.finishSession(sessionId = sessionId, finishedAt = finishedAt)
    }

    suspend fun saveAttempt(record: AttemptRecord) {
        attemptDao.upsertAttempt(mappers.toAttemptEntity(record))
    }

    suspend fun getAttempt(attemptId: String): AttemptRecord? {
        val entity = attemptDao.getAttemptById(attemptId) ?: return null
        val session = examSessionDao.getSessionById(entity.sessionId)
        return mappers.toAttemptRecord(entity, testId = session?.testId.orEmpty())
    }
}
