export type ProtocolPreference = 'AUTO' | 'V2' | 'V1';
export type AgentTransportType = 'STDIO' | 'WEBSOCKET' | 'DEMO_V2' | 'DEMO_V1';
export type McpTransportType = 'STDIO' | 'HTTP' | 'SSE';
export type ThemeMode = 'SYSTEM' | 'LIGHT' | 'DARK';
export type ConnectionStatus = 'DISCONNECTED' | 'CONNECTING' | 'CONNECTED' | 'ERROR';

export interface EnvVarEntry {
  name: string;
  value: string;
}

export interface HttpHeaderEntry {
  name: string;
  value: string;
}

export interface AgentConfig {
  id: string;
  name: string;
  description: string;
  transport: AgentTransportType;
  protocolPreference: ProtocolPreference;
  command: string;
  args: string[];
  cwd: string | null;
  env: EnvVarEntry[];
  url: string;
  headers: HttpHeaderEntry[];
  autoConnect: boolean;
}

export interface McpServerConfig {
  id: string;
  name: string;
  transport: McpTransportType;
  enabled: boolean;
  command: string;
  args: string[];
  env: EnvVarEntry[];
  url: string;
  headers: HttpHeaderEntry[];
}

export interface WorkspaceConfig {
  id: string;
  name: string;
  cwd: string;
  additionalDirectories: string[];
  defaultAgentId: string | null;
  mcpServerIds: string[];
}

export interface AppSettings {
  language: string;
  themeMode: ThemeMode;
  seedColor: string;
  defaultProtocolPreference: ProtocolPreference;
  requestTimeoutSeconds: number;
  enableElicitationForm: boolean;
  enableElicitationUrl: boolean;
  activeWorkspaceId: string | null;
}

export interface AppDataStore {
  settings: AppSettings;
  agents: AgentConfig[];
  mcpServers: McpServerConfig[];
  workspaces: WorkspaceConfig[];
}

export interface ImplementationDto {
  name: string;
  version: string;
  title?: string | null;
}

export interface CapabilitiesDto {
  protocolVersion: number;
  supportsSessionList: boolean;
  supportsSessionLoad: boolean;
  supportsSessionResume: boolean;
  supportsSessionFork: boolean;
  supportsSessionClose: boolean;
  supportsSessionDelete: boolean;
  supportsAdditionalDirectories: boolean;
  supportsPromptImage: boolean;
  supportsPromptAudio: boolean;
  supportsPromptEmbeddedContext: boolean;
  supportsMcpStdio: boolean;
  supportsMcpHttp: boolean;
  supportsMcpSse: boolean;
  supportsAuthStatus: boolean;
  supportsAuthLogout: boolean;
  supportsProviders: boolean;
  supportsSubagents: boolean;
  raw?: unknown;
}

export interface AuthMethodDto {
  id: string;
  name: string;
  description?: string | null;
  type: string;
  envVars: string[];
}

export interface AuthAccountInfo {
  id?: string | null;
  label?: string | null;
  active?: boolean | null;
}

export interface AuthStatusDto {
  state: string;
  authenticated?: boolean | null;
  message?: string | null;
  accounts: AuthAccountInfo[];
}

export interface ProviderDto {
  id: string;
  name?: string | null;
  apiType?: string | null;
  baseUrl?: string | null;
  enabled: boolean;
  required: boolean;
  raw?: unknown;
}

export interface RemoteSessionInfoDto {
  sessionId: string;
  cwd?: string | null;
  title?: string | null;
  updatedAt?: string | null;
}

export interface ContentBlockDto {
  type: 'text' | 'image' | 'audio' | 'resource_link' | 'resource' | string;
  text?: string | null;
  mimeType?: string | null;
  data?: string | null;
  uri?: string | null;
  name?: string | null;
  title?: string | null;
  description?: string | null;
  raw?: unknown;
}

export interface MessageDto {
  id: string;
  role: 'user' | 'agent' | 'thought' | string;
  blocks: ContentBlockDto[];
  timestamp: number;
}

export interface DiffChangeDto {
  operation: string;
  path?: string | null;
  oldPath?: string | null;
  fileType?: string | null;
}

export interface ToolCallContentDto {
  type: 'content' | 'diff' | 'terminal' | string;
  content?: ContentBlockDto | null;
  diffPath?: string | null;
  oldText?: string | null;
  newText?: string | null;
  diffPatch?: string | null;
  diffChanges: DiffChangeDto[];
  terminalId?: string | null;
  raw?: unknown;
}

export interface ToolCallLocationDto {
  path: string;
  line?: number | null;
}

export interface ToolCallDto {
  toolCallId: string;
  title?: string | null;
  name?: string | null;
  kind?: string | null;
  status: string;
  content: ToolCallContentDto[];
  locations: ToolCallLocationDto[];
  rawInput?: unknown;
  rawOutput?: unknown;
  cancellable: boolean;
}

export interface TerminalDto {
  terminalId: string;
  command?: string | null;
  cwd?: string | null;
  output: string;
  exited: boolean;
  exitCode?: number | null;
  signal?: string | null;
  cancellable: boolean;
}

export interface PlanEntryDto {
  content: string;
  priority: string;
  status: string;
}

export interface PlanDto {
  planId: string;
  type: 'items' | 'markdown' | 'file' | string;
  entries: PlanEntryDto[];
  markdown?: string | null;
  uri?: string | null;
}

export interface AvailableCommandDto {
  name: string;
  description: string;
  inputHint?: string | null;
}

export interface SelectOptionDto {
  value: string;
  name: string;
  description?: string | null;
  group?: string | null;
}

export interface SessionConfigOptionDto {
  id: string;
  name: string;
  description?: string | null;
  category?: string | null;
  type: 'select' | 'boolean' | string;
  currentValue?: string | null;
  currentBoolean?: boolean | null;
  options: SelectOptionDto[];
}

export interface SessionModeDto {
  id: string;
  name: string;
  description?: string | null;
}

export interface ModelInfoDto {
  id: string;
  name: string;
  description?: string | null;
}

export interface UsageDto {
  used?: number | null;
  size?: number | null;
  inputTokens?: number | null;
  outputTokens?: number | null;
  totalTokens?: number | null;
  costAmount?: number | null;
  costCurrency?: string | null;
}

export interface NoticeDto {
  id: string;
  severity: 'info' | 'warning' | 'error' | string;
  title: string;
  description?: string | null;
  timestamp: number;
}

export interface CompactionDto {
  compactionId: string;
  status: string;
  summary: ContentBlockDto[];
  error?: string | null;
}

export interface SubagentDto {
  sessionId: string;
  parentSessionId: string;
  title?: string | null;
  status: string;
  canCancel: boolean;
}

export interface PermissionOptionDto {
  optionId: string;
  name: string;
  kind: string;
}

export interface PendingPermissionDto {
  requestId: string;
  agentId: string;
  sessionId: string;
  protocolVersion: number;
  title: string;
  description?: string | null;
  subjectType: string;
  toolCall?: ToolCallDto | null;
  command?: string | null;
  cwd?: string | null;
  options: PermissionOptionDto[];
}

export interface ElicitationFieldDto {
  name: string;
  type: 'string' | 'number' | 'integer' | 'boolean' | 'array' | string;
  title?: string | null;
  description?: string | null;
  required: boolean;
  format?: string | null;
  defaultValue?: unknown;
  enumOptions: SelectOptionDto[];
  minLength?: number | null;
  maxLength?: number | null;
  pattern?: string | null;
  minimum?: number | null;
  maximum?: number | null;
  minItems?: number | null;
  maxItems?: number | null;
}

export interface PendingElicitationDto {
  requestId: string;
  agentId: string;
  sessionId?: string | null;
  toolCallId?: string | null;
  mode: 'form' | 'url' | string;
  message: string;
  elicitationId?: string | null;
  url?: string | null;
  schemaTitle?: string | null;
  schemaDescription?: string | null;
  fields: ElicitationFieldDto[];
}

export interface SessionStateDto {
  sessionId: string;
  agentId: string;
  protocolVersion: number;
  cwd: string;
  title?: string | null;
  state: 'idle' | 'running' | 'requires_action' | string;
  stopReason?: string | null;
  messages: MessageDto[];
  toolCalls: ToolCallDto[];
  terminals: TerminalDto[];
  plans: PlanDto[];
  availableCommands: AvailableCommandDto[];
  configOptions: SessionConfigOptionDto[];
  modes: SessionModeDto[];
  currentModeId?: string | null;
  models: ModelInfoDto[];
  currentModelId?: string | null;
  usage?: UsageDto | null;
  notices: NoticeDto[];
  compactions: CompactionDto[];
  subagents: SubagentDto[];
}

export interface ConnectionSnapshotDto {
  agentId: string;
  status: ConnectionStatus;
  protocolVersion?: number | null;
  implementation?: ImplementationDto | null;
  capabilities?: CapabilitiesDto | null;
  authMethods: AuthMethodDto[];
  authStatus?: AuthStatusDto | null;
  lastError?: string | null;
  activeSessionIds: string[];
}

export interface WsEnvelope {
  type:
    | 'connection_updated'
    | 'session_updated'
    | 'permission_requested'
    | 'permission_resolved'
    | 'elicitation_requested'
    | 'elicitation_resolved'
    | 'auth_status_updated'
    | 'error'
    | string;
  agentId?: string | null;
  sessionId?: string | null;
  connection?: ConnectionSnapshotDto | null;
  session?: SessionStateDto | null;
  permission?: PendingPermissionDto | null;
  resolvedPermissionId?: string | null;
  elicitation?: PendingElicitationDto | null;
  resolvedElicitationId?: string | null;
  authStatus?: AuthStatusDto | null;
  error?: string | null;
}
