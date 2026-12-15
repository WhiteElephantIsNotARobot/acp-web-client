package com.acpclient.acp

import com.agentclientprotocol.model.AcpMethod
import com.agentclientprotocol.model.AcpNotification
import com.agentclientprotocol.model.AcpRequest
import com.agentclientprotocol.model.AcpResponse
import com.agentclientprotocol.model.AcpWithSessionId
import com.agentclientprotocol.model.SessionId
import com.agentclientprotocol.model.ToolCallId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * Additional ACP v1/v2 methods defined by the official ACP specification
 * (`schema/v1/meta.json` and `schema/v2/meta.json`) that are not yet wrapped as
 * high-level methods on `Client` in kotlin-sdk 0.36.0.
 */

@Serializable
data class SetSessionTitleRequest(
    override val sessionId: SessionId,
    val title: String,
    override val _meta: JsonElement? = null,
) : AcpRequest, AcpWithSessionId

@Serializable
data class SetSessionTitleResponse(
    val title: String,
    override val _meta: JsonElement? = null,
) : AcpResponse

@Serializable
data class CancelToolCallRequest(
    override val sessionId: SessionId,
    val toolCallId: ToolCallId,
    override val _meta: JsonElement? = null,
) : AcpRequest, AcpWithSessionId

@Serializable
data class CancelToolCallResponse(
    override val _meta: JsonElement? = null,
) : AcpResponse

@Serializable
data class CancelTerminalRequest(
    override val sessionId: SessionId,
    val terminalId: String,
    override val _meta: JsonElement? = null,
) : AcpRequest, AcpWithSessionId

@Serializable
data class CancelTerminalResponse(
    override val _meta: JsonElement? = null,
) : AcpResponse

@Serializable
data class AuthAccountInfo(
    val id: String? = null,
    val label: String? = null,
    val email: String? = null,
    val active: Boolean = false,
    val _meta: JsonElement? = null,
)

@Serializable
data class AuthStatusUpdateNotification(
    val state: String,
    val accounts: List<AuthAccountInfo> = emptyList(),
    override val _meta: JsonElement? = null,
) : AcpNotification

object ExtraAcpMethods {
    object SessionSetTitle : AcpMethod.AcpSessionRequestResponseMethod<SetSessionTitleRequest, SetSessionTitleResponse>(
        method = "session/set_title",
        requestSerializer = SetSessionTitleRequest.serializer(),
        responseSerializer = SetSessionTitleResponse.serializer(),
    )

    object ToolCallCancel : AcpMethod.AcpSessionRequestResponseMethod<CancelToolCallRequest, CancelToolCallResponse>(
        method = "tool_call/cancel",
        requestSerializer = CancelToolCallRequest.serializer(),
        responseSerializer = CancelToolCallResponse.serializer(),
    )

    object TerminalCancel : AcpMethod.AcpSessionRequestResponseMethod<CancelTerminalRequest, CancelTerminalResponse>(
        method = "terminal/cancel",
        requestSerializer = CancelTerminalRequest.serializer(),
        responseSerializer = CancelTerminalResponse.serializer(),
    )

    object AuthStatusUpdate : AcpMethod.AcpNotificationMethod<AuthStatusUpdateNotification>(
        method = "auth/status_update",
        serializer = AuthStatusUpdateNotification.serializer(),
    )
}
