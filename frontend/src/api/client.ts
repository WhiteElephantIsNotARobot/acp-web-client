import type {
  AgentConfig,
  AppDataStore,
  AppSettings,
  AuthStatusDto,
  ConnectionSnapshotDto,
  ContentBlockDto,
  McpServerConfig,
  PendingElicitationDto,
  PendingPermissionDto,
  ProviderDto,
  RemoteSessionInfoDto,
  SessionStateDto,
  WorkspaceConfig,
  WsEnvelope,
} from './types';

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    headers: {
      'Content-Type': 'application/json',
      ...(init?.headers ?? {}),
    },
    ...init,
  });
  if (!res.ok) {
    let msg = `HTTP ${res.status}`;
    try {
      const data = (await res.json()) as { error?: string };
      if (data?.error) msg = data.error;
    } catch {
      const txt = await res.text().catch(() => '');
      if (txt) msg = txt;
    }
    throw new Error(msg);
  }
  if (res.status === 204) return undefined as T;
  return (await res.json()) as T;
}

export const api = {
  // Config
  getConfig: () => request<AppDataStore>('/api/config'),
  updateSettings: (settings: AppSettings) =>
    request<AppSettings>('/api/config/settings', { method: 'PUT', body: JSON.stringify(settings) }),

  // Agents config
  createAgent: (agent: Omit<AgentConfig, 'id'> & { id?: string }) =>
    request<AgentConfig>('/api/config/agents', { method: 'POST', body: JSON.stringify(agent) }),
  updateAgent: (id: string, agent: AgentConfig) =>
    request<AgentConfig>(`/api/config/agents/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(agent),
    }),
  deleteAgent: (id: string) =>
    request<void>(`/api/config/agents/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  // MCP config
  createMcp: (server: Omit<McpServerConfig, 'id'> & { id?: string }) =>
    request<McpServerConfig>('/api/config/mcp', { method: 'POST', body: JSON.stringify(server) }),
  updateMcp: (id: string, server: McpServerConfig) =>
    request<McpServerConfig>(`/api/config/mcp/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(server),
    }),
  deleteMcp: (id: string) =>
    request<void>(`/api/config/mcp/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  // Workspaces config
  createWorkspace: (ws: Omit<WorkspaceConfig, 'id'> & { id?: string }) =>
    request<WorkspaceConfig>('/api/config/workspaces', { method: 'POST', body: JSON.stringify(ws) }),
  updateWorkspace: (id: string, ws: WorkspaceConfig) =>
    request<WorkspaceConfig>(`/api/config/workspaces/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(ws),
    }),
  deleteWorkspace: (id: string) =>
    request<void>(`/api/config/workspaces/${encodeURIComponent(id)}`, { method: 'DELETE' }),

  // Connections
  listConnections: () => request<ConnectionSnapshotDto[]>('/api/connections'),
  listActiveSessions: () => request<SessionStateDto[]>('/api/connections/sessions/active'),
  listPendingPermissions: () => request<PendingPermissionDto[]>('/api/connections/pending/permissions'),
  listPendingElicitations: () => request<PendingElicitationDto[]>('/api/connections/pending/elicitations'),

  connectAgent: (agentId: string) =>
    request<ConnectionSnapshotDto>(`/api/connections/${encodeURIComponent(agentId)}/connect`, { method: 'POST' }),
  disconnectAgent: (agentId: string) =>
    request<ConnectionSnapshotDto>(`/api/connections/${encodeURIComponent(agentId)}/disconnect`, { method: 'POST' }),

  // Auth
  login: (agentId: string, methodId: string) =>
    request<AuthStatusDto>(`/api/connections/${encodeURIComponent(agentId)}/auth/login`, {
      method: 'POST',
      body: JSON.stringify({ methodId }),
    }),
  logout: (agentId: string) =>
    request<AuthStatusDto>(`/api/connections/${encodeURIComponent(agentId)}/auth/logout`, { method: 'POST' }),
  getAuthStatus: (agentId: string) =>
    request<AuthStatusDto>(`/api/connections/${encodeURIComponent(agentId)}/auth/status`),

  // Providers
  listProviders: (agentId: string) =>
    request<ProviderDto[]>(`/api/connections/${encodeURIComponent(agentId)}/providers`),
  setProvider: (
    agentId: string,
    body: { id: string; apiType: string; baseUrl: string; headers: Record<string, string> },
  ) =>
    request<{ ok: boolean }>(`/api/connections/${encodeURIComponent(agentId)}/providers`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  disableProvider: (agentId: string, providerId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/providers/${encodeURIComponent(providerId)}/disable`,
      { method: 'POST' },
    ),

  // Sessions
  listRemoteSessions: (agentId: string, cwd?: string) => {
    const q = cwd ? `?cwd=${encodeURIComponent(cwd)}` : '';
    return request<RemoteSessionInfoDto[]>(`/api/connections/${encodeURIComponent(agentId)}/sessions${q}`);
  },
  createSession: (
    agentId: string,
    body: { workspaceId?: string; cwd?: string; additionalDirectories?: string[]; mcpServerIds?: string[] } = {},
  ) =>
    request<SessionStateDto>(`/api/connections/${encodeURIComponent(agentId)}/sessions`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  loadV1Session: (agentId: string, sessionId: string, workspaceId?: string) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/load`,
      { method: 'POST', body: JSON.stringify({ workspaceId }) },
    ),
  resumeSession: (
    agentId: string,
    sessionId: string,
    opts: { workspaceId?: string; replayFrom?: string } = {},
  ) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/resume`,
      { method: 'POST', body: JSON.stringify(opts) },
    ),
  forkSession: (agentId: string, sessionId: string, workspaceId?: string) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/fork`,
      { method: 'POST', body: JSON.stringify({ workspaceId }) },
    ),
  closeSession: (agentId: string, sessionId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/close`,
      { method: 'POST' },
    ),
  deleteSession: (agentId: string, sessionId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}`,
      { method: 'DELETE' },
    ),
  setSessionTitle: (agentId: string, sessionId: string, title: string) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/title`,
      { method: 'POST', body: JSON.stringify({ title }) },
    ),
  setConfigOption: (
    agentId: string,
    sessionId: string,
    body: { configId: string; value?: string; boolValue?: boolean },
  ) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/config`,
      { method: 'POST', body: JSON.stringify(body) },
    ),
  setV1Mode: (agentId: string, sessionId: string, modeId: string) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/mode`,
      { method: 'POST', body: JSON.stringify({ modeId }) },
    ),
  setV1Model: (agentId: string, sessionId: string, modelId: string) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/model`,
      { method: 'POST', body: JSON.stringify({ modelId }) },
    ),
  sendPrompt: (agentId: string, sessionId: string, blocks: ContentBlockDto[]) =>
    request<SessionStateDto>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/prompt`,
      { method: 'POST', body: JSON.stringify({ blocks }) },
    ),
  cancelSession: (agentId: string, sessionId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/cancel`,
      { method: 'POST' },
    ),
  cancelToolCall: (agentId: string, sessionId: string, toolCallId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/tool-calls/${encodeURIComponent(toolCallId)}/cancel`,
      { method: 'POST' },
    ),
  cancelTerminal: (agentId: string, sessionId: string, terminalId: string) =>
    request<{ ok: boolean }>(
      `/api/connections/${encodeURIComponent(agentId)}/sessions/${encodeURIComponent(sessionId)}/terminals/${encodeURIComponent(terminalId)}/cancel`,
      { method: 'POST' },
    ),

  // Permissions & Elicitations
  resolvePermission: (requestId: string, outcome: 'selected' | 'cancelled', optionId?: string) =>
    request<{ ok: boolean }>(`/api/connections/permissions/${encodeURIComponent(requestId)}`, {
      method: 'POST',
      body: JSON.stringify({ outcome, optionId }),
    }),
  resolveElicitation: (
    requestId: string,
    action: 'accept' | 'decline' | 'cancel',
    content?: Record<string, unknown>,
  ) =>
    request<{ ok: boolean }>(`/api/connections/elicitations/${encodeURIComponent(requestId)}`, {
      method: 'POST',
      body: JSON.stringify({ action, content }),
    }),
};

export function connectEventStream(
  onEnvelope: (env: WsEnvelope) => void,
  onStatusChange?: (connected: boolean) => void,
): () => void {
  let ws: WebSocket | null = null;
  let closed = false;
  let retryDelay = 1000;
  let timer: number | undefined;

  const open = () => {
    if (closed) return;
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
    ws = new WebSocket(`${proto}//${window.location.host}/ws`);
    ws.onopen = () => {
      retryDelay = 1000;
      onStatusChange?.(true);
    };
    ws.onmessage = (ev) => {
      try {
        const env = JSON.parse(ev.data as string) as WsEnvelope;
        onEnvelope(env);
      } catch {
        // ignore malformed frames
      }
    };
    ws.onclose = () => {
      onStatusChange?.(false);
      if (!closed) {
        timer = window.setTimeout(open, retryDelay);
        retryDelay = Math.min(retryDelay * 1.5, 10000);
      }
    };
    ws.onerror = () => {
      ws?.close();
    };
  };

  open();

  return () => {
    closed = true;
    if (timer !== undefined) window.clearTimeout(timer);
    ws?.close();
  };
}
