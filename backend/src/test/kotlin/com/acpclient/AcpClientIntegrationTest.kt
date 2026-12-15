package com.acpclient

import com.acpclient.acp.ConnectionManager
import com.acpclient.acp.ConnectionStatus
import com.acpclient.acp.ContentBlockDto
import com.acpclient.acp.ElicitationAnswer
import com.acpclient.acp.PermissionAnswer
import com.acpclient.acp.createInMemoryTransportPair
import com.acpclient.acp.startDemoV1Agent
import com.acpclient.acp.startDemoV2Agent
import com.acpclient.config.AgentConfig
import com.acpclient.config.AgentTransportType
import com.acpclient.config.ConfigRepository
import com.acpclient.config.ProtocolPreference
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AcpClientIntegrationTest {

    @Test
    fun `test ACP v2 full lifecycle including permissions, elicitations, plans, tools, terminals, and auth`(@TempDir tmpDir: Path) = runBlocking {
        val repo = ConfigRepository(tmpDir.resolve("config.json"))
        repo.saveAgent(
            AgentConfig(
                id = "test-v2",
                name = "Test v2 Agent",
                transport = AgentTransportType.STDIO,
                protocolPreference = ProtocolPreference.V2,
            ),
        )
        val manager = ConnectionManager(repo) { _, scope ->
            val pair = scope.createInMemoryTransportPair()
            pair.client to startDemoV2Agent(scope, pair.agent)
        }
        try {
            val snap = manager.connect("test-v2")
            assertEquals(ConnectionStatus.CONNECTED, snap.status)
            assertEquals(2, snap.protocolVersion)
            assertTrue(snap.capabilities?.supportsAuthStatus == true)

            val conn = manager.requireConnection("test-v2")

            // Auth status, logout, login
            val authStatus = conn.queryAuthStatus()
            assertEquals(true, authStatus.authenticated)
            conn.logout()
            val loggedOut = conn.queryAuthStatus()
            assertEquals(false, loggedOut.authenticated)
            conn.login("demo-token")
            val loggedIn = conn.queryAuthStatus()
            assertEquals(true, loggedIn.authenticated)

            // Create session, set title, set config option
            val session = conn.createSession(tmpDir.toString(), emptyList())
            assertEquals(2, session.protocolVersion)
            assertTrue(session.configOptions.isNotEmpty())

            val renamed = conn.setSessionTitle(session.sessionId, "Integration Test v2")
            assertEquals("Integration Test v2", renamed?.title)

            val updatedCfg = conn.setConfigOption(session.sessionId, "mode", value = "code", boolValue = null)
            assertEquals("code", updatedCfg.configOptions.first { it.id == "mode" }.currentValue)

            // Prompt showcase: plans, tool calls, diffs, agent-owned terminals, notices, usage
            conn.sendPrompt(session.sessionId, listOf(ContentBlockDto(type = "text", text = "/demo-showcase")))
            var state = conn.getSessionState(session.sessionId)
            repeat(50) {
                state = conn.getSessionState(session.sessionId)
                if (state?.state == "idle" && (state?.messages?.any { it.role == "agent" } == true)) return@repeat
                delay(50)
            }
            assertNotNull(state)
            assertEquals("idle", state!!.state)
            assertTrue(state!!.plans.isNotEmpty(), "Expected plan updates")
            assertTrue(state!!.toolCalls.isNotEmpty(), "Expected tool call updates")
            assertTrue(state!!.terminals.isNotEmpty(), "Expected agent-owned terminal updates")
            assertTrue(state!!.terminals.first().output.contains("All checks passed"), "Expected decoded terminal output")
            assertTrue(state!!.notices.isNotEmpty(), "Expected notice update")

            // Test v2 session/request_permission client method
            val permJob = launch {
                conn.sendPrompt(session.sessionId, listOf(ContentBlockDto(type = "text", text = "/demo-permission")))
            }
            var pendingPerm = manager.listAllPendingPermissions().firstOrNull()
            repeat(40) {
                pendingPerm = manager.listAllPendingPermissions().firstOrNull()
                if (pendingPerm != null) return@repeat
                delay(50)
            }
            assertNotNull(pendingPerm, "Expected pending permission request")
            assertEquals("command", pendingPerm!!.subjectType)
            assertTrue(manager.resolvePermission(pendingPerm!!.requestId, PermissionAnswer("selected", "allow-once")))
            permJob.join()
            repeat(40) {
                if (conn.getSessionState(session.sessionId)?.state == "idle") return@repeat
                delay(50)
            }

            // Test v2 elicitation/create (form) client method
            val elicJob = launch {
                conn.sendPrompt(session.sessionId, listOf(ContentBlockDto(type = "text", text = "/demo-elicitation")))
            }
            var pendingElic = manager.listAllPendingElicitations().firstOrNull()
            repeat(40) {
                pendingElic = manager.listAllPendingElicitations().firstOrNull()
                if (pendingElic != null) return@repeat
                delay(50)
            }
            assertNotNull(pendingElic, "Expected pending elicitation request")
            assertEquals("form", pendingElic!!.mode)
            assertTrue(
                manager.resolveElicitation(
                    pendingElic!!.requestId,
                    ElicitationAnswer("accept", mapOf("environment" to JsonPrimitive("staging"), "replicas" to JsonPrimitive(3))),
                ),
            )
            elicJob.join()

            // List, fork, close, delete
            val listed = conn.listRemoteSessions()
            assertTrue(listed.any { it.sessionId == session.sessionId })
            val forked = conn.forkSession(session.sessionId, tmpDir.toString(), emptyList())
            assertTrue(forked.sessionId != session.sessionId)
            conn.closeSession(forked.sessionId)
            conn.deleteSession(session.sessionId)
        } finally {
            manager.shutdown()
        }
    }

    @Test
    fun `test ACP v1 negotiation and session lifecycle without fs or terminal`(@TempDir tmpDir: Path) = runBlocking {
        val repo = ConfigRepository(tmpDir.resolve("config.json"))
        repo.saveAgent(
            AgentConfig(
                id = "test-v1",
                name = "Test v1 Agent",
                transport = AgentTransportType.STDIO,
                protocolPreference = ProtocolPreference.V1,
            ),
        )
        val manager = ConnectionManager(repo) { _, scope ->
            val pair = scope.createInMemoryTransportPair()
            pair.client to startDemoV1Agent(scope, pair.agent)
        }
        try {
            val snap = manager.connect("test-v1")
            assertEquals(ConnectionStatus.CONNECTED, snap.status)
            assertEquals(1, snap.protocolVersion)

            val conn = manager.requireConnection("test-v1")
            val session = conn.createSession(tmpDir.toString(), emptyList())
            assertEquals(1, session.protocolVersion)
            assertTrue(session.modes.isNotEmpty())

            val modeUpdated = conn.setV1Mode(session.sessionId, "plan")
            assertEquals("plan", modeUpdated.currentModeId)

            conn.sendPrompt(session.sessionId, listOf(ContentBlockDto(type = "text", text = "Hello ACP v1")))
            var state = conn.getSessionState(session.sessionId)
            repeat(50) {
                state = conn.getSessionState(session.sessionId)
                if (state?.state == "idle" && (state?.messages?.any { it.role == "agent" } == true)) return@repeat
                delay(50)
            }
            assertNotNull(state)
            assertEquals("idle", state!!.state)
            assertTrue(state!!.messages.any { it.role == "agent" && it.blocks.any { b -> b.text?.contains("ACP v1") == true } })
        } finally {
            manager.shutdown()
        }
    }

    @Test
    fun `test Ktor HTTP health and config endpoints`(@TempDir tmpDir: Path) = testApplication {
        val repo = ConfigRepository(tmpDir.resolve("config.json"))
        val manager = ConnectionManager(repo)
        application {
            acpWebClientModule(repo, manager)
        }
        val healthResp = client.get("/api/health")
        assertEquals(HttpStatusCode.OK, healthResp.status)
        assertTrue(healthResp.bodyAsText().contains("\"status\":\"ok\""))

        val configResp = client.get("/api/config")
        assertEquals(HttpStatusCode.OK, configResp.status)
        assertTrue(configResp.bodyAsText().contains("Default Workspace"))
    }
}
