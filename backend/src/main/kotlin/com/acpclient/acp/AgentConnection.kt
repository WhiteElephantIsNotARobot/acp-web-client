@file:OptIn(UnstableApi::class)

package com.acpclient.acp

import com.acpclient.config.AgentConfig
import com.acpclient.config.AgentTransportType
import com.acpclient.config.AppSettings
import com.acpclient.config.McpServerConfig
import com.acpclient.config.McpTransportType
import com.acpclient.config.ProtocolPreference
import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.client.Client as V1Client
import com.agentclientprotocol.client.ClientInfo as V1ClientInfo
import com.agentclientprotocol.client.ClientNegotiator
import com.agentclientprotocol.client.ClientOperationsFactory
import com.agentclientprotocol.client.ClientSession as V1ClientSession
import com.agentclientprotocol.client.GlobalElicitationHandler
import com.agentclientprotocol.client.NegotiatedClient
import com.agentclientprotocol.client.V1ClientConfig
import com.agentclientprotocol.client.V2ClientConfig
import com.agentclientprotocol.client.v2.Client as V2Client
import com.agentclientprotocol.client.v2.ClientInfo as V2ClientInfo
import com.agentclientprotocol.client.v2.ClientSession as V2ClientSession
import com.agentclientprotocol.client.v2.ClientSessionOperations as V2ClientSessionOperations
import com.agentclientprotocol.client.v2.ElicitationHandler as V2ElicitationHandler
import com.agentclientprotocol.common.ClientSessionOperations as V1ClientSessionOperations
import com.agentclientprotocol.common.Event
import com.agentclientprotocol.common.SessionCreationParameters
import com.agentclientprotocol.common.SessionEvent
import com.agentclientprotocol.model.*
import com.agentclientprotocol.model.v2.ClientCapabilities as V2ClientCapabilities
import com.agentclientprotocol.model.v2.ContentBlock as V2ContentBlock
import com.agentclientprotocol.model.v2.CreateElicitationRequest as V2CreateElicitationRequest
import com.agentclientprotocol.model.v2.CreateElicitationResponse as V2CreateElicitationResponse
import com.agentclientprotocol.model.v2.ElicitationAction as V2ElicitationAction
import com.agentclientprotocol.model.v2.ElicitationMode as V2ElicitationMode
import com.agentclientprotocol.model.v2.ElicitationPropertySchema as V2ElicitationPropertySchema
import com.agentclientprotocol.model.v2.ElicitationSchema as V2ElicitationSchema
import com.agentclientprotocol.model.v2.LlmProtocol as V2LlmProtocol
import com.agentclientprotocol.model.v2.McpServer as V2McpServer
import com.agentclientprotocol.model.v2.MultiSelectItems as V2MultiSelectItems
import com.agentclientprotocol.model.v2.ProviderId
import com.agentclientprotocol.model.v2.ReplayFrom
import com.agentclientprotocol.model.v2.RequestPermissionOutcome as V2RequestPermissionOutcome
import com.agentclientprotocol.model.v2.RequestPermissionRequest as V2RequestPermissionRequest
import com.agentclientprotocol.model.v2.RequestPermissionResponse as V2RequestPermissionResponse
import com.agentclientprotocol.model.v2.RequestPermissionSubject
import com.agentclientprotocol.model.v2.SessionConfigOptionValue as V2SessionConfigOptionValue
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.protocol.ProtocolOptions
import com.agentclientprotocol.protocol.invoke
import com.agentclientprotocol.protocol.setNotificationHandler
import com.agentclientprotocol.rpc.ACPJson
import com.agentclientprotocol.transport.StdioTransport
import com.agentclientprotocol.transport.acpProtocolOnClientWebSocket
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.header
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger {}

data class PermissionAnswer(
    val outcome: String, // selected | cancelled
    val optionId: String? = null,
)

data class ElicitationAnswer(
    val action: String, // accept | decline | cancel
    val content: Map<String, JsonElement>? = null,
)

/**
 * Manages a live ACP client connection (either v2 or v1) to a single configured agent.
 *
 * Implements all ACP v2 client methods (`session/update`, `session/request_permission`,
 * `elicitation/create`, `elicitation/complete`, `auth/status_update`) and intentionally
 * omits v1 `fs` and `terminal` client methods.
 */
class AgentConnection(
    val config: AgentConfig,
    private val settings: AppSettings,
    private val onEvent: (WsEnvelope) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var status: ConnectionStatus = ConnectionStatus.DISCONNECTED

    @Volatile
    private var lastError: String? = null

    @Volatile
    private var negotiatedVersion: Int? = null

    @Volatile
    private var implementation: ImplementationDto? = null

    @Volatile
    private var capabilities: CapabilitiesDto? = null

    @Volatile
    private var authMethods: List<AuthMethodDto> = emptyList()

    @Volatile
    private var authStatus: AuthStatusDto? = null

    private var protocol: Protocol? = null
    private var demoAgentProtocol: Protocol? = null
    private var process: Process? = null
    private var httpClient: HttpClient? = null
    private var v1Client: V1Client? = null
    private var v2Client: V2Client? = null

    private val v1Sessions = ConcurrentHashMap<String, V1ClientSession>()
    private val v2Sessions = ConcurrentHashMap<String, V2ClientSession>()
    private val sessionTrackers = ConcurrentHashMap<String, SessionStateTracker>()
    private val sessionJobs = ConcurrentHashMap<String, Job>()

    private val pendingPermissions = ConcurrentHashMap<String, Pair<PendingPermissionDto, CompletableDeferred<PermissionAnswer>>>()
    private val pendingElicitations = ConcurrentHashMap<String, Pair<PendingElicitationDto, CompletableDeferred<ElicitationAnswer>>>()
    private val urlElicitationIdToRequestId = ConcurrentHashMap<String, String>()

    fun snapshot(): ConnectionSnapshotDto = ConnectionSnapshotDto(
        agentId = config.id,
        status = status,
        protocolVersion = negotiatedVersion,
        implementation = implementation,
        capabilities = capabilities,
        authMethods = authMethods,
        authStatus = authStatus,
        lastError = lastError,
        activeSessionIds = sessionTrackers.keys.toList(),
    )

    fun listActiveSessions(): List<SessionStateDto> = sessionTrackers.values.map { it.snapshot() }

    fun getSessionState(sessionId: String): SessionStateDto? = sessionTrackers[sessionId]?.snapshot()

    fun listPendingPermissions(): List<PendingPermissionDto> = pendingPermissions.values.map { it.first }

    fun listPendingElicitations(): List<PendingElicitationDto> = pendingElicitations.values.map { it.first }

    suspend fun connect(): ConnectionSnapshotDto {
        if (status == ConnectionStatus.CONNECTED) return snapshot()
        status = ConnectionStatus.CONNECTING
        lastError = null
        emitConnectionUpdate()

        try {
            val protoOptions = ProtocolOptions(requestTimeout = settings.requestTimeoutSeconds.seconds)
            val proto = when (config.transport) {
                AgentTransportType.STDIO -> {
                    require(config.command.isNotBlank()) { "Agent command must not be blank for STDIO transport" }
                    val pb = ProcessBuilder(listOf(config.command) + config.args)
                    if (!config.cwd.isNullOrBlank()) pb.directory(File(config.cwd))
                    val envMap = pb.environment()
                    config.env.forEach { envMap[it.name] = it.value }
                    val proc = pb.start()
                    process = proc
                    // Drain stderr asynchronously to prevent blocking
                    scope.launch {
                        proc.errorStream.bufferedReader().useLines { lines ->
                            lines.forEach { line -> logger.debug { "[agent:${config.name}:stderr] $line" } }
                        }
                    }
                    val transport = StdioTransport(
                        parentScope = scope,
                        ioDispatcher = Dispatchers.IO,
                        input = proc.inputStream.asSource().buffered(),
                        output = proc.outputStream.asSink().buffered(),
                    )
                    Protocol(scope, transport, protoOptions)
                }
                AgentTransportType.WEBSOCKET -> {
                    require(config.url.isNotBlank()) { "Agent URL must not be blank for WebSocket transport" }
                    val client = HttpClient(CIO) {
                        install(WebSockets)
                    }
                    httpClient = client
                    client.acpProtocolOnClientWebSocket(config.url, protoOptions) {
                        config.headers.forEach { header(it.name, it.value) }
                    }
                }
                AgentTransportType.DEMO_V2 -> {
                    val pair = scope.createInMemoryTransportPair()
                    demoAgentProtocol = startDemoV2Agent(scope, pair.agent)
                    Protocol(scope, pair.client, protoOptions)
                }
                AgentTransportType.DEMO_V1 -> {
                    val pair = scope.createInMemoryTransportPair()
                    demoAgentProtocol = startDemoV1Agent(scope, pair.agent)
                    Protocol(scope, pair.client, protoOptions)
                }
            }
            protocol = proto

            // Register auth/status_update notification handler (supported in both v1 and v2)
            proto.setNotificationHandler(ExtraAcpMethods.AuthStatusUpdate) { notif ->
                val updated = AuthStatusDto(
                    state = notif.state,
                    authenticated = when (notif.state) {
                        "authenticated" -> true
                        "unauthenticated" -> false
                        else -> null
                    },
                    accounts = notif.accounts,
                )
                authStatus = updated
                onEvent(WsEnvelope(type = "auth_status_updated", agentId = config.id, authStatus = updated))
                emitConnectionUpdate()
            }

            proto.start()

            val elicitationCaps = buildElicitationCapabilities()
            val v1ClientInfo = V1ClientInfo(
                protocolVersion = LATEST_PROTOCOL_VERSION,
                capabilities = ClientCapabilities(
                    // Explicitly DO NOT advertise v1 fs or terminal capabilities
                    fs = FileSystemCapability(readTextFile = false, writeTextFile = false),
                    terminal = false,
                    elicitation = elicitationCaps,
                ),
                implementation = Implementation("acp-web-client", "1.0.0", "ACP Web Client"),
            )
            val v2ClientInfo = V2ClientInfo(
                protocolVersion = PROTOCOL_VERSION_V2,
                implementation = Implementation("acp-web-client", "1.0.0", "ACP Web Client"),
                capabilities = V2ClientCapabilities(
                    elicitation = elicitationCaps,
                ),
            )

            val v2ElicitationHandler = object : V2ElicitationHandler {
                override suspend fun createElicitation(request: V2CreateElicitationRequest): V2CreateElicitationResponse {
                    return handleV2Elicitation(request)
                }

                override fun elicitationCompleted(elicitationId: ElicitationId, _meta: JsonElement?) {
                    handleElicitationComplete(elicitationId.value)
                }
            }

            val v1GlobalElicitation = GlobalElicitationHandler { request ->
                handleV1Elicitation(request)
            }

            when (config.protocolPreference) {
                ProtocolPreference.V2 -> {
                    val client = V2Client(proto, elicitation = v2ElicitationHandler)
                    val info = client.initialize(v2ClientInfo)
                    v2Client = client
                    applyV2AgentInfo(info)
                }
                ProtocolPreference.V1 -> {
                    val negotiated = ClientNegotiator(
                        protocol = proto,
                        v1 = V1ClientConfig(v1ClientInfo, v1GlobalElicitation),
                        v2 = null,
                    ).negotiate()
                    val v1 = negotiated as NegotiatedClient.V1
                    v1Client = v1.client
                    applyV1AgentInfo(v1.agentInfo)
                }
                ProtocolPreference.AUTO -> {
                    val negotiated = ClientNegotiator(
                        protocol = proto,
                        v1 = V1ClientConfig(v1ClientInfo, v1GlobalElicitation),
                        v2 = V2ClientConfig(v2ClientInfo, v2ElicitationHandler),
                    ).negotiate()
                    when (negotiated) {
                        is NegotiatedClient.V2 -> {
                            v2Client = negotiated.client
                            applyV2AgentInfo(negotiated.agentInfo)
                        }
                        is NegotiatedClient.V1 -> {
                            v1Client = negotiated.client
                            applyV1AgentInfo(negotiated.agentInfo)
                        }
                    }
                }
            }

            status = ConnectionStatus.CONNECTED
            emitConnectionUpdate()

            // Query initial auth status if advertised
            if (capabilities?.supportsAuthStatus == true) {
                runCatching { queryAuthStatus() }.onFailure {
                    logger.debug(it) { "Initial auth/status query failed" }
                }
            }

            return snapshot()
        } catch (t: Throwable) {
            logger.error(t) { "Failed to connect to agent ${config.name}" }
            status = ConnectionStatus.ERROR
            lastError = t.message ?: t::class.simpleName
            cleanupResources()
            emitConnectionUpdate()
            throw t
        }
    }

    fun disconnect() {
        status = ConnectionStatus.DISCONNECTED
        cleanupResources()
        emitConnectionUpdate()
    }

    private fun cleanupResources() {
        pendingPermissions.values.forEach { (_, d) -> d.complete(PermissionAnswer("cancelled")) }
        pendingPermissions.clear()
        pendingElicitations.values.forEach { (_, d) -> d.complete(ElicitationAnswer("cancel")) }
        pendingElicitations.clear()
        urlElicitationIdToRequestId.clear()

        sessionJobs.values.forEach { it.cancel() }
        sessionJobs.clear()
        v1Sessions.clear()
        v2Sessions.clear()
        sessionTrackers.clear()

        runCatching { protocol?.close() }
        runCatching { demoAgentProtocol?.close() }
        runCatching { process?.destroy() }
        runCatching { httpClient?.close() }
        protocol = null
        demoAgentProtocol = null
        process = null
        httpClient = null
        v1Client = null
        v2Client = null
    }

    fun dispose() {
        cleanupResources()
        scope.cancel()
    }

    // === Auth methods ===

    suspend fun login(methodId: String): AuthStatusDto? {
        val v2 = v2Client
        val v1 = v1Client
        when {
            v2 != null -> v2.login(AuthMethodId(methodId))
            v1 != null -> v1.authenticate(AuthMethodId(methodId))
            else -> error("Agent is not connected")
        }
        return if (capabilities?.supportsAuthStatus == true) queryAuthStatus() else authStatus
    }

    suspend fun logout(): AuthStatusDto? {
        val v2 = v2Client
        val v1 = v1Client
        when {
            v2 != null -> v2.logout()
            v1 != null -> v1.logout()
            else -> error("Agent is not connected")
        }
        return if (capabilities?.supportsAuthStatus == true) queryAuthStatus() else authStatus
    }

    suspend fun queryAuthStatus(): AuthStatusDto {
        val v2 = v2Client
        val v1 = v1Client
        val dto = when {
            v2 != null -> {
                val res = v2.authStatus()
                AuthStatusDto(
                    state = if (res.authenticated) "authenticated" else "unauthenticated",
                    authenticated = res.authenticated,
                    message = res.message,
                )
            }
            v1 != null -> {
                val res = v1.authStatus()
                AuthStatusDto(
                    state = if (res.authenticated) "authenticated" else "unauthenticated",
                    authenticated = res.authenticated,
                    message = res.message,
                )
            }
            else -> error("Agent is not connected")
        }
        authStatus = dto
        onEvent(WsEnvelope(type = "auth_status_updated", agentId = config.id, authStatus = dto))
        emitConnectionUpdate()
        return dto
    }

    // === Providers methods ===

    suspend fun listProviders(): List<ProviderDto> {
        val v2 = v2Client
        val v1 = v1Client
        return when {
            v2 != null -> {
                val res = v2.listProviders()
                res.providers.map { p ->
                    val raw = ACPJson.encodeToJsonElement(com.agentclientprotocol.model.v2.ProviderInfo.serializer(), p)
                    ProviderDto(
                        id = p.providerId.value,
                        name = p.providerId.value,
                        apiType = p.current?.apiType?.value ?: p.supported.firstOrNull()?.value,
                        baseUrl = p.current?.baseUrl,
                        enabled = p.current != null,
                        required = p.required,
                        raw = raw,
                    )
                }
            }
            v1 != null -> {
                val res = v1.listProviders()
                res.providers.map { p ->
                    val raw = ACPJson.encodeToJsonElement(ProviderInfo.serializer(), p)
                    ProviderDto(
                        id = p.id,
                        name = p.id,
                        apiType = p.current?.apiType?.value ?: p.supported.firstOrNull()?.value,
                        baseUrl = p.current?.baseUrl,
                        enabled = p.current != null,
                        required = p.required,
                        raw = raw,
                    )
                }
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun setProvider(id: String, apiType: String, baseUrl: String, headers: Map<String, String>) {
        val v2 = v2Client
        val v1 = v1Client
        when {
            v2 != null -> {
                val protoType = when (apiType.lowercase()) {
                    "anthropic" -> V2LlmProtocol.Anthropic
                    else -> V2LlmProtocol.Unknown(apiType.lowercase())
                }
                v2.setProvider(ProviderId(id), protoType, baseUrl, headers)
            }
            v1 != null -> {
                val protoType = LlmProtocol(apiType.lowercase())
                v1.setProvider(id, protoType, baseUrl, headers.ifEmpty { null })
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun disableProvider(id: String) {
        val v2 = v2Client
        val v1 = v1Client
        when {
            v2 != null -> v2.disableProvider(ProviderId(id))
            v1 != null -> v1.disableProvider(id)
            else -> error("Agent is not connected")
        }
    }

    // === Session lifecycle methods ===

    suspend fun listRemoteSessions(cwd: String? = null): List<RemoteSessionInfoDto> {
        val v2 = v2Client
        val v1 = v1Client
        return when {
            v2 != null -> {
                val all = mutableListOf<RemoteSessionInfoDto>()
                var cursor: String? = null
                do {
                    val page = v2.listSessions(cwd = cwd, cursor = cursor)
                    all += page.sessions.map {
                        RemoteSessionInfoDto(it.sessionId.value, it.cwd, it.title, it.updatedAt)
                    }
                    cursor = page.nextCursor
                } while (cursor != null)
                all
            }
            v1 != null -> {
                v1.listSessions(cwd = cwd).toList().map {
                    RemoteSessionInfoDto(it.sessionId.value, it.cwd, it.title, it.updatedAt)
                }
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun createSession(
        cwd: String,
        mcpServers: List<McpServerConfig>,
        additionalDirectories: List<String> = emptyList(),
    ): SessionStateDto {
        val v2 = v2Client
        val v1 = v1Client
        val allowedDirs = if (capabilities?.supportsAdditionalDirectories == true) additionalDirectories else emptyList()
        return when {
            v2 != null -> {
                val ops = createV2SessionOps()
                val session = v2.newSession(
                    cwd = cwd,
                    mcpServers = convertMcpForV2(mcpServers),
                    additionalDirectories = allowedDirs,
                    operations = ops,
                )
                registerV2Session(session, cwd)
            }
            v1 != null -> {
                val params = SessionCreationParameters(
                    cwd = cwd,
                    mcpServers = convertMcpForV1(mcpServers),
                    additionalDirectories = allowedDirs,
                )
                var trackerRef: SessionStateTracker? = null
                val factory = ClientOperationsFactory { sid, _ ->
                    val tracker = SessionStateTracker(sid.value, config.id, 1, cwd)
                    trackerRef = tracker
                    sessionTrackers[sid.value] = tracker
                    createV1SessionOps(sid.value, tracker)
                }
                val session = v1.newSession(params, factory)
                registerV1Session(session, trackerRef ?: SessionStateTracker(session.sessionId.value, config.id, 1, cwd))
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun loadV1Session(
        sessionId: String,
        cwd: String,
        mcpServers: List<McpServerConfig>,
        additionalDirectories: List<String> = emptyList(),
    ): SessionStateDto {
        val v1 = v1Client ?: error("session/load is only available on ACP v1 connections (use session/resume for v2)")
        val allowedDirs = if (capabilities?.supportsAdditionalDirectories == true) additionalDirectories else emptyList()
        val tracker = SessionStateTracker(sessionId, config.id, 1, cwd)
        sessionTrackers[sessionId] = tracker
        val ops = createV1SessionOps(sessionId, tracker)
        val params = SessionCreationParameters(
            cwd = cwd,
            mcpServers = convertMcpForV1(mcpServers),
            additionalDirectories = allowedDirs,
        )
        val session = v1.loadSession(SessionId(sessionId), params, ops)
        return registerV1Session(session, tracker)
    }

    suspend fun resumeSession(
        sessionId: String,
        cwd: String,
        mcpServers: List<McpServerConfig>,
        additionalDirectories: List<String> = emptyList(),
        replayFrom: String? = null,
    ): SessionStateDto {
        val v2 = v2Client
        val v1 = v1Client
        val allowedDirs = if (capabilities?.supportsAdditionalDirectories == true) additionalDirectories else emptyList()
        return when {
            v2 != null -> {
                val ops = createV2SessionOps()
                val replay = when (replayFrom?.lowercase()) {
                    "start" -> ReplayFrom.Start()
                    else -> null
                }
                val session = v2.resumeSession(
                    sessionId = SessionId(sessionId),
                    cwd = cwd,
                    mcpServers = convertMcpForV2(mcpServers),
                    additionalDirectories = allowedDirs,
                    replayFrom = replay,
                    operations = ops,
                )
                registerV2Session(session, cwd)
            }
            v1 != null -> {
                val tracker = SessionStateTracker(sessionId, config.id, 1, cwd)
                sessionTrackers[sessionId] = tracker
                val ops = createV1SessionOps(sessionId, tracker)
                val params = SessionCreationParameters(
                    cwd = cwd,
                    mcpServers = convertMcpForV1(mcpServers),
                    additionalDirectories = allowedDirs,
                )
                val session = v1.resumeSession(SessionId(sessionId), params, ops)
                registerV1Session(session, tracker)
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun forkSession(
        sessionId: String,
        cwd: String,
        mcpServers: List<McpServerConfig>,
        additionalDirectories: List<String> = emptyList(),
    ): SessionStateDto {
        val v2 = v2Client
        val v1 = v1Client
        val allowedDirs = if (capabilities?.supportsAdditionalDirectories == true) additionalDirectories else emptyList()
        return when {
            v2 != null -> {
                val ops = createV2SessionOps()
                val session = v2.forkSession(
                    sessionId = SessionId(sessionId),
                    cwd = cwd,
                    mcpServers = convertMcpForV2(mcpServers),
                    additionalDirectories = allowedDirs,
                    operations = ops,
                )
                registerV2Session(session, cwd)
            }
            v1 != null -> {
                val params = SessionCreationParameters(
                    cwd = cwd,
                    mcpServers = convertMcpForV1(mcpServers),
                    additionalDirectories = allowedDirs,
                )
                var trackerRef: SessionStateTracker? = null
                val factory = ClientOperationsFactory { sid, _ ->
                    val tracker = SessionStateTracker(sid.value, config.id, 1, cwd)
                    trackerRef = tracker
                    sessionTrackers[sid.value] = tracker
                    createV1SessionOps(sid.value, tracker)
                }
                val session = v1.forkSession(SessionId(sessionId), params, factory)
                registerV1Session(session, trackerRef ?: SessionStateTracker(session.sessionId.value, config.id, 1, cwd))
            }
            else -> error("Agent is not connected")
        }
    }

    suspend fun closeSession(sessionId: String) {
        val v2 = v2Sessions.remove(sessionId)
        val v1 = v1Sessions.remove(sessionId)
        sessionJobs.remove(sessionId)?.cancel()
        sessionTrackers.remove(sessionId)
        when {
            v2 != null -> v2.close()
            v1 != null -> {
                if (capabilities?.supportsSessionClose == true) v1.close() else v1.forget()
            }
        }
        emitConnectionUpdate()
    }

    suspend fun deleteSession(sessionId: String) {
        sessionJobs.remove(sessionId)?.cancel()
        v2Sessions.remove(sessionId)
        v1Sessions.remove(sessionId)
        sessionTrackers.remove(sessionId)
        val v2 = v2Client
        val v1 = v1Client
        when {
            v2 != null -> v2.deleteSession(SessionId(sessionId))
            v1 != null -> v1.deleteSession(SessionId(sessionId))
            else -> error("Agent is not connected")
        }
        emitConnectionUpdate()
    }

    suspend fun setSessionTitle(sessionId: String, title: String): SessionStateDto? {
        val proto = protocol ?: error("Agent is not connected")
        val res = ExtraAcpMethods.SessionSetTitle(proto, SetSessionTitleRequest(SessionId(sessionId), title))
        val updated = sessionTrackers[sessionId]?.setTitle(res.title)
        if (updated != null) emitSessionUpdate(updated)
        return updated
    }

    suspend fun setConfigOption(sessionId: String, configId: String, value: String?, boolValue: Boolean?): SessionStateDto {
        val tracker = sessionTrackers[sessionId] ?: error("Session $sessionId not found")
        val v2 = v2Sessions[sessionId]
        val v1 = v1Sessions[sessionId]
        val updated = when {
            v2 != null -> {
                val optVal = if (boolValue != null) {
                    V2SessionConfigOptionValue.Boolean(boolValue)
                } else {
                    V2SessionConfigOptionValue.Id(SessionConfigValueId(value ?: ""))
                }
                val options = v2.setConfigOption(SessionConfigId(configId), optVal)
                tracker.setV2ConfigOptions(options)
            }
            v1 != null -> {
                val optVal = if (boolValue != null) {
                    SessionConfigOptionValue.BoolValue(boolValue)
                } else {
                    SessionConfigOptionValue.StringValue(value ?: "")
                }
                val res = v1.setConfigOption(SessionConfigId(configId), optVal)
                tracker.setV1ConfigOptions(res.configOptions)
            }
            else -> error("Session $sessionId is not open")
        }
        emitSessionUpdate(updated)
        return updated
    }

    suspend fun setV1Mode(sessionId: String, modeId: String): SessionStateDto {
        val v1 = v1Sessions[sessionId] ?: error("V1 session $sessionId not found")
        val tracker = sessionTrackers[sessionId] ?: error("Session $sessionId not found")
        v1.setMode(SessionModeId(modeId))
        val updated = tracker.setCurrentMode(modeId)
        emitSessionUpdate(updated)
        return updated
    }

    suspend fun setV1Model(sessionId: String, modelId: String): SessionStateDto {
        val v1 = v1Sessions[sessionId] ?: error("V1 session $sessionId not found")
        val tracker = sessionTrackers[sessionId] ?: error("Session $sessionId not found")
        v1.setModel(ModelId(modelId))
        val updated = tracker.setCurrentModel(modelId)
        emitSessionUpdate(updated)
        return updated
    }

    suspend fun sendPrompt(sessionId: String, blocks: List<ContentBlockDto>): SessionStateDto {
        val tracker = sessionTrackers[sessionId] ?: error("Session $sessionId not found")
        val v2 = v2Sessions[sessionId]
        val v1 = v1Sessions[sessionId]
        return when {
            v2 != null -> {
                val v2Blocks = blocks.map { it.toV2Block() }
                val running = tracker.setRunning()
                emitSessionUpdate(running)
                val messageId = v2.prompt(v2Blocks)
                val withUser = tracker.appendLocalUserMessage(blocks, messageId.value)
                emitSessionUpdate(withUser)
                withUser
            }
            v1 != null -> {
                val v1Blocks = blocks.map { it.toV1Block() }
                val withUser = tracker.appendLocalUserMessage(blocks)
                emitSessionUpdate(withUser)
                val running = tracker.setRunning()
                emitSessionUpdate(running)
                // Launch prompt collection asynchronously so HTTP request returns immediately while streaming over WebSocket
                scope.launch {
                    try {
                        v1.prompt(v1Blocks).collect { event ->
                            when (event) {
                                is Event.SessionUpdateEvent -> {
                                    emitSessionUpdate(tracker.applyV1Update(event.update))
                                }
                                is Event.PromptResponseEvent -> {
                                    val usageDto = event.response.usage?.let { u ->
                                        UsageDto(
                                            inputTokens = u.inputTokens,
                                            outputTokens = u.outputTokens,
                                            totalTokens = u.totalTokens,
                                        )
                                    }
                                    emitSessionUpdate(tracker.setIdle(event.response.stopReason.name.lowercase(), usageDto))
                                }
                            }
                        }
                    } catch (t: Throwable) {
                        logger.error(t) { "V1 prompt failed for session $sessionId" }
                        emitSessionUpdate(tracker.setIdle("error"))
                        onEvent(WsEnvelope(type = "error", agentId = config.id, sessionId = sessionId, error = t.message))
                    }
                }
                running
            }
            else -> error("Session $sessionId is not open")
        }
    }

    suspend fun cancelSession(sessionId: String) {
        val v2 = v2Sessions[sessionId]
        val v1 = v1Sessions[sessionId]
        when {
            v2 != null -> v2.cancel()
            v1 != null -> v1.cancel()
            else -> error("Session $sessionId is not open")
        }
    }

    suspend fun cancelToolCall(sessionId: String, toolCallId: String) {
        val proto = protocol ?: error("Agent is not connected")
        ExtraAcpMethods.ToolCallCancel(proto, CancelToolCallRequest(SessionId(sessionId), ToolCallId(toolCallId)))
    }

    suspend fun cancelTerminal(sessionId: String, terminalId: String) {
        val proto = protocol ?: error("Agent is not connected")
        ExtraAcpMethods.TerminalCancel(proto, CancelTerminalRequest(SessionId(sessionId), terminalId))
    }

    // === Permission & Elicitation resolution from WebUI ===

    fun resolvePermission(requestId: String, answer: PermissionAnswer): Boolean {
        val entry = pendingPermissions.remove(requestId) ?: return false
        entry.second.complete(answer)
        onEvent(WsEnvelope(type = "permission_resolved", agentId = config.id, sessionId = entry.first.sessionId, resolvedPermissionId = requestId))
        return true
    }

    fun resolveElicitation(requestId: String, answer: ElicitationAnswer): Boolean {
        val entry = pendingElicitations.remove(requestId) ?: return false
        entry.first.elicitationId?.let { urlElicitationIdToRequestId.remove(it) }
        entry.second.complete(answer)
        onEvent(WsEnvelope(type = "elicitation_resolved", agentId = config.id, sessionId = entry.first.sessionId, resolvedElicitationId = requestId))
        return true
    }

    // === Internal registration & callbacks ===

    private fun registerV2Session(session: V2ClientSession, cwd: String): SessionStateDto {
        val sid = session.sessionId.value
        val tracker = SessionStateTracker(sid, config.id, 2, cwd)
        tracker.setV2ConfigOptions(session.configOptions)
        v2Sessions[sid] = session
        sessionTrackers[sid] = tracker
        sessionJobs.remove(sid)?.cancel()
        sessionJobs[sid] = scope.launch {
            try {
                session.updates.collect { received ->
                    val snap = tracker.applyV2Update(received.update)
                    emitSessionUpdate(snap)
                }
            } catch (t: Throwable) {
                logger.debug(t) { "V2 session $sid updates flow ended" }
            }
        }
        val snap = tracker.snapshot()
        emitConnectionUpdate()
        emitSessionUpdate(snap)
        return snap
    }

    @Suppress("DEPRECATION")
    private fun registerV1Session(session: V1ClientSession, tracker: SessionStateTracker): SessionStateDto {
        val sid = session.sessionId.value
        v1Sessions[sid] = session
        sessionTrackers[sid] = tracker
        val modes = if (session.modesSupported) {
            session.availableModes.map { SessionModeDto(it.id.value, it.name, it.description) }
        } else emptyList()
        val currentMode = if (session.modesSupported) runCatching { session.currentMode.value.value }.getOrNull() else null
        val models = if (session.modelsSupported) {
            session.availableModels.map { ModelInfoDto(it.modelId.value, it.name, it.description) }
        } else emptyList()
        val currentModel = if (session.modelsSupported) runCatching { session.currentModel.value.value }.getOrNull() else null
        val options = if (session.configOptionsSupported) runCatching { session.configOptions.value }.getOrElse { emptyList() } else emptyList()
        val snap = tracker.setV1InitialState(modes, currentMode, models, currentModel, options)
        emitConnectionUpdate()
        emitSessionUpdate(snap)
        return snap
    }

    private fun createV2SessionOps(): V2ClientSessionOperations = object : V2ClientSessionOperations {
        override suspend fun requestPermission(request: V2RequestPermissionRequest): V2RequestPermissionResponse {
            val reqId = UUID.randomUUID().toString()
            val (subjectType, tcDto, cmd, cmdCwd) = when (val subj = request.subject) {
                is RequestPermissionSubject.ToolCall -> {
                    val tc = subj.toolCall
                    Quadruple(
                        "tool_call",
                        ToolCallDto(
                            toolCallId = tc.toolCallId.value,
                            title = (tc.title as? MaybeUndefined.Value)?.value,
                            name = (tc.name as? MaybeUndefined.Value)?.value,
                            kind = (tc.kind as? MaybeUndefined.Value)?.value?.value,
                            status = (tc.status as? MaybeUndefined.Value)?.value?.value ?: "pending",
                            rawInput = (tc.rawInput as? MaybeUndefined.Value)?.value,
                        ),
                        null,
                        null,
                    )
                }
                is RequestPermissionSubject.Command -> Quadruple("command", null, subj.command, subj.cwd)
                is RequestPermissionSubject.Unknown -> Quadruple(subj.type, null, null, null)
                null -> Quadruple("unknown", null, null, null)
            }
            val dto = PendingPermissionDto(
                requestId = reqId,
                agentId = config.id,
                sessionId = request.sessionId.value,
                protocolVersion = 2,
                title = request.title,
                description = request.description,
                subjectType = subjectType,
                toolCall = tcDto,
                command = cmd,
                cwd = cmdCwd,
                options = request.options.map { PermissionOptionDto(it.optionId.value, it.name, it.kind.value) },
            )
            val deferred = CompletableDeferred<PermissionAnswer>()
            pendingPermissions[reqId] = dto to deferred
            onEvent(WsEnvelope(type = "permission_requested", agentId = config.id, sessionId = dto.sessionId, permission = dto))
            return try {
                val answer = deferred.await()
                if (answer.outcome == "selected" && !answer.optionId.isNullOrBlank()) {
                    V2RequestPermissionResponse(V2RequestPermissionOutcome.Selected(PermissionOptionId(answer.optionId)))
                } else {
                    V2RequestPermissionResponse(V2RequestPermissionOutcome.Cancelled)
                }
            } finally {
                if (pendingPermissions.remove(reqId) != null) {
                    onEvent(WsEnvelope(type = "permission_resolved", agentId = config.id, sessionId = dto.sessionId, resolvedPermissionId = reqId))
                }
            }
        }
    }

    /**
     * V1 session operations: intentionally does NOT implement FileSystemOperations or TerminalOperations.
     */
    private fun createV1SessionOps(sessionId: String, tracker: SessionStateTracker): V1ClientSessionOperations =
        object : V1ClientSessionOperations {
            override suspend fun requestPermissions(
                toolCall: SessionUpdate.ToolCallUpdate,
                permissions: List<PermissionOption>,
                _meta: JsonElement?,
            ): RequestPermissionResponse {
                val reqId = UUID.randomUUID().toString()
                val dto = PendingPermissionDto(
                    requestId = reqId,
                    agentId = config.id,
                    sessionId = sessionId,
                    protocolVersion = 1,
                    title = toolCall.title ?: "Tool Call Permission",
                    subjectType = "tool_call",
                    toolCall = ToolCallDto(
                        toolCallId = toolCall.toolCallId.value,
                        title = toolCall.title,
                        kind = toolCall.kind?.name?.lowercase(),
                        status = toolCall.status?.name?.lowercase() ?: "pending",
                        rawInput = toolCall.rawInput,
                    ),
                    options = permissions.map {
                        PermissionOptionDto(it.optionId.value, it.name, it.kind.name.lowercase())
                    },
                )
                val deferred = CompletableDeferred<PermissionAnswer>()
                pendingPermissions[reqId] = dto to deferred
                onEvent(WsEnvelope(type = "permission_requested", agentId = config.id, sessionId = sessionId, permission = dto))
                return try {
                    val answer = deferred.await()
                    if (answer.outcome == "selected" && !answer.optionId.isNullOrBlank()) {
                        RequestPermissionResponse(RequestPermissionOutcome.Selected(PermissionOptionId(answer.optionId)))
                    } else {
                        RequestPermissionResponse(RequestPermissionOutcome.Cancelled)
                    }
                } finally {
                    if (pendingPermissions.remove(reqId) != null) {
                        onEvent(WsEnvelope(type = "permission_resolved", agentId = config.id, sessionId = sessionId, resolvedPermissionId = reqId))
                    }
                }
            }

            override suspend fun notify(notification: SessionEvent) {
                if (notification is SessionEvent.Update) {
                    emitSessionUpdate(tracker.applyV1Update(notification.update))
                }
            }

            override suspend fun createElicitation(request: CreateElicitationRequest): CreateElicitationResponse {
                return handleV1Elicitation(request)
            }

            override suspend fun completeElicitation(notification: CompleteElicitationNotification) {
                handleElicitationComplete(notification.elicitationId.value)
            }
        }

    private suspend fun handleV2Elicitation(request: V2CreateElicitationRequest): V2CreateElicitationResponse {
        val reqId = UUID.randomUUID().toString()
        val scopeInfo = request.mode.scope
        val sessionId = (scopeInfo as? ElicitationScope.Session)?.sessionId?.value
        val toolCallId = (scopeInfo as? ElicitationScope.Session)?.toolCallId?.value

        val dto = when (val mode = request.mode) {
            is V2ElicitationMode.Form -> PendingElicitationDto(
                requestId = reqId,
                agentId = config.id,
                sessionId = sessionId,
                toolCallId = toolCallId,
                mode = "form",
                message = request.message,
                schemaTitle = mode.requestedSchema.title,
                schemaDescription = mode.requestedSchema.description,
                fields = convertV2SchemaFields(mode.requestedSchema),
            )
            is V2ElicitationMode.Url -> {
                urlElicitationIdToRequestId[mode.elicitationId.value] = reqId
                PendingElicitationDto(
                    requestId = reqId,
                    agentId = config.id,
                    sessionId = sessionId,
                    toolCallId = toolCallId,
                    mode = "url",
                    message = request.message,
                    elicitationId = mode.elicitationId.value,
                    url = mode.url,
                )
            }
            is V2ElicitationMode.Unknown -> PendingElicitationDto(
                requestId = reqId,
                agentId = config.id,
                sessionId = sessionId,
                toolCallId = toolCallId,
                mode = mode.mode,
                message = request.message,
            )
        }

        val deferred = CompletableDeferred<ElicitationAnswer>()
        pendingElicitations[reqId] = dto to deferred
        onEvent(WsEnvelope(type = "elicitation_requested", agentId = config.id, sessionId = sessionId, elicitation = dto))

        return try {
            val answer = deferred.await()
            val action = when (answer.action.lowercase()) {
                "accept" -> V2ElicitationAction.Accept(answer.content?.mapValues { (_, v) -> jsonToElicitationValue(v) })
                "decline" -> V2ElicitationAction.Decline
                else -> V2ElicitationAction.Cancel
            }
            V2CreateElicitationResponse(action)
        } finally {
            if (pendingElicitations.remove(reqId) != null) {
                dto.elicitationId?.let { urlElicitationIdToRequestId.remove(it) }
                onEvent(WsEnvelope(type = "elicitation_resolved", agentId = config.id, sessionId = sessionId, resolvedElicitationId = reqId))
            }
        }
    }

    private suspend fun handleV1Elicitation(request: CreateElicitationRequest): CreateElicitationResponse {
        val reqId = UUID.randomUUID().toString()
        val sessionId = (request.scope as? ElicitationScope.Session)?.sessionId?.value
        val toolCallId = (request.scope as? ElicitationScope.Session)?.toolCallId?.value

        val dto = when (val mode = request.mode) {
            is ElicitationMode.Form -> PendingElicitationDto(
                requestId = reqId,
                agentId = config.id,
                sessionId = sessionId,
                toolCallId = toolCallId,
                mode = "form",
                message = request.message,
                schemaTitle = mode.requestedSchema.title,
                schemaDescription = mode.requestedSchema.description,
                fields = convertV1SchemaFields(mode.requestedSchema),
            )
            is ElicitationMode.Url -> {
                urlElicitationIdToRequestId[mode.elicitationId.value] = reqId
                PendingElicitationDto(
                    requestId = reqId,
                    agentId = config.id,
                    sessionId = sessionId,
                    toolCallId = toolCallId,
                    mode = "url",
                    message = request.message,
                    elicitationId = mode.elicitationId.value,
                    url = mode.url,
                )
            }
        }

        val deferred = CompletableDeferred<ElicitationAnswer>()
        pendingElicitations[reqId] = dto to deferred
        onEvent(WsEnvelope(type = "elicitation_requested", agentId = config.id, sessionId = sessionId, elicitation = dto))

        return try {
            val answer = deferred.await()
            val action = when (answer.action.lowercase()) {
                "accept" -> ElicitationAction.Accept(answer.content?.mapValues { (_, v) -> jsonToElicitationValue(v) })
                "decline" -> ElicitationAction.Decline
                else -> ElicitationAction.Cancel
            }
            CreateElicitationResponse(action)
        } finally {
            if (pendingElicitations.remove(reqId) != null) {
                dto.elicitationId?.let { urlElicitationIdToRequestId.remove(it) }
                onEvent(WsEnvelope(type = "elicitation_resolved", agentId = config.id, sessionId = sessionId, resolvedElicitationId = reqId))
            }
        }
    }

    private fun handleElicitationComplete(elicitationId: String) {
        val reqId = urlElicitationIdToRequestId.remove(elicitationId)
        if (reqId != null) {
            resolveElicitation(reqId, ElicitationAnswer("accept"))
        } else {
            onEvent(WsEnvelope(type = "elicitation_resolved", agentId = config.id, resolvedElicitationId = elicitationId))
        }
    }

    private fun buildElicitationCapabilities(): ElicitationCapabilities? {
        if (!settings.enableElicitationForm && !settings.enableElicitationUrl) return null
        return ElicitationCapabilities(
            form = if (settings.enableElicitationForm) ElicitationFormCapabilities() else null,
            url = if (settings.enableElicitationUrl) ElicitationUrlCapabilities() else null,
        )
    }

    private fun applyV2AgentInfo(info: com.agentclientprotocol.agent.v2.AgentInfo) {
        negotiatedVersion = 2
        implementation = ImplementationDto(info.implementation.name, info.implementation.version, info.implementation.title)
        val sc = info.capabilities.session
        capabilities = CapabilitiesDto(
            protocolVersion = 2,
            supportsSessionList = sc != null,
            supportsSessionLoad = false,
            supportsSessionResume = sc != null,
            supportsSessionFork = sc?.fork != null,
            supportsSessionClose = sc != null,
            supportsSessionDelete = sc?.delete != null,
            supportsAdditionalDirectories = sc?.additionalDirectories != null,
            supportsPromptImage = sc?.prompt?.image != null,
            supportsPromptAudio = sc?.prompt?.audio != null,
            supportsPromptEmbeddedContext = sc?.prompt?.embeddedContext != null,
            supportsMcpStdio = sc?.mcp?.stdio != null,
            supportsMcpHttp = sc?.mcp?.http != null,
            supportsMcpSse = false,
            supportsAuthStatus = info.capabilities.auth?.status == true,
            supportsAuthLogout = info.authMethods.isNotEmpty(),
            supportsProviders = info.capabilities.providers != null,
            supportsSubagents = false,
            raw = ACPJson.encodeToJsonElement(com.agentclientprotocol.model.v2.AgentCapabilities.serializer(), info.capabilities),
        )
        authMethods = info.authMethods.map { m ->
            when (m) {
                is com.agentclientprotocol.model.v2.AuthMethod.Agent -> AuthMethodDto(m.methodId.value, m.name, m.description, "agent")
                is com.agentclientprotocol.model.v2.AuthMethod.EnvVar -> AuthMethodDto(
                    m.methodId.value, m.name, m.description, "env_var", m.vars.map { it.name }
                )
                is com.agentclientprotocol.model.v2.AuthMethod.Terminal -> AuthMethodDto(m.methodId.value, m.name, m.description, "terminal")
                is com.agentclientprotocol.model.v2.AuthMethod.Unknown -> AuthMethodDto(m.methodId.value, m.name, m.description, m.type)
            }
        }
    }

    private fun applyV1AgentInfo(info: com.agentclientprotocol.agent.AgentInfo) {
        negotiatedVersion = 1
        implementation = info.implementation?.let { ImplementationDto(it.name, it.version, it.title) }
        val caps = info.capabilities
        capabilities = CapabilitiesDto(
            protocolVersion = 1,
            supportsSessionList = caps.sessionCapabilities.list != null,
            supportsSessionLoad = caps.loadSession,
            supportsSessionResume = caps.sessionCapabilities.resume != null,
            supportsSessionFork = caps.sessionCapabilities.fork != null,
            supportsSessionClose = caps.sessionCapabilities.close != null,
            supportsSessionDelete = true,
            supportsAdditionalDirectories = caps.sessionCapabilities.additionalDirectories != null,
            supportsPromptImage = caps.promptCapabilities.image,
            supportsPromptAudio = caps.promptCapabilities.audio,
            supportsPromptEmbeddedContext = caps.promptCapabilities.embeddedContext,
            supportsMcpStdio = true,
            supportsMcpHttp = caps.mcpCapabilities.http,
            supportsMcpSse = caps.mcpCapabilities.sse,
            supportsAuthStatus = caps.auth.status == true,
            supportsAuthLogout = caps.auth.logout != null,
            supportsProviders = caps.providers != null,
            supportsSubagents = false,
            raw = ACPJson.encodeToJsonElement(AgentCapabilities.serializer(), caps),
        )
        authMethods = info.authMethods.map { m ->
            when (m) {
                is AuthMethod.AgentAuth -> AuthMethodDto(m.id.value, m.name, m.description, "agent")
                is AuthMethod.EnvVarAuth -> AuthMethodDto(m.id.value, m.name, m.description, "env_var", m.vars.map { it.name })
                is AuthMethod.TerminalAuth -> AuthMethodDto(m.id.value, m.name, m.description, "terminal")
                is AuthMethod.UnknownAuthMethod -> AuthMethodDto(m.id.value, m.name, m.description, m.type)
            }
        }
    }

    private fun convertMcpForV2(servers: List<McpServerConfig>): List<V2McpServer> {
        val caps = capabilities
        return servers.filter { it.enabled }.mapNotNull { s ->
            when (s.transport) {
                McpTransportType.STDIO -> if (caps?.supportsMcpStdio == true) {
                    V2McpServer.Stdio(
                        name = s.name,
                        command = s.command,
                        args = s.args,
                        env = s.env.map { EnvVariable(it.name, it.value) },
                    )
                } else null
                McpTransportType.HTTP -> if (caps?.supportsMcpHttp == true) {
                    V2McpServer.Http(
                        name = s.name,
                        url = s.url,
                        headers = s.headers.map { HttpHeader(it.name, it.value) },
                    )
                } else null
                McpTransportType.SSE -> null // SSE removed in ACP v2
            }
        }
    }

    private fun convertMcpForV1(servers: List<McpServerConfig>): List<McpServer> {
        val caps = capabilities
        return servers.filter { it.enabled }.mapNotNull { s ->
            when (s.transport) {
                McpTransportType.STDIO -> McpServer.Stdio(
                    name = s.name,
                    command = s.command,
                    args = s.args,
                    env = s.env.map { EnvVariable(it.name, it.value) },
                )
                McpTransportType.HTTP -> if (caps?.supportsMcpHttp == true) {
                    McpServer.Http(
                        name = s.name,
                        url = s.url,
                        headers = s.headers.map { HttpHeader(it.name, it.value) },
                    )
                } else null
                McpTransportType.SSE -> if (caps?.supportsMcpSse == true) {
                    McpServer.Sse(
                        name = s.name,
                        url = s.url,
                        headers = s.headers.map { HttpHeader(it.name, it.value) },
                    )
                } else null
            }
        }
    }

    private fun ContentBlockDto.toV2Block(): V2ContentBlock = when (type) {
        "image" -> V2ContentBlock.Image(data = data ?: "", mimeType = mimeType ?: "image/png", uri = uri)
        "audio" -> V2ContentBlock.Audio(data = data ?: "", mimeType = mimeType ?: "audio/wav")
        "resource_link" -> V2ContentBlock.ResourceLink(
            name = name ?: uri ?: "resource",
            uri = uri ?: "",
            title = title,
            description = description,
            mimeType = mimeType,
        )
        "resource" -> V2ContentBlock.Resource(
            resource = if (text != null) {
                com.agentclientprotocol.model.v2.EmbeddedResourceResource.TextResourceContents(text, uri ?: "file:///embedded", mimeType)
            } else {
                com.agentclientprotocol.model.v2.EmbeddedResourceResource.BlobResourceContents(data ?: "", uri ?: "file:///embedded", mimeType)
            },
        )
        else -> V2ContentBlock.Text(text ?: "")
    }

    private fun ContentBlockDto.toV1Block(): ContentBlock = when (type) {
        "image" -> ContentBlock.Image(data = data ?: "", mimeType = mimeType ?: "image/png", uri = uri)
        "audio" -> ContentBlock.Audio(data = data ?: "", mimeType = mimeType ?: "audio/wav")
        "resource_link" -> ContentBlock.ResourceLink(
            name = name ?: uri ?: "resource",
            uri = uri ?: "",
            title = title,
            description = description,
            mimeType = mimeType,
        )
        "resource" -> ContentBlock.Resource(
            resource = if (text != null) {
                EmbeddedResourceResource.TextResourceContents(text, uri ?: "file:///embedded", mimeType)
            } else {
                EmbeddedResourceResource.BlobResourceContents(data ?: "", uri ?: "file:///embedded", mimeType)
            },
        )
        else -> ContentBlock.Text(text ?: "")
    }

    private fun convertV2SchemaFields(schema: V2ElicitationSchema): List<ElicitationFieldDto> {
        val reqSet = schema.required.orEmpty().toSet()
        return schema.properties.map { (name, prop) ->
            when (prop) {
                is V2ElicitationPropertySchema.StringProperty -> ElicitationFieldDto(
                    name = name,
                    type = "string",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    format = prop.format?.value,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    enumOptions = prop.oneOf?.map { SelectOptionDto(it.value, it.title) }
                        ?: prop.enumValues?.map { SelectOptionDto(it, it) }
                        ?: emptyList(),
                    minLength = prop.minLength,
                    maxLength = prop.maxLength,
                    pattern = prop.pattern,
                )
                is V2ElicitationPropertySchema.NumberProperty -> ElicitationFieldDto(
                    name = name,
                    type = "number",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    minimum = prop.minimum,
                    maximum = prop.maximum,
                )
                is V2ElicitationPropertySchema.IntegerProperty -> ElicitationFieldDto(
                    name = name,
                    type = "integer",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    minimum = prop.minimum?.toDouble(),
                    maximum = prop.maximum?.toDouble(),
                )
                is V2ElicitationPropertySchema.BooleanProperty -> ElicitationFieldDto(
                    name = name,
                    type = "boolean",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                )
                is V2ElicitationPropertySchema.ArrayProperty -> ElicitationFieldDto(
                    name = name,
                    type = "array",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    minItems = prop.minItems,
                    maxItems = prop.maxItems,
                    enumOptions = when (val items = prop.items) {
                        is V2MultiSelectItems.StringItems -> items.values.map { SelectOptionDto(it, it) }
                        is V2MultiSelectItems.Titled -> items.options.map { SelectOptionDto(it.value, it.title) }
                        is V2MultiSelectItems.Unknown -> emptyList()
                    },
                )
                is V2ElicitationPropertySchema.Unknown -> ElicitationFieldDto(
                    name = name,
                    type = prop.type,
                    required = name in reqSet,
                )
            }
        }
    }

    private fun convertV1SchemaFields(schema: ElicitationSchema): List<ElicitationFieldDto> {
        val reqSet = schema.required.orEmpty().toSet()
        return schema.properties.map { (name, prop) ->
            when (prop) {
                is ElicitationPropertySchema.StringProperty -> ElicitationFieldDto(
                    name = name,
                    type = "string",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    format = prop.format?.name?.lowercase(),
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    enumOptions = prop.oneOf?.map { SelectOptionDto(it.value, it.title) }
                        ?: prop.enumValues?.map { SelectOptionDto(it, it) }
                        ?: emptyList(),
                    minLength = prop.minLength,
                    maxLength = prop.maxLength,
                    pattern = prop.pattern,
                )
                is ElicitationPropertySchema.NumberProperty -> ElicitationFieldDto(
                    name = name,
                    type = "number",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    minimum = prop.minimum,
                    maximum = prop.maximum,
                )
                is ElicitationPropertySchema.IntegerProperty -> ElicitationFieldDto(
                    name = name,
                    type = "integer",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                    minimum = prop.minimum?.toDouble(),
                    maximum = prop.maximum?.toDouble(),
                )
                is ElicitationPropertySchema.BooleanProperty -> ElicitationFieldDto(
                    name = name,
                    type = "boolean",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    defaultValue = prop.default?.let { JsonPrimitive(it) },
                )
                is ElicitationPropertySchema.ArrayProperty -> ElicitationFieldDto(
                    name = name,
                    type = "array",
                    title = prop.title,
                    description = prop.description,
                    required = name in reqSet,
                    minItems = prop.minItems,
                    maxItems = prop.maxItems,
                )
            }
        }
    }

    private fun jsonToElicitationValue(el: JsonElement): ElicitationContentValue {
        return when {
            el is JsonPrimitive && el.isString -> ElicitationContentValue.StringValue(el.content)
            el is JsonPrimitive && el.booleanOrNull != null -> ElicitationContentValue.BooleanValue(el.booleanOrNull!!)
            el is JsonPrimitive && el.longOrNull != null -> ElicitationContentValue.IntegerValue(el.longOrNull!!)
            el is JsonPrimitive && el.doubleOrNull != null -> ElicitationContentValue.NumberValue(el.doubleOrNull!!)
            el is kotlinx.serialization.json.JsonArray ->
                ElicitationContentValue.StringArrayValue(el.jsonArray.map { it.jsonPrimitive.content })
            else -> ElicitationContentValue.StringValue(el.toString())
        }
    }

    private fun emitConnectionUpdate() {
        onEvent(WsEnvelope(type = "connection_updated", agentId = config.id, connection = snapshot()))
    }

    private fun emitSessionUpdate(state: SessionStateDto) {
        onEvent(WsEnvelope(type = "session_updated", agentId = config.id, sessionId = state.sessionId, session = state))
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
