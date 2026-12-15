import type { McpServerConfig, McpTransportType } from '../api/types';
import { t } from '../i18n';
import { store } from '../state/store';
import { escapeHtml } from '../utils/markdown';

let editingMcp: Partial<McpServerConfig> | null = null;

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

export function renderMcpView(container: HTMLElement): void {
  const { mcpServers } = store.state.config;
  container.className = 'view-container';

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">${escapeHtml(t('mcp.title'))}</h1>
        <p class="page-subtitle">${escapeHtml(t('mcp.subtitle'))}</p>
      </div>
      <md-filled-button id="btn-add-mcp">
        <md-icon slot="icon">add</md-icon>
        ${escapeHtml(t('mcp.add'))}
      </md-filled-button>
    </div>

    ${
      mcpServers.length === 0
        ? `<div class="md-card"><p class="muted" style="margin:0">${escapeHtml(t('mcp.empty'))}</p></div>`
        : `<div class="card-grid">
            ${mcpServers
              .map(
                (s) => `
              <div class="md-card">
                <div class="md-card-header">
                  <div>
                    <h3 class="md-card-title">${escapeHtml(s.name)}</h3>
                    <div class="row" style="margin-top:4px">
                      <span class="badge mono">${escapeHtml(s.transport)}</span>
                      ${s.transport === 'SSE' ? '<span class="badge tertiary">v1 only</span>' : ''}
                    </div>
                  </div>
                  <md-switch class="mcp-toggle" data-id="${escapeHtml(s.id)}" ${s.enabled ? 'selected' : ''}></md-switch>
                </div>
                ${
                  s.transport === 'STDIO'
                    ? `<div class="mono muted">${escapeHtml(s.command)} ${escapeHtml(s.args.join(' '))}</div>`
                    : `<div class="mono muted">${escapeHtml(s.url)}</div>`
                }
                <div class="row">
                  <md-outlined-button class="btn-edit-mcp" data-id="${escapeHtml(s.id)}">${escapeHtml(t('common.edit'))}</md-outlined-button>
                  <md-text-button class="btn-delete-mcp" data-id="${escapeHtml(s.id)}">${escapeHtml(t('common.delete'))}</md-text-button>
                </div>
              </div>`,
              )
              .join('')}
          </div>`
    }

    ${editingMcp ? renderMcpDialog(editingMcp) : ''}
  `;

  container.querySelector('#btn-add-mcp')?.addEventListener('click', () => {
    editingMcp = {
      name: '',
      transport: 'STDIO',
      enabled: true,
      command: '',
      args: [],
      env: [],
      url: '',
      headers: [],
    };
    renderMcpView(container);
  });

  container.querySelectorAll<HTMLElement>('.mcp-toggle').forEach((sw) => {
    sw.addEventListener('change', async () => {
      const found = mcpServers.find((m) => m.id === sw.dataset.id);
      if (!found) return;
      const enabled = Boolean((sw as unknown as { selected: boolean }).selected);
      try {
        await store.saveMcp({ ...found, enabled });
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-edit-mcp').forEach((btn) => {
    btn.addEventListener('click', () => {
      const found = mcpServers.find((m) => m.id === btn.dataset.id);
      if (found) {
        editingMcp = { ...found };
        renderMcpView(container);
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-delete-mcp').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.deleteMcp(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  if (editingMcp) {
    container.querySelector('#mcp-cancel')?.addEventListener('click', () => {
      editingMcp = null;
      renderMcpView(container);
    });
    container.querySelector<HTMLSelectElement>('#mcp-transport')?.addEventListener('change', (ev) => {
      if (editingMcp) {
        editingMcp.transport = (ev.target as HTMLSelectElement).value as McpTransportType;
        renderMcpView(container);
      }
    });
    container.querySelector('#mcp-save')?.addEventListener('click', async () => {
      const name = container.querySelector<HTMLInputElement>('#mcp-name')?.value.trim() || '';
      if (!name) return;
      const transport = (container.querySelector<HTMLSelectElement>('#mcp-transport')?.value || 'STDIO') as McpTransportType;
      const command = container.querySelector<HTMLInputElement>('#mcp-cmd')?.value.trim() || '';
      const argsStr = container.querySelector<HTMLInputElement>('#mcp-args')?.value.trim() || '';
      const envStr = container.querySelector<HTMLTextAreaElement>('#mcp-env')?.value || '';
      const url = container.querySelector<HTMLInputElement>('#mcp-url')?.value.trim() || '';
      const headersStr = container.querySelector<HTMLTextAreaElement>('#mcp-headers')?.value || '';
      const enabled = Boolean((container.querySelector('#mcp-enabled') as unknown as { selected?: boolean })?.selected);

      try {
        await store.saveMcp({
          id: editingMcp?.id,
          name,
          transport,
          enabled,
          command,
          args: argsStr ? argsStr.split(/\s+/) : [],
          env: parseKeyValues(envStr, '='),
          url,
          headers: parseKeyValues(headersStr, ':'),
        });
        editingMcp = null;
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  }
}

function renderMcpDialog(s: Partial<McpServerConfig>): string {
  const tr = s.transport ?? 'STDIO';
  return `
    <md-dialog open>
      <div slot="headline">${escapeHtml(s.id ? t('mcp.edit') : t('mcp.add'))}</div>
      <div slot="content" class="dialog-body">
        <div class="form-grid">
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('mcp.name'))}</label>
            <input id="mcp-name" class="native-input" value="${escapeHtml(s.name ?? '')}" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('mcp.transport'))}</label>
            <select id="mcp-transport" class="native-select">
              ${(['STDIO', 'HTTP', 'SSE'] as McpTransportType[])
                .map((opt) => `<option value="${opt}" ${opt === tr ? 'selected' : ''}>${opt}</option>`)
                .join('')}
            </select>
          </div>
        </div>

        ${tr === 'SSE' ? `<div class="muted" style="font-size:12.5px">${escapeHtml(t('mcp.sseHint'))}</div>` : ''}

        ${
          tr === 'STDIO'
            ? `
          <div class="form-grid">
            <div class="field-group">
              <label class="field-label">${escapeHtml(t('agents.command'))}</label>
              <input id="mcp-cmd" class="native-input mono" value="${escapeHtml(s.command ?? '')}" placeholder="npx" />
            </div>
            <div class="field-group">
              <label class="field-label">${escapeHtml(t('agents.args'))}</label>
              <input id="mcp-args" class="native-input mono" value="${escapeHtml((s.args ?? []).join(' '))}" />
            </div>
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.env'))}</label>
            <textarea id="mcp-env" class="native-textarea">${escapeHtml(formatKeyValues(s.env ?? [], '='))}</textarea>
          </div>`
            : `
          <div class="field-group">
            <label class="field-label">URL</label>
            <input id="mcp-url" class="native-input mono" value="${escapeHtml(s.url ?? '')}" placeholder="https://mcp.example.com/mcp" />
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('agents.headers'))}</label>
            <textarea id="mcp-headers" class="native-textarea">${escapeHtml(formatKeyValues(s.headers ?? [], ':'))}</textarea>
          </div>`
        }

        <div class="row-between">
          <span>${escapeHtml(t('common.enabled'))}</span>
          <md-switch id="mcp-enabled" ${s.enabled !== false ? 'selected' : ''}></md-switch>
        </div>
      </div>
      <div slot="actions">
        <md-text-button id="mcp-cancel">${escapeHtml(t('common.cancel'))}</md-text-button>
        <md-filled-button id="mcp-save">${escapeHtml(t('common.save'))}</md-filled-button>
      </div>
    </md-dialog>
  `;
}
