package com.acpclient.config

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class ProtocolPreference {
    AUTO,
    V2,
    V1,
}

@Serializable
enum class AgentTransportType {
    STDIO,
    WEBSOCKET,
    DEMO_V2,
    DEMO_V1,
}

@Serializable
data class EnvVarEntry(
    val name: String,
    val value: String,
)

@Serializable
data class HttpHeaderEntry(
    val name: String,
    val value: String,
)

@Serializable
data class AgentConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val transport: AgentTransportType = AgentTransportType.STDIO,
    val protocolPreference: ProtocolPreference = ProtocolPreference.AUTO,
    // For STDIO transport
    val command: String = "",
    val args: List<String> = emptyList(),
    val cwd: String? = null,
    val env: List<EnvVarEntry> = emptyList(),
    // For WEBSOCKET transport
    val url: String = "",
    val headers: List<HttpHeaderEntry> = emptyList(),
    val autoConnect: Boolean = false,
)

@Serializable
enum class McpTransportType {
    STDIO,
    HTTP,
    SSE, // v1 only
}

@Serializable
data class McpServerConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val transport: McpTransportType = McpTransportType.STDIO,
    val enabled: Boolean = true,
    // For STDIO
    val command: String = "",
    val args: List<String> = emptyList(),
    val env: List<EnvVarEntry> = emptyList(),
    // For HTTP / SSE
    val url: String = "",
    val headers: List<HttpHeaderEntry> = emptyList(),
)

@Serializable
data class WorkspaceConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val cwd: String,
    val additionalDirectories: List<String> = emptyList(),
    val defaultAgentId: String? = null,
    val mcpServerIds: List<String> = emptyList(),
)

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
data class AppSettings(
    val language: String = "en",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val seedColor: String = "#6750A4",
    val defaultProtocolPreference: ProtocolPreference = ProtocolPreference.AUTO,
    val requestTimeoutSeconds: Long = 120,
    val enableElicitationForm: Boolean = true,
    val enableElicitationUrl: Boolean = true,
    val activeWorkspaceId: String? = null,
)

@Serializable
data class AppDataStore(
    val settings: AppSettings = AppSettings(),
    val agents: List<AgentConfig> = emptyList(),
    val mcpServers: List<McpServerConfig> = emptyList(),
    val workspaces: List<WorkspaceConfig> = emptyList(),
)
