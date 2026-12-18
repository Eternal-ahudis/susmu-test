package ru.susmu.test.feature.student.runner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import ru.susmu.test.core.client.ApiCallException
import ru.susmu.test.core.client.PendingSubmissionWorker
import ru.susmu.test.core.client.StudentApiClient
import ru.susmu.test.core.client.StudentWebSocketHandle
import ru.susmu.test.core.engine.AnswerChecker
import ru.susmu.test.core.engine.StudentAnswer
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.StudentQuestionDto
import ru.susmu.test.core.model.api.SubmitSessionRequest
import ru.susmu.test.core.model.api.SubmittedAnswerDto
import ru.susmu.test.feature.student.ActiveStudentSession
import ru.susmu.test.feature.student.ActiveStudentSessionHolder
import ru.susmu.test.feature.student.AttemptDraftSnapshot
import ru.susmu.test.feature.student.AttemptDraftStore
import ru.susmu.test.feature.student.MistakeReviewItem
import ru.susmu.test.feature.student.StudentResultData
import java.io.File
import java.util.concurrent.ConcurrentHashMap

enum class FreeCheckWarning {
    ANSWER_FIRST,
    EASTER_EGG
}

data class FreeCheckFeedback(
    val isCorrect: Boolean,
    val referenceAnswer: String,
    val explanation: String?
)

data class TestRunnerUiState(
    val title: String = "",
    val mode: TestMode = TestMode.FREE,
    val questions: List<StudentQuestionDto> = emptyList(),
    val currentIndex: Int = 0,
    val answers: Map<String, SubmittedAnswerDto> = emptyMap(),
    val remainingSeconds: Int? = null,
    val currentImage: Bitmap? = null,
    val feedbackByQuestion: Map<String, FreeCheckFeedback> = emptyMap(),
    val freeCheckWarning: FreeCheckWarning? = null,
    val showEasterEggDialog: Boolean = false,
    val isSubmitting: Boolean = false,
    val showExitConfirm: Boolean = false
) {
    val currentQuestion: StudentQuestionDto?
        get() = questions.getOrNull(currentIndex)
}

class TestRunnerViewModel(
    private val context: Context,
    private val sessionHolder: ActiveStudentSessionHolder,
    private val apiClient: StudentApiClient,
    private val answerChecker: AnswerChecker,
    private val testGrader: TestGrader,
    private val json: Json
) : ViewModel() {

    private val draftStore = AttemptDraftStore(
        draftsDir = File(context.cacheDir, "attempt_drafts"),
        json = json
    )
    private val mediaCache = ConcurrentHashMap<String, Bitmap>()
    private val violations = mutableListOf<ViolationEvent>()

    private val _uiState = MutableStateFlow(TestRunnerUiState())
    val uiState: StateFlow<TestRunnerUiState> = _uiState.asStateFlow()

    private val _finishedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val finishedEvent: SharedFlow<Unit> = _finishedEvent.asSharedFlow()

    private var session: ActiveStudentSession? = null
    private var wsHandle: StudentWebSocketHandle? = null
    private var timerJob: Job? = null
    private var hasSubmitted = false
    private var consecutiveEmptyCheckCount = 0

    init {
        initializeSession()
    }

    private fun initializeSession() {
        val active = sessionHolder.activeSession.value ?: return
        session = active

        val payload = when (active) {
            is ActiveStudentSession.Online -> active.payload
            is ActiveStudentSession.LocalPractice -> active.payload
        }

        val draft = draftStore.loadDraft(active.attemptId)
        val initialAnswers = mutableMapOf<String, SubmittedAnswerDto>()
        payload.questions.forEach { q ->
            if (q.type == QuestionType.ORDERING) {
                initialAnswers[q.id] = SubmittedAnswerDto(
                    questionId = q.id,
                    orderedOptionIds = q.options.map { it.id }
                )
            }
        }
        draft?.answers?.forEach { saved ->
            initialAnswers[saved.questionId] = saved
        }
        if (draft != null) {
            violations += draft.violations
        }

        val startIdx = (draft?.currentQuestionIndex ?: 0)
            .coerceIn(0, (payload.questions.size - 1).coerceAtLeast(0))

        _uiState.value = TestRunnerUiState(
            title = active.title,
            mode = active.mode,
            questions = payload.questions,
            currentIndex = startIdx,
            answers = initialAnswers,
            remainingSeconds = payload.timeLimitSeconds
        )

        loadCurrentQuestionImage()
        startTimerIfNeeded(payload.timeLimitSeconds)
        connectWebSocketIfOnlineExam(active)
    }

    private fun startTimerIfNeeded(timeLimitSeconds: Int?) {
        if (timeLimitSeconds == null || timeLimitSeconds <= 0) return
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            var remaining = timeLimitSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining--
                _uiState.update { it.copy(remainingSeconds = remaining) }
            }
            submitAttempt()
        }
    }

    private fun connectWebSocketIfOnlineExam(active: ActiveStudentSession) {
        if (active !is ActiveStudentSession.Online || active.mode != TestMode.EXAM) return
        viewModelScope.launch {
            runCatching {
                val handle = apiClient.connectWebSocket(
                    baseUrl = active.baseUrl,
                    attemptToken = active.attemptToken,
                    scope = viewModelScope
                )
                wsHandle = handle
                launch {
                    handle.forceFinishEvents.collect {
                        submitAttempt()
                    }
                }
                sendProgressUpdate()
            }
        }
    }

    fun selectSingleOption(questionId: String, optionId: String) {
        updateAnswer(questionId) { it.copy(selectedOptionIds = listOf(optionId)) }
    }

    fun toggleMultipleOption(questionId: String, optionId: String) {
        updateAnswer(questionId) { current ->
            val set = current.selectedOptionIds.toMutableSet()
            if (!set.add(optionId)) set.remove(optionId)
            current.copy(selectedOptionIds = set.toList())
        }
    }

    fun updateTextAnswer(questionId: String, text: String) {
        updateAnswer(questionId) { it.copy(textAnswer = text) }
    }

    fun moveOrderingItem(questionId: String, index: Int, delta: Int) {
        updateAnswer(questionId) { current ->
            val list = current.orderedOptionIds.toMutableList()
            val target = index + delta
            if (index !in list.indices || target !in list.indices) return@updateAnswer current
            val item = list.removeAt(index)
            list.add(target, item)
            current.copy(orderedOptionIds = list)
        }
    }

    fun setMatchingPair(questionId: String, leftId: String, rightId: String) {
        updateAnswer(questionId) { current ->
            val updated = current.matchedPairs.toMutableMap()
            updated[leftId] = rightId
            current.copy(matchedPairs = updated)
        }
    }

    private fun updateAnswer(
        questionId: String,
        transform: (SubmittedAnswerDto) -> SubmittedAnswerDto
    ) {
        consecutiveEmptyCheckCount = 0
        _uiState.update { state ->
            val current = state.answers[questionId] ?: SubmittedAnswerDto(questionId = questionId)
            val updatedMap = state.answers + (questionId to transform(current))
            state.copy(
                answers = updatedMap,
                feedbackByQuestion = state.feedbackByQuestion - questionId,
                freeCheckWarning = null,
                showEasterEggDialog = false
            )
        }
        persistDraft()
    }

    fun goToNext() {
        val state = _uiState.value
        if (state.currentIndex + 1 < state.questions.size) {
            consecutiveEmptyCheckCount = 0
            _uiState.update {
                it.copy(
                    currentIndex = state.currentIndex + 1,
                    freeCheckWarning = null,
                    showEasterEggDialog = false
                )
            }
            persistDraft()
            loadCurrentQuestionImage()
            sendProgressUpdate()
        }
    }

    fun goToPrevious() {
        val state = _uiState.value
        if (state.currentIndex > 0) {
            consecutiveEmptyCheckCount = 0
            _uiState.update {
                it.copy(
                    currentIndex = state.currentIndex - 1,
                    freeCheckWarning = null,
                    showEasterEggDialog = false
                )
            }
            persistDraft()
            loadCurrentQuestionImage()
            sendProgressUpdate()
        }
    }

    fun checkCurrentInFreeMode() {
        val state = _uiState.value
        if (state.mode != TestMode.FREE) return
        val currentQ = state.currentQuestion ?: return
        val active = session ?: return

        val answerDto = state.answers[currentQ.id]
        if (!isQuestionAnswered(currentQ, answerDto)) {
            consecutiveEmptyCheckCount++
            val warning = if (consecutiveEmptyCheckCount >= 3) {
                FreeCheckWarning.EASTER_EGG
            } else {
                FreeCheckWarning.ANSWER_FIRST
            }
            _uiState.update {
                it.copy(
                    freeCheckWarning = warning,
                    showEasterEggDialog = warning == FreeCheckWarning.EASTER_EGG
                )
            }
            return
        }

        consecutiveEmptyCheckCount = 0
        val (domainQ, explanation) = resolveDomainQuestionForCheck(active, currentQ.id) ?: return
        val checkResult = answerChecker.check(
            question = domainQ,
            answer = answerDto?.toStudentAnswer(),
            allowTypos = true
        )
        val referenceText = formatCorrectAnswer(domainQ)
        _uiState.update {
            it.copy(
                freeCheckWarning = null,
                showEasterEggDialog = false,
                feedbackByQuestion = it.feedbackByQuestion + (
                    currentQ.id to FreeCheckFeedback(
                        isCorrect = checkResult.isCorrect,
                        referenceAnswer = referenceText,
                        explanation = explanation
                    )
                )
            )
        }
    }

    fun dismissEasterEggDialog() {
        _uiState.update { it.copy(showEasterEggDialog = false) }
    }

    private fun isQuestionAnswered(
        question: StudentQuestionDto,
        answer: SubmittedAnswerDto?
    ): Boolean {
        if (answer == null) return false
        return when (question.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE -> answer.selectedOptionIds.isNotEmpty()
            QuestionType.TEXT_INPUT,
            QuestionType.NUMBER_INPUT -> !answer.textAnswer.isNullOrBlank()
            QuestionType.ORDERING -> answer.orderedOptionIds.isNotEmpty()
            QuestionType.MATCHING -> question.matchingLeft.isNotEmpty() &&
                question.matchingLeft.all { !answer.matchedPairs[it.id].isNullOrBlank() }
        }
    }

    fun onSecurityViolation(type: ViolationType) {
        val active = session ?: return
        if (active.mode != TestMode.EXAM || hasSubmitted) return

        val event = ViolationEvent(
            type = type,
            timestamp = System.currentTimeMillis(),
            questionIndex = _uiState.value.currentIndex
        )
        violations += event
        persistDraft()

        if (active is ActiveStudentSession.Online) {
            viewModelScope.launch {
                wsHandle?.sendViolation(
                    SessionWsMessage.ViolationAlert(
                        sessionId = active.payload.sessionId,
                        attemptId = active.attemptId,
                        studentName = active.studentName,
                        event = event
                    )
                )
            }
        }
    }

    fun requestExitConfirm() {
        _uiState.update { it.copy(showExitConfirm = true) }
    }

    fun dismissExitConfirm() {
        _uiState.update { it.copy(showExitConfirm = false) }
    }

    fun submitAttempt() {
        val active = session ?: return
        if (hasSubmitted) return
        hasSubmitted = true
        timerJob?.cancel()
        _uiState.update { it.copy(isSubmitting = true, showExitConfirm = false) }

        val currentAnswers = _uiState.value.answers.values.toList()

        viewModelScope.launch {
            when (active) {
                is ActiveStudentSession.LocalPractice -> {
                    val issuedIds = active.payload.questions.map { it.id }.toSet()
                    val issuedDomain = active.document.questions.filter { it.id in issuedIds }
                    val ansMap = currentAnswers.associate { it.questionId to it.toStudentAnswer() }
                    val report = testGrader.grade(
                        test = active.document,
                        answers = ansMap,
                        attemptId = active.attemptId,
                        studentName = "",
                        questionsToGrade = issuedDomain
                    )

                    val mistakes = issuedDomain.mapNotNull { q ->
                        val res = report.questionResults.firstOrNull { it.questionId == q.id }
                        if (res != null && !res.isCorrect) {
                            MistakeReviewItem(
                                questionText = q.text,
                                studentAnswer = formatStudentAnswer(q, ansMap[q.id]),
                                correctAnswer = formatCorrectAnswer(q),
                                explanation = q.explanation
                            )
                        } else {
                            null
                        }
                    }

                    draftStore.deleteDraft(active.attemptId)
                    sessionHolder.finishWithResult(
                        StudentResultData(
                            testTitle = active.title,
                            mode = TestMode.FREE,
                            earnedPoints = report.earnedPoints,
                            maxPoints = report.maxPoints,
                            percentage = report.percentage,
                            grade = report.grade,
                            passed = report.passed,
                            questionResults = report.questionResults,
                            mistakes = mistakes
                        )
                    )
                    _finishedEvent.tryEmit(Unit)
                }

                is ActiveStudentSession.Online -> {
                    val request = SubmitSessionRequest(
                        sessionId = active.payload.sessionId,
                        attemptId = active.attemptId,
                        answers = currentAnswers,
                        violations = violations.toList(),
                        attemptToken = active.attemptToken
                    )

                    runCatching {
                        apiClient.submitAttempt(
                            baseUrl = active.baseUrl,
                            attemptToken = active.attemptToken,
                            request = request
                        )
                    }.onSuccess { resp ->
                        draftStore.deleteDraft(active.attemptId)
                        wsHandle?.close()
                        val mistakes = if (active.mode == TestMode.FREE) {
                            buildOnlineFreeMistakes(active, currentAnswers)
                        } else {
                            emptyList()
                        }
                        sessionHolder.finishWithResult(
                            StudentResultData(
                                testTitle = active.title,
                                mode = active.mode,
                                earnedPoints = resp.earnedPoints,
                                maxPoints = resp.maxPoints,
                                percentage = resp.percentage,
                                grade = resp.grade,
                                passed = resp.passed,
                                mistakes = mistakes
                            )
                        )
                        _finishedEvent.tryEmit(Unit)
                    }.onFailure { err ->
                        wsHandle?.close()
                        if (err is ApiCallException && err.statusCode in 400..499) {
                            // Например, время вышло
                            draftStore.deleteDraft(active.attemptId)
                            sessionHolder.finishWithResult(
                                StudentResultData(
                                    testTitle = active.title,
                                    mode = active.mode,
                                    earnedPoints = 0,
                                    maxPoints = active.payload.questions.sumOf { it.points },
                                    percentage = 0.0,
                                    grade = 2,
                                    passed = false,
                                    isQueuedOffline = true
                                )
                            )
                        } else {
                            // Обрыв Wi-Fi: ставим в очередь WorkManager
                            PendingSubmissionWorker.enqueue(
                                context = context,
                                baseUrl = active.baseUrl,
                                attemptToken = active.attemptToken,
                                request = request,
                                json = json
                            )
                            draftStore.deleteDraft(active.attemptId)
                            sessionHolder.finishWithResult(
                                StudentResultData(
                                    testTitle = active.title,
                                    mode = active.mode,
                                    earnedPoints = 0,
                                    maxPoints = active.payload.questions.sumOf { it.points },
                                    percentage = 0.0,
                                    grade = 0,
                                    passed = false,
                                    isQueuedOffline = true
                                )
                            )
                        }
                        _finishedEvent.tryEmit(Unit)
                    }
                }
            }
        }
    }

    private fun buildOnlineFreeMistakes(
        active: ActiveStudentSession.Online,
        answers: List<SubmittedAnswerDto>
    ): List<MistakeReviewItem> {
        val ansMap = answers.associate { it.questionId to it.toStudentAnswer() }
        return active.payload.questions.mapNotNull { qDto ->
            val (domainQ, explanation) = resolveDomainQuestionForCheck(active, qDto.id) ?: return@mapNotNull null
            val res = answerChecker.check(domainQ, ansMap[qDto.id], allowTypos = true)
            if (!res.isCorrect) {
                MistakeReviewItem(
                    questionText = domainQ.text,
                    studentAnswer = formatStudentAnswer(domainQ, ansMap[qDto.id]),
                    correctAnswer = formatCorrectAnswer(domainQ),
                    explanation = explanation
                )
            } else {
                null
            }
        }
    }

    private fun resolveDomainQuestionForCheck(
        active: ActiveStudentSession,
        questionId: String
    ): Pair<Question, String?>? {
        return when (active) {
            is ActiveStudentSession.LocalPractice -> {
                val q = active.document.questions.firstOrNull { it.id == questionId } ?: return null
                q to q.explanation
            }
            is ActiveStudentSession.Online -> {
                val qDto = active.payload.questions.firstOrNull { it.id == questionId } ?: return null
                val key = active.payload.answerKeys?.firstOrNull { it.questionId == questionId } ?: return null
                val q = Question(
                    id = qDto.id,
                    type = qDto.type,
                    text = qDto.text,
                    points = qDto.points,
                    options = qDto.options.map { opt ->
                        ru.susmu.test.core.model.AnswerOption(
                            id = opt.id,
                            text = opt.text,
                            isCorrect = opt.id in key.correctOptionIds
                        )
                    },
                    correctTextAnswers = key.correctTextAnswers,
                    numberRange = key.numberRange,
                    matchingPairs = qDto.matchingLeft.map { left ->
                        val rightText = qDto.matchingRight.firstOrNull { it.id == left.id }?.text.orEmpty()
                        ru.susmu.test.core.model.MatchingPair(
                            id = left.id,
                            left = left.text,
                            right = rightText
                        )
                    },
                    explanation = key.explanation
                )
                q to key.explanation
            }
        }
    }

    private fun loadCurrentQuestionImage() {
        val currentQ = _uiState.value.currentQuestion
        val active = session
        val mediaUrl = currentQ?.mediaUrl
        if (currentQ == null || active == null || mediaUrl.isNullOrBlank()) {
            _uiState.update { it.copy(currentImage = null) }
            return
        }

        mediaCache[mediaUrl]?.let { cached ->
            _uiState.update { it.copy(currentImage = cached) }
            return
        }

        _uiState.update { it.copy(currentImage = null) }
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    when (active) {
                        is ActiveStudentSession.LocalPractice -> {
                            val fileName = mediaUrl.substringAfterLast('/')
                            val file = active.mediaDir?.let { File(it, fileName) }
                            if (file?.isFile == true) BitmapFactory.decodeFile(file.absolutePath) else null
                        }
                        is ActiveStudentSession.Online -> {
                            val bytes = apiClient.downloadMedia(active.baseUrl, mediaUrl, active.attemptToken)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }
                    }
                }.getOrNull()
            }
            if (bitmap != null) {
                mediaCache[mediaUrl] = bitmap
                if (_uiState.value.currentQuestion?.mediaUrl == mediaUrl) {
                    _uiState.update { it.copy(currentImage = bitmap) }
                }
            }
        }
    }

    private fun sendProgressUpdate() {
        val active = session as? ActiveStudentSession.Online ?: return
        if (active.mode != TestMode.EXAM) return
        val state = _uiState.value
        val answered = state.answers.values.count { dto ->
            dto.selectedOptionIds.isNotEmpty() ||
                !dto.textAnswer.isNullOrBlank() ||
                dto.matchedPairs.isNotEmpty()
        }
        viewModelScope.launch {
            wsHandle?.sendProgress(
                SessionWsMessage.ProgressUpdate(
                    sessionId = active.payload.sessionId,
                    attemptId = active.attemptId,
                    studentName = active.studentName,
                    answeredCount = answered,
                    totalQuestions = state.questions.size,
                    currentQuestionIndex = state.currentIndex
                )
            )
        }
    }

    private fun persistDraft() {
        val active = session ?: return
        if (active.mode != TestMode.EXAM) return
        val state = _uiState.value
        draftStore.saveDraft(
            AttemptDraftSnapshot(
                attemptId = active.attemptId,
                currentQuestionIndex = state.currentIndex,
                answers = state.answers.values.toList(),
                violations = violations.toList()
            )
        )
    }

    private fun SubmittedAnswerDto.toStudentAnswer(): StudentAnswer = StudentAnswer(
        questionId = questionId,
        selectedOptionIds = selectedOptionIds.toSet(),
        orderedOptionIds = orderedOptionIds,
        matchedPairs = matchedPairs,
        textAnswer = textAnswer
    )

    private fun formatCorrectAnswer(q: Question): String = when (q.type) {
        QuestionType.SINGLE_CHOICE,
        QuestionType.MULTIPLE_CHOICE -> q.options.filter { it.isCorrect }.joinToString(", ") { it.text }
        QuestionType.TEXT_INPUT -> q.correctTextAnswers.joinToString(" / ")
        QuestionType.NUMBER_INPUT -> {
            val r = q.numberRange
            if (r?.min != null && r.max != null && r.min != r.max) "${r.min}..${r.max}" else "${r?.min ?: r?.max ?: ""}"
        }
        QuestionType.ORDERING -> q.options.joinToString(" → ") { it.text }
        QuestionType.MATCHING -> q.matchingPairs.joinToString("; ") { "${it.left} — ${it.right}" }
    }

    private fun formatStudentAnswer(q: Question, ans: StudentAnswer?): String {
        if (ans == null) return "—"
        return when (q.type) {
            QuestionType.SINGLE_CHOICE,
            QuestionType.MULTIPLE_CHOICE -> q.options
                .filter { it.id in ans.selectedOptionIds }
                .joinToString(", ") { it.text }
                .ifBlank { "—" }
            QuestionType.TEXT_INPUT,
            QuestionType.NUMBER_INPUT -> ans.textAnswer?.takeIf { it.isNotBlank() } ?: "—"
            QuestionType.ORDERING -> ans.orderedOptionIds
                .mapNotNull { id -> q.options.firstOrNull { it.id == id }?.text }
                .joinToString(" → ")
                .ifBlank { "—" }
            QuestionType.MATCHING -> q.matchingPairs.joinToString("; ") { left ->
                val rightId = ans.matchedPairs[left.id]
                val rightText = q.matchingPairs.firstOrNull { it.id == rightId }?.right ?: "—"
                "${left.left} — $rightText"
            }
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        viewModelScope.launch { wsHandle?.close() }
        super.onCleared()
    }
}
