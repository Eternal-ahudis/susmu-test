package ru.susmu.test.feature.student

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.QuestionCheckResult
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.api.StudentTestPayload
import ru.susmu.test.core.model.api.SubmittedAnswerDto
import java.io.File

/**
 * Разобранные данные из QR-кода подключения `http://<ip>:<port>/?pin=<PIN>`.
 */
data class QrJoinPayload(
    val baseUrl: String,
    val pinCode: String?
) {
    companion object {
        fun parse(raw: String): QrJoinPayload? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("http://", ignoreCase = true) &&
                !trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return null
            }

            val queryStart = trimmed.indexOf('?')
            val basePart = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
            val cleanBase = basePart.trimEnd('/')
            if (cleanBase.length <= 8) return null

            var pin: String? = null
            if (queryStart >= 0 && queryStart + 1 < trimmed.length) {
                val query = trimmed.substring(queryStart + 1)
                for (pair in query.split('&')) {
                    val eqIdx = pair.indexOf('=')
                    if (eqIdx > 0) {
                        val key = pair.substring(0, eqIdx).trim()
                        val value = pair.substring(eqIdx + 1).trim()
                        if (key.equals("pin", ignoreCase = true)) {
                            pin = value.filter { it.isDigit() }.take(4).takeIf { it.length == 4 }
                        }
                    }
                }
            }
            return QrJoinPayload(baseUrl = cleanBase, pinCode = pin)
        }
    }
}

/**
 * Автосохраняемый черновик ответов студента (сохраняется на диск при каждом изменении ответа,
 * чтобы пережить поворот экрана или перезапуск).
 */
@Serializable
data class AttemptDraftSnapshot(
    val attemptId: String,
    val currentQuestionIndex: Int = 0,
    val answers: List<SubmittedAnswerDto> = emptyList(),
    val violations: List<ViolationEvent> = emptyList()
)

class AttemptDraftStore(
    private val draftsDir: File,
    private val json: Json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
) {
    fun saveDraft(snapshot: AttemptDraftSnapshot) {
        if (!draftsDir.exists()) draftsDir.mkdirs()
        val file = draftFile(snapshot.attemptId)
        file.writeText(json.encodeToString(snapshot))
    }

    fun loadDraft(attemptId: String): AttemptDraftSnapshot? {
        val file = draftFile(attemptId)
        if (!file.isFile) return null
        return runCatching {
            json.decodeFromString<AttemptDraftSnapshot>(file.readText())
        }.getOrNull()
    }

    fun deleteDraft(attemptId: String) {
        val file = draftFile(attemptId)
        if (file.exists()) file.delete()
    }

    private fun draftFile(attemptId: String): File {
        val safe = attemptId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(draftsDir, "$safe.json")
    }
}

/**
 * Запущенная попытка прохождения теста на устройстве студента (онлайн или локальный .mtest).
 */
sealed interface ActiveStudentSession {
    val testId: String
    val attemptId: String
    val title: String
    val mode: TestMode

    data class Online(
        val baseUrl: String,
        val attemptToken: String,
        val studentName: String,
        val studentGroup: String,
        val payload: StudentTestPayload
    ) : ActiveStudentSession {
        override val testId: String get() = payload.testId
        override val attemptId: String get() = payload.attemptId
        override val title: String get() = payload.title
        override val mode: TestMode get() = payload.mode
    }

    data class LocalPractice(
        override val attemptId: String,
        val document: TestDocument,
        val payload: StudentTestPayload,
        val mediaDir: File?
    ) : ActiveStudentSession {
        override val testId: String get() = document.id
        override val title: String get() = document.title
        override val mode: TestMode get() = TestMode.FREE
    }
}

/**
 * Подробный разбор ошибки в свободном режиме.
 */
data class MistakeReviewItem(
    val questionText: String,
    val studentAnswer: String,
    val correctAnswer: String,
    val explanation: String?
)

/**
 * Итоги завершённой попытки студента.
 */
data class StudentResultData(
    val testTitle: String,
    val mode: TestMode,
    val earnedPoints: Int,
    val maxPoints: Int,
    val percentage: Double,
    val grade: Int,
    val passed: Boolean,
    val isQueuedOffline: Boolean = false,
    val questionResults: List<QuestionCheckResult> = emptyList(),
    val mistakes: List<MistakeReviewItem> = emptyList()
)

/**
 * Хранит активную сессию студента, результат после сдачи и входящий URI файла `.mtest`.
 */
class ActiveStudentSessionHolder {

    private val _activeSession = MutableStateFlow<ActiveStudentSession?>(null)
    val activeSession: StateFlow<ActiveStudentSession?> = _activeSession.asStateFlow()

    private val _lastResult = MutableStateFlow<StudentResultData?>(null)
    val lastResult: StateFlow<StudentResultData?> = _lastResult.asStateFlow()

    private val _pendingExternalMtestUri = MutableStateFlow<Uri?>(null)
    val pendingExternalMtestUri: StateFlow<Uri?> = _pendingExternalMtestUri.asStateFlow()

    fun startSession(session: ActiveStudentSession) {
        _lastResult.value = null
        _activeSession.value = session
    }

    fun finishWithResult(result: StudentResultData) {
        _lastResult.value = result
        _activeSession.value = null
    }

    fun clearResult() {
        _lastResult.value = null
    }

    fun setExternalMtestUri(uri: Uri) {
        _pendingExternalMtestUri.value = uri
    }

    fun consumeExternalMtestUri(): Uri? {
        val current = _pendingExternalMtestUri.value
        _pendingExternalMtestUri.value = null
        return current
    }
}
