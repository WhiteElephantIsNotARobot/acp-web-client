package com.acpclient.config

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.UUID
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write

private val logger = KotlinLogging.logger {}

class ConfigRepository(
    private val configFile: Path = defaultConfigPath(),
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = ReentrantReadWriteLock()
    private var data: AppDataStore = loadOrInitialize()

    private fun loadOrInitialize(): AppDataStore {
        if (Files.exists(configFile)) {
            return runCatching {
                json.decodeFromString(AppDataStore.serializer(), Files.readString(configFile))
            }.onFailure { err ->
                logger.warn(err) { "Failed to read config from $configFile; using defaults" }
            }.getOrElse { createDefaultData() }
        }
        val defaults = createDefaultData()
        persist(defaults)
        return defaults
    }

    private fun createDefaultData(): AppDataStore {
        val defaultCwd = Paths.get("").toAbsolutePath().toString()
        val demoV2Id = "builtin-demo-v2"
        val demoV1Id = "builtin-demo-v1"
        val defaultWorkspaceId = "default-workspace"
        return AppDataStore(
            settings = AppSettings(
                activeWorkspaceId = defaultWorkspaceId,
            ),
            agents = listOf(
                AgentConfig(
                    id = demoV2Id,
                    name = "Built-in Demo Agent (ACP v2)",
                    description = "In-process ACP v2 agent for testing prompts, tool calls, diffs, terminals, plans, permissions, elicitations, and config options.",
                    transport = AgentTransportType.DEMO_V2,
                    protocolPreference = ProtocolPreference.V2,
                ),
                AgentConfig(
                    id = demoV1Id,
                    name = "Built-in Demo Agent (ACP v1)",
                    description = "In-process ACP v1 agent demonstrating v1 negotiation, modes, config options, plans, permissions, and elicitations (no fs/terminal).",
                    transport = AgentTransportType.DEMO_V1,
                    protocolPreference = ProtocolPreference.V1,
                ),
            ),
            mcpServers = emptyList(),
            workspaces = listOf(
                WorkspaceConfig(
                    id = defaultWorkspaceId,
                    name = "Default Workspace",
                    cwd = defaultCwd,
                    defaultAgentId = demoV2Id,
                ),
            ),
        )
    }

    private fun persist(store: AppDataStore) {
        runCatching {
            configFile.parent?.let { Files.createDirectories(it) }
            Files.writeString(configFile, json.encodeToString(store))
        }.onFailure { err ->
            logger.error(err) { "Failed to persist config to $configFile" }
        }
    }

    fun getAll(): AppDataStore = lock.read { data }

    fun getSettings(): AppSettings = lock.read { data.settings }

    fun updateSettings(settings: AppSettings): AppSettings = lock.write {
        data = data.copy(settings = settings)
        persist(data)
        settings
    }

    fun listAgents(): List<AgentConfig> = lock.read { data.agents }

    fun getAgent(id: String): AgentConfig? = lock.read { data.agents.find { it.id == id } }

    fun saveAgent(agent: AgentConfig): AgentConfig = lock.write {
        val normalized = if (agent.id.isBlank()) agent.copy(id = UUID.randomUUID().toString()) else agent
        val updated = data.agents.filterNot { it.id == normalized.id } + normalized
        data = data.copy(agents = updated)
        persist(data)
        normalized
    }

    fun deleteAgent(id: String): Boolean = lock.write {
        val before = data.agents.size
        data = data.copy(agents = data.agents.filterNot { it.id == id })
        if (data.agents.size != before) {
            persist(data)
            true
        } else {
            false
        }
    }

    fun listMcpServers(): List<McpServerConfig> = lock.read { data.mcpServers }

    fun saveMcpServer(server: McpServerConfig): McpServerConfig = lock.write {
        val normalized = if (server.id.isBlank()) server.copy(id = UUID.randomUUID().toString()) else server
        val updated = data.mcpServers.filterNot { it.id == normalized.id } + normalized
        data = data.copy(mcpServers = updated)
        persist(data)
        normalized
    }

    fun deleteMcpServer(id: String): Boolean = lock.write {
        val before = data.mcpServers.size
        data = data.copy(mcpServers = data.mcpServers.filterNot { it.id == id })
        if (data.mcpServers.size != before) {
            persist(data)
            true
        } else {
            false
        }
    }

    fun listWorkspaces(): List<WorkspaceConfig> = lock.read { data.workspaces }

    fun getWorkspace(id: String): WorkspaceConfig? = lock.read { data.workspaces.find { it.id == id } }

    fun saveWorkspace(workspace: WorkspaceConfig): WorkspaceConfig = lock.write {
        val normalized = if (workspace.id.isBlank()) workspace.copy(id = UUID.randomUUID().toString()) else workspace
        val updated = data.workspaces.filterNot { it.id == normalized.id } + normalized
        data = data.copy(workspaces = updated)
        persist(data)
        normalized
    }

    fun deleteWorkspace(id: String): Boolean = lock.write {
        val before = data.workspaces.size
        val nextWorkspaces = data.workspaces.filterNot { it.id == id }
        val nextSettings = if (data.settings.activeWorkspaceId == id) {
            data.settings.copy(activeWorkspaceId = nextWorkspaces.firstOrNull()?.id)
        } else {
            data.settings
        }
        data = data.copy(settings = nextSettings, workspaces = nextWorkspaces)
        if (nextWorkspaces.size != before) {
            persist(data)
            true
        } else {
            false
        }
    }

    companion object {
        fun defaultConfigPath(): Path {
            val envPath = System.getenv("ACP_WEB_CLIENT_CONFIG")
            if (!envPath.isNullOrBlank()) return Paths.get(envPath)
            val home = System.getProperty("user.home") ?: "."
            return Paths.get(home, ".acp-web-client", "config.json")
        }
    }
}
