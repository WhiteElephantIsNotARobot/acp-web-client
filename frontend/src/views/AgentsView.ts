import { api } from '../api/client';
import type { AgentConfig, AgentTransportType, CapabilitiesDto, ProtocolPreference } from '../api/types';
import { t } from '../i18n';
import { store } from '../state/store';
import { escapeHtml } from '../utils/markdown';

let editingAgent: Partial<AgentConfig> | null = null;
let providerModalAgentId: string | null = null;

function parseKeyValues(text: string, sep: '=' | ':'): { name: string; value: string }[] {
  return text
    .split('\n')
    .map((l) => l.trim())
    .filter(Boolean)
    .map((line) => {
      const idx = line.indexOf(sep);
      if (idx < 0) return { name: line, value: '' };
      return { name: line.slice(0, idx).trim(), value: line.slice(idx + 1).trim() };
    });
}

function formatKeyValues(entries: { name: string; value: string }[], sep: '=' | ':'): string {
  return entries.map((e) => `${e.name}${sep}${sep === ':' ? ' ' : ''}${e.value}`).join('\n');
}

function renderCaps(caps: CapabilitiesDto): string {
  const items: [string, boolean][] = [
    ['session/list', caps.supportsSessionList],
    ['session/load (v1)', caps.supportsSessionLoad],
    ['session/resume', caps.supportsSessionResume],
    ['session/fork', caps.supportsSessionFork],
    ['session/close', caps.supportsSessionClose],
    ['session/delete', caps.supportsSessionDelete],
    ['additionalDirectories', caps.supportsAdditionalDirectories],
    ['prompt:image', caps.supportsPromptImage],
    ['prompt:audio', caps.supportsPromptAudio],
    ['prompt:embeddedContext', caps.supportsPromptEmbeddedContext],
    ['mcp:stdio', caps.supportsMcpStdio],
    ['mcp:http', caps.supportsMcpHttp],
    ['mcp:sse', caps.supportsMcpSse],
    ['auth/status', caps.supportsAuthStatus],
    ['providers/*', caps.supportsProviders],
  ];
  return items
    .filter(([, supported]) => supported)
    .map(([label]) => `<span class="badge secondary mono">${escapeHtml(label)}</span>`)
    .join('');
}

export function renderAgentsView(container: HTMLElement): void {
  const { config, connections, providers } = store.state;
  container.className = 'view-container';

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">${escapeHtml(t('agents.title'))}</h1>
        <p class="page-subtitle">${escapeHtml(t('agents.subtitle'))}</p>
      </div>
      <md-filled-button id="btn-add-agent">
        <md-icon slot="icon">add</md-icon>
        ${escapeHtml(t('agents.add'))}
      </md-filled-button>
    </div>

    <div class="notice-banner" style="margin-bottom:16px">
      <md-icon style="font-size:20px">verified_user</md-icon>
      <div>${escapeHtml(t('agents.noFsTerminalNote'))}</div>
    </div>

    <div class="card-grid">
      ${config.agents
        .map((agent) => {
          const conn = connections[agent.id];
          const status = conn?.status ?? 'DISCONNECTED';
          const isConnected = status === 'CONNECTED';
          const badgeCls =
            status === 'CONNECTED' ? 'success' : status === 'ERROR' ? 'error' : status === 'CONNECTING' ? 'primary' : '';
          const agentProviders = providers[agent.id] ?? [];

          return `
            <div class="md-card">
              <div class="md-card-header">
                <div>
                  <h3 class="md-card-title">${escapeHtml(agent.name)}</h3>
                  <p class="md-card-subtitle">${escapeHtml(agent.description || agent.transport)}</p>
                </div>
                <span class="badge ${badgeCls}">${escapeHtml(status)}</span>
              </div>

              <div class="row">
                <span class="badge mono">${escapeHtml(agent.transport)}</span>
                <span class="badge">pref: ${escapeHtml(agent.protocolPreference)}</span>
                ${conn?.protocolVersion ? `<span class="badge primary">ACP v${conn.protocolVersion}</span>` : ''}
                ${conn?.implementation ? `<span class="badge mono">${escapeHtml(conn.implementation.name)} ${escapeHtml(conn.implementation.version)}</span>` : ''}
              </div>

              ${
                agent.transport === 'STDIO' && agent.command
                  ? `<div class="mono muted">${escapeHtml(agent.command)} ${escapeHtml(agent.args.join(' '))}</div>`
                  : ''
              }
              ${
                agent.transport === 'WEBSOCKET' && agent.url
                  ? `<div class="mono muted">${escapeHtml(agent.url)}</div>`
                  : ''
              }
              ${conn?.lastError ? `<div class="badge error">${escapeHtml(conn.lastError)}</div>` : ''}

              <div class="row">
                ${
                  isConnected
                    ? `
                      <md-filled-tonal-button class="btn-start-chat" data-id="${escapeHtml(agent.id)}">
                        <md-icon slot="icon">chat</md-icon>
                        ${escapeHtml(t('chat.newSession'))}
                      </md-filled-tonal-button>
                      <md-outlined-button class="btn-disconnect-agent" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.disconnect'))}</md-outlined-button>`
                    : `<md-filled-button class="btn-connect-agent" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.connect'))}</md-filled-button>`
                }
                <md-icon-button class="btn-edit-agent" data-id="${escapeHtml(agent.id)}" title="${escapeHtml(t('common.edit'))}"><md-icon>edit</md-icon></md-icon-button>
                <md-icon-button class="btn-delete-agent" data-id="${escapeHtml(agent.id)}" title="${escapeHtml(t('common.delete'))}"><md-icon>delete</md-icon></md-icon-button>
              </div>

              ${
                isConnected && conn?.capabilities
                  ? `
                <md-divider></md-divider>
                <div class="field-label">${escapeHtml(t('agents.capabilities'))}</div>
                <div class="row">${renderCaps(conn.capabilities)}</div>`
                  : ''
              }

              ${
                isConnected && (conn.authMethods.length > 0 || conn.capabilities?.supportsAuthStatus)
                  ? `
                <md-divider></md-divider>
                <div class="row-between">
                  <span class="field-label">${escapeHtml(t('agents.auth'))}</span>
                  ${
                    conn.authStatus
                      ? `<span class="badge ${conn.authStatus.authenticated ? 'success' : 'error'}">${escapeHtml(conn.authStatus.state)}</span>`
                      : ''
                  }
                </div>
                ${conn.authStatus?.message ? `<div class="muted" style="font-size:12.5px">${escapeHtml(conn.authStatus.message)}</div>` : ''}
                <div class="row">
                  ${conn.authMethods
                    .map(
                      (m) =>
                        `<md-filled-tonal-button class="btn-auth-login" data-id="${escapeHtml(agent.id)}" data-method="${escapeHtml(m.id)}">${escapeHtml(t('agents.login'))}: ${escapeHtml(m.name)}</md-filled-tonal-button>`,
                    )
                    .join('')}
                  ${
                    conn.capabilities?.supportsAuthStatus
                      ? `<md-text-button class="btn-auth-status" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.authStatus'))}</md-text-button>`
                      : ''
                  }
                  ${
                    conn.capabilities?.supportsAuthLogout
                      ? `<md-text-button class="btn-auth-logout" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.logout'))}</md-text-button>`
                      : ''
                  }
                </div>`
                  : ''
              }

              ${
                isConnected && conn.capabilities?.supportsProviders
                  ? `
                <md-divider></md-divider>
                <div class="row-between">
                  <span class="field-label">${escapeHtml(t('agents.providers'))}</span>
                  <div class="row">
                    <md-text-button class="btn-load-providers" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.loadProviders'))}</md-text-button>
                    <md-text-button class="btn-open-provider-modal" data-id="${escapeHtml(agent.id)}">${escapeHtml(t('agents.setProvider'))}</md-text-button>
                  </div>
                </div>
                ${
                  agentProviders.length > 0
                    ? `<div class="stack" style="gap:6px">
                        ${agentProviders
                          .map(
                            (p) => `
                          <div class="row-between">
                            <div>
                              <strong class="mono">${escapeHtml(p.id)}</strong>
                              ${p.apiType ? `<span class="badge">${escapeHtml(p.apiType)}</span>` : ''}
                              ${p.baseUrl ? `<div class="mono muted" style="font-size:11.5px">${escapeHtml(p.baseUrl)}</div>` : ''}
                            </div>
                            ${
                              !p.required && p.enabled
                                ? `<md-text-button class="btn-disable-provider" data-agent="${escapeHtml(agent.id)}" data-provider="${escapeHtml(p.id)}">${escapeHtml(t('agents.disableProvider'))}</md-text-button>`
                                : ''
                            }
                          </div>`,
                          )
                          .join('')}
                      </div>`
                    : ''
                }`
                  : ''
              }
            </div>`;
        })
        .join('')}
    </div>

    ${editingAgent ? renderAgentEditorDialog(editingAgent) : ''}
    ${providerModalAgentId ? renderProviderDialog(providerModalAgentId) : ''}
  `;

  // Bind card actions
  container.querySelector('#btn-add-agent')?.addEventListener('click', () => {
    editingAgent = {
      name: '',
      description: '',
      transport: 'STDIO',
      protocolPreference: config.settings.defaultProtocolPreference,
      command: '',
      args: [],
      cwd: null,
      env: [],
      url: '',
      headers: [],
      autoConnect: false,
    };
    renderAgentsView(container);
  });

  container.querySelectorAll<HTMLElement>('.btn-edit-agent').forEach((btn) => {
    btn.addEventListener('click', () => {
      const found = config.agents.find((a) => a.id === btn.dataset.id);
      if (found) {
        editingAgent = { ...found };
        renderAgentsView(container);
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-delete-agent').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.deleteAgent(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-connect-agent').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.connectAgent(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-disconnect-agent').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.disconnectAgent(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-start-chat').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.createSession(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-auth-login').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.login(btn.dataset.id!, btn.dataset.method!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-auth-status').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.getAuthStatus(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-auth-logout').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.logout(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-load-providers').forEach((btn) => {
    btn.addEventListener('click', () => store.loadProviders(btn.dataset.id!));
  });

  container.querySelectorAll<HTMLElement>('.btn-open-provider-modal').forEach((btn) => {
    btn.addEventListener('click', () => {
      providerModalAgentId = btn.dataset.id!;
      renderAgentsView(container);
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-disable-provider').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.disableProvider(btn.dataset.agent!, btn.dataset.provider!);
        await store.loadProviders(btn.dataset.agent!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  // Agent editor modal bindings
  if (editingAgent) {
    const close = () => {
      editingAgent = null;
      renderAgentsView(container);
    };
    container.querySelector('#agent-dialog-cancel')?.addEventListener('click', close);
    container.querySelector<HTMLSelectElement>('#ag-transport')?.addEventListener('change', (ev) => {
      if (editingAgent) {
        editingAgent.transport = (ev.target as HTMLSelectElement).value as AgentTransportType;
        renderAgentsView(container);
      }
    });
    container.querySelector('#agent-dialog-save')?.addEventListener('click', async () => {
      const name = container.querySelector<HTMLInputElement>('#ag-name')?.value.trim() || '';
      if (!name) return;
      const transport = (container.querySelector<HTMLSelectElement>('#ag-transport')?.value || 'STDIO') as AgentTransportType;
      const protocolPreference = (container.querySelector<HTMLSelectElement>('#ag-pref')?.value || 'AUTO') as ProtocolPreference;
      const description = container.querySelector<HTMLInputElement>('#ag-desc')?.value.trim() || '';
      const command = container.querySelector<HTMLInputElement>('#ag-cmd')?.value.trim() || '';
      const argsStr = container.querySelector<HTMLInputElement>('#ag-args')?.value.trim() || '';
      const cwd = container.querySelector<HTMLInputElement>('#ag-cwd')?.value.trim() || null;
      const envStr = container.querySelector<HTMLTextAreaElement>('#ag-env')?.value || '';
      const url = container.querySelector<HTMLInputElement>('#ag-url')?.value.trim() || '';
      const headersStr = container.querySelector<HTMLTextAreaElement>('#ag-headers')?.value || '';
      const autoConnect = Boolean((container.querySelector('#ag-auto') as unknown as { selected?: boolean })?.selected);

      try {
        await store.saveAgent({
          id: editingAgent?.id,
          name,
          description,
          transport,
          protocolPreference,
          command,
          args: argsStr ? argsStr.split(/\s+/) : [],
          cwd,
          env: parseKeyValues(envStr, '='),
          url,
          headers: parseKeyValues(headersStr, ':'),
          autoConnect,
        });
        editingAgent = null;
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  }

  // Provider modal bindings
  if (providerModalAgentId) {
    const aid = providerModalAgentId;
    container.querySelector('#prov-cancel')?.addEventListener('click', () => {
      providerModalAgentId = null;
      renderAgentsView(container);
    });
    container.querySelector('#prov-save')?.addEventListener('click', async () => {
      const id = container.querySelector<HTMLInputElement>('#prov-id')?.value.trim() || '';
      const apiType = container.querySelector<HTMLSelectElement>('#prov-api')?.value || 'openai';
      const baseUrl = container.querySelector<HTMLInputElement>('#prov-url')?.value.trim() || '';
      const headersRaw = container.querySelector<HTMLTextAreaElement>('#prov-headers')?.value || '';
      const headers: Record<string, string> = {};
      for (const kv of parseKeyValues(headersRaw, ':')) headers[kv.name] = kv.value;
      if (!id || !baseUrl) return;
      try {
        await api.setProvider(aid, { id, apiType, baseUrl, headers });
        providerModalAgentId = null;
        await store.loadProviders(aid);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  }
}

function renderAgentEditorDialog(a: Partial<AgentConfig>): string {
  const tr = a.transport ?? 'STDIO';
  return `
    <md-dialog open>
      <div slot="headline">${escapeHtml(a.id ? t('agents.edit') : t('agents.add'))}</div>
      <div slot="content" class="dialog-body">
        <div class="form-grid">
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.name'))}</label>
            <input id="ag-name" class="native-input" value="${escapeHtml(a.name ?? '')}" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.description'))}</label>
            <input id="ag-desc" class="native-input" value="${escapeHtml(a.description ?? '')}" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.transport'))}</label>
            <select id="ag-transport" class="native-select">
              ${(['STDIO', 'WEBSOCKET', 'DEMO_V2', 'DEMO_V1'] as AgentTransportType[])
                .map((opt) => `<option value="${opt}" ${opt === tr ? 'selected' : ''}>${opt}</option>`)
                .join('')}
            </select>
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.protocolPref'))}</label>
            <select id="ag-pref" class="native-select">
              ${(['AUTO', 'V2', 'V1'] as ProtocolPreference[])
                .map((opt) => `<option value="${opt}" ${opt === (a.protocolPreference ?? 'AUTO') ? 'selected' : ''}>${opt}</option>`)
                .join('')}
            </select>
          </div>
        </div>

        ${
          tr === 'STDIO'
            ? `
          <div class="form-grid">
            <div class="field-group">
              <label class="field-label">${escapeHtml(t('agents.command'))}</label>
              <input id="ag-cmd" class="native-input mono" value="${escapeHtml(a.command ?? '')}" placeholder="npx" />
            </div>
            <div class="field-group">
              <label class="field-label">${escapeHtml(t('agents.args'))}</label>
              <input id="ag-args" class="native-input mono" value="${escapeHtml((a.args ?? []).join(' '))}" placeholder="-y @some/acp-agent" />
            </div>
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.cwd'))}</label>
            <input id="ag-cwd" class="native-input mono" value="${escapeHtml(a.cwd ?? '')}" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.env'))}</label>
            <textarea id="ag-env" class="native-textarea">${escapeHtml(formatKeyValues(a.env ?? [], '='))}</textarea>
          </div>`
            : ''
        }

        ${
          tr === 'WEBSOCKET'
            ? `
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.url'))}</label>
            <input id="ag-url" class="native-input mono" value="${escapeHtml(a.url ?? '')}" placeholder="ws://127.0.0.1:9000/acp" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.headers'))}</label>
            <textarea id="ag-headers" class="native-textarea">${escapeHtml(formatKeyValues(a.headers ?? [], ':'))}</textarea>
          </div>`
            : ''
        }

        <div class="row-between">
          <span>${escapeHtml(t('agents.autoConnect'))}</span>
          <md-switch id="ag-auto" ${a.autoConnect ? 'selected' : ''}></md-switch>
        </div>
      </div>
      <div slot="actions">
        <md-text-button id="agent-dialog-cancel">${escapeHtml(t('common.cancel'))}</md-text-button>
        <md-filled-button id="agent-dialog-save">${escapeHtml(t('common.save'))}</md-filled-button>
      </div>
    </md-dialog>
  `;
}

function renderProviderDialog(agentId: string): string {
  return `
    <md-dialog open data-agent="${escapeHtml(agentId)}">
      <div slot="headline">${escapeHtml(t('agents.setProvider'))}</div>
      <div slot="content" class="dialog-body">
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('agents.providerId'))}</label>
          <input id="prov-id" class="native-input mono" placeholder="main" />
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('agents.apiType'))}</label>
          <select id="prov-api" class="native-select">
            <option value="openai">openai</option>
            <option value="anthropic">anthropic</option>
            <option value="azure">azure</option>
            <option value="vertex">vertex</option>
            <option value="bedrock">bedrock</option>
          </select>
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('agents.baseUrl'))}</label>
          <input id="prov-url" class="native-input mono" placeholder="https://api.openai.com/v1" />
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('agents.headers'))}</label>
          <textarea id="prov-headers" class="native-textarea" placeholder="Authorization: Bearer ..."></textarea>
        </div>
      </div>
      <div slot="actions">
        <md-text-button id="prov-cancel">${escapeHtml(t('common.cancel'))}</md-text-button>
        <md-filled-button id="prov-save">${escapeHtml(t('common.save'))}</md-filled-button>
      </div>
    </md-dialog>
  `;
}
