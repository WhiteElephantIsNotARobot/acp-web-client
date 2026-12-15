import { api } from '../api/client';
import type { ElicitationFieldDto, PendingElicitationDto } from '../api/types';
import { t } from '../i18n';
import { store } from '../state/store';
import { escapeHtml } from '../utils/markdown';

function renderField(f: ElicitationFieldDto): string {
  const label = `${f.title || f.name}${f.required ? ' *' : ''}`;
  const desc = f.description ? `<span class="muted" style="font-size:12px">${escapeHtml(f.description)}</span>` : '';

  if (f.type === 'boolean') {
    const checked = f.defaultValue === true ? 'checked' : '';
    return `
      <div class="row-between">
        <div>
          <div style="font-weight:500">${escapeHtml(label)}</div>
          ${desc}
        </div>
        <md-switch class="elic-field" data-name="${escapeHtml(f.name)}" data-type="boolean" ${checked}></md-switch>
      </div>
    `;
  }

  if (f.type === 'string' && f.enumOptions.length > 0) {
    const defVal = typeof f.defaultValue === 'string' ? f.defaultValue : f.enumOptions[0]?.value ?? '';
    return `
      <div class="field-group">
        <label class="field-label">${escapeHtml(label)}</label>
        ${desc}
        <select class="native-select elic-field" data-name="${escapeHtml(f.name)}" data-type="string">
          ${f.enumOptions
            .map(
              (o) =>
                `<option value="${escapeHtml(o.value)}" ${o.value === defVal ? 'selected' : ''}>${escapeHtml(o.name)}</option>`,
            )
            .join('')}
        </select>
      </div>
    `;
  }

  if (f.type === 'array' && f.enumOptions.length > 0) {
    return `
      <div class="field-group">
        <label class="field-label">${escapeHtml(label)}</label>
        ${desc}
        <div class="stack" style="gap:6px">
          ${f.enumOptions
            .map(
              (o) => `
            <label class="row" style="cursor:pointer">
              <input type="checkbox" class="elic-array-item" data-name="${escapeHtml(f.name)}" value="${escapeHtml(o.value)}" />
              <span>${escapeHtml(o.name)}</span>
            </label>`,
            )
            .join('')}
        </div>
      </div>
    `;
  }

  const inputType = f.type === 'integer' || f.type === 'number' ? 'number' : 'text';
  const step = f.type === 'integer' ? '1' : 'any';
  const defVal = f.defaultValue !== undefined && f.defaultValue !== null ? String(f.defaultValue) : '';

  return `
    <div class="field-group">
      <label class="field-label">${escapeHtml(label)}</label>
      ${desc}
      <input
        class="native-input elic-field"
        type="${inputType}"
        ${inputType === 'number' ? `step="${step}"` : ''}
        ${f.minimum !== undefined && f.minimum !== null ? `min="${f.minimum}"` : ''}
        ${f.maximum !== undefined && f.maximum !== null ? `max="${f.maximum}"` : ''}
        ${f.required ? 'required' : ''}
        data-name="${escapeHtml(f.name)}"
        data-type="${escapeHtml(f.type)}"
        value="${escapeHtml(defVal)}"
      />
    </div>
  `;
}

/**
 * Renders an active ACP elicitation request (`elicitation/create`, form or url mode)
 * as a Material Design 3 <md-dialog>. Auto-dismisses when `elicitation/complete` arrives.
 */
export function renderElicitationDialog(container: HTMLElement, elic: PendingElicitationDto | null): void {
  const existing = container.querySelector<HTMLElement>('#elic-dialog');
  if (!elic) {
    if (existing) existing.remove();
    return;
  }

  if (existing && existing.dataset.requestId === elic.requestId) {
    return;
  }

  const isUrl = elic.mode === 'url';

  container.innerHTML = `
    <md-dialog id="elic-dialog" open data-request-id="${escapeHtml(elic.requestId)}">
      <div slot="headline">
        <span class="row">
          <md-icon>${isUrl ? 'open_in_new' : 'dynamic_form'}</md-icon>
          <span>${escapeHtml(elic.schemaTitle || (isUrl ? t('elic.urlMode') : t('elic.title')))}</span>
        </span>
      </div>
      <div slot="content" class="dialog-body">
        <p style="margin:0">${escapeHtml(elic.message)}</p>
        ${elic.schemaDescription ? `<p class="muted" style="margin:0;font-size:13px">${escapeHtml(elic.schemaDescription)}</p>` : ''}
        ${
          isUrl && elic.url
            ? `
          <div class="protocol-card">
            <div class="mono" style="word-break:break-all">${escapeHtml(elic.url)}</div>
            <div class="row">
              <a href="${escapeHtml(elic.url)}" target="_blank" rel="noopener noreferrer" style="text-decoration:none">
                <md-filled-tonal-button>
                  <md-icon slot="icon">open_in_new</md-icon>
                  ${escapeHtml(t('elic.openUrl'))}
                </md-filled-tonal-button>
              </a>
            </div>
          </div>`
            : `<form id="elic-form" class="stack">${elic.fields.map(renderField).join('')}</form>`
        }
      </div>
      <div slot="actions">
        <md-text-button id="elic-cancel">${escapeHtml(t('elic.cancel'))}</md-text-button>
        <md-outlined-button id="elic-decline">${escapeHtml(t('elic.decline'))}</md-outlined-button>
        <md-filled-button id="elic-accept">${escapeHtml(t('elic.accept'))}</md-filled-button>
      </div>
    </md-dialog>
  `;

  const dialog = container.querySelector<HTMLElement>('#elic-dialog');
  dialog?.addEventListener('cancel', (ev) => ev.preventDefault());

  const submit = async (action: 'accept' | 'decline' | 'cancel') => {
    try {
      let content: Record<string, unknown> | undefined;
      if (action === 'accept' && !isUrl) {
        content = {};
        container.querySelectorAll<HTMLElement>('.elic-field').forEach((el) => {
          const name = el.dataset.name!;
          const type = el.dataset.type!;
          if (type === 'boolean') {
            content![name] = Boolean((el as unknown as { selected: boolean }).selected);
          } else {
            const raw = (el as HTMLInputElement | HTMLSelectElement).value;
            if (type === 'integer') {
              const parsed = parseInt(raw, 10);
              if (!Number.isNaN(parsed)) content![name] = parsed;
            } else if (type === 'number') {
              const parsed = parseFloat(raw);
              if (!Number.isNaN(parsed)) content![name] = parsed;
            } else {
              content![name] = raw;
            }
          }
        });
        const arrayNames = new Set<string>();
        container.querySelectorAll<HTMLInputElement>('.elic-array-item').forEach((cb) => {
          if (cb.dataset.name) arrayNames.add(cb.dataset.name);
        });
        for (const name of arrayNames) {
          const selected: string[] = [];
          container
            .querySelectorAll<HTMLInputElement>(`.elic-array-item[data-name="${CSS.escape(name)}"]`)
            .forEach((cb) => {
              if (cb.checked) selected.push(cb.value);
            });
          content[name] = selected;
        }
      }
      await api.resolveElicitation(elic.requestId, action, content);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  };

  container.querySelector('#elic-cancel')?.addEventListener('click', () => submit('cancel'));
  container.querySelector('#elic-decline')?.addEventListener('click', () => submit('decline'));
  container.querySelector('#elic-accept')?.addEventListener('click', () => submit('accept'));
}
