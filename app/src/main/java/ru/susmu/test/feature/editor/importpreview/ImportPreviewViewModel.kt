package ru.susmu.test.feature.editor.importpreview

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.importer.AiFallbackTestParser
import ru.susmu.test.core.storage.importer.ImportReport
import ru.susmu.test.core.storage.importer.UniversalTestImporter
import ru.susmu.test.core.storage.repository.TestRepository
import ru.susmu.test.feature.editor.PendingImportHolder
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.charset.StandardCharsets

data class ImportPreviewUiState(
    val isLoading: Boolean = true,
    val fileName: String = "",
    val report: ImportReport? = null,
    val errorMessage: String? = null,
    val canUseAiFallback: Boolean = false,
    val isAiParsing: Boolean = false
)

class ImportPreviewViewModel(
    private val context: Context,
    private val universalImporter: UniversalTestImporter,
    private val aiFallbackParser: AiFallbackTestParser,
    private val testRepository: TestRepository,
    private val mediaStorage: TestMediaStorage,
    private val questionValidator: QuestionValidator,
    private val pendingImportHolder: PendingImportHolder
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportPreviewUiState())
    val uiState: StateFlow<ImportPreviewUiState> = _uiState.asStateFlow()

    private var stagingDir: File? = null
    private var rawBytes: ByteArray? = null

    init {
        startImport()
    }

    private fun startImport() {
        val pending = pendingImportHolder.pending.value
        if (pending == null) {
            _uiState.update { it.copy(isLoading = false, errorMessage = "") }
            return
        }

        _uiState.update { it.copy(isLoading = true, fileName = pending.fileName, errorMessage = null) }

        viewModelScope.launch {
            val dir = mediaStorage.createImportStagingDir()
            stagingDir = dir

            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(pending.uri)?.use { it.readBytes() }
                        ?: error("Не удалось прочитать выбранный файл")
                    rawBytes = bytes
                    universalImporter.import(
                        inputStream = ByteArrayInputStream(bytes),
                        fileName = pending.fileName,
                        mediaDir = dir
                    )
                }
            }

            outcome.onSuccess { report ->
                val canAi = aiFallbackParser.isAvailable &&
                    (report.totalParsed == 0 || report.invalidCount > 0)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        report = report,
                        canUseAiFallback = canAi
                    )
                }
            }.onFailure { err ->
                Log.e("ImportPreviewVM", "Import failed for '${pending.fileName}' (${pending.uri})", err)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.localizedMessage ?: "Ошибка чтения файла"
                    )
                }
            }
        }
    }

    fun parseWithAi() {
        val bytes = rawBytes ?: return
        val currentReport = _uiState.value.report ?: return
        if (!aiFallbackParser.isAvailable) return

        _uiState.update { it.copy(isAiParsing = true) }
        viewModelScope.launch {
            val aiQuestions = withContext(Dispatchers.IO) {
                val rawText = String(bytes, StandardCharsets.UTF_8)
                aiFallbackParser.parseUnstructuredText(rawText, _uiState.value.fileName)
            }

            val updatedDoc = currentReport.test.copy(questions = aiQuestions)
            var valid = 0
            var invalid = 0
            updatedDoc.questions.forEach { q ->
                if (questionValidator.validate(q).isValid) valid++ else invalid++
            }
            _uiState.update {
                it.copy(
                    isAiParsing = false,
                    report = ImportReport(
                        test = updatedDoc,
                        totalParsed = updatedDoc.questions.size,
                        validCount = valid,
                        invalidCount = invalid,
                        warnings = currentReport.warnings
                    )
                )
            }
        }
    }

    fun saveImportedTest(onSaved: (String) -> Unit) {
        val report = _uiState.value.report ?: return
        viewModelScope.launch {
            val dir = stagingDir
            if (dir != null) {
                withContext(Dispatchers.IO) {
                    mediaStorage.moveStagingMediaToTest(dir, report.test.id)
                }
            }
            testRepository.saveTestDocument(report.test)
            pendingImportHolder.clear()
            onSaved(report.test.id)
        }
    }

    fun cancelImport(onCancelled: () -> Unit) {
        stagingDir?.deleteRecursively()
        stagingDir = null
        pendingImportHolder.clear()
        onCancelled()
    }

    override fun onCleared() {
        stagingDir?.deleteRecursively()
        super.onCleared()
    }
}
