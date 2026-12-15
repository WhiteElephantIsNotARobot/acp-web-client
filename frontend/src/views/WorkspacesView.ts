import type { WorkspaceConfig } from '../api/types';
import { t } from '../i18n';
import { store } from '../state/store';
import { escapeHtml } from '../utils/markdown';

let editingWs: Partial<WorkspaceConfig> | null = null;

export function renderWorkspacesView(container: HTMLElement): void {
  const { workspaces, settings, agents, mcpServers } = store.state.config;
  const activeId = settings.activeWorkspaceId ?? workspaces[0]?.id ?? null;
  container.className = 'view-container';

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">${escapeHtml(t('workspaces.title'))}</h1>
        <p class="page-subtitle">${escapeHtml(t('workspaces.subtitle'))}</p>
      </div>
      <md-filled-button id="btn-add-ws">
        <md-icon slot="icon">create_new_folder</md-icon>
        ${escapeHtml(t('workspaces.add'))}
      </md-filled-button>
    </div>

    <div class="card-grid">
      ${workspaces
        .map((ws) => {
          const isActive = ws.id === activeId;
          const defAgent = agents.find((a) => a.id === ws.defaultAgentId);
          return `
            <div class="md-card ${isActive ? 'elevated' : ''}">
              <div class="md-card-header">
                <div>
                  <h3 class="md-card-title">${escapeHtml(ws.name)}</h3>
                  <div class="mono muted" style="margin-top:4px;word-break:break-all">${escapeHtml(ws.cwd)}</div>
                </div>
                ${isActive ? `<span class="badge primary">${escapeHtml(t('workspaces.active'))}</span>` : ''}
              </div>

              ${
                ws.additionalDirectories.length > 0
                  ? `<div class="stack" style="gap:4px">
                      <span class="field-label">${escapeHtml(t('workspaces.additionalDirs'))}</span>
                      ${ws.additionalDirectories.map((d) => `<span class="badge mono">${escapeHtml(d)}</span>`).join('')}
                    </div>`
                  : ''
              }

              <div class="row">
                ${defAgent ? `<span class="badge secondary">${escapeHtml(t('workspaces.defaultAgent'))}: ${escapeHtml(defAgent.name)}</span>` : ''}
                ${
                  ws.mcpServerIds.length > 0
                    ? `<span class="badge">MCP: ${ws.mcpServerIds.length}</span>`
                    : ''
                }
              </div>

              <div class="row">
                ${
                  !isActive
                    ? `<md-filled-tonal-button class="btn-activate-ws" data-id="${escapeHtml(ws.id)}">${escapeHtml(t('workspaces.setActive'))}</md-filled-tonal-button>`
                    : ''
                }
                <md-outlined-button class="btn-edit-ws" data-id="${escapeHtml(ws.id)}">${escapeHtml(t('common.edit'))}</md-outlined-button>
                <md-text-button class="btn-delete-ws" data-id="${escapeHtml(ws.id)}">${escapeHtml(t('common.delete'))}</md-text-button>
              </div>
            </div>`;
        })
        .join('')}
    </div>

    ${editingWs ? renderWorkspaceDialog(editingWs, agents, mcpServers) : ''}
  `;

  container.querySelector('#btn-add-ws')?.addEventListener('click', () => {
    editingWs = {
      name: '',
      cwd: workspaces[0]?.cwd ?? '/tmp',
      additionalDirectories: [],
      defaultAgentId: agents[0]?.id ?? null,
      mcpServerIds: [],
    };
    renderWorkspacesView(container);
  });

  container.querySelectorAll<HTMLElement>('.btn-activate-ws').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.saveSettings({ ...settings, activeWorkspaceId: btn.dataset.id! });
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-edit-ws').forEach((btn) => {
    btn.addEventListener('click', () => {
      const found = workspaces.find((w) => w.id === btn.dataset.id);
      if (found) {
        editingWs = { ...found };
        renderWorkspacesView(container);
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-delete-ws').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await store.deleteWorkspace(btn.dataset.id!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  if (editingWs) {
    container.querySelector('#ws-cancel')?.addEventListener('click', () => {
      editingWs = null;
      renderWorkspacesView(container);
    });
    container.querySelector('#ws-save')?.addEventListener('click', async () => {
      const name = container.querySelector<HTMLInputElement>('#ws-name')?.value.trim() || '';
      const cwd = container.querySelector<HTMLInputElement>('#ws-cwd')?.value.trim() || '';
      if (!name || !cwd) return;
      const dirsRaw = container.querySelector<HTMLTextAreaElement>('#ws-dirs')?.value || '';
      const additionalDirectories = dirsRaw
        .split('\n')
        .map((s) => s.trim())
        .filter(Boolean);
      const defaultAgentId = container.querySelector<HTMLSelectElement>('#ws-agent')?.value || null;
      const mcpServerIds: string[] = [];
      container.querySelectorAll<HTMLInputElement>('.ws-mcp-cb').forEach((cb) => {
        if (cb.checked) mcpServerIds.push(cb.value);
      });

      try {
        await store.saveWorkspace({
          id: editingWs?.id,
          name,
          cwd,
          additionalDirectories,
          defaultAgentId: defaultAgentId || null,
          mcpServerIds,
        });
        editingWs = null;
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  }
}

function renderWorkspaceDialog(
  ws: Partial<WorkspaceConfig>,
  agents: { id: string; name: string }[],
  mcpServers: { id: string; name: string }[],
): string {
  const selectedMcp = new Set(ws.mcpServerIds ?? []);
  return `
    <md-dialog open>
      <div slot="headline">${escapeHtml(ws.id ? t('workspaces.edit') : t('workspaces.add'))}</div>
      <div slot="content" class="dialog-body">
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('workspaces.name'))}</label>
          <input id="ws-name" class="native-input" value="${escapeHtml(ws.name ?? '')}" />
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('workspaces.cwd'))}</label>
          <input id="ws-cwd" class="native-input mono" value="${escapeHtml(ws.cwd ?? '')}" />
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('workspaces.additionalDirs'))}</label>
          <textarea id="ws-dirs" class="native-textarea">${escapeHtml((ws.additionalDirectories ?? []).join('\n'))}</textarea>
        </div>
        <div class="field-group">
          <label class="field-label">${escapeHtml(t('workspaces.defaultAgent'))}</label>
          <select id="ws-agent" class="native-select">
            <option value="">${escapeHtml(t('common.none'))}</option>
            ${agents
              .map(
                (a) =>
                  `<option value="${escapeHtml(a.id)}" ${a.id === ws.defaultAgentId ? 'selected' : ''}>${escapeHtml(a.name)}</option>`,
              )
              .join('')}
          </select>
        </div>
        ${
          mcpServers.length > 0
            ? `<div class="field-group">
                <label class="field-label">${escapeHtml(t('workspaces.mcpServers'))}</label>
                <div class="stack" style="gap:6px">
                  ${mcpServers
                    .map(
                      (m) => `
                    <label class="row" style="cursor:pointer">
                      <input type="checkbox" class="ws-mcp-cb" value="${escapeHtml(m.id)}" ${selectedMcp.has(m.id) ? 'checked' : ''} />
                      <span>${escapeHtml(m.name)}</span>
                    </label>`,
                    )
                    .join('')}
                </div>
              </div>`
            : ''
        }
      </div>
      <div slot="actions">
        <md-text-button id="ws-cancel">${escapeHtml(t('common.cancel'))}</md-text-button>
        <md-filled-button id="ws-save">${escapeHtml(t('common.save'))}</md-filled-button>
      </div>
    </md-dialog>
  `;
}
