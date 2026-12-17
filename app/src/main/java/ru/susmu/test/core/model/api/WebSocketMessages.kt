package ru.susmu.test.core.model.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import ru.susmu.test.core.model.ViolationEvent

/**
 * Полиморфный контракт WebSocket-сообщений между устройством студента и сервером преподавателя.
 */
@Serializable
sealed interface SessionWsMessage {

    @Serializable
    @SerialName("progress_update")
    data class ProgressUpdate(
        val sessionId: String,
        val attemptId: String,
        val studentName: String,
        val answeredCount: Int,
        val totalQuestions: Int,
        val currentQuestionIndex: Int,
        val timestamp: Long = System.currentTimeMillis()
    ) : SessionWsMessage

    @Serializable
    @SerialName("violation_alert")
    data class ViolationAlert(
        val sessionId: String,
        val attemptId: String,
        val studentName: String,
        val event: ViolationEvent
    ) : SessionWsMessage

    @Serializable
    @SerialName("force_finish")
    data class ForceFinishCommand(
        val sessionId: String,
        val reason: String,
        val issuedAt: Long = System.currentTimeMillis()
    ) : SessionWsMessage
}
