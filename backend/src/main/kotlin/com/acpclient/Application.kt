package com.acpclient

import com.acpclient.acp.ConnectionManager
import com.acpclient.api.configRoutes
import com.acpclient.api.connectionRoutes
import com.acpclient.api.webSocketRoutes
import com.acpclient.config.ConfigRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.http.content.singlePageApplication
import io.ktor.server.http.content.staticResources
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger {}

@Serializable
data class ApiErrorResponse(
    val error: String,
    val type: String? = null,
)

@Serializable
data class HealthResponse(
    val status: String = "ok",
    val version: String = "1.0.0",
    val supportedProtocols: List<Int> = listOf(1, 2),
)

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    val host = System.getenv("HOST") ?: "0.0.0.0"
    logger.info { "Starting ACP Web Client server on http://$host:$port" }
    embeddedServer(Netty, port = port, host = host) {
        acpWebClientModule()
    }.start(wait = true)
}

fun Application.acpWebClientModule(
    configRepo: ConfigRepository = ConfigRepository(),
    connectionManager: ConnectionManager = ConnectionManager(configRepo),
) {
    val appJson = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    install(CallLogging)
    install(ContentNegotiation) {
        json(appJson)
    }
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.Authorization)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Delete)
        allowMethod(HttpMethod.Options)
    }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 30.seconds
        maxFrameSize = Long.MAX_VALUE
    }
    install(StatusPages) {
        exception<Throwable> { call, cause ->
            logger.warn(cause) { "Request failed: ${cause.message}" }
            val status = when (cause) {
                is IllegalArgumentException -> HttpStatusCode.BadRequest
                is IllegalStateException -> HttpStatusCode.Conflict
                else -> HttpStatusCode.InternalServerError
            }
            call.respond(status, ApiErrorResponse(cause.message ?: "Internal server error", cause::class.simpleName))
        }
    }

    monitor.subscribe(ApplicationStopped) {
        connectionManager.shutdown()
    }

    routing {
        get("/api/health") {
            call.respond(HealthResponse())
        }
        configRoutes(configRepo)
        connectionRoutes(connectionManager, configRepo)
        webSocketRoutes(connectionManager, appJson)

        // Serve built Material Web SPA from classpath resources (/static)
        staticResources("/", "static") {
            default("index.html")
        }
    }
}
