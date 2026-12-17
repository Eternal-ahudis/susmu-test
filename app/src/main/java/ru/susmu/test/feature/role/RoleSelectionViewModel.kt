package ru.susmu.test.feature.role

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import ru.susmu.test.core.model.UserRole
import ru.susmu.test.core.storage.TeacherPinStore

enum class PinDialogMode {
    NONE,
    SETUP_FIRST_TIME,
    VERIFY_EXISTING
}

enum class PinValidationError {
    LENGTH,
    MISMATCH,
    WRONG
}

data class RoleSelectionUiState(
    val lastSelectedRole: UserRole? = null,
    val isTeacherPinConfigured: Boolean = false,
    val pinDialogMode: PinDialogMode = PinDialogMode.NONE,
    val pinInput: String = "",
    val confirmPinInput: String = "",
    val pinError: PinValidationError? = null
)

class RoleSelectionViewModel(
    private val teacherPinStore: TeacherPinStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RoleSelectionUiState(isTeacherPinConfigured = teacherPinStore.isPinSet())
    )
    val uiState: StateFlow<RoleSelectionUiState> = _uiState.asStateFlow()

    fun onStudentClicked(onProceed: () -> Unit) {
        _uiState.update { it.copy(lastSelectedRole = UserRole.STUDENT) }
        onProceed()
    }

    fun onTeacherClicked() {
        val configured = teacherPinStore.isPinSet()
        _uiState.update {
            it.copy(
                isTeacherPinConfigured = configured,
                pinDialogMode = if (configured) PinDialogMode.VERIFY_EXISTING else PinDialogMode.SETUP_FIRST_TIME,
                pinInput = "",
                confirmPinInput = "",
                pinError = null
            )
        }
    }

    fun onPinInputChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(4)
        _uiState.update { it.copy(pinInput = digitsOnly, pinError = null) }
    }

    fun onConfirmPinInputChanged(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(4)
        _uiState.update { it.copy(confirmPinInput = digitsOnly, pinError = null) }
    }

    fun onDismissPinDialog() {
        _uiState.update {
            it.copy(
                pinDialogMode = PinDialogMode.NONE,
                pinInput = "",
                confirmPinInput = "",
                pinError = null
            )
        }
    }

    fun submitPin(onSuccess: () -> Unit) {
        val state = _uiState.value
        if (state.pinInput.length != 4) {
            _uiState.update { it.copy(pinError = PinValidationError.LENGTH) }
            return
        }

        when (state.pinDialogMode) {
            PinDialogMode.SETUP_FIRST_TIME -> {
                if (state.pinInput != state.confirmPinInput) {
                    _uiState.update { it.copy(pinError = PinValidationError.MISMATCH) }
                    return
                }
                teacherPinStore.savePin(state.pinInput)
                _uiState.update {
                    it.copy(
                        lastSelectedRole = UserRole.TEACHER,
                        isTeacherPinConfigured = true,
                        pinDialogMode = PinDialogMode.NONE,
                        pinInput = "",
                        confirmPinInput = "",
                        pinError = null
                    )
                }
                onSuccess()
            }

            PinDialogMode.VERIFY_EXISTING -> {
                if (!teacherPinStore.verifyPin(state.pinInput)) {
                    _uiState.update { it.copy(pinError = PinValidationError.WRONG) }
                    return
                }
                _uiState.update {
                    it.copy(
                        lastSelectedRole = UserRole.TEACHER,
                        pinDialogMode = PinDialogMode.NONE,
                        pinInput = "",
                        confirmPinInput = "",
                        pinError = null
                    )
                }
                onSuccess()
            }

            PinDialogMode.NONE -> Unit
        }
    }
}
