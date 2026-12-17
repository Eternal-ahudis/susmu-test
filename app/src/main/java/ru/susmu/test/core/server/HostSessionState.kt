package ru.susmu.test.core.server

import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.ViolationEvent

/**
 * Текущее состояние подключённого студента в активной сессии.
 */
data class ConnectedStudentState(
    val attemptId: String,
    val studentName: String,
    val studentGroup: String,
    val clientPlatform: ClientPlatform,
    val joinedAt: Long,
    val isOnline: Boolean = false,
    val answeredCount: Int = 0,
    val totalQuestions: Int = 0,
    val currentQuestionIndex: Int = 0,
    val violations: List<ViolationEvent> = emptyList(),
    val isFinished: Boolean = false,
    val score: Int? = null,
    val maxScore: Int? = null,
    val grade: Int? = null,
    val needsManualReview: Boolean = false
)

/**
 * Реактивное состояние встроенного локального сервера преподавателя.
 */
data class HostSessionState(
    val isRunning: Boolean = false,
    val sessionId: String? = null,
    val testId: String? = null,
    val testTitle: String = "",
    val mode: TestMode = TestMode.EXAM,
    val hostIp: String? = null,
    val port: Int = LocalTestServer.DEFAULT_PORT,
    val pinCode: String = "",
    val connectedStudents: List<ConnectedStudentState> = emptyList(),
    val startedAt: Long? = null
) {
    val connectedCount: Int
        get() = connectedStudents.size

    val baseUrl: String?
        get() = hostIp?.let { "http://$it:$port" }
}
