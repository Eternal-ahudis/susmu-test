package ru.susmu.test.core.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.api.ApiErrorDto
import ru.susmu.test.core.model.api.JoinSessionRequest
import ru.susmu.test.core.model.api.JoinSessionResponse
import ru.susmu.test.core.model.api.ServerInfoDto
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.StudentTestPayload
import ru.susmu.test.core.model.api.SubmitSessionRequest
import ru.susmu.test.core.model.api.SubmitSessionResponse

class ApiCallException(
    val statusCode: Int,
    val code: String,
    override val message: String
) : RuntimeException(message)

/**
 * Управление активным WebSocket-соединением студента.
 */
class StudentWebSocketHandle(
    private val session: WebSocketSession,
    private val json: Json,
    scope: CoroutineScope
) {
    private val _forceFinishEvents = MutableSharedFlow<SessionWsMessage.ForceFinishCommand>(extraBufferCapacity = 4)
    val forceFinishEvents: SharedFlow<SessionWsMessage.ForceFinishCommand> = _forceFinishEvents.asSharedFlow()

    private val readerJob: Job = scope.launch {
        runCatching {
            for (frame in session.incoming) {
                if (frame is Frame.Text) {
                    val decoded = runCatching {
                        json.decodeFromString<SessionWsMessage>(frame.readText())
                    }.getOrNull()
                    if (decoded is SessionWsMessage.ForceFinishCommand) {
                        _forceFinishEvents.tryEmit(decoded)
                    }
                }
            }
        }
    }

    suspend fun sendProgress(message: SessionWsMessage.ProgressUpdate) {
        sendMessage(message)
    }

    suspend fun sendViolation(message: SessionWsMessage.ViolationAlert) {
        sendMessage(message)
    }

    private suspend fun sendMessage(message: SessionWsMessage) {
        runCatching {
            val payload = json.encodeToString(message)
            session.send(Frame.Text(payload))
        }
    }

    suspend fun close() {
        readerJob.cancel()
        runCatching { session.close() }
    }
}

/**
 * Сетевой клиент студента на базе Ktor Client (CIO) для связи с планшетом преподавателя.
 */
class StudentApiClient(
    private val json: Json
) {

    private val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(json)
        }
        install(WebSockets)
        install(HttpTimeout) {
            connectTimeoutMillis = 6_000
            requestTimeoutMillis = 15_000
            socketTimeoutMillis = 15_000
        }
    }

    suspend fun fetchServerInfo(baseUrl: String): ServerInfoDto {
        val url = normalizeBaseUrl(baseUrl)
        val response = httpClient.get("$url/api/v1/info")
        ensureSuccess(response)
        return response.body()
    }

    suspend fun joinSession(
        baseUrl: String,
        request: JoinSessionRequest
    ): JoinSessionResponse {
        val url = normalizeBaseUrl(baseUrl)
        val response = httpClient.post("$url/api/v1/session/join") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        ensureSuccess(response)
        return response.body()
    }

    suspend fun fetchTest(
        baseUrl: String,
        attemptToken: String
    ): StudentTestPayload {
        val url = normalizeBaseUrl(baseUrl)
        val response = httpClient.get("$url/api/v1/session/test") {
            header(HttpHeaders.Authorization, "Bearer $attemptToken")
        }
        ensureSuccess(response)
        return response.body()
    }

    suspend fun downloadMedia(
        baseUrl: String,
        mediaUrl: String,
        attemptToken: String
    ): ByteArray {
        val url = normalizeBaseUrl(baseUrl)
        val fullUrl = if (mediaUrl.startsWith("http", ignoreCase = true)) {
            mediaUrl
        } else {
            val suffix = if (mediaUrl.startsWith("/")) mediaUrl else "/$mediaUrl"
            "$url$suffix"
        }
        val response = httpClient.get(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $attemptToken")
        }
        ensureSuccess(response)
        return response.body()
    }

    suspend fun submitAttempt(
        baseUrl: String,
        attemptToken: String,
        request: SubmitSessionRequest
    ): SubmitSessionResponse {
        val url = normalizeBaseUrl(baseUrl)
        val response = httpClient.post("$url/api/v1/session/submit") {
            header(HttpHeaders.Authorization, "Bearer $attemptToken")
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        ensureSuccess(response)
        return response.body()
    }

    suspend fun connectWebSocket(
        baseUrl: String,
        attemptToken: String,
        scope: CoroutineScope
    ): StudentWebSocketHandle {
        val wsBase = normalizeBaseUrl(baseUrl)
            .replaceFirst("https://", "wss://", ignoreCase = true)
            .replaceFirst("http://", "ws://", ignoreCase = true)
        val session = httpClient.webSocketSession("$wsBase/api/v1/ws/student?token=$attemptToken")
        return StudentWebSocketHandle(session = session, json = json, scope = scope)
    }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.isSuccess()) return
        val errorDto = runCatching { response.body<ApiErrorDto>() }.getOrNull()
        throw ApiCallException(
            statusCode = response.status.value,
            code = errorDto?.code ?: "HTTP_${response.status.value}",
            message = errorDto?.message ?: "Ошибка связи с аудиторией (${response.status.value})"
        )
    }

    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    fun close() {
        httpClient.close()
    }
}
