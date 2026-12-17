package ru.susmu.test.core.server

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.api.ServerInfoDto

/**
 * Встроенный локальный HTTP/WebSocket-сервер преподавателя на Ktor CIO.
 */
class LocalTestServer(
    private val json: Json
) {

    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    @Synchronized
    fun start(
        port: Int = DEFAULT_PORT,
        serverName: String = "ЮУГМУ Аудитория",
        activeTestTitle: String? = null
    ) {
        if (server != null) return

        val created = embeddedServer(CIO, port = port, host = "0.0.0.0") {
            install(ContentNegotiation) {
                json(this@LocalTestServer.json)
            }
            install(WebSockets)

            routing {
                get("/api/v1/health") {
                    call.respondText("OK")
                }
                get("/api/v1/info") {
                    call.respond(
                        ServerInfoDto(
                            serverName = serverName,
                            activeTestTitle = activeTestTitle,
                            port = port
                        )
                    )
                }
            }
        }
        created.start(wait = false)
        server = created
        _isRunning.value = true
    }

    @Synchronized
    fun stop() {
        server?.stop(gracePeriodMillis = 500, timeoutMillis = 2_000)
        server = null
        _isRunning.value = false
    }

    companion object {
        const val DEFAULT_PORT = 8080
        const val SERVICE_TYPE = "_susmutest._tcp."
    }
}
