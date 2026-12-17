package ru.susmu.test.core.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.api.ServerInfoDto

/**
 * HTTP/WebSocket-клиент устройства студента для связи с локальным сервером преподавателя.
 */
class LocalTestClient(
    json: Json
) {

    private val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json(json)
        }
        install(WebSockets)
    }

    suspend fun fetchServerInfo(baseUrl: String): ServerInfoDto {
        val normalized = baseUrl.trimEnd('/')
        return httpClient.get("$normalized/api/v1/info").body()
    }

    fun close() {
        httpClient.close()
    }
}
