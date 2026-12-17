package ru.susmu.test.feature.admin.history

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.core.storage.repository.TestRepository
import ru.susmu.test.feature.admin.report.SessionReportExporter

data class SessionHistoryItem(
    val sessionId: String,
    val testTitle: String,
    val mode: TestMode,
    val startedAt: Long,
    val isActive: Boolean
)

data class SessionHistoryUiState(
    val sessions: List<SessionHistoryItem> = emptyList()
)

class SessionHistoryViewModel(
    private val sessionRepository: SessionRepository,
    testRepository: TestRepository,
    private val reportExporter: SessionReportExporter
) : ViewModel() {

    val uiState: StateFlow<SessionHistoryUiState> = combine(
        sessionRepository.observeAllSessions(),
        testRepository.observeAllTests()
    ) { sessions, tests ->
        val titlesById = tests.associate { it.id to it.title }
        SessionHistoryUiState(
            sessions = sessions.map { session ->
                SessionHistoryItem(
                    sessionId = session.id,
                    testTitle = titlesById[session.testId] ?: session.testId,
                    mode = session.mode,
                    startedAt = session.startedAt,
                    isActive = session.isActive
                )
            }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SessionHistoryUiState()
    )

    fun exportSessionReport(
        context: Context,
        item: SessionHistoryItem,
        onShareIntentReady: (Intent) -> Unit
    ) {
        viewModelScope.launch {
            val attempts = sessionRepository.observeAttemptsForSession(item.sessionId).first()
            val intent = withContext(Dispatchers.IO) {
                reportExporter.createShareIntent(
                    context = context,
                    sessionTitle = item.testTitle,
                    attempts = attempts
                )
            }
            onShareIntentReady(intent)
        }
    }
}
