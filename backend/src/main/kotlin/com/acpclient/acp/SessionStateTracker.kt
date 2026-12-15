@file:OptIn(UnstableApi::class)

package com.acpclient.acp

import com.agentclientprotocol.annotations.UnstableApi
import com.agentclientprotocol.model.ContentBlock as V1ContentBlock
import com.agentclientprotocol.model.MaybeUndefined
import com.agentclientprotocol.model.PlanVariant as V1PlanVariant
import com.agentclientprotocol.model.SessionConfigOption as V1SessionConfigOption
import com.agentclientprotocol.model.SessionConfigSelectOptions as V1SelectOptions
import com.agentclientprotocol.model.SessionUpdate as V1SessionUpdate
import com.agentclientprotocol.model.ToolCallContent as V1ToolCallContent
import com.agentclientprotocol.model.v2.ContentBlock as V2ContentBlock
import com.agentclientprotocol.model.v2.DiffChangeOperation
import com.agentclientprotocol.model.v2.PlanUpdateContent
import com.agentclientprotocol.model.v2.SessionConfigKind
import com.agentclientprotocol.model.v2.SessionConfigOption as V2SessionConfigOption
import com.agentclientprotocol.model.v2.SessionConfigSelectOptions as V2SelectOptions
import com.agentclientprotocol.model.v2.SessionUpdate as V2SessionUpdate
import com.agentclientprotocol.model.v2.StateUpdate
import com.agentclientprotocol.model.v2.ToolCallContent as V2ToolCallContent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.UUID

/**
 * Maintains materialized UI state for a single ACP session (either v1 or v2).
 * All mutations are synchronized so concurrent updates and REST reads stay consistent.
 */
class SessionStateTracker(
    val sessionId: String,
    val agentId: String,
    val protocolVersion: Int,
    val cwd: String,
) {
    private val lock = Any()
    private var title: String? = null
    private var state: String = "idle"
    private var stopReason: String? = null

    private val messages = mutableListOf<MessageDto>()
    private val toolCalls = LinkedHashMap<String, ToolCallDto>()
    private val terminals = LinkedHashMap<String, TerminalDto>()
    private val terminalBytes = LinkedHashMap<String, ByteArrayOutputStream>()
    private val plans = LinkedHashMap<String, PlanDto>()
    private var availableCommands: List<AvailableCommandDto> = emptyList()
    private var configOptions: List<SessionConfigOptionDto> = emptyList()
    private var modes: List<SessionModeDto> = emptyList()
    private var currentModeId: String? = null
    private var models: List<ModelInfoDto> = emptyList()
    private var currentModelId: String? = null
    private var usage: UsageDto? = null
    private val notices = mutableListOf<NoticeDto>()
    private val compactions = LinkedHashMap<String, CompactionDto>()
    private val subagents = LinkedHashMap<String, SubagentDto>()

    fun snapshot(): SessionStateDto = synchronized(lock) {
        SessionStateDto(
            sessionId = sessionId,
            agentId = agentId,
            protocolVersion = protocolVersion,
            cwd = cwd,
            title = title,
            state = state,
            stopReason = stopReason,
            messages = messages.toList(),
            toolCalls = toolCalls.values.toList(),
            terminals = terminals.values.toList(),
            plans = plans.values.toList(),
            availableCommands = availableCommands,
            configOptions = configOptions,
            modes = modes,
            currentModeId = currentModeId,
            models = models,
            currentModelId = currentModelId,
            usage = usage,
            notices = notices.toList(),
            compactions = compactions.values.toList(),
            subagents = subagents.values.toList(),
        )
    }

    fun setTitle(newTitle: String?): SessionStateDto = synchronized(lock) {
        title = newTitle
        snapshot()
    }

    fun setRunning(): SessionStateDto = synchronized(lock) {
        state = "running"
        stopReason = null
        snapshot()
    }

    fun setIdle(reason: String? = null, newUsage: UsageDto? = null): SessionStateDto = synchronized(lock) {
        state = "idle"
        if (reason != null) stopReason = reason
        if (newUsage != null) usage = mergeUsage(usage, newUsage)
        snapshot()
    }

    fun setV1InitialState(
        modesList: List<SessionModeDto>,
        currentMode: String?,
        modelsList: List<ModelInfoDto>,
        currentModel: String?,
        options: List<V1SessionConfigOption>,
    ): SessionStateDto = synchronized(lock) {
        modes = modesList
        currentModeId = currentMode
        models = modelsList
        currentModelId = currentModel
        configOptions = options.map { it.toDto() }
        snapshot()
    }

    fun setV2ConfigOptions(options: List<V2SessionConfigOption>): SessionStateDto = synchronized(lock) {
        configOptions = options.map { it.toDto() }
        snapshot()
    }

    fun setV1ConfigOptions(options: List<V1SessionConfigOption>): SessionStateDto = synchronized(lock) {
        configOptions = options.map { it.toDto() }
        snapshot()
    }

    fun setCurrentMode(modeId: String): SessionStateDto = synchronized(lock) {
        currentModeId = modeId
        snapshot()
    }

    fun setCurrentModel(modelId: String): SessionStateDto = synchronized(lock) {
        currentModelId = modelId
        snapshot()
    }

    fun appendLocalUserMessage(blocks: List<ContentBlockDto>, messageId: String = "local-${UUID.randomUUID()}"): SessionStateDto =
        synchronized(lock) {
            upsertOrAppendMessage(messageId, "user", blocks, replace = true)
            snapshot()
        }

    fun applyV2Update(update: V2SessionUpdate): SessionStateDto = synchronized(lock) {
        when (update) {
            is V2SessionUpdate.UserMessageChunk -> {
                appendMessageChunk(update.chunk.messageId.value, "user", update.chunk.content.toDto())
            }
            is V2SessionUpdate.UserMessage -> {
                val content = update.message.content.valueOrNull()?.map { it.toDto() }
                if (content != null) {
                    upsertOrAppendMessage(update.message.messageId.value, "user", content, replace = true)
                }
            }
            is V2SessionUpdate.AgentMessageChunk -> {
                appendMessageChunk(update.chunk.messageId.value, "agent", update.chunk.content.toDto())
            }
            is V2SessionUpdate.AgentMessage -> {
                val content = update.message.content.valueOrNull()?.map { it.toDto() }
                if (content != null) {
                    upsertOrAppendMessage(update.message.messageId.value, "agent", content, replace = true)
                }
            }
            is V2SessionUpdate.AgentThoughtChunk -> {
                appendMessageChunk(update.chunk.messageId.value, "thought", update.chunk.content.toDto())
            }
            is V2SessionUpdate.AgentThought -> {
                val content = update.thought.content.valueOrNull()?.map { it.toDto() }
                if (content != null) {
                    upsertOrAppendMessage(update.thought.messageId.value, "thought", content, replace = true)
                }
            }
            is V2SessionUpdate.StateUpdate -> {
                when (val s = update.state) {
                    is StateUpdate.Running -> {
                        state = "running"
                        stopReason = null
                    }
                    is StateUpdate.RequiresAction -> {
                        state = "requires_action"
                    }
                    is StateUpdate.Idle -> {
                        state = "idle"
                        stopReason = s.stopReason?.value
                        s.usage?.let { u ->
                            usage = mergeUsage(
                                usage,
                                UsageDto(
                                    inputTokens = u.inputTokens,
                                    outputTokens = u.outputTokens,
                                    totalTokens = u.totalTokens,
                                ),
                            )
                        }
                    }
                    is StateUpdate.Unknown -> {
                        state = s.state
                    }
                }
            }
            is V2SessionUpdate.ToolCallUpdate -> {
                val u = update.update
                val id = u.toolCallId.value
                val prev = toolCalls[id] ?: ToolCallDto(toolCallId = id)
                val cancellable = extractCancelCapability(u._meta.valueOrNull()) ?: prev.cancellable
                toolCalls[id] = prev.copy(
                    title = applyPatch(prev.title, u.title),
                    name = applyPatch(prev.name, u.name),
                    kind = applyPatch(prev.kind, u.kind) { it.value },
                    status = applyPatch(prev.status, u.status) { it.value } ?: prev.status,
                    content = applyPatchList(prev.content, u.content) { list -> list.map { it.toDto() } },
                    locations = applyPatchList(prev.locations, u.locations) { list ->
                        list.map { ToolCallLocationDto(it.path, it.line?.toInt()) }
                    },
                    rawInput = applyPatch(prev.rawInput, u.rawInput),
                    rawOutput = applyPatch(prev.rawOutput, u.rawOutput),
                    cancellable = cancellable,
                )
            }
            is V2SessionUpdate.ToolCallContentChunk -> {
                val id = update.chunk.toolCallId.value
                val prev = toolCalls[id] ?: ToolCallDto(toolCallId = id)
                toolCalls[id] = prev.copy(content = prev.content + update.chunk.content.toDto())
            }
            is V2SessionUpdate.TerminalUpdate -> {
                val u = update.update
                val id = u.terminalId.value
                val prev = terminals[id] ?: TerminalDto(terminalId = id)
                var outputStr = prev.output
                when (val out = u.output) {
                    is MaybeUndefined.Value -> {
                        val decoded = decodeBase64Safe(out.value.data)
                        val buf = ByteArrayOutputStream()
                        buf.write(decoded)
                        terminalBytes[id] = buf
                        outputStr = buf.toString(StandardCharsets.UTF_8)
                    }
                    is MaybeUndefined.Null -> {
                        terminalBytes[id] = ByteArrayOutputStream()
                        outputStr = ""
                    }
                    is MaybeUndefined.Undefined -> Unit
                }
                val (exited, exitCode, signal) = when (val ex = u.exitStatus) {
                    is MaybeUndefined.Value -> Triple(true, ex.value.exitCode?.toLong(), ex.value.signal)
                    is MaybeUndefined.Null -> Triple(false, null, null)
                    is MaybeUndefined.Undefined -> Triple(prev.exited, prev.exitCode, prev.signal)
                }
                val cancellable = extractCancelCapability(u._meta.valueOrNull()) ?: prev.cancellable
                terminals[id] = prev.copy(
                    command = applyPatch(prev.command, u.command),
                    cwd = applyPatch(prev.cwd, u.cwd),
                    output = outputStr,
                    exited = exited,
                    exitCode = exitCode,
                    signal = signal,
                    cancellable = cancellable && !exited,
                )
            }
            is V2SessionUpdate.TerminalOutputChunk -> {
                val id = update.chunk.terminalId.value
                val prev = terminals[id] ?: TerminalDto(terminalId = id)
                val buf = terminalBytes.getOrPut(id) { ByteArrayOutputStream() }
                buf.write(decodeBase64Safe(update.chunk.data))
                terminals[id] = prev.copy(output = buf.toString(StandardCharsets.UTF_8))
            }
            is V2SessionUpdate.PlanUpdate -> {
                val plan = when (val p = update.update.plan) {
                    is PlanUpdateContent.Items -> PlanDto(
                        planId = p.planId.value,
                        type = "items",
                        entries = p.entries.map {
                            PlanEntryDto(it.content, it.priority.value, it.status.value)
                        },
                    )
                    is PlanUpdateContent.Markdown -> PlanDto(
                        planId = p.planId.value,
                        type = "markdown",
                        markdown = p.content,
                    )
                    is PlanUpdateContent.File -> PlanDto(
                        planId = p.planId.value,
                        type = "file",
                        uri = p.uri,
                    )
                    is PlanUpdateContent.Unknown -> PlanDto(
                        planId = p.planId.value,
                        type = p.type,
                        markdown = p.rawJson.toString(),
                    )
                }
                plans[plan.planId] = plan
            }
            is V2SessionUpdate.PlanRemoved -> {
                plans.remove(update.removed.planId.value)
            }
            is V2SessionUpdate.AvailableCommandsUpdate -> {
                availableCommands = update.update.availableCommands.map { cmd ->
                    AvailableCommandDto(
                        name = cmd.name,
                        description = cmd.description,
                        inputHint = (cmd.input as? com.agentclientprotocol.model.v2.AvailableCommandInput.Text)?.hint,
                    )
                }
            }
            is V2SessionUpdate.ConfigOptionUpdate -> {
                configOptions = update.update.configOptions.map { it.toDto() }
            }
            is V2SessionUpdate.SessionInfoUpdate -> {
                title = applyPatch(title, update.update.title)
            }
            is V2SessionUpdate.UsageUpdate -> {
                val u = update.update
                usage = mergeUsage(
                    usage,
                    UsageDto(
                        used = u.used,
                        size = u.size,
                        costAmount = u.cost?.amount,
                        costCurrency = u.cost?.currency,
                    ),
                )
            }
            is V2SessionUpdate.Notice -> {
                val n = update.notice
                notices.add(
                    NoticeDto(
                        id = UUID.randomUUID().toString(),
                        severity = n.severity.value,
                        title = n.title,
                        description = n.description,
                    ),
                )
            }
            is V2SessionUpdate.CompactionUpdate -> {
                val c = update.update
                val prev = compactions[c.compactionId] ?: CompactionDto(c.compactionId, c.status.value)
                compactions[c.compactionId] = prev.copy(
                    status = c.status.value,
                    summary = applyPatchList(prev.summary, c.summary) { list -> list.map { it.toDto() } },
                    error = applyPatch(prev.error, c.error),
                )
            }
            is V2SessionUpdate.CompactionSummaryChunk -> {
                val id = update.chunk.compactionId
                val prev = compactions[id] ?: CompactionDto(id, "in_progress")
                compactions[id] = prev.copy(summary = prev.summary + update.chunk.content.toDto())
            }
            is V2SessionUpdate.Unknown -> Unit
        }
        snapshot()
    }

    fun applyV1Update(update: V1SessionUpdate): SessionStateDto = synchronized(lock) {
        when (update) {
            is V1SessionUpdate.UserMessageChunk -> {
                val msgId = update.messageId?.value ?: lastStreamingMessageId("user")
                appendMessageChunk(msgId, "user", update.content.toDto())
            }
            is V1SessionUpdate.AgentMessageChunk -> {
                val msgId = update.messageId?.value ?: lastStreamingMessageId("agent")
                appendMessageChunk(msgId, "agent", update.content.toDto())
            }
            is V1SessionUpdate.AgentThoughtChunk -> {
                val msgId = update.messageId?.value ?: lastStreamingMessageId("thought")
                appendMessageChunk(msgId, "thought", update.content.toDto())
            }
            is V1SessionUpdate.ToolCall -> {
                val id = update.toolCallId.value
                toolCalls[id] = ToolCallDto(
                    toolCallId = id,
                    title = update.title,
                    kind = update.kind?.name?.lowercase(),
                    status = update.status?.name?.lowercase() ?: "pending",
                    content = update.content.map { it.toDto() },
                    locations = update.locations.map { ToolCallLocationDto(it.path, it.line?.toInt()) },
                    rawInput = update.rawInput,
                    rawOutput = update.rawOutput,
                )
            }
            is V1SessionUpdate.ToolCallUpdate -> {
                val id = update.toolCallId.value
                val prev = toolCalls[id] ?: ToolCallDto(toolCallId = id)
                toolCalls[id] = prev.copy(
                    title = update.title ?: prev.title,
                    kind = update.kind?.name?.lowercase() ?: prev.kind,
                    status = update.status?.name?.lowercase() ?: prev.status,
                    content = update.content?.map { it.toDto() } ?: prev.content,
                    locations = update.locations?.map { ToolCallLocationDto(it.path, it.line?.toInt()) } ?: prev.locations,
                    rawInput = update.rawInput ?: prev.rawInput,
                    rawOutput = update.rawOutput ?: prev.rawOutput,
                )
            }
            is V1SessionUpdate.PlanUpdate -> {
                plans["default"] = PlanDto(
                    planId = "default",
                    type = "items",
                    entries = update.entries.map {
                        PlanEntryDto(it.content, it.priority.name.lowercase(), it.status.name.lowercase())
                    },
                )
            }
            is V1SessionUpdate.PlanUpdateV2 -> {
                val plan = when (val v = update.plan) {
                    is V1PlanVariant.Items -> PlanDto(
                        planId = v.id,
                        type = "items",
                        entries = v.entries.map {
                            PlanEntryDto(it.content, it.priority.name.lowercase(), it.status.name.lowercase())
                        },
                    )
                    is V1PlanVariant.Markdown -> PlanDto(
                        planId = v.id,
                        type = "markdown",
                        markdown = v.content,
                    )
                    is V1PlanVariant.File -> PlanDto(
                        planId = v.id,
                        type = "file",
                        uri = v.uri,
                    )
                }
                plans[plan.planId] = plan
            }
            is V1SessionUpdate.PlanRemoved -> {
                plans.remove(update.id)
            }
            is V1SessionUpdate.AvailableCommandsUpdate -> {
                availableCommands = update.availableCommands.map { cmd ->
                    AvailableCommandDto(
                        name = cmd.name,
                        description = cmd.description,
                        inputHint = (cmd.input as? com.agentclientprotocol.model.AvailableCommandInput.Unstructured)?.hint,
                    )
                }
            }
            is V1SessionUpdate.CurrentModeUpdate -> {
                currentModeId = update.currentModeId.value
            }
            is V1SessionUpdate.ConfigOptionUpdate -> {
                configOptions = update.configOptions.map { it.toDto() }
            }
            is V1SessionUpdate.SessionInfoUpdate -> {
                if (update.title != null) title = update.title
            }
            is V1SessionUpdate.UsageUpdate -> {
                usage = mergeUsage(
                    usage,
                    UsageDto(
                        used = update.used,
                        size = update.size,
                        costAmount = update.cost?.amount,
                        costCurrency = update.cost?.currency,
                    ),
                )
            }
            is V1SessionUpdate.SubagentUpdate -> {
                val sid = update.sessionId.value
                val prev = subagents[sid]
                subagents[sid] = SubagentDto(
                    sessionId = sid,
                    parentSessionId = sessionId,
                    title = prev?.title ?: "Subagent $sid",
                    status = "active",
                    canCancel = prev?.canCancel ?: false,
                )
            }
            else -> Unit
        }
        snapshot()
    }

    private fun lastStreamingMessageId(role: String): String {
        val last = messages.lastOrNull()
        return if (last != null && last.role == role) last.id else "$role-${UUID.randomUUID()}"
    }

    private fun appendMessageChunk(messageId: String, role: String, block: ContentBlockDto) {
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx < 0) {
            messages.add(MessageDto(id = messageId, role = role, blocks = listOf(block)))
            return
        }
        val existing = messages[idx]
        val updatedBlocks = if (block.type == "text" && existing.blocks.lastOrNull()?.type == "text") {
            val lastText = existing.blocks.last()
            existing.blocks.dropLast(1) + lastText.copy(text = (lastText.text ?: "") + (block.text ?: ""))
        } else {
            existing.blocks + block
        }
        messages[idx] = existing.copy(blocks = updatedBlocks)
    }

    private fun upsertOrAppendMessage(messageId: String, role: String, blocks: List<ContentBlockDto>, replace: Boolean) {
        val idx = messages.indexOfFirst { it.id == messageId }
        if (idx < 0) {
            messages.add(MessageDto(id = messageId, role = role, blocks = blocks))
        } else {
            val existing = messages[idx]
            messages[idx] = existing.copy(blocks = if (replace) blocks else existing.blocks + blocks)
        }
    }

    private fun mergeUsage(prev: UsageDto?, next: UsageDto): UsageDto {
        if (prev == null) return next
        return UsageDto(
            used = next.used ?: prev.used,
            size = next.size ?: prev.size,
            inputTokens = next.inputTokens ?: prev.inputTokens,
            outputTokens = next.outputTokens ?: prev.outputTokens,
            totalTokens = next.totalTokens ?: prev.totalTokens,
            costAmount = next.costAmount ?: prev.costAmount,
            costCurrency = next.costCurrency ?: prev.costCurrency,
        )
    }

    private fun extractCancelCapability(meta: JsonElement?): Boolean? {
        val obj = meta as? JsonObject ?: return null
        val caps = obj["capabilities"]?.jsonObject ?: return null
        return caps["cancel"]?.jsonPrimitive?.booleanOrNull
    }

    private fun decodeBase64Safe(data: String): ByteArray =
        runCatching { Base64.getDecoder().decode(data) }.getOrElse { data.toByteArray(StandardCharsets.UTF_8) }

    private fun <T> MaybeUndefined<T>.valueOrNull(): T? = (this as? MaybeUndefined.Value)?.value

    private fun <T> applyPatch(current: T?, patch: MaybeUndefined<T>): T? = when (patch) {
        is MaybeUndefined.Value -> patch.value
        is MaybeUndefined.Null -> null
        is MaybeUndefined.Undefined -> current
    }

    private fun <T, R> applyPatch(current: R?, patch: MaybeUndefined<T>, map: (T) -> R): R? = when (patch) {
        is MaybeUndefined.Value -> map(patch.value)
        is MaybeUndefined.Null -> null
        is MaybeUndefined.Undefined -> current
    }

    private fun <T, R> applyPatchList(current: List<R>, patch: MaybeUndefined<List<T>>, map: (List<T>) -> List<R>): List<R> =
        when (patch) {
            is MaybeUndefined.Value -> map(patch.value)
            is MaybeUndefined.Null -> emptyList()
            is MaybeUndefined.Undefined -> current
        }
}

fun V2ContentBlock.toDto(): ContentBlockDto = when (this) {
    is V2ContentBlock.Text -> ContentBlockDto(type = "text", text = text)
    is V2ContentBlock.Image -> ContentBlockDto(type = "image", mimeType = mimeType, data = data, uri = uri)
    is V2ContentBlock.Audio -> ContentBlockDto(type = "audio", mimeType = mimeType, data = data)
    is V2ContentBlock.ResourceLink -> ContentBlockDto(
        type = "resource_link",
        uri = uri,
        name = name,
        title = title,
        description = description,
        mimeType = mimeType,
    )
    is V2ContentBlock.Resource -> when (val res = resource) {
        is com.agentclientprotocol.model.v2.EmbeddedResourceResource.TextResourceContents ->
            ContentBlockDto(type = "resource", uri = res.uri, mimeType = res.mimeType, text = res.text)
        is com.agentclientprotocol.model.v2.EmbeddedResourceResource.BlobResourceContents ->
            ContentBlockDto(type = "resource", uri = res.uri, mimeType = res.mimeType, data = res.blob)
    }
    is V2ContentBlock.Unknown -> ContentBlockDto(type = type, raw = rawJson)
}

fun V1ContentBlock.toDto(): ContentBlockDto = when (this) {
    is V1ContentBlock.Text -> ContentBlockDto(type = "text", text = text)
    is V1ContentBlock.Image -> ContentBlockDto(type = "image", mimeType = mimeType, data = data, uri = uri)
    is V1ContentBlock.Audio -> ContentBlockDto(type = "audio", mimeType = mimeType, data = data)
    is V1ContentBlock.ResourceLink -> ContentBlockDto(
        type = "resource_link",
        uri = uri,
        name = name,
        title = title,
        description = description,
        mimeType = mimeType,
    )
    is V1ContentBlock.Resource -> when (val res = resource) {
        is com.agentclientprotocol.model.EmbeddedResourceResource.TextResourceContents ->
            ContentBlockDto(type = "resource", uri = res.uri, mimeType = res.mimeType, text = res.text)
        is com.agentclientprotocol.model.EmbeddedResourceResource.BlobResourceContents ->
            ContentBlockDto(type = "resource", uri = res.uri, mimeType = res.mimeType, data = res.blob)
    }
}

fun V2ToolCallContent.toDto(): ToolCallContentDto = when (this) {
    is V2ToolCallContent.Content -> ToolCallContentDto(type = "content", content = content.toDto())
    is V2ToolCallContent.Diff -> ToolCallContentDto(
        type = "diff",
        diffPatch = patch?.diff,
        diffChanges = changes.map { ch ->
            when (val op = ch.operation) {
                is DiffChangeOperation.Add -> DiffChangeDto("add", path = op.path, fileType = ch.fileType?.value)
                is DiffChangeOperation.Delete -> DiffChangeDto("delete", path = op.path, fileType = ch.fileType?.value)
                is DiffChangeOperation.Modify -> DiffChangeDto("modify", path = op.path, fileType = ch.fileType?.value)
                is DiffChangeOperation.Move -> DiffChangeDto("move", path = op.path, oldPath = op.oldPath, fileType = ch.fileType?.value)
                is DiffChangeOperation.Copy -> DiffChangeDto("copy", path = op.path, oldPath = op.oldPath, fileType = ch.fileType?.value)
                is DiffChangeOperation.Unknown -> DiffChangeDto(op.operation, fileType = ch.fileType?.value)
            }
        },
    )
    is V2ToolCallContent.Terminal -> ToolCallContentDto(type = "terminal", terminalId = terminalId.value)
    is V2ToolCallContent.Unknown -> ToolCallContentDto(type = type, raw = rawJson)
}

fun V1ToolCallContent.toDto(): ToolCallContentDto = when (this) {
    is V1ToolCallContent.Content -> ToolCallContentDto(type = "content", content = content.toDto())
    is V1ToolCallContent.Diff -> ToolCallContentDto(
        type = "diff",
        diffPath = path,
        oldText = oldText,
        newText = newText,
    )
    is V1ToolCallContent.Terminal -> ToolCallContentDto(type = "terminal", terminalId = terminalId)
    else -> ToolCallContentDto(type = "unknown")
}

fun V2SessionConfigOption.toDto(): SessionConfigOptionDto = when (val k = kind) {
    is SessionConfigKind.Select -> {
        val opts = when (val o = k.options) {
            is V2SelectOptions.Ungrouped -> o.options.map {
                SelectOptionDto(it.value.value, it.name, it.description)
            }
            is V2SelectOptions.Grouped -> o.groups.flatMap { g ->
                g.options.map { SelectOptionDto(it.value.value, it.name, it.description, group = g.name) }
            }
        }
        SessionConfigOptionDto(
            id = configId.value,
            name = name,
            description = description,
            category = category?.value,
            type = "select",
            currentValue = k.currentValue.value,
            options = opts,
        )
    }
    is SessionConfigKind.Boolean -> SessionConfigOptionDto(
        id = configId.value,
        name = name,
        description = description,
        category = category?.value,
        type = "boolean",
        currentBoolean = k.currentValue,
    )
    is SessionConfigKind.Unknown -> SessionConfigOptionDto(
        id = configId.value,
        name = name,
        description = description,
        category = category?.value,
        type = k.type,
    )
}

fun V1SessionConfigOption.toDto(): SessionConfigOptionDto = when (this) {
    is V1SessionConfigOption.Select -> {
        val opts = when (val o = options) {
            is V1SelectOptions.Flat -> o.options.map {
                SelectOptionDto(it.value.value, it.name, it.description)
            }
            is V1SelectOptions.Grouped -> o.groups.flatMap { g ->
                g.options.map { SelectOptionDto(it.value.value, it.name, it.description, group = g.name) }
            }
        }
        SessionConfigOptionDto(
            id = id.value,
            name = name,
            description = description,
            category = category?.toString()?.lowercase(),
            type = "select",
            currentValue = currentValue.value,
            options = opts,
        )
    }
    is V1SessionConfigOption.BooleanOption -> SessionConfigOptionDto(
        id = id.value,
        name = name,
        description = description,
        category = category?.toString()?.lowercase(),
        type = "boolean",
        currentBoolean = currentValue,
    )
}
