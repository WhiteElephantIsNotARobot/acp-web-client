package com.acpclient.api

import com.acpclient.acp.ConnectionManager
import com.acpclient.acp.ContentBlockDto
import com.acpclient.acp.ElicitationAnswer
import com.acpclient.acp.PermissionAnswer
import com.acpclient.config.ConfigRepository
import com.acpclient.config.McpServerConfig
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class LoginBody(val methodId: String)

@Serializable
data class SetProviderBody(
    val id: String,
    val apiType: String,
    val baseUrl: String,
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
data class CreateSessionBody(
    val workspaceId: String? = null,
    val cwd: String? = null,
    val additionalDirectories: List<String> = emptyList(),
    val mcpServerIds: List<String>? = null,
)

@Serializable
data class ResumeSessionBody(
    val workspaceId: String? = null,
    val cwd: String? = null,
    val additionalDirectories: List<String> = emptyList(),
    val mcpServerIds: List<String>? = null,
    val replayFrom: String? = null, // start | end
)

@Serializable
data class SetTitleBody(val title: String)

@Serializable
data class SetConfigOptionBody(
    val configId: String,
    val value: String? = null,
    val boolValue: Boolean? = null,
)

@Serializable
data class SetModeBody(val modeId: String)

@Serializable
data class SetModelBody(val modelId: String)

@Serializable
data class PromptBody(
    val blocks: List<ContentBlockDto>,
)

@Serializable
data class PermissionResponseBody(
    val outcome: String, // selected | cancelled
    val optionId: String? = null,
)

@Serializable
data class ElicitationResponseBody(
    val action: String, // accept | decline | cancel
    val content: Map<String, JsonElement>? = null,
)

@Serializable
data class OkResponse(val ok: Boolean = true)

fun Route.connectionRoutes(
    manager: ConnectionManager,
    configRepo: ConfigRepository,
) {
    fun resolveSessionParams(
        workspaceId: String?,
        cwd: String?,
        additionalDirs: List<String>,
        mcpServerIds: List<String>?,
    ): Triple<String, List<McpServerConfig>, List<String>> {
        val ws = workspaceId?.let { configRepo.getWorkspace(it) }
            ?: configRepo.getSettings().activeWorkspaceId?.let { configRepo.getWorkspace(it) }
            ?: configRepo.listWorkspaces().firstOrNull()
        val effectiveCwd = cwd?.takeIf { it.isNotBlank() } ?: ws?.cwd ?: System.getProperty("user.dir")
        val effectiveDirs = additionalDirs.ifEmpty { ws?.additionalDirectories ?: emptyList() }
        val allMcp = configRepo.listMcpServers()
        val selectedIds = mcpServerIds ?: ws?.mcpServerIds
        val effectiveMcp = if (selectedIds != null && selectedIds.isNotEmpty()) {
            allMcp.filter { it.id in selectedIds }
        } else {
            allMcp.filter { it.enabled }
        }
        return Triple(effectiveCwd, effectiveMcp, effectiveDirs)
    }

    route("/api/connections") {
        get {
            call.respond(manager.listSnapshots())
        }

        get("/sessions/active") {
            call.respond(manager.listAllActiveSessions())
        }

        get("/pending/permissions") {
            call.respond(manager.listAllPendingPermissions())
        }

        get("/pending/elicitations") {
            call.respond(manager.listAllPendingElicitations())
        }

        post("/permissions/{requestId}") {
            val reqId = call.parameters["requestId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val body = call.receive<PermissionResponseBody>()
            val resolved = manager.resolvePermission(reqId, PermissionAnswer(body.outcome, body.optionId))
            if (resolved) call.respond(OkResponse()) else call.respond(HttpStatusCode.NotFound)
        }

        post("/elicitations/{requestId}") {
            val reqId = call.parameters["requestId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
            val body = call.receive<ElicitationResponseBody>()
            val resolved = manager.resolveElicitation(reqId, ElicitationAnswer(body.action, body.content))
            if (resolved) call.respond(OkResponse()) else call.respond(HttpStatusCode.NotFound)
        }

        route("/{agentId}") {
            post("/connect") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                call.respond(manager.connect(agentId))
            }

            post("/disconnect") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                call.respond(manager.disconnect(agentId))
            }

            // Auth endpoints
            post("/auth/login") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val body = call.receive<LoginBody>()
                val res = manager.requireConnection(agentId).login(body.methodId)
                call.respond(res ?: OkResponse())
            }

            post("/auth/logout") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val res = manager.requireConnection(agentId).logout()
                call.respond(res ?: OkResponse())
            }

            get("/auth/status") {
                val agentId = call.parameters["agentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                call.respond(manager.requireConnection(agentId).queryAuthStatus())
            }

            // Provider endpoints
            get("/providers") {
                val agentId = call.parameters["agentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                call.respond(manager.requireConnection(agentId).listProviders())
            }

            post("/providers") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val body = call.receive<SetProviderBody>()
                manager.requireConnection(agentId).setProvider(body.id, body.apiType, body.baseUrl, body.headers)
                call.respond(OkResponse())
            }

            post("/providers/{providerId}/disable") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val providerId = call.parameters["providerId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                manager.requireConnection(agentId).disableProvider(providerId)
                call.respond(OkResponse())
            }

            // Session endpoints
            get("/sessions") {
                val agentId = call.parameters["agentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                val cwd = call.request.queryParameters["cwd"]
                call.respond(manager.requireConnection(agentId).listRemoteSessions(cwd))
            }

            post("/sessions") {
                val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                val body = runCatching { call.receive<CreateSessionBody>() }.getOrElse { CreateSessionBody() }
                val (cwd, mcps, dirs) = resolveSessionParams(body.workspaceId, body.cwd, body.additionalDirectories, body.mcpServerIds)
                call.respond(HttpStatusCode.Created, manager.requireConnection(agentId).createSession(cwd, mcps, dirs))
            }

            route("/sessions/{sessionId}") {
                get {
                    val agentId = call.parameters["agentId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@get call.respond(HttpStatusCode.BadRequest)
                    val state = manager.requireConnection(agentId).getSessionState(sessionId)
                        ?: return@get call.respond(HttpStatusCode.NotFound)
                    call.respond(state)
                }

                post("/load") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = runCatching { call.receive<CreateSessionBody>() }.getOrElse { CreateSessionBody() }
                    val (cwd, mcps, dirs) = resolveSessionParams(body.workspaceId, body.cwd, body.additionalDirectories, body.mcpServerIds)
                    call.respond(manager.requireConnection(agentId).loadV1Session(sessionId, cwd, mcps, dirs))
                }

                post("/resume") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = runCatching { call.receive<ResumeSessionBody>() }.getOrElse { ResumeSessionBody() }
                    val (cwd, mcps, dirs) = resolveSessionParams(body.workspaceId, body.cwd, body.additionalDirectories, body.mcpServerIds)
                    call.respond(manager.requireConnection(agentId).resumeSession(sessionId, cwd, mcps, dirs, body.replayFrom))
                }

                post("/fork") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = runCatching { call.receive<CreateSessionBody>() }.getOrElse { CreateSessionBody() }
                    val (cwd, mcps, dirs) = resolveSessionParams(body.workspaceId, body.cwd, body.additionalDirectories, body.mcpServerIds)
                    call.respond(HttpStatusCode.Created, manager.requireConnection(agentId).forkSession(sessionId, cwd, mcps, dirs))
                }

                post("/close") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    manager.requireConnection(agentId).closeSession(sessionId)
                    call.respond(OkResponse())
                }

                delete {
                    val agentId = call.parameters["agentId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                    manager.requireConnection(agentId).deleteSession(sessionId)
                    call.respond(OkResponse())
                }

                post("/title") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = call.receive<SetTitleBody>()
                    val updated = manager.requireConnection(agentId).setSessionTitle(sessionId, body.title)
                    call.respond(updated ?: OkResponse())
                }

                post("/config") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = call.receive<SetConfigOptionBody>()
                    call.respond(manager.requireConnection(agentId).setConfigOption(sessionId, body.configId, body.value, body.boolValue))
                }

                post("/mode") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = call.receive<SetModeBody>()
                    call.respond(manager.requireConnection(agentId).setV1Mode(sessionId, body.modeId))
                }

                post("/model") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = call.receive<SetModelBody>()
                    call.respond(manager.requireConnection(agentId).setV1Model(sessionId, body.modelId))
                }

                post("/prompt") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val body = call.receive<PromptBody>()
                    call.respond(manager.requireConnection(agentId).sendPrompt(sessionId, body.blocks))
                }

                post("/cancel") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    manager.requireConnection(agentId).cancelSession(sessionId)
                    call.respond(OkResponse())
                }

                post("/tool-calls/{toolCallId}/cancel") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val toolCallId = call.parameters["toolCallId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    manager.requireConnection(agentId).cancelToolCall(sessionId, toolCallId)
                    call.respond(OkResponse())
                }

                post("/terminals/{terminalId}/cancel") {
                    val agentId = call.parameters["agentId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val sessionId = call.parameters["sessionId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    val terminalId = call.parameters["terminalId"] ?: return@post call.respond(HttpStatusCode.BadRequest)
                    manager.requireConnection(agentId).cancelTerminal(sessionId, terminalId)
                    call.respond(OkResponse())
                }
            }
        }
    }
}
