package com.acpclient.api

import com.acpclient.acp.ConnectionManager
import com.acpclient.acp.WsEnvelope
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.server.routing.Route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val logger = KotlinLogging.logger {}

fun Route.webSocketRoutes(manager: ConnectionManager, json: Json) {
    webSocket("/ws") {
        // Send initial state snapshot on connect
        manager.listSnapshots().forEach { conn ->
            send(Frame.Text(json.encodeToString(WsEnvelope(type = "connection_updated", agentId = conn.agentId, connection = conn))))
        }
        manager.listAllActiveSessions().forEach { sess ->
            send(Frame.Text(json.encodeToString(WsEnvelope(type = "session_updated", agentId = sess.agentId, sessionId = sess.sessionId, session = sess))))
        }
        manager.listAllPendingPermissions().forEach { perm ->
            send(Frame.Text(json.encodeToString(WsEnvelope(type = "permission_requested", agentId = perm.agentId, sessionId = perm.sessionId, permission = perm))))
        }
        manager.listAllPendingElicitations().forEach { elic ->
            send(Frame.Text(json.encodeToString(WsEnvelope(type = "elicitation_requested", agentId = elic.agentId, sessionId = elic.sessionId, elicitation = elic))))
        }

        val senderJob = launch {
            manager.events.collect { event ->
                try {
                    send(Frame.Text(json.encodeToString(event)))
                } catch (t: Throwable) {
                    logger.debug(t) { "WebSocket send failed" }
                }
            }
        }

        try {
            for (frame in incoming) {
                // Keep-alive / ping frames handled automatically by Ktor WebSockets
                if (frame is Frame.Close) break
            }
        } finally {
            senderJob.cancel()
        }
    }
}
