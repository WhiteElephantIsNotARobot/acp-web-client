package com.acpclient.acp

import com.acpclient.config.AgentConfig
import com.acpclient.config.ConfigRepository
import com.agentclientprotocol.protocol.Protocol
import com.agentclientprotocol.transport.Transport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.ConcurrentHashMap

class ConnectionManager(
    private val configRepo: ConfigRepository,
    internal val transportFactoryOverride: ((AgentConfig, CoroutineScope) -> Pair<Transport, Protocol>?)? = null,
) {
    private val connections = ConcurrentHashMap<String, AgentConnection>()
    private val _events = MutableSharedFlow<WsEnvelope>(extraBufferCapacity = 256)
    val events: SharedFlow<WsEnvelope> = _events.asSharedFlow()

    fun listSnapshots(): List<ConnectionSnapshotDto> {
        val configs = configRepo.listAgents()
        return configs.map { cfg ->
            connections[cfg.id]?.snapshot() ?: ConnectionSnapshotDto(
                agentId = cfg.id,
                status = ConnectionStatus.DISCONNECTED,
            )
        }
    }

    fun getConnection(agentId: String): AgentConnection? = connections[agentId]

    fun requireConnection(agentId: String): AgentConnection =
        connections[agentId] ?: error("Agent '$agentId' is not connected")

    suspend fun connect(agentId: String): ConnectionSnapshotDto {
        val agentConfig = configRepo.getAgent(agentId) ?: error("Agent configuration '$agentId' not found")
        connections.remove(agentId)?.dispose()
        val customFactory = transportFactoryOverride?.let { override ->
            { scope: CoroutineScope -> override(agentConfig, scope) ?: error("No custom transport for ${agentConfig.id}") }
        }
        val conn = AgentConnection(
            config = agentConfig,
            settings = configRepo.getSettings(),
            onEvent = { event -> _events.tryEmit(event) },
            customTransportFactory = customFactory,
        )
        connections[agentId] = conn
        return conn.connect()
    }

    fun disconnect(agentId: String): ConnectionSnapshotDto {
        val conn = connections.remove(agentId)
        conn?.disconnect()
        conn?.dispose()
        val snap = ConnectionSnapshotDto(agentId = agentId, status = ConnectionStatus.DISCONNECTED)
        _events.tryEmit(WsEnvelope(type = "connection_updated", agentId = agentId, connection = snap))
        return snap
    }

    fun listAllPendingPermissions(): List<PendingPermissionDto> =
        connections.values.flatMap { it.listPendingPermissions() }

    fun listAllPendingElicitations(): List<PendingElicitationDto> =
        connections.values.flatMap { it.listPendingElicitations() }

    fun listAllActiveSessions(): List<SessionStateDto> =
        connections.values.flatMap { it.listActiveSessions() }

    fun resolvePermission(requestId: String, answer: PermissionAnswer): Boolean =
        connections.values.any { it.resolvePermission(requestId, answer) }

    fun resolveElicitation(requestId: String, answer: ElicitationAnswer): Boolean =
        connections.values.any { it.resolveElicitation(requestId, answer) }

    fun shutdown() {
        connections.values.forEach { it.dispose() }
        connections.clear()
    }
}
