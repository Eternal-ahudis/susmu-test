package ru.susmu.test.feature.editor.library

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.susmu.test.R
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.storage.MtestArchiveManager
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.exporter.MoodleXmlExporter
import ru.susmu.test.core.storage.exporter.TxtTestExporter
import ru.susmu.test.core.storage.mapper.TestSummary
import ru.susmu.test.core.storage.repository.TestRepository
import ru.susmu.test.feature.editor.PendingImportHolder
import java.util.UUID

enum class ExportFormat(val extension: String, val mimeType: String) {
    MTEST("mtest", "application/octet-stream"),
    MOODLE_XML("xml", "application/xml"),
    TXT("txt", "text/plain")
}

data class PendingExport(
    val testId: String,
    val suggestedFileName: String,
    val format: ExportFormat
)

data class TestLibraryUiState(
    val tests: List<TestSummary> = emptyList(),
    val showCreateDialog: Boolean = false,
    val createTitle: String = "",
    val createSubject: String = "",
    val deleteTarget: TestSummary? = null,
    val exportFormatTarget: TestSummary? = null,
    val pendingExport: PendingExport? = null,
    val messageResId: Int? = null
)

class TestLibraryViewModel(
    private val context: Context,
    private val testRepository: TestRepository,
    private val mediaStorage: TestMediaStorage,
    private val archiveManager: MtestArchiveManager,
    private val moodleXmlExporter: MoodleXmlExporter,
    private val txtTestExporter: TxtTestExporter,
    private val pendingImportHolder: PendingImportHolder
) : ViewModel() {

    private val localState = MutableStateFlow(TestLibraryUiState())

    val uiState: StateFlow<TestLibraryUiState> = combine(
        testRepository.observeAllTests(),
        localState
    ) { tests, state ->
        state.copy(tests = tests)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TestLibraryUiState()
    )

    fun openCreateDialog() {
        localState.update {
            it.copy(
                showCreateDialog = true,
                createTitle = "",
                createSubject = ""
            )
        }
    }

    fun dismissCreateDialog() {
        localState.update { it.copy(showCreateDialog = false) }
    }

    fun onCreateTitleChange(value: String) {
        localState.update { it.copy(createTitle = value) }
    }

    fun onCreateSubjectChange(value: String) {
        localState.update { it.copy(createSubject = value) }
    }

    fun confirmCreateTest(onCreated: (String) -> Unit) {
        val state = localState.value
        val title = state.createTitle.trim().ifBlank { context.getString(R.string.library_default_title) }
        val subject = state.createSubject.trim().ifBlank { context.getString(R.string.library_default_subject) }
        val now = System.currentTimeMillis()
        val newId = "test_${UUID.randomUUID().toString().take(8)}"

        viewModelScope.launch {
            val doc = TestDocument(
                id = newId,
                title = title,
                subject = subject,
                createdAt = now,
                updatedAt = now
            )
            testRepository.saveTestDocument(doc)
            localState.update { it.copy(showCreateDialog = false) }
            onCreated(newId)
        }
    }

    fun onImportUriSelected(uri: Uri, onNavigateToPreview: () -> Unit) {
        val displayName = resolveFileName(uri)
        pendingImportHolder.set(uri = uri, fileName = displayName)
        onNavigateToPreview()
    }

    fun createPracticeCopy(testId: String) {
        viewModelScope.launch {
            val source = testRepository.getTestDocument(testId) ?: return@launch
            val suffix = context.getString(R.string.library_practice_suffix)
            val newId = "test_${UUID.randomUUID().toString().take(8)}"
            val now = System.currentTimeMillis()

            val copyDoc = source.copy(
                id = newId,
                title = "${source.title} $suffix",
                settings = source.settings.copy(mode = TestMode.FREE),
                createdAt = now,
                updatedAt = now
            )
            mediaStorage.copyMediaToTest(sourceTestId = source.id, targetTestId = newId)
            testRepository.saveTestDocument(copyDoc)
            localState.update { it.copy(messageResId = R.string.library_practice_created) }
        }
    }

    fun requestDelete(test: TestSummary) {
        localState.update { it.copy(deleteTarget = test) }
    }

    fun dismissDelete() {
        localState.update { it.copy(deleteTarget = null) }
    }

    fun confirmDelete() {
        val target = localState.value.deleteTarget ?: return
        viewModelScope.launch {
            testRepository.deleteTest(target.id)
            mediaStorage.deleteTestMedia(target.id)
            localState.update { it.copy(deleteTarget = null) }
        }
    }

    fun openExportDialog(test: TestSummary) {
        localState.update { it.copy(exportFormatTarget = test) }
    }

    fun dismissExportDialog() {
        localState.update { it.copy(exportFormatTarget = null) }
    }

    fun chooseExportFormat(format: ExportFormat) {
        val target = localState.value.exportFormatTarget ?: return
        val safeBase = target.title.replace(Regex("[^\\p{L}\\p{Nd}_-]+"), "_").trim('_').ifBlank { "test" }
        localState.update {
            it.copy(
                exportFormatTarget = null,
                pendingExport = PendingExport(
                    testId = target.id,
                    suggestedFileName = "$safeBase.${format.extension}",
                    format = format
                )
            )
        }
    }

    fun clearPendingExport() {
        localState.update { it.copy(pendingExport = null) }
    }

    fun performExport(uri: Uri) {
        val pending = localState.value.pendingExport ?: return
        localState.update { it.copy(pendingExport = null) }

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val doc = testRepository.getTestDocument(pending.testId) ?: return@withContext
                val mediaDir = mediaStorage.getMediaDir(doc.id)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    when (pending.format) {
                        ExportFormat.MTEST -> archiveManager.exportToMtest(doc, mediaDir, out)
                        ExportFormat.MOODLE_XML -> moodleXmlExporter.export(doc, out, mediaDir)
                        ExportFormat.TXT -> txtTestExporter.export(doc, out)
                    }
                }
            }
            localState.update { it.copy(messageResId = R.string.library_export_done) }
        }
    }

    fun consumeMessage() {
        localState.update { it.copy(messageResId = null) }
    }

    private fun resolveFileName(uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = it.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "test_file"
    }
}
