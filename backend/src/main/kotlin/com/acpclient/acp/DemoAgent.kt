@file:OptIn(UnstableApi::class)

package com.acpclient.acp

import com.agentclientprotocol.agent.Agent as V1Agent
import com.agentclientprotocol.agent.AgentInfo as V1AgentInfo
import com.agentclientprotocol.agent.AgentSession as V1AgentSession
import com.agentclientprotocol.agent.AgentSupport as V1AgentSupport
import com.agentclientprotocol.agent.v2.Agent as V2Agent
import com.agentclientprotocol.agent.v2.AgentInfo as V2AgentInfo
import com.agentclientprotocol.agent.v2.AgentSession as V2AgentSession
import com.agentclientprotocol.agent.v2.AgentSupport as V2AgentSupport
import com.agentclientprotocol.agent.v2.ClientOperations as V2ClientOperations
import com.agentclientprotocol.agent.v2.SessionCreationParameters as V2SessionCreationParameters
import com.agentclientprotocol.model.v2.CloseSessionResponse as V2CloseSessionResponse
import com.agentclientprotocol.model.v2.DeleteSessionResponse as V2DeleteSessionResponse
import com.agentclientprotocol.agent.v2.emit
import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.client.ClientInfo as V1ClientInfo
import com.agentclientprotocol.client.v2.ClientInfo as V2ClientInfo
import com.agentclientprotocol.common.Event
import com.agentclientprotocol.common.SessionCreationParameters
import com.agentclientprotocol.model.*
import com.agentclientprotocol.model.v2.AgentAuthCapabilities as V2AgentAuthCapabilities
import com.agentclientprotocol.model.v2.AgentCapabilities as V2AgentCapabilities
import com.agentclientprotocol.model.v2.AvailableCommand as V2AvailableCommand
import com.agentclientprotocol.model.v2.AvailableCommandInput as V2AvailableCommandInput
import com.agentclientprotocol.model.v2.AvailableCommandsUpdate as V2AvailableCommandsUpdate
import com.agentclientprotocol.model.v2.CompactionStatus
import com.agentclientprotocol.model.v2.CompactionUpdate
import com.agentclientprotocol.model.v2.ConfigOptionUpdate as V2ConfigOptionUpdate
import com.agentclientprotocol.model.v2.ContentBlock as V2ContentBlock
import com.agentclientprotocol.model.v2.ContentChunk as V2ContentChunk
import com.agentclientprotocol.model.v2.CreateElicitationRequest as V2CreateElicitationRequest
import com.agentclientprotocol.model.v2.DiffChange
import com.agentclientprotocol.model.v2.DiffChangeOperation
import com.agentclientprotocol.model.v2.DiffPatch
import com.agentclientprotocol.model.v2.ElicitationAction as V2ElicitationAction
import com.agentclientprotocol.model.v2.ElicitationMode as V2ElicitationMode
import com.agentclientprotocol.model.v2.ElicitationPropertySchema as V2ElicitationPropertySchema
import com.agentclientprotocol.model.v2.ElicitationSchema as V2ElicitationSchema
import com.agentclientprotocol.model.v2.ListSessionsResponse as V2ListSessionsResponse
import com.agentclientprotocol.model.v2.LoginAuthResponse
import com.agentclientprotocol.model.v2.LogoutAuthResponse
import com.agentclientprotocol.model.v2.McpCapabilities as V2McpCapabilities
import com.agentclientprotocol.model.v2.McpHttpCapabilities
import com.agentclientprotocol.model.v2.McpStdioCapabilities
import com.agentclientprotocol.model.v2.Notice
import com.agentclientprotocol.model.v2.NoticeSeverity
import com.agentclientprotocol.model.v2.PermissionOption as V2PermissionOption
import com.agentclientprotocol.model.v2.PermissionOptionKind as V2PermissionOptionKind
import com.agentclientprotocol.model.v2.PlanEntry as V2PlanEntry
import com.agentclientprotocol.model.v2.PlanEntryPriority as V2PlanEntryPriority
import com.agentclientprotocol.model.v2.PlanEntryStatus as V2PlanEntryStatus
import com.agentclientprotocol.model.v2.PlanId
import com.agentclientprotocol.model.v2.PlanUpdate
import com.agentclientprotocol.model.v2.PlanUpdateContent
import com.agentclientprotocol.model.v2.PromptCapabilities as V2PromptCapabilities
import com.agentclientprotocol.model.v2.PromptEmbeddedContextCapabilities
import com.agentclientprotocol.model.v2.PromptImageCapabilities
import com.agentclientprotocol.model.v2.RequestPermissionOutcome as V2RequestPermissionOutcome
import com.agentclientprotocol.model.v2.RequestPermissionRequest as V2RequestPermissionRequest
import com.agentclientprotocol.model.v2.RequestPermissionSubject
import com.agentclientprotocol.model.v2.SessionCapabilities as V2SessionCapabilities
import com.agentclientprotocol.model.v2.SessionConfigKind
import com.agentclientprotocol.model.v2.SessionConfigOption as V2SessionConfigOption
import com.agentclientprotocol.model.v2.SessionConfigOptionCategory as V2SessionConfigOptionCategory
import com.agentclientprotocol.model.v2.SessionConfigOptionValue as V2SessionConfigOptionValue
import com.agentclientprotocol.model.v2.SessionConfigSelectOptions as V2SessionConfigSelectOptions
import com.agentclientprotocol.model.v2.SessionDeleteCapabilities
import com.agentclientprotocol.model.v2.SessionInfo as V2SessionInfo
import com.agentclientprotocol.model.v2.SessionInfoUpdate as V2SessionInfoUpdate
import com.agentclientprotocol.model.v2.SessionUpdate as V2SessionUpdate
import com.agentclientprotocol.model.v2.StateUpdate
import com.agentclientprotocol.model.v2.StatusAuthResponse
import com.agentclientprotocol.model.v2.StopReason as V2StopReason
import com.agentclientprotocol.model.v2.TerminalExitStatus
import com.agentclientprotocol.model.v2.TerminalId
import com.agentclientprotocol.model.v2.TerminalOutput
import com.agentclientprotocol.model.v2.TerminalOutputChunk
import com.agentclientprotocol.model.v2.TerminalUpdate
import com.agentclientprotocol.model.v2.ToolCallContent as V2ToolCallContent
import com.agentclientprotocol.model.v2.ToolCallStatus as V2ToolCallStatus
import com.agentclientprotocol.model.v2.ToolCallUpdate as V2ToolCallUpdate
import com.agentclientprotocol.model.v2.ToolKind as V2ToolKind
import com.agentclientprotocol.model.v2.UsageUpdate as V2UsageUpdate
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.protocol.invoke
import com.agentclientprotocol.protocol.setRequestHandler
import com.agentclientprotocol.transport.StdioTransport
import com.agentclientprotocol.transport.Transport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Bidirectional in-memory transport pair for loopback demo agents and integration testing.
 */
data class InMemoryTransportPair(val client: Transport, val agent: Transport)

fun CoroutineScope.createInMemoryTransportPair(): InMemoryTransportPair {
    val clientToAgent = Channel<String>(Channel.UNLIMITED)
    val agentToClient = Channel<String>(Channel.UNLIMITED)
    return InMemoryTransportPair(
        client = StdioTransport(
            parentScope = this,
            ioDispatcher = Dispatchers.IO,
            input = agentToClient.receiveAsFlow(),
            output = clientToAgent::send,
            name = "demo-client",
        ),
        agent = StdioTransport(
            parentScope = this,
            ioDispatcher = Dispatchers.IO,
            input = clientToAgent.receiveAsFlow(),
            output = agentToClient::send,
            name = "demo-agent",
        ),
    )
}

/**
 * Starts an in-process ACP v2 demo agent speaking the full v2 protocol
 * (permissions, form/url elicitations, plans, tool calls, diffs, agent-owned terminals,
 * config options, notices, compaction, usage, auth status, session/set_title, tool_call/cancel, terminal/cancel).
 */
fun startDemoV2Agent(scope: CoroutineScope, transport: Transport): Protocol {
    val protocol = Protocol(scope, transport)
    val sessions = ConcurrentHashMap<String, DemoV2SessionState>()
    var authenticated = true

    val support = object : V2AgentSupport {
        override suspend fun initialize(clientInfo: V2ClientInfo): V2AgentInfo {
            return V2AgentInfo(
                implementation = Implementation("acp-demo-v2", "2.0.0", "ACP v2 Demo Agent"),
                capabilities = V2AgentCapabilities(
                    session = V2SessionCapabilities(
                        prompt = V2PromptCapabilities(
                            image = PromptImageCapabilities(),
                            embeddedContext = PromptEmbeddedContextCapabilities(),
                        ),
                        mcp = V2McpCapabilities(
                            stdio = McpStdioCapabilities(),
                            http = McpHttpCapabilities(),
                        ),
                        delete = SessionDeleteCapabilities(),
                        additionalDirectories = SessionAdditionalDirectoriesCapabilities(),
                        fork = SessionForkCapabilities(),
                    ),
                    auth = V2AgentAuthCapabilities(status = true),
                ),
                authMethods = listOf(
                    com.agentclientprotocol.model.v2.AuthMethod.Agent(
                        methodId = AuthMethodId("demo-token"),
                        name = "Demo Agent Login",
                        description = "Authenticate with the built-in v2 demo agent",
                    ),
                ),
            )
        }

        override suspend fun login(methodId: AuthMethodId, _meta: JsonElement?): LoginAuthResponse {
            authenticated = true
            ExtraAcpMethods.AuthStatusUpdate(
                protocol,
                AuthStatusUpdateNotification(
                    state = "authenticated",
                    accounts = listOf(AuthAccountInfo(id = "demo", label = "Demo User", active = true)),
                ),
            )
            return LoginAuthResponse()
        }

        override suspend fun logout(_meta: JsonElement?): LogoutAuthResponse {
            authenticated = false
            ExtraAcpMethods.AuthStatusUpdate(
                protocol,
                AuthStatusUpdateNotification(state = "unauthenticated"),
            )
            return LogoutAuthResponse()
        }

        override suspend fun authStatus(_meta: JsonElement?): StatusAuthResponse {
            return StatusAuthResponse(
                authenticated = authenticated,
                message = if (authenticated) "Authenticated as Demo User" else "Not signed in",
            )
        }

        override suspend fun listSessions(cwd: String?, cursor: String?, _meta: JsonElement?): V2ListSessionsResponse {
            val items = sessions.values
                .filter { cwd == null || it.cwd == cwd }
                .map { V2SessionInfo(SessionId(it.id), it.cwd, title = it.title) }
            return V2ListSessionsResponse(items)
        }

        override suspend fun deleteSession(sessionId: SessionId, _meta: JsonElement?): V2DeleteSessionResponse {
            sessions.remove(sessionId.value)
            return V2DeleteSessionResponse()
        }

        override suspend fun closeSession(sessionId: SessionId, _meta: JsonElement?): V2CloseSessionResponse {
            return V2CloseSessionResponse()
        }

        override suspend fun createSession(
            parameters: V2SessionCreationParameters,
            client: V2ClientOperations,
        ): V2AgentSession {
            val id = "v2-${UUID.randomUUID().toString().take(8)}"
            val state = DemoV2SessionState(id, parameters.cwd, "New v2 Session")
            sessions[id] = state
            return DemoV2Session(protocol, state)
        }

        override suspend fun resumeSession(
            sessionId: SessionId,
            parameters: V2SessionCreationParameters,
            replayFrom: com.agentclientprotocol.model.v2.ReplayFrom?,
            client: V2ClientOperations,
        ): V2AgentSession {
            val state = sessions.getOrPut(sessionId.value) { DemoV2SessionState(sessionId.value, parameters.cwd, "Resumed v2 Session") }
            return DemoV2Session(protocol, state)
        }

        override suspend fun forkSession(
            sessionId: SessionId,
            parameters: V2SessionCreationParameters,
            client: V2ClientOperations,
        ): V2AgentSession {
            val orig = sessions[sessionId.value]
            val id = "v2-fork-${UUID.randomUUID().toString().take(8)}"
            val state = DemoV2SessionState(id, parameters.cwd, "${orig?.title ?: "Session"} (Fork)")
            sessions[id] = state
            return DemoV2Session(protocol, state)
        }
    }

    V2Agent(protocol, support)

    // Register extra v2 agent methods: session/set_title, tool_call/cancel, terminal/cancel
    protocol.setRequestHandler(ExtraAcpMethods.SessionSetTitle) { req ->
        val st = sessions[req.sessionId.value]
        val normalized = req.title.trim()
        if (st != null) st.title = normalized
        SetSessionTitleResponse(title = normalized)
    }
    protocol.setRequestHandler(ExtraAcpMethods.ToolCallCancel) { _ ->
        CancelToolCallResponse()
    }
    protocol.setRequestHandler(ExtraAcpMethods.TerminalCancel) { _ ->
        CancelTerminalResponse()
    }

    protocol.start()
    return protocol
}

private class DemoV2SessionState(
    val id: String,
    val cwd: String,
    var title: String,
    var mode: String = "architect",
    var verbose: Boolean = true,
) {
    fun buildConfigOptions(): List<V2SessionConfigOption> = listOf(
        V2SessionConfigOption(
            configId = SessionConfigId("mode"),
            name = "Mode",
            description = "Agent operating mode",
            category = V2SessionConfigOptionCategory.Mode,
            kind = SessionConfigKind.Select(
                currentValue = SessionConfigValueId(mode),
                options = V2SessionConfigSelectOptions.Ungrouped(
                    listOf(
                        SessionConfigSelectOption(SessionConfigValueId("architect"), "Architect", "Plan and design"),
                        SessionConfigSelectOption(SessionConfigValueId("code"), "Code", "Implement changes"),
                        SessionConfigSelectOption(SessionConfigValueId("ask"), "Ask", "Read-only Q&A"),
                    ),
                ),
            ),
        ),
        V2SessionConfigOption(
            configId = SessionConfigId("verbose"),
            name = "Verbose Reasoning",
            description = "Stream internal thought chunks",
            category = V2SessionConfigOptionCategory.ThoughtLevel,
            kind = SessionConfigKind.Boolean(verbose),
        ),
    )
}

private class DemoV2Session(
    private val protocol: Protocol,
    private val state: DemoV2SessionState,
) : V2AgentSession {
    override val sessionId: SessionId = SessionId(state.id)
    override val configOptions: List<V2SessionConfigOption>
        get() = state.buildConfigOptions()

    override suspend fun setConfigOption(
        configId: SessionConfigId,
        value: V2SessionConfigOptionValue,
        _meta: JsonElement?,
    ): List<V2SessionConfigOption> {
        when (configId.value) {
            "mode" -> if (value is V2SessionConfigOptionValue.Id) state.mode = value.value.value
            "verbose" -> if (value is V2SessionConfigOptionValue.Boolean) state.verbose = value.value
        }
        return state.buildConfigOptions()
    }

    override fun prompt(
        content: List<V2ContentBlock>,
        _meta: JsonElement?,
    ): Flow<V2AgentSession.UpdateWithMeta> = flow {
        val messageId = MessageId("user-${UUID.randomUUID().toString().take(8)}")
        val text = content.filterIsInstance<V2ContentBlock.Text>().joinToString("\n") { it.text }.trim()

        // Acknowledge user message & transition to running
        emit(V2SessionUpdate.UserMessage(com.agentclientprotocol.model.v2.UserMessage(messageId, MaybeUndefined.Value(content))))
        emit(V2SessionUpdate.StateUpdate(StateUpdate.Running()))
        emit(
            V2SessionUpdate.AvailableCommandsUpdate(
                V2AvailableCommandsUpdate(
                    listOf(
                        V2AvailableCommand("demo-permission", "Trigger a v2 permission request (command subject)"),
                        V2AvailableCommand("demo-elicitation", "Trigger a v2 form elicitation"),
                        V2AvailableCommand("demo-url-elicitation", "Trigger a v2 URL elicitation"),
                        V2AvailableCommand("demo-showcase", "Run a full v2 showcase (plan, tool call, diff, terminal, notice)"),
                    ),
                ),
            ),
        )

        if (state.verbose) {
            val thoughtId = MessageId("thought-${UUID.randomUUID()}")
            emit(
                V2SessionUpdate.AgentThoughtChunk(
                    V2ContentChunk(thoughtId, V2ContentBlock.Text("Analyzing prompt in `${state.mode}` mode (ACP v2)..."))
                ),
            )
        }

        val replyId = MessageId("agent-${UUID.randomUUID()}")
        when {
            text.startsWith("/demo-permission") -> {
                emit(V2SessionUpdate.StateUpdate(StateUpdate.RequiresAction()))
                val permResp = AcpMethod.ClientMethods.V2.SessionRequestPermission(
                    protocol,
                    V2RequestPermissionRequest(
                        sessionId = sessionId,
                        title = "Run build verification command",
                        description = "The agent wants to run a shell command in ${state.cwd}.",
                        subject = RequestPermissionSubject.Command(
                            command = "./gradlew test",
                            cwd = state.cwd,
                        ),
                        options = listOf(
                            V2PermissionOption(PermissionOptionId("allow-once"), "Allow once", V2PermissionOptionKind.AllowOnce),
                            V2PermissionOption(PermissionOptionId("allow-always"), "Always allow", V2PermissionOptionKind.AllowAlways),
                            V2PermissionOption(PermissionOptionId("reject-once"), "Reject", V2PermissionOptionKind.RejectOnce),
                        ),
                    ),
                )
                emit(V2SessionUpdate.StateUpdate(StateUpdate.Running()))
                val outcomeText = when (val o = permResp.outcome) {
                    is V2RequestPermissionOutcome.Selected -> "Selected option `${o.optionId.value}`"
                    is V2RequestPermissionOutcome.Cancelled -> "Cancelled"
                    is V2RequestPermissionOutcome.Unknown -> o.outcome
                }
                emit(V2SessionUpdate.AgentMessageChunk(V2ContentChunk(replyId, V2ContentBlock.Text("Permission result: **$outcomeText**."))))
            }
            text.startsWith("/demo-elicitation") -> {
                emit(V2SessionUpdate.StateUpdate(StateUpdate.RequiresAction()))
                val resp = AcpMethod.ClientMethods.V2.ElicitationCreate(
                    protocol,
                    V2CreateElicitationRequest(
                        message = "Configure deployment target for this session",
                        mode = V2ElicitationMode.Form(
                            scope = ElicitationScope.Session(sessionId),
                            requestedSchema = V2ElicitationSchema(
                                title = "Deployment Settings",
                                description = "Provide target environment details",
                                required = listOf("environment"),
                                properties = mapOf(
                                    "environment" to V2ElicitationPropertySchema.StringProperty(
                                        title = "Environment",
                                        enumValues = listOf("development", "staging", "production"),
                                        default = "staging",
                                    ),
                                    "replicas" to V2ElicitationPropertySchema.IntegerProperty(
                                        title = "Replicas",
                                        minimum = 1,
                                        maximum = 10,
                                        default = 2,
                                    ),
                                    "dryRun" to V2ElicitationPropertySchema.BooleanProperty(
                                        title = "Dry Run",
                                        default = true,
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                emit(V2SessionUpdate.StateUpdate(StateUpdate.Running()))
                val summary = when (val a = resp.action) {
                    is V2ElicitationAction.Accept -> "Accepted with payload: `${a.content}`"
                    is V2ElicitationAction.Decline -> "Declined by user"
                    is V2ElicitationAction.Cancel -> "Cancelled"
                    is V2ElicitationAction.Unknown -> a.action
                }
                emit(V2SessionUpdate.AgentMessageChunk(V2ContentChunk(replyId, V2ContentBlock.Text("Form elicitation result: $summary"))))
            }
            text.startsWith("/demo-url-elicitation") -> {
                val elicId = ElicitationId("url-${UUID.randomUUID().toString().take(8)}")
                emit(V2SessionUpdate.StateUpdate(StateUpdate.RequiresAction()))
                val resp = AcpMethod.ClientMethods.V2.ElicitationCreate(
                    protocol,
                    V2CreateElicitationRequest(
                        message = "Open the authorization page to link your external account.",
                        mode = V2ElicitationMode.Url(
                            scope = ElicitationScope.Session(sessionId),
                            elicitationId = elicId,
                            url = "https://agentclientprotocol.com/protocol/v2/elicitation",
                        ),
                    ),
                )
                emit(V2SessionUpdate.StateUpdate(StateUpdate.Running()))
                if (resp.action is V2ElicitationAction.Accept) {
                    delay(400)
                    AcpMethod.ClientMethods.V2.ElicitationComplete(
                        protocol,
                        com.agentclientprotocol.model.v2.CompleteElicitationNotification(elicId),
                    )
                }
                emit(V2SessionUpdate.AgentMessageChunk(V2ContentChunk(replyId, V2ContentBlock.Text("URL elicitation completed (`${resp.action}`)."))))
            }
            else -> {
                // Full v2 showcase on /demo-showcase or helpful interactive reply
                val planId = PlanId("plan-1")
                emit(
                    V2SessionUpdate.PlanUpdate(
                        PlanUpdate(
                            PlanUpdateContent.Items(
                                planId,
                                listOf(
                                    V2PlanEntry("Inspect workspace context", V2PlanEntryPriority.High, V2PlanEntryStatus.Completed),
                                    V2PlanEntry("Execute tool & stream terminal output", V2PlanEntryPriority.Medium, V2PlanEntryStatus.InProgress),
                                    V2PlanEntry("Summarize result", V2PlanEntryPriority.Low, V2PlanEntryStatus.Pending),
                                ),
                            ),
                        ),
                    ),
                )
                val tcId = ToolCallId("tc-${UUID.randomUUID().toString().take(6)}")
                val termId = TerminalId("term-${UUID.randomUUID().toString().take(6)}")
                emit(
                    V2SessionUpdate.ToolCallUpdate(
                        V2ToolCallUpdate(
                            toolCallId = tcId,
                            title = MaybeUndefined.Value("Apply sample patch & run check"),
                            name = MaybeUndefined.Value("edit_and_verify"),
                            kind = MaybeUndefined.Value(V2ToolKind.Edit),
                            status = MaybeUndefined.Value(V2ToolCallStatus.InProgress),
                            content = MaybeUndefined.Value(
                                listOf(
                                    V2ToolCallContent.Diff(
                                        changes = listOf(DiffChange(DiffChangeOperation.Modify("README.md"))),
                                        patch = DiffPatch(diff = "--- a/README.md\n+++ b/README.md\n@@ -1 +1,2 @@\n # ACP Web Client\n+Verified ACP v2 diff rendering!"),
                                    ),
                                    V2ToolCallContent.Terminal(termId),
                                ),
                            ),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.TerminalUpdate(
                        TerminalUpdate(
                            terminalId = termId,
                            command = MaybeUndefined.Value("echo 'Hello from ACP v2 agent-owned terminal'"),
                            cwd = MaybeUndefined.Value(state.cwd),
                            output = MaybeUndefined.Value(
                                TerminalOutput(Base64.getEncoder().encodeToString("Running checks...\n".toByteArray(StandardCharsets.UTF_8)))
                            ),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.TerminalOutputChunk(
                        TerminalOutputChunk(
                            terminalId = termId,
                            data = Base64.getEncoder().encodeToString("All checks passed.\n".toByteArray(StandardCharsets.UTF_8)),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.TerminalUpdate(
                        TerminalUpdate(
                            terminalId = termId,
                            exitStatus = MaybeUndefined.Value(TerminalExitStatus(exitCode = 0u)),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.ToolCallUpdate(
                        V2ToolCallUpdate(
                            toolCallId = tcId,
                            status = MaybeUndefined.Value(V2ToolCallStatus.Completed),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.PlanUpdate(
                        PlanUpdate(
                            PlanUpdateContent.Items(
                                planId,
                                listOf(
                                    V2PlanEntry("Inspect workspace context", V2PlanEntryPriority.High, V2PlanEntryStatus.Completed),
                                    V2PlanEntry("Execute tool & stream terminal output", V2PlanEntryPriority.Medium, V2PlanEntryStatus.Completed),
                                    V2PlanEntry("Summarize result", V2PlanEntryPriority.Low, V2PlanEntryStatus.Completed),
                                ),
                            ),
                        ),
                    ),
                )
                emit(
                    V2SessionUpdate.Notice(
                        Notice(NoticeSeverity.Info, "ACP v2 Demo Active", "Try /demo-permission, /demo-elicitation, or /demo-url-elicitation."),
                    ),
                )
                emit(
                    V2SessionUpdate.AgentMessageChunk(
                        V2ContentChunk(
                            replyId,
                            V2ContentBlock.Text(
                                "Received your message in **ACP v2** (`mode=${state.mode}`):\n\n> $text\n\n" +
                                    "Try slash commands `/demo-permission`, `/demo-elicitation`, `/demo-url-elicitation`, or `/demo-showcase` to test interactive v2 client handlers."
                            ),
                        ),
                    ),
                )
            }
        }

        emit(V2SessionUpdate.UsageUpdate(V2UsageUpdate(used = 1280, size = 128000, cost = Cost(0.0024, "USD"))))
        emit(V2SessionUpdate.StateUpdate(StateUpdate.Idle(stopReason = V2StopReason.EndTurn)))
    }

    override suspend fun cancel() = Unit
}

/**
 * Starts an in-process ACP v1 demo agent (does NOT require v1 fs/terminal capabilities).
 */
fun startDemoV1Agent(scope: CoroutineScope, transport: Transport): Protocol {
    val protocol = Protocol(scope, transport)
    val sessions = ConcurrentHashMap<String, String>()

    val support = object : V1AgentSupport {
        override suspend fun initialize(clientInfo: V1ClientInfo): V1AgentInfo {
            return V1AgentInfo(
                protocolVersion = LATEST_PROTOCOL_VERSION,
                capabilities = AgentCapabilities(
                    loadSession = true,
                    promptCapabilities = PromptCapabilities(image = true, embeddedContext = true),
                    mcpCapabilities = McpCapabilities(http = true, sse = true),
                    sessionCapabilities = SessionCapabilities(
                        fork = SessionForkCapabilities(),
                        list = SessionListCapabilities(),
                        resume = SessionResumeCapabilities(),
                        close = SessionCloseCapabilities(),
                    ),
                    auth = AgentAuthCapabilities(status = true),
                ),
                authMethods = listOf(
                    AuthMethod.AgentAuth(
                        id = AuthMethodId("v1-demo-auth"),
                        name = "Demo v1 Auth",
                        description = "Built-in v1 authentication",
                    ),
                ),
                implementation = Implementation("acp-demo-v1", "1.0.0", "ACP v1 Demo Agent"),
            )
        }

        override suspend fun authStatus(_meta: JsonElement?): AuthStatusResponse =
            AuthStatusResponse(authenticated = true, message = "Demo v1 authenticated")

        override suspend fun listSessions(
            cwd: String?,
            additionalDirectories: List<String>?,
            cursor: String?,
            _meta: JsonElement?,
        ): ListSessionsResponse {
            val items = sessions.entries.map { (id, dir) -> SessionInfo(SessionId(id), dir, "v1 Session $id") }
            return ListSessionsResponse(items)
        }

        override suspend fun createSession(sessionParameters: SessionCreationParameters): V1AgentSession {
            val id = "v1-${UUID.randomUUID().toString().take(8)}"
            sessions[id] = sessionParameters.cwd
            return DemoV1Session(SessionId(id))
        }

        override suspend fun loadSession(sessionId: SessionId, sessionParameters: SessionCreationParameters): V1AgentSession {
            sessions[sessionId.value] = sessionParameters.cwd
            return DemoV1Session(sessionId)
        }
    }

    V1Agent(protocol, support)
    protocol.start()
    return protocol
}

private class DemoV1Session(
    override val sessionId: SessionId,
) : V1AgentSession {
    private val _mode = MutableStateFlow(SessionModeId("code"))
    override val defaultMode: SessionModeId = SessionModeId("code")
    val currentMode: StateFlow<SessionModeId> = _mode.asStateFlow()
    override val availableModes: List<SessionMode> = listOf(
        SessionMode(SessionModeId("code"), "Code", "Default coding mode"),
        SessionMode(SessionModeId("plan"), "Plan", "Planning mode"),
    )

    override suspend fun setMode(modeId: SessionModeId, _meta: JsonElement?): SetSessionModeResponse {
        _mode.value = modeId
        return SetSessionModeResponse()
    }

    override suspend fun prompt(content: List<ContentBlock>, _meta: JsonElement?): Flow<Event> = flow {
        val text = content.filterIsInstance<ContentBlock.Text>().joinToString("\n") { it.text }
        emit(
            Event.SessionUpdateEvent(
                SessionUpdate.AgentThoughtChunk(ContentBlock.Text("Processing in ACP v1 mode=${_mode.value.value}..."))
            ),
        )
        emit(
            Event.SessionUpdateEvent(
                SessionUpdate.AgentMessageChunk(
                    ContentBlock.Text("ACP v1 Demo Agent received (mode `${_mode.value.value}`, without v1 fs/terminal):\n\n> $text")
                ),
            ),
        )
        emit(Event.PromptResponseEvent(PromptResponse(StopReason.END_TURN)))
    }

    override suspend fun cancel() = Unit
}
