package ru.susmu.test.feature.editor.questionedit

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.MatchingPair
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.storage.TestMediaStorage
import ru.susmu.test.core.storage.repository.TestRepository
import java.io.File
import java.util.UUID

data class ChoiceOptionDraft(
    val id: String,
    val text: String,
    val isCorrect: Boolean = false,
    val pinToBottom: Boolean = false
)

data class MatchingPairDraft(
    val id: String,
    val left: String,
    val right: String
)

data class QuestionEditUiState(
    val isNew: Boolean = true,
    val isLoading: Boolean = true,
    val type: QuestionType = QuestionType.SINGLE_CHOICE,
    val text: String = "",
    val mediaFileName: String? = null,
    val mediaFile: File? = null,
    val pool: QuestionPool = QuestionPool.BOTH,
    val pointsText: String = "1",
    val options: List<ChoiceOptionDraft> = listOf(
        ChoiceOptionDraft(id = "opt_1", text = "", isCorrect = true),
        ChoiceOptionDraft(id = "opt_2", text = "", isCorrect = false)
    ),
    val correctTextAnswersInput: String = "",
    val autoSynonymsInput: String = "",
    val autoSynonymsExpanded: Boolean = false,
    val numberMinText: String = "",
    val numberMaxText: String = "",
    val matchingPairs: List<MatchingPairDraft> = listOf(
        MatchingPairDraft(id = "pair_1", left = "", right = ""),
        MatchingPairDraft(id = "pair_2", left = "", right = "")
    ),
    val explanation: String = "",
    val validationErrors: List<String> = emptyList(),
    val showDeleteConfirm: Boolean = false
)

class QuestionEditViewModel(
    private val testId: String,
    private val questionId: String?,
    private val testRepository: TestRepository,
    private val questionValidator: QuestionValidator,
    private val mediaStorage: TestMediaStorage?
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        QuestionEditUiState(
            isNew = questionId == null,
            isLoading = questionId != null
        )
    )
    val uiState: StateFlow<QuestionEditUiState> = _uiState.asStateFlow()

    private var existingRephrasedVariants: List<String> = emptyList()
    private val activeQuestionId: String = questionId ?: "q_${UUID.randomUUID().toString().take(8)}"

    init {
        if (questionId != null) {
            loadExistingQuestion(questionId)
        }
    }

    private fun loadExistingQuestion(id: String) {
        viewModelScope.launch {
            val doc = testRepository.getTestDocument(testId)
            val found = doc?.questions?.firstOrNull { it.id == id }
            if (found != null) {
                existingRephrasedVariants = found.rephrasedVariants
                val mediaFile = found.mediaFileName?.let { mediaStorage?.getMediaFile(testId, it) }
                _uiState.update {
                    it.copy(
                        isNew = false,
                        isLoading = false,
                        type = found.type,
                        text = found.text,
                        mediaFileName = found.mediaFileName,
                        mediaFile = mediaFile,
                        pool = found.pool,
                        pointsText = found.points.toString(),
                        options = if (found.options.isNotEmpty()) {
                            found.options.map { opt ->
                                ChoiceOptionDraft(
                                    id = opt.id,
                                    text = opt.text,
                                    isCorrect = opt.isCorrect,
                                    pinToBottom = opt.pinToBottom
                                )
                            }
                        } else {
                            it.options
                        },
                        correctTextAnswersInput = found.correctTextAnswers.joinToString("\n"),
                        autoSynonymsInput = found.autoSynonyms.joinToString("\n"),
                        autoSynonymsExpanded = found.autoSynonyms.isNotEmpty(),
                        numberMinText = found.numberRange?.min?.toString().orEmpty(),
                        numberMaxText = found.numberRange?.max?.toString().orEmpty(),
                        matchingPairs = if (found.matchingPairs.isNotEmpty()) {
                            found.matchingPairs.map { pair ->
                                MatchingPairDraft(id = pair.id, left = pair.left, right = pair.right)
                            }
                        } else {
                            it.matchingPairs
                        },
                        explanation = found.explanation.orEmpty()
                    )
                }
            } else {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    fun onTypeSelected(type: QuestionType) {
        _uiState.update { state ->
            val adjustedOptions = if (type == QuestionType.SINGLE_CHOICE &&
                state.options.count { it.isCorrect } > 1
            ) {
                var keptFirst = false
                state.options.map { opt ->
                    if (opt.isCorrect && !keptFirst) {
                        keptFirst = true
                        opt
                    } else {
                        opt.copy(isCorrect = false)
                    }
                }
            } else {
                state.options
            }
            state.copy(type = type, options = adjustedOptions, validationErrors = emptyList())
        }
    }

    fun onTextChanged(value: String) {
        _uiState.update { it.copy(text = value, validationErrors = emptyList()) }
    }

    fun onPoolSelected(pool: QuestionPool) {
        _uiState.update { it.copy(pool = pool) }
    }

    fun onPointsChanged(value: String) {
        val digits = value.filter { it.isDigit() }.take(3)
        _uiState.update { it.copy(pointsText = digits) }
    }

    fun onOptionTextChanged(optionId: String, text: String) {
        _uiState.update { state ->
            state.copy(
                options = state.options.map { if (it.id == optionId) it.copy(text = text) else it },
                validationErrors = emptyList()
            )
        }
    }

    fun onOptionCorrectToggled(optionId: String) {
        _uiState.update { state ->
            val updated = when (state.type) {
                QuestionType.SINGLE_CHOICE -> state.options.map {
                    it.copy(isCorrect = it.id == optionId)
                }
                else -> state.options.map {
                    if (it.id == optionId) it.copy(isCorrect = !it.isCorrect) else it
                }
            }
            state.copy(options = updated, validationErrors = emptyList())
        }
    }

    fun onOptionPinBottomToggled(optionId: String) {
        _uiState.update { state ->
            state.copy(
                options = state.options.map {
                    if (it.id == optionId) it.copy(pinToBottom = !it.pinToBottom) else it
                }
            )
        }
    }

    fun moveOption(index: Int, delta: Int) {
        _uiState.update { state ->
            val target = index + delta
            if (index !in state.options.indices || target !in state.options.indices) return@update state
            val mutable = state.options.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(target, item)
            state.copy(options = mutable)
        }
    }

    fun addOption() {
        _uiState.update { state ->
            val nextId = "opt_${UUID.randomUUID().toString().take(6)}"
            state.copy(options = state.options + ChoiceOptionDraft(id = nextId, text = ""))
        }
    }

    fun removeOption(optionId: String) {
        _uiState.update { state ->
            if (state.options.size <= 1) return@update state
            state.copy(options = state.options.filterNot { it.id == optionId })
        }
    }

    fun onCorrectTextAnswersChanged(value: String) {
        _uiState.update { it.copy(correctTextAnswersInput = value, validationErrors = emptyList()) }
    }

    fun onAutoSynonymsChanged(value: String) {
        _uiState.update { it.copy(autoSynonymsInput = value) }
    }

    fun toggleAutoSynonymsExpanded() {
        _uiState.update { it.copy(autoSynonymsExpanded = !it.autoSynonymsExpanded) }
    }

    fun onNumberMinChanged(value: String) {
        _uiState.update { it.copy(numberMinText = value, validationErrors = emptyList()) }
    }

    fun onNumberMaxChanged(value: String) {
        _uiState.update { it.copy(numberMaxText = value, validationErrors = emptyList()) }
    }

    fun onMatchingLeftChanged(pairId: String, value: String) {
        _uiState.update { state ->
            state.copy(
                matchingPairs = state.matchingPairs.map {
                    if (it.id == pairId) it.copy(left = value) else it
                },
                validationErrors = emptyList()
            )
        }
    }

    fun onMatchingRightChanged(pairId: String, value: String) {
        _uiState.update { state ->
            state.copy(
                matchingPairs = state.matchingPairs.map {
                    if (it.id == pairId) it.copy(right = value) else it
                },
                validationErrors = emptyList()
            )
        }
    }

    fun addMatchingPair() {
        _uiState.update { state ->
            val nextId = "pair_${UUID.randomUUID().toString().take(6)}"
            state.copy(
                matchingPairs = state.matchingPairs + MatchingPairDraft(id = nextId, left = "", right = "")
            )
        }
    }

    fun removeMatchingPair(pairId: String) {
        _uiState.update { state ->
            if (state.matchingPairs.size <= 1) return@update state
            state.copy(matchingPairs = state.matchingPairs.filterNot { it.id == pairId })
        }
    }

    fun onExplanationChanged(value: String) {
        _uiState.update { it.copy(explanation = value) }
    }

    fun attachPhoto(uri: Uri) {
        val storage = mediaStorage ?: return
        viewModelScope.launch {
            runCatching {
                storage.compressAndSaveImage(uri, testId)
            }.onSuccess { savedName ->
                val file = storage.getMediaFile(testId, savedName)
                _uiState.update { it.copy(mediaFileName = savedName, mediaFile = file) }
            }
        }
    }

    fun removePhoto() {
        _uiState.update { it.copy(mediaFileName = null, mediaFile = null) }
    }

    fun requestDelete() {
        _uiState.update { it.copy(showDeleteConfirm = true) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(showDeleteConfirm = false) }
    }

    fun confirmDelete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            testRepository.deleteQuestion(testId = testId, questionId = activeQuestionId)
            _uiState.update { it.copy(showDeleteConfirm = false) }
            onDeleted()
        }
    }

    fun saveQuestion(onSaved: () -> Unit) {
        val question = buildQuestionFromState(_uiState.value)
        val validation = questionValidator.validate(question)
        _uiState.update { it.copy(validationErrors = validation.reasons) }

        viewModelScope.launch {
            testRepository.saveQuestion(testId = testId, question = question)
            onSaved()
        }
    }

    fun buildQuestionFromState(state: QuestionEditUiState): Question {
        val points = state.pointsText.toIntOrNull()?.coerceAtLeast(1) ?: 1

        val domainOptions = when (state.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE,
            QuestionType.ORDERING -> state.options.map { opt ->
                AnswerOption(
                    id = opt.id,
                    text = opt.text.trim(),
                    isCorrect = opt.isCorrect,
                    pinToBottom = opt.pinToBottom
                )
            }
            else -> emptyList()
        }

        val textAnswers = if (state.type == QuestionType.TEXT_INPUT) {
            state.correctTextAnswersInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

        val synonyms = if (state.type == QuestionType.TEXT_INPUT) {
            state.autoSynonymsInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
        } else {
            emptyList()
        }

        val numberRange = if (state.type == QuestionType.NUMBER_INPUT) {
            val min = state.numberMinText.trim().replace(',', '.').toDoubleOrNull()
            val max = state.numberMaxText.trim().replace(',', '.').toDoubleOrNull() ?: min
            if (min != null || max != null) NumberRange(min = min, max = max) else null
        } else {
            null
        }

        val pairs = if (state.type == QuestionType.MATCHING) {
            state.matchingPairs.map { pair ->
                MatchingPair(
                    id = pair.id,
                    left = pair.left.trim(),
                    right = pair.right.trim()
                )
            }
        } else {
            emptyList()
        }

        return Question(
            id = activeQuestionId,
            type = state.type,
            text = state.text.trim(),
            rephrasedVariants = existingRephrasedVariants,
            mediaFileName = state.mediaFileName,
            pool = state.pool,
            points = points,
            options = domainOptions,
            correctTextAnswers = textAnswers,
            autoSynonyms = synonyms,
            numberRange = numberRange,
            matchingPairs = pairs,
            explanation = state.explanation.trim().takeIf { it.isNotEmpty() }
        )
    }
}
