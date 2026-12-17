package ru.susmu.test.feature.student.join

import android.content.Context
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.susmu.test.R
import ru.susmu.test.core.client.DiscoveredServer
import ru.susmu.test.core.client.NsdDiscoveryManager
import ru.susmu.test.core.client.StudentApiClient
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.api.JoinSessionRequest
import ru.susmu.test.feature.student.ActiveStudentSession
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.QrJoinPayload

data class JoinExamUiState(
    val discoveredServers: List<DiscoveredServer> = emptyList(),
    val selectedBaseUrl: String = "",
    val fullName: String = "",
    val group: String = "",
    val pinCode: String = "",
    val isScannerOpen: Boolean = false,
    val isConnecting: Boolean = false,
    val errorText: String? = null,
    val errorResId: Int? = null
)

class JoinExamViewModel(
    private val context: Context,
    nsdDiscoveryManager: NsdDiscoveryManager,
    private val apiClient: StudentApiClient,
    private val sessionHolder: ActiveStudentSessionHolder
) : ViewModel() {

    private val formState = MutableStateFlow(JoinExamUiState())

    val uiState: StateFlow<JoinExamUiState> = combine(
        nsdDiscoveryManager.discoverServers().catch { emit(emptyList()) },
        formState
    ) { servers, form ->
        val autoSelected = if (form.selectedBaseUrl.isBlank() && servers.size == 1) {
            servers.first().baseUrl
        } else {
            form.selectedBaseUrl
        }
        form.copy(
            discoveredServers = servers,
            selectedBaseUrl = autoSelected
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = JoinExamUiState()
    )

    fun onFullNameChanged(value: String) {
        formState.update { it.copy(fullName = value, errorText = null, errorResId = null) }
    }

    fun onGroupChanged(value: String) {
        formState.update { it.copy(group = value, errorText = null, errorResId = null) }
    }

    fun onPinChanged(value: String) {
        val digits = value.filter { it.isDigit() }.take(4)
        formState.update { it.copy(pinCode = digits, errorText = null, errorResId = null) }
    }

    fun onAddressChanged(value: String) {
        formState.update { it.copy(selectedBaseUrl = value, errorText = null, errorResId = null) }
    }

    fun selectDiscoveredServer(server: DiscoveredServer) {
        formState.update {
            it.copy(
                selectedBaseUrl = server.baseUrl,
                errorText = null,
                errorResId = null
            )
        }
    }

    fun setScannerOpen(open: Boolean) {
        formState.update { it.copy(isScannerOpen = open, errorResId = null) }
    }

    fun onQrScanned(raw: String) {
        val parsed = QrJoinPayload.parse(raw) ?: return
        formState.update {
            it.copy(
                selectedBaseUrl = parsed.baseUrl,
                pinCode = parsed.pinCode ?: it.pinCode,
                isScannerOpen = false,
                errorText = null,
                errorResId = null
            )
        }
    }

    fun showCameraDeniedError() {
        formState.update { it.copy(errorResId = R.string.join_error_camera_denied) }
    }

    fun joinAndStart(onConnected: () -> Unit) {
        val state = uiState.value
        val name = state.fullName.trim()
        val group = state.group.trim()
        val pin = state.pinCode.trim()
        val baseUrl = state.selectedBaseUrl.trim()

        if (name.isBlank() || group.isBlank() || pin.length != 4 || baseUrl.isBlank()) {
            formState.update { it.copy(errorResId = R.string.join_error_fields) }
            return
        }

        if (state.isConnecting) return
        formState.update { it.copy(isConnecting = true, errorText = null, errorResId = null) }

        viewModelScope.launch {
            runCatching {
                val deviceId = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ANDROID_ID
                ) ?: "android_device"

                val joinResp = apiClient.joinSession(
                    baseUrl = baseUrl,
                    request = JoinSessionRequest(
                        studentName = name,
                        studentGroup = group,
                        deviceId = deviceId,
                        pinCode = pin,
                        clientPlatform = ClientPlatform.ANDROID_APK
                    )
                )
                val testPayload = apiClient.fetchTest(
                    baseUrl = baseUrl,
                    attemptToken = joinResp.attemptToken
                )
                joinResp to testPayload
            }.onSuccess { (joinResp, testPayload) ->
                sessionHolder.startSession(
                    ActiveStudentSession.Online(
                        baseUrl = baseUrl,
                        attemptToken = joinResp.attemptToken,
                        studentName = name,
                        studentGroup = group,
                        payload = testPayload
                    )
                )
                formState.update { it.copy(isConnecting = false) }
                onConnected()
            }.onFailure { err ->
                formState.update {
                    it.copy(
                        isConnecting = false,
                        errorText = err.localizedMessage ?: "Не удалось подключиться"
                    )
                }
            }
        }
    }
}
