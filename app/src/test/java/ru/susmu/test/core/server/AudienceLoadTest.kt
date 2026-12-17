package ru.susmu.test.core.server

import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.engine.AnswerChecker
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.ClientPlatform
import ru.susmu.test.core.model.NumberRange
import ru.susmu.test.core.model.Question
import ru.susmu.test.core.model.QuestionPool
import ru.susmu.test.core.model.QuestionType
import ru.susmu.test.core.model.TestDocument
import ru.susmu.test.core.model.TestMode
import ru.susmu.test.core.model.TestSettings
import ru.susmu.test.core.model.ViolationEvent
import ru.susmu.test.core.model.ViolationType
import ru.susmu.test.core.model.api.JoinSessionRequest
import ru.susmu.test.core.model.api.JoinSessionResponse
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.StudentTestPayload
import ru.susmu.test.core.model.api.SubmitSessionRequest
import ru.susmu.test.core.model.api.SubmitSessionResponse
import ru.susmu.test.core.model.api.SubmittedAnswerDto
import ru.susmu.test.core.storage.db.dao.AttemptDao
import ru.susmu.test.core.storage.db.dao.ExamSessionDao
import ru.susmu.test.core.storage.db.dao.QuestionDao
import ru.susmu.test.core.storage.db.dao.TestDao
import ru.susmu.test.core.storage.db.entity.AttemptEntity
import ru.susmu.test.core.storage.db.entity.ExamSessionEntity
import ru.susmu.test.core.storage.db.entity.QuestionEntity
import ru.susmu.test.core.storage.db.entity.TestEntity
import ru.susmu.test.core.storage.mapper.StorageMappers
import ru.susmu.test.core.storage.repository.SessionRepository
import ru.susmu.test.core.storage.repository.TestRepository
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Нагрузочный тест аудитории: одновременное подключение 35 виртуальных студентов,
 * загрузка билетов, обмен по WebSocket (прогресс + 5 нарушений) и параллельная сдача попыток.
 */
class AudienceLoadTest {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private class InMemoryTestDao : TestDao {
        private val data = MutableStateFlow<Map<String, TestEntity>>(emptyMap())
        override fun observeAllTests(): Flow<List<TestEntity>> = data.map { it.values.toList() }
        override fun observeTestById(testId: String): Flow<TestEntity?> = data.map { it[testId] }
        override suspend fun getTestById(testId: String): TestEntity? = data.value[testId]
        override suspend fun upsertTest(test: TestEntity) {
            data.value = data.value + (test.id to test)
        }
        override suspend fun updateQuestionCounts(testId: String, validCount: Int, invalidCount: Int, updatedAt: Long) {
            val existing = data.value[testId] ?: return
            data.value = data.value + (testId to existing.copy(
                validQuestionCount = validCount,
                invalidQuestionCount = invalidCount,
                updatedAt = updatedAt
            ))
        }
        override suspend fun deleteTestById(testId: String) {
            data.value = data.value - testId
        }
    }

    private class InMemoryQuestionDao : QuestionDao {
        private val data = MutableStateFlow<Map<String, QuestionEntity>>(emptyMap())
        override fun observeQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            data.map { m -> m.values.filter { it.testId == testId }.sortedBy { it.orderIndex } }
        override fun observeInvalidQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            data.map { m -> m.values.filter { it.testId == testId && !it.isValid }.sortedBy { it.orderIndex } }
        override suspend fun getQuestionsForTest(testId: String): List<QuestionEntity> =
            data.value.values.filter { it.testId == testId }.sortedBy { it.orderIndex }
        override suspend fun getQuestionById(questionId: String): QuestionEntity? = data.value[questionId]
        override suspend fun upsertQuestion(question: QuestionEntity) {
            data.value = data.value + (question.id to question)
        }
        override suspend fun upsertQuestions(questions: List<QuestionEntity>) {
            val next = data.value.toMutableMap()
            questions.forEach { next[it.id] = it }
            data.value = next
        }
        override suspend fun deleteQuestionById(questionId: String) {
            data.value = data.value - questionId
        }
        override suspend fun deleteQuestionsForTest(testId: String) {
            data.value = data.value.filterValues { it.testId != testId }
        }
        override suspend fun countValidQuestions(testId: String): Int =
            data.value.values.count { it.testId == testId && it.isValid }
        override suspend fun countInvalidQuestions(testId: String): Int =
            data.value.values.count { it.testId == testId && !it.isValid }
    }

    private class InMemoryExamSessionDao : ExamSessionDao {
        private val data = MutableStateFlow<Map<String, ExamSessionEntity>>(emptyMap())
        override fun observeAllSessions(): Flow<List<ExamSessionEntity>> = data.map { it.values.toList() }
        override fun observeActiveSessions(): Flow<List<ExamSessionEntity>> = data.map { m -> m.values.filter { it.isActive } }
        override fun observeSessionsForTest(testId: String): Flow<List<ExamSessionEntity>> =
            data.map { m -> m.values.filter { it.testId == testId } }
        override suspend fun getSessionById(sessionId: String): ExamSessionEntity? = data.value[sessionId]
        override suspend fun upsertSession(session: ExamSessionEntity) {
            data.value = data.value + (session.id to session)
        }
        override suspend fun finishSession(sessionId: String, finishedAt: Long) {
            val cur = data.value[sessionId] ?: return
            data.value = data.value + (sessionId to cur.copy(isActive = false, finishedAt = finishedAt))
        }
        override suspend fun deleteSessionById(sessionId: String) {
            data.value = data.value - sessionId
        }
    }

    private class ThreadSafeAttemptDao : AttemptDao {
        val records = ConcurrentHashMap<String, AttemptEntity>()
        private val flow = MutableStateFlow<Map<String, AttemptEntity>>(emptyMap())

        override fun observeAttemptsForSession(sessionId: String): Flow<List<AttemptEntity>> =
            flow.map { m -> m.values.filter { it.sessionId == sessionId } }
        override fun observeAttemptsNeedingReview(sessionId: String): Flow<List<AttemptEntity>> =
            flow.map { m -> m.values.filter { it.sessionId == sessionId && it.needsManualReview } }
        override suspend fun getAttemptById(attemptId: String): AttemptEntity? = records[attemptId]
        override suspend fun upsertAttempt(attempt: AttemptEntity) {
            records[attempt.id] = attempt
            flow.value = records.toMap()
        }
        override suspend fun deleteAttemptById(attemptId: String) {
            records.remove(attemptId)
            flow.value = records.toMap()
        }
    }

    private data class VirtualStudentSession(
        val index: Int,
        val attemptId: String,
        val attemptToken: String,
        val sessionId: String,
        val payload: StudentTestPayload,
        val expectedPoints: Int,
        val expectedGrade: Int
    )

    @Test
    fun `35 concurrent students join, stream progress and violations, and submit without data races`(
        @TempDir tempDir: File
    ) = testApplication {
        val mappers = StorageMappers(json)
        val validator = QuestionValidator()
        val testRepo = TestRepository(InMemoryTestDao(), InMemoryQuestionDao(), validator, mappers)
        val attemptDao = ThreadSafeAttemptDao()
        val sessionRepo = SessionRepository(InMemoryExamSessionDao(), attemptDao, mappers)

        val baseTime = 2_000_000L
        val controller = ExamSessionController(
            questionValidator = validator,
            testGrader = TestGrader(AnswerChecker()),
            testRepository = testRepo,
            sessionRepository = sessionRepo,
            json = json,
            clock = { baseTime + 10_000L },
            random = Random(42)
        )

        val examDoc = TestDocument(
            id = "load_test_1",
            title = "Нормальная физиология",
            subject = "Физиология",
            settings = TestSettings(
                mode = TestMode.EXAM,
                timeLimitSeconds = 900,
                shuffleQuestions = true,
                shuffleAnswers = true,
                allowTypos = true
            ),
            questions = listOf(
                Question(
                    id = "q_1",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Водитель ритма первого порядка?",
                    pool = QuestionPool.BOTH,
                    points = 1,
                    options = listOf(
                        AnswerOption("sa", "Синусно-предсердный узел", isCorrect = true),
                        AnswerOption("av", "Атриовентрикулярный узел", isCorrect = false)
                    )
                ),
                Question(
                    id = "q_2",
                    type = QuestionType.TEXT_INPUT,
                    text = "Крупнейший артериальный сосуд большого круга?",
                    pool = QuestionPool.BOTH,
                    points = 1,
                    correctTextAnswers = listOf("аорта")
                ),
                Question(
                    id = "q_3",
                    type = QuestionType.NUMBER_INPUT,
                    text = "Нормальное систолическое давление (мм рт. ст.)?",
                    pool = QuestionPool.EXAM_ONLY,
                    points = 1,
                    numberRange = NumberRange.between(110.0, 129.0)
                )
            )
        )
        testRepo.saveTestDocument(examDoc)

        val mediaDir = File(tempDir, "media").apply { mkdirs() }
        controller.startSession(
            test = examDoc,
            mediaDir = mediaDir,
            hostIp = "192.168.1.50",
            port = 8080,
            pinCode = "7391"
        )

        application {
            configureExamServer(
                controller = controller,
                json = json,
                webAssetProvider = WebAssetProvider { "<html></html>".toByteArray() }
            )
        }

        val http = createClient {
            install(ClientContentNegotiation) { json(json) }
            install(ClientWebSockets)
        }

        val studentCount = 35
        val violationStudents = mapOf(
            3 to ViolationType.APP_BACKGROUNDED,
            9 to ViolationType.TAB_SWITCHED,
            15 to ViolationType.FOCUS_LOST,
            24 to ViolationType.PIN_EXITED,
            31 to ViolationType.SCREEN_OFF
        )

        // Фаза 1: одновременный вход 35 студентов и скачивание билетов
        val joinedStudents = coroutineScope {
            (1..studentCount).map { idx ->
                async(Dispatchers.Default) {
                    val platform = if (idx % 2 == 0) ClientPlatform.WEB_IOS else ClientPlatform.ANDROID_APK
                    val group = "30${(idx % 3) + 1}"
                    val joinResp = http.post("/api/v1/session/join") {
                        contentType(ContentType.Application.Json)
                        setBody(
                            JoinSessionRequest(
                                studentName = "Студент #$idx",
                                studentGroup = group,
                                deviceId = "dev_$idx",
                                pinCode = "7391",
                                clientPlatform = platform
                            )
                        )
                    }
                    assertEquals(HttpStatusCode.OK, joinResp.status, "Join failed for student $idx")
                    val joined: JoinSessionResponse = joinResp.body()
                    assertEquals(3, joined.questionCount)

                    val testResp = http.get("/api/v1/session/test") {
                        header(HttpHeaders.Authorization, "Bearer ${joined.attemptToken}")
                    }
                    assertEquals(HttpStatusCode.OK, testResp.status)
                    val payload: StudentTestPayload = testResp.body()
                    assertNull(payload.answerKeys)
                    assertEquals(3, payload.questions.size)

                    // Детерминированный профиль баллов (от 1 до 3) для проверки оценки каждого студента
                    val pts = when (idx % 3) {
                        0 -> 3 // 100% -> 5
                        1 -> 2 // 66.7% -> 3
                        else -> 1 // 33.3% -> 2
                    }
                    val actualGrade = when (pts) {
                        3 -> 5
                        2 -> 3
                        else -> 2
                    }

                    VirtualStudentSession(
                        index = idx,
                        attemptId = joined.attemptId,
                        attemptToken = joined.attemptToken,
                        sessionId = joined.sessionId,
                        payload = payload,
                        expectedPoints = pts,
                        expectedGrade = actualGrade
                    )
                }
            }.awaitAll()
        }

        // Фаза 2: одновременный WebSocket-обмен (ProgressUpdate + 5 ViolationAlert)
        coroutineScope {
            joinedStudents.map { st ->
                async(Dispatchers.Default) {
                    http.webSocket("/api/v1/ws/student?token=${st.attemptToken}") {
                        val progress: SessionWsMessage = SessionWsMessage.ProgressUpdate(
                            sessionId = st.sessionId,
                            attemptId = st.attemptId,
                            studentName = "Студент #${st.index}",
                            answeredCount = 2,
                            totalQuestions = 3,
                            currentQuestionIndex = 2
                        )
                        send(Frame.Text(json.encodeToString(progress)))

                        violationStudents[st.index]?.let { vType ->
                            val alert: SessionWsMessage = SessionWsMessage.ViolationAlert(
                                sessionId = st.sessionId,
                                attemptId = st.attemptId,
                                studentName = "Студент #${st.index}",
                                event = ViolationEvent(vType, baseTime + st.index * 100L, 1)
                            )
                            send(Frame.Text(json.encodeToString(alert)))
                        }
                        close()
                    }
                }
            }.awaitAll()
        }

        // Ожидаем завершения обработки 5 WebSocket-нарушений сервером
        var waitedMs = 0
        while (controller.state.value.connectedStudents.sumOf { it.violations.size } < 5 && waitedMs < 3000) {
            delay(25)
            waitedMs += 25
        }
        assertEquals(5, controller.state.value.connectedStudents.sumOf { it.violations.size })

        // Фаза 3: одновременная сдача попыток всеми 35 студентами
        val submitResponses = coroutineScope {
            joinedStudents.map { st ->
                async(Dispatchers.Default) {
                    val q1Ans = if (st.expectedPoints >= 1) listOf("sa") else listOf("av")
                    val q2Ans = if (st.expectedPoints >= 2) "аорту" else "вена"
                    val q3Ans = if (st.expectedPoints >= 3) "120" else "40"

                    val resp = http.post("/api/v1/session/submit") {
                        header(HttpHeaders.Authorization, "Bearer ${st.attemptToken}")
                        contentType(ContentType.Application.Json)
                        setBody(
                            SubmitSessionRequest(
                                sessionId = st.sessionId,
                                attemptId = st.attemptId,
                                answers = listOf(
                                    SubmittedAnswerDto("q_1", selectedOptionIds = q1Ans),
                                    SubmittedAnswerDto("q_2", textAnswer = q2Ans),
                                    SubmittedAnswerDto("q_3", textAnswer = q3Ans)
                                ),
                                attemptToken = st.attemptToken
                            )
                        )
                    }
                    assertEquals(HttpStatusCode.OK, resp.status, "Submit failed for student ${st.index}")
                    st to resp.body<SubmitSessionResponse>()
                }
            }.awaitAll()
        }

        // Финальные проверки отсутствия потерь и гонок данных
        assertEquals(studentCount, controller.state.value.connectedStudents.size)
        assertTrue(controller.state.value.connectedStudents.all { it.isFinished })
        assertEquals(studentCount, attemptDao.records.size)

        submitResponses.forEach { (st, outcome) ->
            assertEquals(st.expectedPoints, outcome.earnedPoints, "Points mismatch for student ${st.index}")
            assertEquals(3, outcome.maxPoints)
            assertEquals(st.expectedGrade, outcome.grade, "Grade mismatch for student ${st.index}")

            val stored = attemptDao.records[st.attemptId]
            assertEquals(st.expectedPoints, stored?.score)
            assertEquals(st.expectedGrade, stored?.grade)
        }

        val totalStoredViolations = controller.state.value.connectedStudents.sumOf { it.violations.size }
        assertEquals(5, totalStoredViolations)
        violationStudents.forEach { (idx, expectedType) ->
            val targetAttemptId = joinedStudents.first { it.index == idx }.attemptId
            val studentState = controller.state.value.connectedStudents.first { it.attemptId == targetAttemptId }
            assertEquals(1, studentState.violations.size)
            assertEquals(expectedType, studentState.violations.single().type)
        }
    }
}
