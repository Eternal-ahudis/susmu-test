package ru.susmu.test.feature.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import ru.susmu.test.core.storage.repository.TestRepository

data class EditorHomeUiState(
    val packageCount: Int = 0
)

class EditorHomeViewModel(
    testRepository: TestRepository
) : ViewModel() {

    val uiState: StateFlow<EditorHomeUiState> = testRepository.observeAllTests()
        .map { EditorHomeUiState(packageCount = it.size) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = EditorHomeUiState()
        )
}
