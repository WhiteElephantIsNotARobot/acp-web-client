import { api } from '../api/client';
import type { PendingPermissionDto } from '../api/types';
import { t } from '../i18n';
import { store } from '../state/store';
import { escapeHtml } from '../utils/markdown';

/**
 * Renders an active ACP permission request (`session/request_permission` v1 & v2)
 * as a Material Design 3 <md-dialog>.
 */
export function renderPermissionDialog(container: HTMLElement, perm: PendingPermissionDto | null): void {
  const existing = container.querySelector<HTMLElement>('#perm-dialog');
  if (!perm) {
    if (existing) existing.remove();
    return;
  }

  if (existing && existing.dataset.requestId === perm.requestId) {
    return;
  }

  container.innerHTML = `
    <md-dialog id="perm-dialog" open data-request-id="${escapeHtml(perm.requestId)}">
      <div slot="headline">
        <span class="row">
          <md-icon>shield</md-icon>
          <span>${escapeHtml(t('perm.title'))}</span>
          <span class="badge primary">ACP v${perm.protocolVersion}</span>
        </span>
      </div>
      <div slot="content" class="dialog-body">
        <div>
          <strong>${escapeHtml(perm.title)}</strong>
          ${perm.description ? `<p class="muted" style="margin:6px 0 0">${escapeHtml(perm.description)}</p>` : ''}
        </div>
        ${
          perm.command
            ? `
          <div class="field-group">
            <span class="field-label">${escapeHtml(t('perm.command'))}</span>
            <pre class="terminal-output">${escapeHtml(perm.command)}</pre>
          </div>`
            : ''
        }
        ${
          perm.cwd
            ? `<div class="mono muted">${escapeHtml(t('perm.cwd'))}: ${escapeHtml(perm.cwd)}</div>`
            : ''
        }
        ${
          perm.toolCall
            ? `
          <div class="protocol-card">
            <div class="row-between">
              <strong>${escapeHtml(perm.toolCall.title || perm.toolCall.name || perm.toolCall.toolCallId)}</strong>
              ${perm.toolCall.kind ? `<span class="badge">${escapeHtml(perm.toolCall.kind)}</span>` : ''}
            </div>
            ${
              perm.toolCall.rawInput
                ? `<pre class="diff-view">${escapeHtml(JSON.stringify(perm.toolCall.rawInput, null, 2))}</pre>`
                : ''
            }
          </div>`
            : ''
        }
      </div>
      <div slot="actions">
        <md-text-button id="perm-cancel">${escapeHtml(t('perm.cancel'))}</md-text-button>
        ${perm.options
          .map((opt) => {
            const isAllow = opt.kind.startsWith('allow');
            const tag = isAllow ? 'md-filled-button' : 'md-outlined-button';
            return `<${tag} class="perm-opt-btn" data-option-id="${escapeHtml(opt.optionId)}">${escapeHtml(opt.name)}</${tag}>`;
          })
          .join('')}
      </div>
    </md-dialog>
  `;

  const dialog = container.querySelector<HTMLElement>('#perm-dialog');
  dialog?.addEventListener('cancel', (ev) => {
    ev.preventDefault();
  });

  container.querySelector('#perm-cancel')?.addEventListener('click', async () => {
    try {
      await api.resolvePermission(perm.requestId, 'cancelled');
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelectorAll<HTMLElement>('.perm-opt-btn').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const optionId = btn.dataset.optionId;
      try {
        await api.resolvePermission(perm.requestId, 'selected', optionId);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });
}
