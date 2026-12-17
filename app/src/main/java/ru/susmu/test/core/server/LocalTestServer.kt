package ru.susmu.test.core.server

import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.net.BindException

/**
 * Встроенный локальный HTTP/WebSocket-сервер преподавателя на Ktor CIO.
 * При занятости порта 8080 автоматически перебирает диапазон 8080..8090.
 */
class LocalTestServer(
    private val controller: ExamSessionController,
    private val json: Json,
    private val webAssetProvider: WebAssetProvider
) {

    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _boundPort = MutableStateFlow(DEFAULT_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    @Synchronized
    fun start(
        portRange: IntRange = DEFAULT_PORT..MAX_PORT
    ): Int {
        server?.let { return _boundPort.value }

        var lastBindError: Throwable? = null
        for (candidatePort in portRange) {
            try {
                val created = embeddedServer(CIO, port = candidatePort, host = "0.0.0.0") {
                    configureExamServer(
                        controller = controller,
                        json = json,
                        webAssetProvider = webAssetProvider
                    )
                }
                created.start(wait = false)
                server = created
                _boundPort.value = candidatePort
                _isRunning.value = true
                return candidatePort
            } catch (ex: BindException) {
                lastBindError = ex
            } catch (ex: Throwable) {
                if (ex.cause is BindException) {
                    lastBindError = ex
                } else {
                    throw ex
                }
            }
        }

        throw IllegalStateException(
            "Не удалось занять свободный порт в диапазоне ${portRange.first}..${portRange.last}",
            lastBindError
        )
    }

    @Synchronized
    fun stop() {
        server?.stop(gracePeriodMillis = 500, timeoutMillis = 2_000)
        server = null
        _isRunning.value = false
    }

    companion object {
        const val DEFAULT_PORT = 8080
        const val MAX_PORT = 8090
        const val SERVICE_TYPE = "_susmutest._tcp."
    }
}
