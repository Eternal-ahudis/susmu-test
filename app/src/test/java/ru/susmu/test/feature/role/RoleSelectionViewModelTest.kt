package ru.susmu.test.feature.role

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.susmu.test.core.model.UserRole
import ru.susmu.test.core.storage.TeacherPinStore

class RoleSelectionViewModelTest {

    private class InMemoryPinStore : TeacherPinStore {
        private var storedPin: String? = null

        override fun isPinSet(): Boolean = storedPin != null

        override fun savePin(pin: String) {
            storedPin = pin
        }

        override fun verifyPin(pin: String): Boolean = storedPin == pin
    }

    @Test
    fun `first teacher entry requires 4-digit PIN setup and confirms match`() {
        val pinStore = InMemoryPinStore()
        val vm = RoleSelectionViewModel(pinStore)

        vm.onTeacherClicked()
        assertEquals(PinDialogMode.SETUP_FIRST_TIME, vm.uiState.value.pinDialogMode)

        var entered = false
        vm.onPinInputChanged("12")
        vm.submitPin { entered = true }
        assertFalse(entered)
        assertEquals(PinValidationError.LENGTH, vm.uiState.value.pinError)

        vm.onPinInputChanged("1234")
        vm.onConfirmPinInputChanged("1235")
        vm.submitPin { entered = true }
        assertFalse(entered)
        assertEquals(PinValidationError.MISMATCH, vm.uiState.value.pinError)

        vm.onConfirmPinInputChanged("1234")
        vm.submitPin { entered = true }
        assertTrue(entered)
        assertTrue(pinStore.isPinSet())
        assertEquals(PinDialogMode.NONE, vm.uiState.value.pinDialogMode)
        assertEquals(UserRole.TEACHER, vm.uiState.value.lastSelectedRole)
        assertNull(vm.uiState.value.pinError)
    }

    @Test
    fun `returning teacher entry verifies existing PIN and rejects wrong code`() {
        val pinStore = InMemoryPinStore().apply { savePin("2580") }
        val vm = RoleSelectionViewModel(pinStore)

        vm.onTeacherClicked()
        assertEquals(PinDialogMode.VERIFY_EXISTING, vm.uiState.value.pinDialogMode)

        var entered = false
        vm.onPinInputChanged("0000")
        vm.submitPin { entered = true }
        assertFalse(entered)
        assertEquals(PinValidationError.WRONG, vm.uiState.value.pinError)

        vm.onPinInputChanged("2580")
        vm.submitPin { entered = true }
        assertTrue(entered)
        assertEquals(PinDialogMode.NONE, vm.uiState.value.pinDialogMode)
    }
}
