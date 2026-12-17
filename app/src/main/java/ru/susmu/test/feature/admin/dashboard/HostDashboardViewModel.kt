package ru.susmu.test.feature.admin.dashboard

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.susmu.test.core.server.ConnectedStudentState
import ru.susmu.test.core.server.ExamHostService
import ru.susmu.test.core.server.ExamSessionController
import ru.susmu.test.core.server.HostSessionState
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.feature.admin.report.SessionReportExporter

data class HostDashboardUiState(
    val hostState: HostSessionState = HostSessionState(),
    val isQrExpanded: Boolean = true,
    val showFinishConfirm: Boolean = false,
    val selectedStudent: ConnectedStudentState? = null,
    val selectedAttemptRecord: AttemptRecord? = null
) {
    val submittedCount: Int
        get() = hostState.connectedStudents.count { it.isFinished }

    val totalViolationsCount: Int
        get() = hostState.connectedStudents.sumOf { it.violations.size }
}

class HostDashboardViewModel(
    private val controller: ExamSessionController,
    private val sessionRepository: SessionRepository,
    private val reportExporter: SessionReportExporter
) : ViewModel() {

    private val isQrExpanded = MutableStateFlow(true)
    private val showFinishConfirm = MutableStateFlow(false)
    private val selectedStudentId = MutableStateFlow<String?>(null)
    private val selectedAttemptRecord = MutableStateFlow<AttemptRecord?>(null)

    val uiState: StateFlow<HostDashboardUiState> = combine(
        controller.state,
        isQrExpanded,
        showFinishConfirm,
        selectedStudentId,
        selectedAttemptRecord
    ) { host, qrExpanded, finishConfirm, studentId, attemptRecord ->
        val selectedStudent = studentId?.let { id ->
            host.connectedStudents.firstOrNull { it.attemptId == id }
        }
        HostDashboardUiState(
            hostState = host,
            isQrExpanded = qrExpanded,
            showFinishConfirm = finishConfirm,
            selectedStudent = selectedStudent,
            selectedAttemptRecord = attemptRecord
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HostDashboardUiState()
    )

    fun toggleQr() {
        isQrExpanded.update { !it }
    }

    fun requestFinishSession() {
        showFinishConfirm.value = true
    }

    fun dismissFinishSession() {
        showFinishConfirm.value = false
    }

    fun confirmFinishSession(context: Context, onFinished: () -> Unit) {
        showFinishConfirm.value = false
        context.startService(ExamHostService.stopIntent(context))
        onFinished()
    }

    fun selectStudent(attemptId: String) {
        selectedStudentId.value = attemptId
        viewModelScope.launch {
            selectedAttemptRecord.value = sessionRepository.getAttempt(attemptId)
        }
    }

    fun dismissStudentDetail() {
        selectedStudentId.value = null
        selectedAttemptRecord.value = null
    }

    fun forceFinishStudent(attemptId: String) {
        viewModelScope.launch {
            controller.sendForceFinish(
                attemptId = attemptId,
                reason = "Тестирование завершено преподавателем"
            )
        }
    }

    fun overrideQuestionResult(
        attemptId: String,
        questionId: String,
        accepted: Boolean
    ) {
        viewModelScope.launch {
            val updated = controller.overrideQuestionResult(attemptId, questionId, accepted)
            if (updated != null) {
                selectedAttemptRecord.value = updated
            }
        }
    }

    fun exportReport(context: Context, onShareIntentReady: (Intent) -> Unit) {
        val state = uiState.value.hostState
        val sessionId = state.sessionId ?: return
        viewModelScope.launch {
            val attempts = sessionRepository.observeAttemptsForSession(sessionId).first()
            val intent = withContext(Dispatchers.IO) {
                reportExporter.createShareIntent(
                    context = context,
                    sessionTitle = state.testTitle.ifBlank { "vedomost" },
                    attempts = attempts
                )
            }
            onShareIntentReady(intent)
        }
    }
}
