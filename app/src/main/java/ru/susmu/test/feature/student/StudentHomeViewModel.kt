package ru.susmu.test.feature.student

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.susmu.test.R
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.api.toStudentPayload
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.importer.UniversalTestImporter
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.storage.repository.TestRepository
import java.io.ByteArrayInputStream
import java.util.UUID

data class StudentHomeUiState(
    val recentTests: List<TestSummary> = emptyList(),
    val isImporting: Boolean = false,
    val errorMessageRes: Int? = null
)

class StudentHomeViewModel(
    private val context: Context,
    private val testRepository: TestRepository,
    private val universalImporter: UniversalTestImporter,
    private val mediaStorage: TestMediaStorage,
    private val questionValidator: QuestionValidator,
    private val sessionHolder: ActiveStudentSessionHolder
) : ViewModel() {

    private val isImporting = MutableStateFlow(false)
    private val errorMessageRes = MutableStateFlow<Int?>(null)

    val uiState: StateFlow<StudentHomeUiState> = combine(
        testRepository.observeAllTests(),
        isImporting,
        errorMessageRes
    ) { tests, importing, errRes ->
        StudentHomeUiState(
            recentTests = tests,
            isImporting = importing,
            errorMessageRes = errRes
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StudentHomeUiState()
    )

    fun openMtestUri(uri: Uri, onSessionReady: () -> Unit) {
        if (isImporting.value) return
        isImporting.value = true
        errorMessageRes.value = null

        viewModelScope.launch {
            val stagingDir = mediaStorage.createImportStagingDir()
            val displayName = resolveDisplayName(uri)
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("Не удалось открыть поток файла")
                    universalImporter.import(
                        inputStream = ByteArrayInputStream(bytes),
                        fileName = displayName,
                        mediaDir = stagingDir
                    )
                }
            }

            outcome.onSuccess { imported ->
                val doc = imported.test
                val validQuestions = questionValidator.filterValidForExam(
                    questions = doc.questions,
                    pool = QuestionPool.PRACTICE_ONLY
                )
                if (validQuestions.isEmpty()) {
                    Log.w(TAG, "Imported '$displayName' ($uri) has 0 valid questions (total=${doc.questions.size})")
                    stagingDir.deleteRecursively()
                    isImporting.value = false
                    errorMessageRes.value = R.string.student_import_empty_error
                    return@onSuccess
                }
                withContext(Dispatchers.IO) {
                    mediaStorage.moveStagingMediaToTest(stagingDir, doc.id)
                }
                testRepository.saveTestDocument(doc)
                isImporting.value = false
                launchLocalPractice(doc, validQuestions, onSessionReady)
            }.onFailure { err ->
                Log.e(TAG, "Failed to open test file '$displayName' ($uri)", err)
                stagingDir.deleteRecursively()
                isImporting.value = false
                val msg = err.message.orEmpty()
                errorMessageRes.value = if (err is IllegalArgumentException && msg.contains("парол", ignoreCase = true)) {
                    R.string.student_import_password_error
                } else {
                    R.string.student_import_error
                }
            }
        }
    }

    fun startRecentTest(testId: String, onSessionReady: () -> Unit) {
        viewModelScope.launch {
            val doc = testRepository.getTestDocument(testId) ?: return@launch
            val validQuestions = questionValidator.filterValidForExam(
                questions = doc.questions,
                pool = QuestionPool.PRACTICE_ONLY
            )
            if (validQuestions.isEmpty()) {
                errorMessageRes.value = R.string.student_import_empty_error
                return@launch
            }
            launchLocalPractice(doc, validQuestions, onSessionReady)
        }
    }

    fun consumeError() {
        errorMessageRes.value = null
    }

    private fun resolveDisplayName(uri: Uri): String {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)?.trim()
                        if (!name.isNullOrEmpty()) return name
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "test"
    }

    private fun launchLocalPractice(
        doc: TestDocument,
        validQuestions: List<Question>,
        onSessionReady: () -> Unit
    ) {
        val practiceDoc = doc.copy(
            settings = doc.settings.copy(
                mode = TestMode.FREE,
                timeLimitSeconds = null
            )
        )
        val attemptId = "free_${UUID.randomUUID().toString().take(8)}"
        val payload = practiceDoc.toStudentPayload(
            sessionId = "local_$attemptId",
            attemptId = attemptId,
            validQuestions = validQuestions
        )
        sessionHolder.startSession(
            ActiveStudentSession.LocalPractice(
                attemptId = attemptId,
                document = practiceDoc,
                payload = payload,
                mediaDir = mediaStorage.getMediaDir(doc.id)
            )
        )
        onSessionReady()
    }

    private companion object {
        const val TAG = "StudentHomeVM"
    }
}
