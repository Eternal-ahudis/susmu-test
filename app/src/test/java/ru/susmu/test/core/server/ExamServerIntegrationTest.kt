package ru.susmu.test.core.server

import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation as ClientContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets as ClientWebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import ru.susmu.test.core.engine.AnswerChecker
import ru.susmu.test.core.engine.QuestionValidator
import ru.susmu.test.core.engine.TestGrader
import ru.susmu.test.core.model.AnswerOption
import ru.susmu.test.core.model.ClientPlatform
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
import kotlin.random.Random

class ExamServerIntegrationTest {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private class FakeTestDao : TestDao {
        private val map = MutableStateFlow<Map<String, TestEntity>>(emptyMap())
        override fun observeAllTests(): Flow<List<TestEntity>> = map.map { it.values.toList() }
        override fun observeTestById(testId: String): Flow<TestEntity?> = map.map { it[testId] }
        override suspend fun getTestById(testId: String): TestEntity? = map.value[testId]
        override suspend fun upsertTest(test: TestEntity) { map.value = map.value + (test.id to test) }
        override suspend fun updateQuestionCounts(testId: String, validCount: Int, invalidCount: Int, updatedAt: Long) {
            val cur = map.value[testId] ?: return
            map.value = map.value + (testId to cur.copy(validQuestionCount = validCount, invalidQuestionCount = invalidCount, updatedAt = updatedAt))
        }
        override suspend fun deleteTestById(testId: String) { map.value = map.value - testId }
    }

    private class FakeQuestionDao : QuestionDao {
        private val map = MutableStateFlow<Map<String, QuestionEntity>>(emptyMap())
        override fun observeQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            map.map { m -> m.values.filter { it.testId == testId }.sortedBy { it.orderIndex } }
        override fun observeInvalidQuestionsForTest(testId: String): Flow<List<QuestionEntity>> =
            map.map { m -> m.values.filter { it.testId == testId && !it.isValid }.sortedBy { it.orderIndex } }
        override suspend fun getQuestionsForTest(testId: String): List<QuestionEntity> =
            map.value.values.filter { it.testId == testId }.sortedBy { it.orderIndex }
        override suspend fun getQuestionById(questionId: String): QuestionEntity? = map.value[questionId]
        override suspend fun upsertQuestion(question: QuestionEntity) { map.value = map.value + (question.id to question) }
        override suspend fun upsertQuestions(questions: List<QuestionEntity>) {
            val next = map.value.toMutableMap()
            questions.forEach { next[it.id] = it }
            map.value = next
        }
        override suspend fun deleteQuestionById(questionId: String) { map.value = map.value - questionId }
        override suspend fun deleteQuestionsForTest(testId: String) { map.value = map.value.filterValues { it.testId != testId } }
        override suspend fun countValidQuestions(testId: String): Int = map.value.values.count { it.testId == testId && it.isValid }
        override suspend fun countInvalidQuestions(testId: String): Int = map.value.values.count { it.testId == testId && !it.isValid }
    }

    private class FakeExamSessionDao : ExamSessionDao {
        private val map = MutableStateFlow<Map<String, ExamSessionEntity>>(emptyMap())
        override fun observeAllSessions(): Flow<List<ExamSessionEntity>> = map.map { it.values.toList() }
        override fun observeActiveSessions(): Flow<List<ExamSessionEntity>> = map.map { m -> m.values.filter { it.isActive } }
        override fun observeSessionsForTest(testId: String): Flow<List<ExamSessionEntity>> = map.map { m -> m.values.filter { it.testId == testId } }
        override suspend fun getSessionById(sessionId: String): ExamSessionEntity? = map.value[sessionId]
        override suspend fun upsertSession(session: ExamSessionEntity) { map.value = map.value + (session.id to session) }
        override suspend fun finishSession(sessionId: String, finishedAt: Long) {
            val cur = map.value[sessionId] ?: return
            map.value = map.value + (sessionId to cur.copy(isActive = false, finishedAt = finishedAt))
        }
        override suspend fun deleteSessionById(sessionId: String) { map.value = map.value - sessionId }
    }

    private class FakeAttemptDao : AttemptDao {
        val map = MutableStateFlow<Map<String, AttemptEntity>>(emptyMap())
        override fun observeAttemptsForSession(sessionId: String): Flow<List<AttemptEntity>> =
            map.map { m -> m.values.filter { it.sessionId == sessionId } }
        override fun observeAttemptsNeedingReview(sessionId: String): Flow<List<AttemptEntity>> =
            map.map { m -> m.values.filter { it.sessionId == sessionId && it.needsManualReview } }
        override suspend fun getAttemptById(attemptId: String): AttemptEntity? = map.value[attemptId]
        override suspend fun upsertAttempt(attempt: AttemptEntity) { map.value = map.value + (attempt.id to attempt) }
        override suspend fun deleteAttemptById(attemptId: String) { map.value = map.value - attemptId }
    }

    @Test
    fun `full exam server flow covers PIN, duplicate student protection, key stripping, typo review, override, and WS alerts`(
        @TempDir tempDir: File
    ) = testApplication {
        val mappers = StorageMappers(json)
        val validator = QuestionValidator()
        val testRepo = TestRepository(FakeTestDao(), FakeQuestionDao(), validator, mappers)
        val attemptDao = FakeAttemptDao()
        val sessionRepo = SessionRepository(FakeExamSessionDao(), attemptDao, mappers)

        var currentClock = 1_000_000L
        val controller = ExamSessionController(
            questionValidator = validator,
            testGrader = TestGrader(AnswerChecker()),
            testRepository = testRepo,
            sessionRepository = sessionRepo,
            json = json,
            clock = { currentClock },
            random = Random(7)
        )

        val mediaDir = File(tempDir, "media").apply { mkdirs() }
        File(mediaDir, "ecg.png").writeBytes(byteArrayOf(1, 2, 3, 4))

        val examDoc = TestDocument(
            id = "test_exam_1",
            title = "Кардиология",
            subject = "Терапия",
            settings = TestSettings(
                mode = TestMode.EXAM,
                timeLimitSeconds = 600,
                shuffleQuestions = false,
                shuffleAnswers = true,
                allowTypos = true
            ),
            questions = listOf(
                Question(
                    id = "q_choice",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Норма ЧСС?",
                    mediaFileName = "ecg.png",
                    pool = QuestionPool.EXAM_ONLY,
                    points = 2,
                    options = listOf(
                        AnswerOption("a", "60–90", isCorrect = true),
                        AnswerOption("b", "10–20", isCorrect = false),
                        AnswerOption("c", "Все вышеперечисленные", isCorrect = false, pinToBottom = true)
                    ),
                    explanation = "Скрытое пояснение"
                ),
                Question(
                    id = "q_text",
                    type = QuestionType.TEXT_INPUT,
                    text = "Крупнейшая артерия?",
                    pool = QuestionPool.BOTH,
                    points = 2,
                    correctTextAnswers = listOf("аорта"),
                    autoSynonyms = listOf("главная артерия")
                ),
                Question(
                    id = "q_broken",
                    type = QuestionType.SINGLE_CHOICE,
                    text = "Битый вопрос без правильного ответа",
                    options = listOf(AnswerOption("x", "Только 1"))
                )
            )
        )
        testRepo.saveTestDocument(examDoc)

        controller.startSession(
            test = examDoc,
            mediaDir = mediaDir,
            hostIp = "192.168.43.1",
            port = 8080,
            pinCode = "4567"
        )

        application {
            configureExamServer(
                controller = controller,
                json = json,
                webAssetProvider = WebAssetProvider { path ->
                    when (path) {
                        "index.html" -> "<html>ЮУГМУ Тест</html>".toByteArray()
                        "styles.css" -> ":root { --primary: #0C672F; }".toByteArray()
                        "app.js" -> "console.log('susmu');".toByteArray()
                        else -> null
                    }
                }
            )
        }

        val http = createClient {
            install(ClientContentNegotiation) { json(json) }
            install(ClientWebSockets)
        }

        // 0. Проверка веб-клиента и статики
        val rootResp = http.get("/")
        assertEquals(HttpStatusCode.OK, rootResp.status)
        assertTrue(rootResp.bodyAsText().contains("ЮУГМУ Тест"))
        assertEquals(HttpStatusCode.OK, http.get("/styles.css").status)
        assertEquals(HttpStatusCode.OK, http.get("/app.js").status)

        // 1. Неверный PIN -> 403
        val badPinResp = http.post("/api/v1/session/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinSessionRequest("Иванов И.И.", "201", "dev1", pinCode = "0000"))
        }
        assertEquals(HttpStatusCode.Forbidden, badPinResp.status)

        // 2. Верный PIN -> 200 (исключён битый q_broken -> 2 вопроса)
        val joinResp = http.post("/api/v1/session/join") {
            contentType(ContentType.Application.Json)
            setBody(
                JoinSessionRequest(
                    studentName = "Иванов И.И.",
                    studentGroup = "201",
                    deviceId = "dev1",
                    pinCode = "4567",
                    clientPlatform = ClientPlatform.ANDROID_APK
                )
            )
        }
        assertEquals(HttpStatusCode.OK, joinResp.status)
        val joined: JoinSessionResponse = joinResp.body()
        assertEquals(2, joined.questionCount)

        // 3. Дубликат ФИО + группа с другого устройства -> 409 Conflict
        val dupResp = http.post("/api/v1/session/join") {
            contentType(ContentType.Application.Json)
            setBody(
                JoinSessionRequest(
                    studentName = "иванов и.и.",
                    studentGroup = "201",
                    deviceId = "dev2",
                    pinCode = "4567"
                )
            )
        }
        assertEquals(HttpStatusCode.Conflict, dupResp.status)

        // Переподключение того же студента с attemptToken -> 200 и тот же attemptId
        val reconnectResp = http.post("/api/v1/session/join") {
            contentType(ContentType.Application.Json)
            setBody(
                JoinSessionRequest(
                    studentName = "Иванов И.И.",
                    studentGroup = "201",
                    deviceId = "dev1",
                    pinCode = "4567",
                    attemptToken = joined.attemptToken
                )
            )
        }
        assertEquals(HttpStatusCode.OK, reconnectResp.status)
        assertEquals(joined.attemptId, reconnectResp.body<JoinSessionResponse>().attemptId)

        // 4. GET /api/v1/session/test в EXAM режиме не содержит ключей/пояснений, pinToBottom внизу
        val testResp = http.get("/api/v1/session/test") {
            header(HttpHeaders.Authorization, "Bearer ${joined.attemptToken}")
        }
        assertEquals(HttpStatusCode.OK, testResp.status)
        val rawTestJson = testResp.bodyAsText()
        assertFalse(rawTestJson.contains("Скрытое пояснение"))
        assertFalse(rawTestJson.contains("аорта"))
        assertFalse(rawTestJson.contains("isCorrect"))

        val payload = json.decodeFromString<StudentTestPayload>(rawTestJson)
        assertNull(payload.answerKeys)
        assertEquals(listOf("q_choice", "q_text"), payload.questions.map { it.id })
        assertEquals("c", payload.questions.first().options.last().id)

        // 5. Доступ к медиа с токеном и защита без токена / path traversal
        assertEquals(HttpStatusCode.Unauthorized, http.get("/api/v1/media/ecg.png").status)
        val mediaOk = http.get("/api/v1/media/ecg.png?token=${joined.attemptToken}")
        assertEquals(HttpStatusCode.OK, mediaOk.status)
        assertEquals(
            HttpStatusCode.Forbidden,
            http.get("/api/v1/media/..%2Fsecret.png?token=${joined.attemptToken}").status
        )

        // 6. WebSocket: ProgressUpdate, ViolationAlert -> ForceFinishCommand
        var receivedForceFinish: SessionWsMessage.ForceFinishCommand? = null
        http.webSocket("/api/v1/ws/student?token=${joined.attemptToken}") {
            val progress: SessionWsMessage = SessionWsMessage.ProgressUpdate(
                sessionId = joined.sessionId,
                attemptId = joined.attemptId,
                studentName = "Иванов И.И.",
                answeredCount = 1,
                totalQuestions = 2,
                currentQuestionIndex = 1
            )
            send(Frame.Text(json.encodeToString(progress)))

            val alert: SessionWsMessage = SessionWsMessage.ViolationAlert(
                sessionId = joined.sessionId,
                attemptId = joined.attemptId,
                studentName = "Иванов И.И.",
                event = ViolationEvent(ViolationType.APP_BACKGROUNDED, currentClock + 5_000L, 1)
            )
            send(Frame.Text(json.encodeToString(alert)))

            delay(100)
            controller.sendForceFinish(joined.attemptId, "Время вышло")

            val frame = incoming.receive() as Frame.Text
            receivedForceFinish = json.decodeFromString<SessionWsMessage>(frame.readText())
                as SessionWsMessage.ForceFinishCommand
        }
        assertEquals("Время вышло", receivedForceFinish?.reason)
        assertEquals(1, controller.state.value.connectedStudents.single().violations.size)

        // 7. Submit: 1 верный + 1 с опечаткой на границе порога ("аотра" -> "аорта" => needsManualReview = true)
        currentClock += 120_000L
        val submitResp = http.post("/api/v1/session/submit") {
            header(HttpHeaders.Authorization, "Bearer ${joined.attemptToken}")
            contentType(ContentType.Application.Json)
            setBody(
                SubmitSessionRequest(
                    sessionId = joined.sessionId,
                    attemptId = joined.attemptId,
                    answers = listOf(
                        SubmittedAnswerDto("q_choice", selectedOptionIds = listOf("a")),
                        SubmittedAnswerDto("q_text", textAnswer = "аотра")
                    )
                )
            )
        }
        assertEquals(HttpStatusCode.OK, submitResp.status)
        val outcome: SubmitSessionResponse = submitResp.body()
        assertEquals(4, outcome.earnedPoints)
        assertEquals(5, outcome.grade)
        assertTrue(outcome.hasManualReviewItems)

        val savedInRoom = attemptDao.getAttemptById(joined.attemptId)!!
        assertTrue(savedInRoom.needsManualReview)

        // 8. Преподаватель отклоняет спорный ответ в 1 клик -> оценка пересчитывается в Room, флаг снят
        val overridden = controller.overrideQuestionResult(
            attemptId = joined.attemptId,
            questionId = "q_text",
            accepted = false
        )!!
        assertEquals(2, overridden.result.earnedPoints)
        assertEquals(50.0, overridden.result.percentage)
        assertEquals(2, overridden.result.grade)
        assertFalse(overridden.result.hasManualReviewItems)
        assertFalse(attemptDao.getAttemptById(joined.attemptId)!!.needsManualReview)
        assertEquals(2, attemptDao.getAttemptById(joined.attemptId)!!.score)
    }
}
