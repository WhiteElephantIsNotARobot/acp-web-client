import { api, connectEventStream } from '../api/client';
import type {
  AgentConfig,
  AppDataStore,
  AppSettings,
  ConnectionSnapshotDto,
  McpServerConfig,
  PendingElicitationDto,
  PendingPermissionDto,
  ProviderDto,
  RemoteSessionInfoDto,
  SessionStateDto,
  WorkspaceConfig,
  WsEnvelope,
} from '../api/types';
import { i18n } from '../i18n';
import { applyMaterialTheme } from '../theme/theme';

export type NavTab = 'chat' | 'agents' | 'mcp' | 'workspaces' | 'settings';

export interface ToastItem {
  id: number;
  message: string;
  kind: 'info' | 'error';
}

export interface AppState {
  ready: boolean;
  wsConnected: boolean;
  activeTab: NavTab;
  config: AppDataStore;
  connections: Record<string, ConnectionSnapshotDto>;
  sessions: Record<string, SessionStateDto>; // key: `${agentId}::${sessionId}`
  remoteSessions: Record<string, RemoteSessionInfoDto[]>; // key: agentId
  providers: Record<string, ProviderDto[]>; // key: agentId
  activeSessionKey: string | null;
  pendingPermissions: PendingPermissionDto[];
  pendingElicitations: PendingElicitationDto[];
  toasts: ToastItem[];
}

type Listener = () => void;

export function sessionKey(agentId: string, sessionId: string): string {
  return `${agentId}::${sessionId}`;
}

class Store {
  state: AppState = {
    ready: false,
    wsConnected: false,
    activeTab: 'chat',
    config: {
      settings: {
        language: 'en',
        themeMode: 'SYSTEM',
        seedColor: '#6750A4',
        defaultProtocolPreference: 'AUTO',
        requestTimeoutSeconds: 120,
        enableElicitationForm: true,
        enableElicitationUrl: true,
        activeWorkspaceId: null,
      },
      agents: [],
      mcpServers: [],
      workspaces: [],
    },
    connections: {},
    sessions: {},
    remoteSessions: {},
    providers: {},
    activeSessionKey: null,
    pendingPermissions: [],
    pendingElicitations: [],
    toasts: [],
  };

  private listeners = new Set<Listener>();
  private toastSeq = 1;
  private stopWs: (() => void) | null = null;

  subscribe(fn: Listener): () => void {
    this.listeners.add(fn);
    return () => this.listeners.delete(fn);
  }

  private emit(): void {
    this.listeners.forEach((fn) => fn());
  }

  notify(message: string, kind: 'info' | 'error' = 'info'): void {
    const id = this.toastSeq++;
    this.state = {
      ...this.state,
      toasts: [...this.state.toasts, { id, message, kind }],
    };
    this.emit();
    window.setTimeout(() => {
      this.state = {
        ...this.state,
        toasts: this.state.toasts.filter((item) => item.id !== id),
      };
      this.emit();
    }, 4500);
  }

  setTab(tab: NavTab): void {
    if (this.state.activeTab === tab) return;
    this.state = { ...this.state, activeTab: tab };
    this.emit();
  }

  setActiveSession(agentId: string | null, sessionId: string | null): void {
    const key = agentId && sessionId ? sessionKey(agentId, sessionId) : null;
    this.state = { ...this.state, activeSessionKey: key };
    this.emit();
  }

  getActiveSession(): SessionStateDto | null {
    if (!this.state.activeSessionKey) return null;
    return this.state.sessions[this.state.activeSessionKey] ?? null;
  }

  getActiveWorkspace(): WorkspaceConfig | null {
    const id = this.state.config.settings.activeWorkspaceId;
    return (
      this.state.config.workspaces.find((w) => w.id === id) ??
      this.state.config.workspaces[0] ??
      null
    );
  }

  async bootstrap(): Promise<void> {
    try {
      const [config, conns, sessions, perms, elics] = await Promise.all([
        api.getConfig(),
        api.listConnections(),
        api.listActiveSessions(),
        api.listPendingPermissions(),
        api.listPendingElicitations(),
      ]);

      const connMap: Record<string, ConnectionSnapshotDto> = {};
      for (const c of conns) connMap[c.agentId] = c;

      const sessMap: Record<string, SessionStateDto> = {};
      for (const s of sessions) sessMap[sessionKey(s.agentId, s.sessionId)] = s;

      this.state = {
        ...this.state,
        ready: true,
        config,
        connections: connMap,
        sessions: sessMap,
        activeSessionKey: Object.keys(sessMap)[0] ?? null,
        pendingPermissions: perms,
        pendingElicitations: elics,
      };

      i18n.initFromBrowserOrStorage(config.settings.language);
      applyMaterialTheme(config.settings.seedColor, config.settings.themeMode);
      this.emit();

      // Re-apply theme if OS color scheme changes in SYSTEM mode
      window.matchMedia?.('(prefers-color-scheme: dark)').addEventListener('change', () => {
        if (this.state.config.settings.themeMode === 'SYSTEM') {
          applyMaterialTheme(this.state.config.settings.seedColor, 'SYSTEM');
        }
      });

      this.stopWs?.();
      this.stopWs = connectEventStream(
        (env) => this.handleWsEvent(env),
        (connected) => {
          this.state = { ...this.state, wsConnected: connected };
          this.emit();
        },
      );
    } catch (e) {
      this.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  }

  private handleWsEvent(env: WsEnvelope): void {
    switch (env.type) {
      case 'connection_updated': {
        if (env.connection) {
          const nextConnections = {
            ...this.state.connections,
            [env.connection.agentId]: env.connection,
          };
          // Remove sessions that are no longer active on this connection
          const activeSet = new Set(env.connection.activeSessionIds);
          const nextSessions: Record<string, SessionStateDto> = {};
          for (const [k, s] of Object.entries(this.state.sessions)) {
            if (s.agentId !== env.connection.agentId || activeSet.has(s.sessionId)) {
              nextSessions[k] = s;
            }
          }
          const activeKey =
            this.state.activeSessionKey && nextSessions[this.state.activeSessionKey]
              ? this.state.activeSessionKey
              : Object.keys(nextSessions)[0] ?? null;
          this.state = {
            ...this.state,
            connections: nextConnections,
            sessions: nextSessions,
            activeSessionKey: activeKey,
          };
          this.emit();
        }
        break;
      }
      case 'session_updated': {
        if (env.session) {
          const k = sessionKey(env.session.agentId, env.session.sessionId);
          this.state = {
            ...this.state,
            sessions: { ...this.state.sessions, [k]: env.session },
          };
          this.emit();
        }
        break;
      }
      case 'permission_requested': {
        if (env.permission) {
          const exists = this.state.pendingPermissions.some((p) => p.requestId === env.permission!.requestId);
          if (!exists) {
            this.state = {
              ...this.state,
              pendingPermissions: [...this.state.pendingPermissions, env.permission],
            };
            this.emit();
          }
        }
        break;
      }
      case 'permission_resolved': {
        if (env.resolvedPermissionId) {
          this.state = {
            ...this.state,
            pendingPermissions: this.state.pendingPermissions.filter(
              (p) => p.requestId !== env.resolvedPermissionId,
            ),
          };
          this.emit();
        }
        break;
      }
      case 'elicitation_requested': {
        if (env.elicitation) {
          const exists = this.state.pendingElicitations.some((e) => e.requestId === env.elicitation!.requestId);
          if (!exists) {
            this.state = {
              ...this.state,
              pendingElicitations: [...this.state.pendingElicitations, env.elicitation],
            };
            this.emit();
          }
        }
        break;
      }
      case 'elicitation_resolved': {
        if (env.resolvedElicitationId) {
          this.state = {
            ...this.state,
            pendingElicitations: this.state.pendingElicitations.filter(
              (e) =>
                e.requestId !== env.resolvedElicitationId &&
                e.elicitationId !== env.resolvedElicitationId,
            ),
          };
          this.emit();
        }
        break;
      }
      case 'auth_status_updated': {
        if (env.agentId && env.authStatus) {
          const prev = this.state.connections[env.agentId];
          if (prev) {
            this.state = {
              ...this.state,
              connections: {
                ...this.state.connections,
                [env.agentId]: { ...prev, authStatus: env.authStatus },
              },
            };
            this.emit();
          }
        }
        break;
      }
      case 'error': {
        if (env.error) {
          this.notify(env.error, 'error');
        }
        break;
      }
    }
  }

  async refreshConfig(): Promise<void> {
    const config = await api.getConfig();
    this.state = { ...this.state, config };
    this.emit();
  }

  async saveSettings(settings: AppSettings): Promise<void> {
    const saved = await api.updateSettings(settings);
    this.state = {
      ...this.state,
      config: { ...this.state.config, settings: saved },
    };
    i18n.setLocale(saved.language);
    applyMaterialTheme(saved.seedColor, saved.themeMode);
    this.emit();
  }

  async saveAgent(agent: Omit<AgentConfig, 'id'> & { id?: string }): Promise<void> {
    if (agent.id) {
      await api.updateAgent(agent.id, agent as AgentConfig);
    } else {
      await api.createAgent(agent);
    }
    await this.refreshConfig();
  }

  async deleteAgent(id: string): Promise<void> {
    await api.deleteAgent(id);
    await this.refreshConfig();
  }

  async saveMcp(server: Omit<McpServerConfig, 'id'> & { id?: string }): Promise<void> {
    if (server.id) {
      await api.updateMcp(server.id, server as McpServerConfig);
    } else {
      await api.createMcp(server);
    }
    await this.refreshConfig();
  }

  async deleteMcp(id: string): Promise<void> {
    await api.deleteMcp(id);
    await this.refreshConfig();
  }

  async saveWorkspace(ws: Omit<WorkspaceConfig, 'id'> & { id?: string }): Promise<void> {
    if (ws.id) {
      await api.updateWorkspace(ws.id, ws as WorkspaceConfig);
    } else {
      await api.createWorkspace(ws);
    }
    await this.refreshConfig();
  }

  async deleteWorkspace(id: string): Promise<void> {
    await api.deleteWorkspace(id);
    await this.refreshConfig();
  }

  async connectAgent(agentId: string): Promise<ConnectionSnapshotDto> {
    const snap = await api.connectAgent(agentId);
    this.state = {
      ...this.state,
      connections: { ...this.state.connections, [agentId]: snap },
    };
    this.emit();
    return snap;
  }

  async disconnectAgent(agentId: string): Promise<void> {
    const snap = await api.disconnectAgent(agentId);
    this.state = {
      ...this.state,
      connections: { ...this.state.connections, [agentId]: snap },
    };
    this.emit();
  }

  async loadRemoteSessions(agentId: string): Promise<void> {
    try {
      const list = await api.listRemoteSessions(agentId);
      this.state = {
        ...this.state,
        remoteSessions: { ...this.state.remoteSessions, [agentId]: list },
      };
      this.emit();
    } catch (e) {
      this.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  }

  async loadProviders(agentId: string): Promise<void> {
    try {
      const list = await api.listProviders(agentId);
      this.state = {
        ...this.state,
        providers: { ...this.state.providers, [agentId]: list },
      };
      this.emit();
    } catch (e) {
      this.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  }

  async createSession(agentId: string): Promise<SessionStateDto> {
    const ws = this.getActiveWorkspace();
    const sess = await api.createSession(agentId, { workspaceId: ws?.id });
    const k = sessionKey(sess.agentId, sess.sessionId);
    this.state = {
      ...this.state,
      sessions: { ...this.state.sessions, [k]: sess },
      activeSessionKey: k,
      activeTab: 'chat',
    };
    this.emit();
    return sess;
  }
}

export const store = new Store();
