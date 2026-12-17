package ru.susmu.test.core.server

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.StudentAnswer
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.ExamSession
import ru.susmu.test.core.model.GradeScale
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.api.JoinSessionRequest
import ru.susmu.test.core.model.api.JoinSessionResponse
import ru.susmu.test.core.model.api.QuestionOutcomeDto
import ru.susmu.test.core.model.api.ServerInfoDto
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.StudentTestPayload
import ru.susmu.test.core.model.api.SubmitSessionRequest
import ru.susmu.test.core.model.api.SubmitSessionResponse
import ru.susmu.test.core.model.api.toStudentPayload
import ru.susmu.test.core.storage.mapper.AttemptRecord
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.core.storage.repository.TestRepository
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Результат обработки HTTP-запроса контроллером сессии.
 */
sealed interface ControllerResult<out T> {
    data class Success<T>(val data: T) : ControllerResult<T>
    data class Error(val statusCode: Int, val code: String, val message: String) : ControllerResult<Nothing>
}

/**
 * Координатор активной локальной сессии тестирования на устройстве преподавателя.
 */
class ExamSessionController(
    private val questionValidator: QuestionValidator,
    private val testGrader: TestGrader,
    private val testRepository: TestRepository,
    private val sessionRepository: SessionRepository,
    private val json: Json,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val random: Random = Random.Default
) {

    private data class StudentRuntime(
        val attemptId: String,
        val attemptToken: String,
        val studentName: String,
        val studentGroup: String,
        val identityKey: String,
        val deviceId: String,
        val clientPlatform: ClientPlatform,
        val joinedAt: Long,
        val issuedQuestions: List<Question>,
        val payload: StudentTestPayload,
        val wsViolations: MutableList<ViolationEvent> = CopyOnWriteArrayList(),
        var lastResult: SubmitSessionResponse? = null
    )

    private val mutex = Mutex()
    private var activeTest: TestDocument? = null
    private var activeMediaDir: File? = null
    private var validPoolQuestions: List<Question> = emptyList()

    private val runtimesByToken = ConcurrentHashMap<String, StudentRuntime>()
    private val tokenByIdentity = ConcurrentHashMap<String, String>()
    private val wsSessionsByToken = ConcurrentHashMap<String, WebSocketSession>()

    private val _state = MutableStateFlow(HostSessionState())
    val state: StateFlow<HostSessionState> = _state.asStateFlow()

    suspend fun startSession(
        test: TestDocument,
        mediaDir: File?,
        hostIp: String?,
        port: Int,
        pinCode: String = generatePinCode()
    ): HostSessionState = mutex.withLock {
        val targetPool = when (test.settings.mode) {
            TestMode.EXAM -> QuestionPool.EXAM_ONLY
            TestMode.FREE -> QuestionPool.PRACTICE_ONLY
        }
        val filtered = questionValidator.filterValidForExam(test.questions, pool = targetPool)
        val sessionId = "sess_${UUID.randomUUID().toString().take(8)}"
        val now = clock()

        activeTest = test
        activeMediaDir = mediaDir
        validPoolQuestions = filtered

        runtimesByToken.clear()
        tokenByIdentity.clear()
        wsSessionsByToken.clear()

        sessionRepository.saveSession(
            ExamSession(
                id = sessionId,
                testId = test.id,
                mode = test.settings.mode,
                pinCode = pinCode,
                startedAt = now,
                finishedAt = null,
                isActive = true
            )
        )

        val nextState = HostSessionState(
            isRunning = true,
            sessionId = sessionId,
            testId = test.id,
            testTitle = test.title,
            mode = test.settings.mode,
            hostIp = hostIp,
            port = port,
            pinCode = pinCode,
            connectedStudents = emptyList(),
            startedAt = now
        )
        _state.value = nextState
        nextState
    }

    suspend fun stopSession() {
        val currentSessionId = _state.value.sessionId
        if (currentSessionId != null) {
            runCatching {
                sendForceFinish(attemptId = null, reason = "Сессия завершена преподавателем")
            }
            sessionRepository.finishSession(sessionId = currentSessionId, finishedAt = clock())
        }

        mutex.withLock {
            activeTest = null
            activeMediaDir = null
            validPoolQuestions = emptyList()
            runtimesByToken.clear()
            tokenByIdentity.clear()
            wsSessionsByToken.clear()
            _state.value = HostSessionState()
        }
    }

    fun getServerInfo(): ServerInfoDto {
        val current = _state.value
        return ServerInfoDto(
            serverName = "ЮУГМУ Аудитория",
            activeTestTitle = current.testTitle.takeIf { current.isRunning && it.isNotBlank() },
            port = current.port
        )
    }

    suspend fun handleJoin(request: JoinSessionRequest): ControllerResult<JoinSessionResponse> = mutex.withLock {
        val current = _state.value
        val test = activeTest
        if (!current.isRunning || current.sessionId == null || test == null) {
            return@withLock ControllerResult.Error(409, "NO_ACTIVE_SESSION", "Тестирование ещё не запущено")
        }

        val name = request.studentName.trim()
        val group = request.studentGroup.trim()
        if (name.isBlank() || group.isBlank()) {
            return@withLock ControllerResult.Error(400, "INVALID_STUDENT", "Укажите ФИО и учебную группу")
        }

        val providedPin = request.pinCode?.trim().orEmpty()
        if (providedPin != current.pinCode) {
            return@withLock ControllerResult.Error(403, "INVALID_PIN", "Неверный PIN-код сессии")
        }

        val identityKey = "${name.lowercase()}|${group.lowercase()}"

        // Переподключение по существующему attemptToken
        val existingToken = request.attemptToken?.trim()?.takeIf { it.isNotEmpty() }
        if (existingToken != null) {
            val existing = runtimesByToken[existingToken]
            if (existing != null && existing.identityKey == identityKey) {
                return@withLock ControllerResult.Success(
                    JoinSessionResponse(
                        sessionId = current.sessionId,
                        attemptId = existing.attemptId,
                        attemptToken = existing.attemptToken,
                        testId = test.id,
                        testTitle = test.title,
                        subject = test.subject,
                        mode = test.settings.mode,
                        timeLimitSeconds = test.settings.timeLimitSeconds,
                        questionCount = existing.payload.questions.size
                    )
                )
            }
        }

        // Защита от одновременного входа второго устройства под тем же ФИО + группой
        val conflictingToken = tokenByIdentity[identityKey]
        if (conflictingToken != null) {
            return@withLock ControllerResult.Error(
                statusCode = 409,
                code = "DUPLICATE_STUDENT",
                message = "Студент с такими ФИО и группой уже подключён"
            )
        }

        // Формируем персональный билет (лимит, перемешивание, перефразировки, без ключей в EXAM)
        val preparedQuestions = prepareTicketQuestions(test, validPoolQuestions)
        val attemptId = "att_${UUID.randomUUID().toString().take(8)}"
        val attemptToken = UUID.randomUUID().toString().replace("-", "")
        val payload = test.copy(
            settings = test.settings.copy(shuffleQuestions = false, questionLimit = null)
        ).toStudentPayload(
            sessionId = current.sessionId,
            attemptId = attemptId,
            validQuestions = preparedQuestions,
            random = random
        )

        val now = clock()
        val runtime = StudentRuntime(
            attemptId = attemptId,
            attemptToken = attemptToken,
            studentName = name,
            studentGroup = group,
            identityKey = identityKey,
            deviceId = request.deviceId,
            clientPlatform = request.clientPlatform,
            joinedAt = now,
            issuedQuestions = preparedQuestions,
            payload = payload
        )

        runtimesByToken[attemptToken] = runtime
        tokenByIdentity[identityKey] = attemptToken

        updateStudentState(runtime) {
            ConnectedStudentState(
                attemptId = attemptId,
                studentName = name,
                studentGroup = group,
                clientPlatform = request.clientPlatform,
                joinedAt = now,
                totalQuestions = payload.questions.size
            )
        }

        ControllerResult.Success(
            JoinSessionResponse(
                sessionId = current.sessionId,
                attemptId = attemptId,
                attemptToken = attemptToken,
                testId = test.id,
                testTitle = test.title,
                subject = test.subject,
                mode = test.settings.mode,
                timeLimitSeconds = test.settings.timeLimitSeconds,
                questionCount = payload.questions.size
            )
        )
    }

    fun getStudentTestPayload(token: String?): ControllerResult<StudentTestPayload> {
        val runtime = resolveRuntime(token)
            ?: return ControllerResult.Error(401, "UNAUTHORIZED", "Недействительный токен попытки")
        return ControllerResult.Success(runtime.payload)
    }

    fun resolveMediaFile(token: String?, fileName: String): ControllerResult<File> {
        if (resolveRuntime(token) == null) {
            return ControllerResult.Error(401, "UNAUTHORIZED", "Недействительный токен попытки")
        }
        if (fileName.isBlank() ||
            fileName.contains("..") ||
            fileName.contains('/') ||
            fileName.contains('\\') ||
            fileName.contains(':')
        ) {
            return ControllerResult.Error(403, "FORBIDDEN_PATH", "Недопустимое имя файла")
        }
        val mediaRoot = activeMediaDir
            ?: return ControllerResult.Error(404, "MEDIA_NOT_FOUND", "Файл не найден")
        val canonicalRoot = mediaRoot.canonicalFile
        val canonicalTarget = File(canonicalRoot, fileName).canonicalFile
        if (!canonicalTarget.path.startsWith(canonicalRoot.path + File.separator) || !canonicalTarget.isFile) {
            return ControllerResult.Error(404, "MEDIA_NOT_FOUND", "Файл не найден")
        }
        return ControllerResult.Success(canonicalTarget)
    }

    suspend fun handleSubmit(
        token: String?,
        request: SubmitSessionRequest
    ): ControllerResult<SubmitSessionResponse> = mutex.withLock {
        val runtime = resolveRuntime(token)
            ?: return@withLock ControllerResult.Error(401, "UNAUTHORIZED", "Недействительный токен попытки")
        val currentSessionId = _state.value.sessionId
        val test = activeTest
        if (currentSessionId == null || test == null) {
            return@withLock ControllerResult.Error(409, "NO_ACTIVE_SESSION", "Сессия не активна")
        }

        // Идемпотентный возврат, если попытка уже была сдана
        runtime.lastResult?.let { existing ->
            return@withLock ControllerResult.Success(existing)
        }

        val now = clock()
        val limitSeconds = test.settings.timeLimitSeconds
        if (limitSeconds != null && limitSeconds > 0) {
            val elapsedMs = now - runtime.joinedAt
            val allowedMs = (limitSeconds + TIME_GRACE_SECONDS) * 1000L
            if (elapsedMs > allowedMs) {
                return@withLock ControllerResult.Error(
                    409,
                    "TIME_EXPIRED",
                    "Время тестирования истекло по часам сервера"
                )
            }
        }

        val answersMap = request.answers.associate { dto ->
            dto.questionId to StudentAnswer(
                questionId = dto.questionId,
                selectedOptionIds = dto.selectedOptionIds.toSet(),
                orderedOptionIds = dto.orderedOptionIds,
                matchedPairs = dto.matchedPairs,
                textAnswer = dto.textAnswer
            )
        }

        val mergedViolations = (runtime.wsViolations + request.violations)
            .distinctBy { "${it.type}_${it.timestamp}_${it.questionIndex}" }

        val graded = testGrader.grade(
            test = test,
            answers = answersMap,
            attemptId = runtime.attemptId,
            studentName = runtime.studentName,
            studentGroup = runtime.studentGroup,
            startedAt = runtime.joinedAt,
            finishedAt = now,
            questionsToGrade = runtime.issuedQuestions,
            violations = mergedViolations
        )

        sessionRepository.saveAttempt(
            AttemptRecord(
                sessionId = currentSessionId,
                clientPlatform = runtime.clientPlatform,
                result = graded
            )
        )

        val response = SubmitSessionResponse(
            attemptId = graded.attemptId,
            earnedPoints = graded.earnedPoints,
            maxPoints = graded.maxPoints,
            percentage = graded.percentage,
            grade = graded.grade,
            passed = graded.passed,
            hasManualReviewItems = graded.hasManualReviewItems,
            questionOutcomes = graded.questionResults.map { item ->
                QuestionOutcomeDto(
                    questionId = item.questionId,
                    isCorrect = item.isCorrect,
                    earnedPoints = item.earnedPoints,
                    maxPoints = item.maxPoints,
                    needsManualReview = item.needsManualReview
                )
            }
        )
        runtime.lastResult = response

        updateStudentState(runtime) { current ->
            current.copy(
                answeredCount = request.answers.size,
                violations = mergedViolations,
                isFinished = true,
                score = graded.earnedPoints,
                maxScore = graded.maxPoints,
                grade = graded.grade,
                needsManualReview = graded.hasManualReviewItems
            )
        }

        ControllerResult.Success(response)
    }

    /**
     * Ручной зачёт или отклонение спорного ответа преподавателем в 1 клик с пересчётом оценки в Room.
     */
    suspend fun overrideQuestionResult(
        attemptId: String,
        questionId: String,
        accepted: Boolean
    ): AttemptRecord? = mutex.withLock {
        val existing = sessionRepository.getAttempt(attemptId) ?: return@withLock null
        val testScale = activeTest
            ?.takeIf { it.id == existing.result.testId }
            ?.settings?.gradeScale
            ?: testRepository.getTestDocument(existing.result.testId)?.settings?.gradeScale
            ?: GradeScale()

        val updatedResults = existing.result.questionResults.map { item ->
            if (item.questionId == questionId) {
                item.copy(
                    isCorrect = accepted,
                    earnedPoints = if (accepted) item.maxPoints else 0,
                    needsManualReview = false,
                    matchReason = if (accepted) "MANUAL_ACCEPTED" else "MANUAL_REJECTED"
                )
            } else {
                item
            }
        }

        val maxPoints = updatedResults.sumOf { it.maxPoints }
        val earnedPoints = updatedResults.sumOf { it.earnedPoints }
        val percentage = if (maxPoints == 0) {
            0.0
        } else {
            ((earnedPoints.toDouble() / maxPoints.toDouble()) * 1000.0).roundToInt() / 10.0
        }
        val grade = testScale.gradeFor(percentage)

        val updatedRecord = existing.copy(
            result = existing.result.copy(
                earnedPoints = earnedPoints,
                maxPoints = maxPoints,
                percentage = percentage,
                grade = grade,
                passed = grade >= 3,
                questionResults = updatedResults
            )
        )

        sessionRepository.saveAttempt(updatedRecord)

        _state.update { host ->
            host.copy(
                connectedStudents = host.connectedStudents.map { student ->
                    if (student.attemptId == attemptId) {
                        student.copy(
                            score = earnedPoints,
                            maxScore = maxPoints,
                            grade = grade,
                            needsManualReview = updatedRecord.result.hasManualReviewItems
                        )
                    } else {
                        student
                    }
                }
            )
        }

        updatedRecord
    }

    fun registerWebSocket(token: String, session: WebSocketSession): Boolean {
        val runtime = resolveRuntime(token) ?: return false
        wsSessionsByToken[token] = session
        updateStudentState(runtime) { it.copy(isOnline = true) }
        return true
    }

    fun unregisterWebSocket(token: String) {
        wsSessionsByToken.remove(token)
        val runtime = resolveRuntime(token) ?: return
        updateStudentState(runtime) { it.copy(isOnline = false) }
    }

    fun handleWsMessage(token: String, message: SessionWsMessage) {
        val runtime = resolveRuntime(token) ?: return
        when (message) {
            is SessionWsMessage.ProgressUpdate -> {
                updateStudentState(runtime) {
                    it.copy(
                        answeredCount = message.answeredCount,
                        currentQuestionIndex = message.currentQuestionIndex
                    )
                }
            }

            is SessionWsMessage.ViolationAlert -> {
                runtime.wsViolations += message.event
                updateStudentState(runtime) {
                    it.copy(violations = (it.violations + message.event))
                }
            }

            is SessionWsMessage.ForceFinishCommand -> Unit
        }
    }

    suspend fun sendForceFinish(attemptId: String? = null, reason: String) {
        val sessionId = _state.value.sessionId ?: return
        val cmd: SessionWsMessage = SessionWsMessage.ForceFinishCommand(
            sessionId = sessionId,
            reason = reason,
            issuedAt = clock()
        )
        val payload = json.encodeToString(cmd)

        val targets = if (attemptId == null) {
            wsSessionsByToken.values.toList()
        } else {
            val matchingToken = runtimesByToken.values
                .firstOrNull { it.attemptId == attemptId }
                ?.attemptToken
            listOfNotNull(matchingToken?.let { wsSessionsByToken[it] })
        }

        targets.forEach { ws ->
            runCatching { ws.send(Frame.Text(payload)) }
        }
    }

    private fun prepareTicketQuestions(
        test: TestDocument,
        poolQuestions: List<Question>
    ): List<Question> {
        val shuffled = if (test.settings.shuffleQuestions) {
            poolQuestions.shuffled(random)
        } else {
            poolQuestions
        }
        val limit = test.settings.questionLimit
        return if (limit != null && limit > 0) shuffled.take(limit) else shuffled
    }

    private fun resolveRuntime(token: String?): StudentRuntime? {
        if (token.isNullOrBlank()) return null
        return runtimesByToken[token]
    }

    private fun updateStudentState(
        runtime: StudentRuntime,
        transform: (ConnectedStudentState) -> ConnectedStudentState
    ) {
        _state.update { host ->
            val idx = host.connectedStudents.indexOfFirst { it.attemptId == runtime.attemptId }
            val updatedList = if (idx >= 0) {
                host.connectedStudents.toMutableList().apply {
                    this[idx] = transform(this[idx])
                }
            } else {
                host.connectedStudents + transform(
                    ConnectedStudentState(
                        attemptId = runtime.attemptId,
                        studentName = runtime.studentName,
                        studentGroup = runtime.studentGroup,
                        clientPlatform = runtime.clientPlatform,
                        joinedAt = runtime.joinedAt,
                        totalQuestions = runtime.payload.questions.size
                    )
                )
            }
            host.copy(connectedStudents = updatedList)
        }
    }

    companion object {
        private const val TIME_GRACE_SECONDS = 15L
        private val secureRandom = SecureRandom()

        fun generatePinCode(): String {
            return (1000 + secureRandom.nextInt(9000)).toString()
        }
    }
}
