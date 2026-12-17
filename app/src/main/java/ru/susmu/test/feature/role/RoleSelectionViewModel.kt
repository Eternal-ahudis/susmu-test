package ru.susmu.test.feature.role

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.susmu.test.core.model.UserRole

data class RoleSelectionUiState(
    val lastSelectedRole: UserRole? = null
)

class RoleSelectionViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(RoleSelectionUiState())
    val uiState: StateFlow<RoleSelectionUiState> = _uiState.asStateFlow()

    fun onRoleChosen(role: UserRole) {
        _uiState.value = _uiState.value.copy(lastSelectedRole = role)
    }
}
