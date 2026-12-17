package ru.susmu.test.core.server

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.defaultForFileExtension
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.serialization.json.Json
import ru.susmu.test.core.model.api.ApiErrorDto
import ru.susmu.test.core.model.api.JoinSessionRequest
import ru.susmu.test.core.model.api.SessionWsMessage
import ru.susmu.test.core.model.api.SubmitSessionRequest

/**
 * Конфигурирует все REST и WebSocket маршруты встроенного сервера тестирования.
 */
fun Application.configureExamServer(
    controller: ExamSessionController,
    json: Json,
    webAssetProvider: WebAssetProvider
) {
    install(ContentNegotiation) {
        json(json)
    }
    install(WebSockets)

    routing {
        get("/") {
            val html = webAssetProvider.readAsset("index.html")
            if (html != null) {
                call.respondBytes(html, ContentType.Text.Html.withParameter("charset", "utf-8"))
            } else {
                call.respondText("ЮУГМУ Тест", ContentType.Text.Plain)
            }
        }

        get("/styles.css") {
            call.respondWebAsset(webAssetProvider, "styles.css")
        }

        get("/app.js") {
            call.respondWebAsset(webAssetProvider, "app.js")
        }

        get("/favicon.ico") {
            call.respondWebAsset(webAssetProvider, "favicon.ico")
        }

        get("/fonts/{path...}") {
            val relPath = call.parameters.getAll("path")?.joinToString("/").orEmpty()
            call.respondWebAsset(webAssetProvider, "fonts/$relPath")
        }

        get("/assets/{path...}") {
            val relPath = call.parameters.getAll("path")?.joinToString("/").orEmpty()
            val bytes = webAssetProvider.readAsset("assets/$relPath")
                ?: webAssetProvider.readAsset(relPath)
            if (bytes == null) {
                call.respond(HttpStatusCode.NotFound, ApiErrorDto("ASSET_NOT_FOUND", "Ресурс не найден"))
                return@get
            }
            call.respondBytes(bytes, contentTypeForWebPath(relPath))
        }

        get("/api/v1/health") {
            call.respondText("OK")
        }

        get("/api/v1/info") {
            call.respond(controller.getServerInfo())
        }

        post("/api/v1/session/join") {
            val request = call.receive<JoinSessionRequest>()
            when (val result = controller.handleJoin(request)) {
                is ControllerResult.Success -> call.respond(HttpStatusCode.OK, result.data)
                is ControllerResult.Error -> call.respondError(result)
            }
        }

        get("/api/v1/session/test") {
            val token = call.extractToken()
            when (val result = controller.getStudentTestPayload(token)) {
                is ControllerResult.Success -> call.respond(HttpStatusCode.OK, result.data)
                is ControllerResult.Error -> call.respondError(result)
            }
        }

        get("/api/v1/media/{fileName}") {
            val token = call.extractToken()
            val fileName = call.parameters["fileName"].orEmpty()
            when (val result = controller.resolveMediaFile(token, fileName)) {
                is ControllerResult.Success -> call.respondFile(result.data)
                is ControllerResult.Error -> call.respondError(result)
            }
        }

        post("/api/v1/session/submit") {
            val request = call.receive<SubmitSessionRequest>()
            val token = call.extractToken() ?: request.attemptToken
            when (val result = controller.handleSubmit(token, request)) {
                is ControllerResult.Success -> call.respond(HttpStatusCode.OK, result.data)
                is ControllerResult.Error -> call.respondError(result)
            }
        }

        webSocket("/api/v1/ws/student") {
            val token = call.extractToken()
            if (token == null || !controller.registerWebSocket(token, this)) {
                close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Недействительный токен"))
                return@webSocket
            }

            try {
                for (frame in incoming) {
                    if (frame is Frame.Text) {
                        val raw = frame.readText()
                        runCatching {
                            json.decodeFromString<SessionWsMessage>(raw)
                        }.onSuccess { message ->
                            controller.handleWsMessage(token, message)
                        }
                    }
                }
            } finally {
                controller.unregisterWebSocket(token)
            }
        }
    }
}

private suspend fun ApplicationCall.respondWebAsset(
    webAssetProvider: WebAssetProvider,
    relativePath: String
) {
    val bytes = webAssetProvider.readAsset(relativePath)
    if (bytes == null) {
        respond(HttpStatusCode.NotFound, ApiErrorDto("ASSET_NOT_FOUND", "Ресурс не найден"))
        return
    }
    respondBytes(bytes, contentTypeForWebPath(relativePath))
}

private fun contentTypeForWebPath(path: String): ContentType {
    return when (path.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> ContentType.Text.Html.withParameter("charset", "utf-8")
        "css" -> ContentType.Text.CSS.withParameter("charset", "utf-8")
        "js" -> ContentType.Application.JavaScript.withParameter("charset", "utf-8")
        "json" -> ContentType.Application.Json.withParameter("charset", "utf-8")
        "woff2" -> ContentType("font", "woff2")
        "woff" -> ContentType("font", "woff")
        "ttf" -> ContentType("font", "ttf")
        "svg" -> ContentType.Image.SVG
        "png" -> ContentType.Image.PNG
        "ico" -> ContentType("image", "x-icon")
        else -> {
            val ext = path.substringAfterLast('.', "")
            if (ext.isNotEmpty()) ContentType.defaultForFileExtension(ext) else ContentType.Application.OctetStream
        }
    }
}

private fun ApplicationCall.extractToken(): String? {
    val authHeader = request.headers[HttpHeaders.Authorization]
    if (!authHeader.isNullOrBlank() && authHeader.startsWith("Bearer ", ignoreCase = true)) {
        return authHeader.removePrefix("Bearer ").removePrefix("bearer ").trim().takeIf { it.isNotEmpty() }
    }
    return request.queryParameters["token"]?.trim()?.takeIf { it.isNotEmpty() }
}

private suspend fun ApplicationCall.respondError(error: ControllerResult.Error) {
    respond(
        status = HttpStatusCode.fromValue(error.statusCode),
        message = ApiErrorDto(code = error.code, message = error.message)
    )
}
