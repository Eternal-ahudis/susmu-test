package ru.susmu.test.feature.student

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.susmu.test.core.client.DiscoveredServer
import ru.susmu.test.core.client.LocalTestClient
import ru.susmu.test.core.client.NsdDiscoveryManager

data class StudentHomeUiState(
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val statusMessage: String = "Готово к поиску сервера преподавателя в локальной сети"
)

class StudentHomeViewModel(
    @Suppress("unused") private val nsdDiscoveryManager: NsdDiscoveryManager,
    @Suppress("unused") private val testClient: LocalTestClient
) : ViewModel() {
    private val _uiState = MutableStateFlow(StudentHomeUiState())
    val uiState: StateFlow<StudentHomeUiState> = _uiState.asStateFlow()
}
