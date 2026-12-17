package ru.susmu.test.feature.admin

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.server.ExamHostService
import ru.susmu.test.core.server.ExamSessionController
import ru.susmu.test.core.server.HostSessionState
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.storage.repository.TestRepository

data class AdminHomeUiState(
    val hostState: HostSessionState = HostSessionState(),
    val tests: List<TestSummary> = emptyList(),
    val setupTarget: TestSummary? = null
)

class AdminHomeViewModel(
    initialConductTestId: String? = null,
    examSessionController: ExamSessionController,
    testRepository: TestRepository
) : ViewModel() {

    private val setupTargetId = MutableStateFlow(initialConductTestId)

    val uiState: StateFlow<AdminHomeUiState> = combine(
        examSessionController.state,
        testRepository.observeAllTests(),
        setupTargetId
    ) { host, tests, targetId ->
        val target = targetId?.let { id -> tests.firstOrNull { it.id == id } }
        AdminHomeUiState(
            hostState = host,
            tests = tests,
            setupTarget = target
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AdminHomeUiState()
    )

    fun openSetup(testId: String) {
        setupTargetId.value = testId
    }

    fun dismissSetup() {
        setupTargetId.value = null
    }

    fun startSession(
        context: Context,
        testId: String,
        mode: TestMode,
        onStarted: () -> Unit
    ) {
        setupTargetId.value = null
        ContextCompat.startForegroundService(
            context,
            ExamHostService.startIntent(context, testId = testId, mode = mode)
        )
        onStarted()
    }
}
