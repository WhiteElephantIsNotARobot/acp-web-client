package com.acpclient.acp

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR,
}

@Serializable
data class ImplementationDto(
    val name: String,
    val version: String,
    val title: String? = null,
)

@Serializable
data class CapabilitiesDto(
    val protocolVersion: Int,
    val supportsSessionList: Boolean = false,
    val supportsSessionLoad: Boolean = false,
    val supportsSessionResume: Boolean = false,
    val supportsSessionFork: Boolean = false,
    val supportsSessionClose: Boolean = false,
    val supportsSessionDelete: Boolean = false,
    val supportsAdditionalDirectories: Boolean = false,
    val supportsPromptImage: Boolean = false,
    val supportsPromptAudio: Boolean = false,
    val supportsPromptEmbeddedContext: Boolean = false,
    val supportsMcpStdio: Boolean = false,
    val supportsMcpHttp: Boolean = false,
    val supportsMcpSse: Boolean = false,
    val supportsAuthStatus: Boolean = false,
    val supportsAuthLogout: Boolean = false,
    val supportsProviders: Boolean = false,
    val supportsSubagents: Boolean = false,
    val raw: JsonElement? = null,
)

@Serializable
data class AuthMethodDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val type: String = "agent",
    val envVars: List<String> = emptyList(),
)

@Serializable
data class AuthStatusDto(
    val state: String, // authenticated | unauthenticated | unknown
    val authenticated: Boolean? = null,
    val message: String? = null,
    val accounts: List<AuthAccountInfo> = emptyList(),
)

@Serializable
data class ProviderDto(
    val id: String,
    val name: String? = null,
    val apiType: String? = null,
    val baseUrl: String? = null,
    val enabled: Boolean = true,
    val required: Boolean = false,
    val raw: JsonElement? = null,
)

@Serializable
data class RemoteSessionInfoDto(
    val sessionId: String,
    val cwd: String? = null,
    val title: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class ContentBlockDto(
    val type: String, // text | image | audio | resource_link | resource | unknown
    val text: String? = null,
    val mimeType: String? = null,
    val data: String? = null,
    val uri: String? = null,
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val raw: JsonElement? = null,
)

@Serializable
data class MessageDto(
    val id: String,
    val role: String, // user | agent | thought
    val blocks: List<ContentBlockDto> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class DiffChangeDto(
    val operation: String,
    val path: String? = null,
    val oldPath: String? = null,
    val fileType: String? = null,
)

@Serializable
data class ToolCallContentDto(
    val type: String, // content | diff | terminal | unknown
    val content: ContentBlockDto? = null,
    val diffPath: String? = null,
    val oldText: String? = null,
    val newText: String? = null,
    val diffPatch: String? = null,
    val diffChanges: List<DiffChangeDto> = emptyList(),
    val terminalId: String? = null,
    val raw: JsonElement? = null,
)

@Serializable
data class ToolCallLocationDto(
    val path: String,
    val line: Int? = null,
)

@Serializable
data class ToolCallDto(
    val toolCallId: String,
    val title: String? = null,
    val name: String? = null,
    val kind: String? = null,
    val status: String = "pending",
    val content: List<ToolCallContentDto> = emptyList(),
    val locations: List<ToolCallLocationDto> = emptyList(),
    val rawInput: JsonElement? = null,
    val rawOutput: JsonElement? = null,
    val cancellable: Boolean = false,
)

@Serializable
data class TerminalDto(
    val terminalId: String,
    val command: String? = null,
    val cwd: String? = null,
    val output: String = "",
    val exited: Boolean = false,
    val exitCode: Long? = null,
    val signal: String? = null,
    val cancellable: Boolean = false,
)

@Serializable
data class PlanEntryDto(
    val content: String,
    val priority: String = "medium",
    val status: String = "pending",
)

@Serializable
data class PlanDto(
    val planId: String,
    val type: String, // items | markdown | file | unknown
    val entries: List<PlanEntryDto> = emptyList(),
    val markdown: String? = null,
    val uri: String? = null,
)

@Serializable
data class AvailableCommandDto(
    val name: String,
    val description: String,
    val inputHint: String? = null,
)

@Serializable
data class SelectOptionDto(
    val value: String,
    val name: String,
    val description: String? = null,
    val group: String? = null,
)

@Serializable
data class SessionConfigOptionDto(
    val id: String,
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val type: String, // select | boolean | unknown
    val currentValue: String? = null,
    val currentBoolean: Boolean? = null,
    val options: List<SelectOptionDto> = emptyList(),
)

@Serializable
data class SessionModeDto(
    val id: String,
    val name: String,
    val description: String? = null,
)

@Serializable
data class ModelInfoDto(
    val id: String,
    val name: String,
    val description: String? = null,
)

@Serializable
data class UsageDto(
    val used: Long? = null,
    val size: Long? = null,
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val totalTokens: Long? = null,
    val costAmount: Double? = null,
    val costCurrency: String? = null,
)

@Serializable
data class NoticeDto(
    val id: String,
    val severity: String, // info | warning | error
    val title: String,
    val description: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class CompactionDto(
    val compactionId: String,
    val status: String,
    val summary: List<ContentBlockDto> = emptyList(),
    val error: String? = null,
)

@Serializable
data class SubagentDto(
    val sessionId: String,
    val parentSessionId: String,
    val title: String? = null,
    val status: String = "active",
    val canCancel: Boolean = false,
)

@Serializable
data class PermissionOptionDto(
    val optionId: String,
    val name: String,
    val kind: String, // allow_once | allow_always | reject_once | reject_always
)

@Serializable
data class PendingPermissionDto(
    val requestId: String,
    val agentId: String,
    val sessionId: String,
    val protocolVersion: Int,
    val title: String,
    val description: String? = null,
    val subjectType: String, // tool_call | command | unknown
    val toolCall: ToolCallDto? = null,
    val command: String? = null,
    val cwd: String? = null,
    val options: List<PermissionOptionDto>,
)

@Serializable
data class ElicitationFieldDto(
    val name: String,
    val type: String, // string | number | integer | boolean | array | unknown
    val title: String? = null,
    val description: String? = null,
    val required: Boolean = false,
    val format: String? = null,
    val defaultValue: JsonElement? = null,
    val enumOptions: List<SelectOptionDto> = emptyList(),
    val minLength: Int? = null,
    val maxLength: Int? = null,
    val pattern: String? = null,
    val minimum: Double? = null,
    val maximum: Double? = null,
    val minItems: Long? = null,
    val maxItems: Long? = null,
)

@Serializable
data class PendingElicitationDto(
    val requestId: String,
    val agentId: String,
    val sessionId: String? = null,
    val toolCallId: String? = null,
    val mode: String, // form | url | unknown
    val message: String,
    val elicitationId: String? = null,
    val url: String? = null,
    val schemaTitle: String? = null,
    val schemaDescription: String? = null,
    val fields: List<ElicitationFieldDto> = emptyList(),
)

@Serializable
data class SessionStateDto(
    val sessionId: String,
    val agentId: String,
    val protocolVersion: Int,
    val cwd: String,
    val title: String? = null,
    val state: String = "idle", // idle | running | requires_action
    val stopReason: String? = null,
    val messages: List<MessageDto> = emptyList(),
    val toolCalls: List<ToolCallDto> = emptyList(),
    val terminals: List<TerminalDto> = emptyList(),
    val plans: List<PlanDto> = emptyList(),
    val availableCommands: List<AvailableCommandDto> = emptyList(),
    val configOptions: List<SessionConfigOptionDto> = emptyList(),
    val modes: List<SessionModeDto> = emptyList(),
    val currentModeId: String? = null,
    val models: List<ModelInfoDto> = emptyList(),
    val currentModelId: String? = null,
    val usage: UsageDto? = null,
    val notices: List<NoticeDto> = emptyList(),
    val compactions: List<CompactionDto> = emptyList(),
    val subagents: List<SubagentDto> = emptyList(),
)

@Serializable
data class ConnectionSnapshotDto(
    val agentId: String,
    val status: ConnectionStatus,
    val protocolVersion: Int? = null,
    val implementation: ImplementationDto? = null,
    val capabilities: CapabilitiesDto? = null,
    val authMethods: List<AuthMethodDto> = emptyList(),
    val authStatus: AuthStatusDto? = null,
    val lastError: String? = null,
    val activeSessionIds: List<String> = emptyList(),
)

@Serializable
data class WsEnvelope(
    val type: String,
    val agentId: String? = null,
    val sessionId: String? = null,
    val connection: ConnectionSnapshotDto? = null,
    val session: SessionStateDto? = null,
    val permission: PendingPermissionDto? = null,
    val resolvedPermissionId: String? = null,
    val elicitation: PendingElicitationDto? = null,
    val resolvedElicitationId: String? = null,
    val authStatus: AuthStatusDto? = null,
    val error: String? = null,
)
