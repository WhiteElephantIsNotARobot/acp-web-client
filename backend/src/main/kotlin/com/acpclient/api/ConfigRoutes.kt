package com.acpclient.api

import com.acpclient.config.AgentConfig
import com.acpclient.config.AppSettings
import com.acpclient.config.ConfigRepository
import com.acpclient.config.McpServerConfig
import com.acpclient.config.WorkspaceConfig
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

fun Route.configRoutes(repo: ConfigRepository) {
    route("/api/config") {
        get {
            call.respond(repo.getAll())
        }

        get("/settings") {
            call.respond(repo.getSettings())
        }
        put("/settings") {
            val settings = call.receive<AppSettings>()
            call.respond(repo.updateSettings(settings))
        }

        route("/agents") {
            get { call.respond(repo.listAgents()) }
            post {
                val agent = call.receive<AgentConfig>()
                call.respond(HttpStatusCode.Created, repo.saveAgent(agent))
            }
            put("/{id}") {
                val id = call.parameters["id"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                val agent = call.receive<AgentConfig>().copy(id = id)
                call.respond(repo.saveAgent(agent))
            }
            delete("/{id}") {
                val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                if (repo.deleteAgent(id)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.NotFound)
                }
            }
        }

        route("/mcp") {
            get { call.respond(repo.listMcpServers()) }
            post {
                val server = call.receive<McpServerConfig>()
                call.respond(HttpStatusCode.Created, repo.saveMcpServer(server))
            }
            put("/{id}") {
                val id = call.parameters["id"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                val server = call.receive<McpServerConfig>().copy(id = id)
                call.respond(repo.saveMcpServer(server))
            }
            delete("/{id}") {
                val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                if (repo.deleteMcpServer(id)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.NotFound)
                }
            }
        }

        route("/workspaces") {
            get { call.respond(repo.listWorkspaces()) }
            post {
                val ws = call.receive<WorkspaceConfig>()
                call.respond(HttpStatusCode.Created, repo.saveWorkspace(ws))
            }
            put("/{id}") {
                val id = call.parameters["id"] ?: return@put call.respond(HttpStatusCode.BadRequest)
                val ws = call.receive<WorkspaceConfig>().copy(id = id)
                call.respond(repo.saveWorkspace(ws))
            }
            delete("/{id}") {
                val id = call.parameters["id"] ?: return@delete call.respond(HttpStatusCode.BadRequest)
                if (repo.deleteWorkspace(id)) {
                    call.respond(HttpStatusCode.NoContent)
                } else {
                    call.respond(HttpStatusCode.NotFound)
                }
            }
        }
    }
}
