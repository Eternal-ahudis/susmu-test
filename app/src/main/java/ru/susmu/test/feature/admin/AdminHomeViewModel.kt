package ru.susmu.test.feature.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.susmu.test.core.server.LocalTestServer
import ru.susmu.test.core.storage.repository.TestRepository

data class AdminHomeUiState(
    val isServerRunning: Boolean = false,
    val savedTestsCount: Int = 0
)

class AdminHomeViewModel(
    private val localTestServer: LocalTestServer,
    testRepository: TestRepository
) : ViewModel() {

    val uiState: StateFlow<AdminHomeUiState> = combine(
        localTestServer.isRunning,
        testRepository.observeAllTests()
    ) { running, tests ->
        AdminHomeUiState(
            isServerRunning = running,
            savedTestsCount = tests.size
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AdminHomeUiState()
    )

    fun toggleServer() {
        if (localTestServer.isRunning.value) {
            localTestServer.stop()
        } else {
            localTestServer.start()
        }
    }
}
