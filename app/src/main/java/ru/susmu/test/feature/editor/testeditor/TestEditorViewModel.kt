package ru.susmu.test.feature.editor.testeditor

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.susmu.test.R
import ru.susmu.test.core.model.GradeScale
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.mapper.ValidatedQuestion
import ru.susmu.test.core.storage.repository.TestRepository
import java.util.UUID

enum class TestEditorTab {
    QUESTIONS,
    SETTINGS
}

data class TestSettingsDraft(
    val title: String = "",
    val subject: String = "",
    val timeLimitMinutesText: String = "",
    val questionLimitText: String = "",
    val shuffleQuestions: Boolean = true,
    val shuffleAnswers: Boolean = true,
    val allowTypos: Boolean = true,
    val useRephrasedQuestions: Boolean = false,
    val grade5Text: String = "85",
    val grade4Text: String = "70",
    val grade3Text: String = "55"
)

data class TestEditorUiState(
    val testId: String = "",
    val testTitle: String = "",
    val selectedTab: TestEditorTab = TestEditorTab.QUESTIONS,
    val filterOnlyErrors: Boolean = false,
    val questions: List<ValidatedQuestion> = emptyList(),
    val totalCount: Int = 0,
    val invalidCount: Int = 0,
    val settingsDraft: TestSettingsDraft = TestSettingsDraft(),
    val messageResId: Int? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TestEditorViewModel(
    private val testId: String,
    private val context: Context,
    private val testRepository: TestRepository,
    private val mediaStorage: TestMediaStorage
) : ViewModel() {

    private val selectedTab = MutableStateFlow(TestEditorTab.QUESTIONS)
    private val filterOnlyErrors = MutableStateFlow(false)
    private val settingsDraft = MutableStateFlow(TestSettingsDraft())
    private val messageResId = MutableStateFlow<Int?>(null)
    private var settingsInitialized = false

    private val filteredQuestionsFlow = filterOnlyErrors.flatMapLatest { onlyErrors ->
        testRepository.observeQuestions(testId = testId, onlyInvalid = onlyErrors)
    }

    val uiState: StateFlow<TestEditorUiState> = combine(
        testRepository.observeTestDocument(testId),
        testRepository.observeQuestions(testId = testId, onlyInvalid = false),
        filteredQuestionsFlow,
        selectedTab,
        filterOnlyErrors,
        settingsDraft,
        messageResId
    ) { values ->
        val doc = values[0] as? ru.susmu.test.core.model.TestDocument
        @Suppress("UNCHECKED_CAST")
        val allQuestions = values[1] as List<ValidatedQuestion>
        @Suppress("UNCHECKED_CAST")
        val visibleQuestions = values[2] as List<ValidatedQuestion>
        val tab = values[3] as TestEditorTab
        val onlyErrors = values[4] as Boolean
        var draft = values[5] as TestSettingsDraft
        val msg = values[6] as Int?

        if (doc != null && !settingsInitialized) {
            settingsInitialized = true
            draft = TestSettingsDraft(
                title = doc.title,
                subject = doc.subject,
                timeLimitMinutesText = doc.settings.timeLimitSeconds?.let { (it / 60).toString() }.orEmpty(),
                questionLimitText = doc.settings.questionLimit?.toString().orEmpty(),
                shuffleQuestions = doc.settings.shuffleQuestions,
                shuffleAnswers = doc.settings.shuffleAnswers,
                allowTypos = doc.settings.allowTypos,
                useRephrasedQuestions = doc.settings.useRephrasedQuestions,
                grade5Text = doc.settings.gradeScale.grade5MinPercent.toString(),
                grade4Text = doc.settings.gradeScale.grade4MinPercent.toString(),
                grade3Text = doc.settings.gradeScale.grade3MinPercent.toString()
            )
            settingsDraft.value = draft
        }

        val invalidCnt = allQuestions.count { !it.isValid }
        if (invalidCnt == 0 && onlyErrors) {
            filterOnlyErrors.value = false
        }

        TestEditorUiState(
            testId = testId,
            testTitle = doc?.title.orEmpty(),
            selectedTab = tab,
            filterOnlyErrors = onlyErrors && invalidCnt > 0,
            questions = visibleQuestions,
            totalCount = allQuestions.size,
            invalidCount = invalidCnt,
            settingsDraft = draft,
            messageResId = msg
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TestEditorUiState(testId = testId)
    )

    fun selectTab(tab: TestEditorTab) {
        selectedTab.value = tab
    }

    fun toggleFilterOnlyErrors() {
        filterOnlyErrors.value = !filterOnlyErrors.value
    }

    fun updateSettingsDraft(transform: (TestSettingsDraft) -> TestSettingsDraft) {
        settingsDraft.update(transform)
    }

    fun saveSettings() {
        val draft = settingsDraft.value
        viewModelScope.launch {
            val current = testRepository.getTestDocument(testId) ?: return@launch
            val minutes = draft.timeLimitMinutesText.toIntOrNull()?.takeIf { it > 0 }
            val qLimit = draft.questionLimitText.toIntOrNull()?.takeIf { it > 0 }

            val g5 = (draft.grade5Text.toIntOrNull() ?: 85).coerceIn(1, 100)
            val g4 = (draft.grade4Text.toIntOrNull() ?: 70).coerceIn(1, g5)
            val g3 = (draft.grade3Text.toIntOrNull() ?: 55).coerceIn(1, g4)

            val updated = current.copy(
                title = draft.title.trim().ifBlank { current.title },
                subject = draft.subject.trim().ifBlank { current.subject },
                settings = TestSettings(
                    mode = current.settings.mode,
                    timeLimitSeconds = minutes?.let { it * 60 },
                    questionLimit = qLimit,
                    shuffleQuestions = draft.shuffleQuestions,
                    shuffleAnswers = draft.shuffleAnswers,
                    allowTypos = draft.allowTypos,
                    useRephrasedQuestions = draft.useRephrasedQuestions,
                    gradeScale = GradeScale(
                        grade5MinPercent = g5,
                        grade4MinPercent = g4,
                        grade3MinPercent = g3
                    )
                ),
                updatedAt = System.currentTimeMillis()
            )
            testRepository.saveTestDocument(updated)
            messageResId.value = R.string.test_editor_settings_saved
        }
    }

    fun makePracticeCopy(onCreated: (String) -> Unit) {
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
            mediaStorage.copyMediaToTest(source.id, newId)
            testRepository.saveTestDocument(copyDoc)
            messageResId.value = R.string.library_practice_created
            onCreated(newId)
        }
    }

    fun consumeMessage() {
        messageResId.value = null
    }
}
