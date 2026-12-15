import type { ProtocolPreference, ThemeMode } from '../api/types';
import { i18n, t } from '../i18n';
import { store } from '../state/store';
import { PRESET_SEED_COLORS } from '../theme/theme';
import { escapeHtml } from '../utils/markdown';

export function renderSettingsView(container: HTMLElement): void {
  const { settings } = store.state.config;
  const locales = i18n.listLocales();
  container.className = 'view-container';

  container.innerHTML = `
    <div class="page-header">
      <div>
        <h1 class="page-title">${escapeHtml(t('settings.title'))}</h1>
        <p class="page-subtitle">${escapeHtml(t('settings.subtitle'))}</p>
      </div>
    </div>

    <div class="stack" style="max-width:780px">
      <div class="md-card">
        <h3 class="md-card-title">${escapeHtml(t('settings.appearance'))}</h3>
        <div class="form-grid">
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('settings.language'))}</label>
            <select id="set-lang" class="native-select">
              ${locales
                .map(
                  (loc) =>
                    `<option value="${escapeHtml(loc.code)}" ${loc.code === settings.language ? 'selected' : ''}>${escapeHtml(loc.nativeName)} (${escapeHtml(loc.code)})</option>`,
                )
                .join('')}
            </select>
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('settings.themeMode'))}</label>
            <select id="set-theme" class="native-select">
              <option value="SYSTEM" ${settings.themeMode === 'SYSTEM' ? 'selected' : ''}>${escapeHtml(t('settings.themeSystem'))}</option>
              <option value="LIGHT" ${settings.themeMode === 'LIGHT' ? 'selected' : ''}>${escapeHtml(t('settings.themeLight'))}</option>
              <option value="DARK" ${settings.themeMode === 'DARK' ? 'selected' : ''}>${escapeHtml(t('settings.themeDark'))}</option>
            </select>
          </div>
        </div>

        <div class="field-group">
          <label class="field-label">${escapeHtml(t('settings.seedColor'))}</label>
          <div class="row">
            ${PRESET_SEED_COLORS.map(
              (c) => `
              <button
                class="color-swatch ${c.hex.toLowerCase() === settings.seedColor.toLowerCase() ? 'active' : ''}"
                data-hex="${c.hex}"
                title="${escapeHtml(c.name)}"
                style="background:${c.hex}"
              ></button>`,
            ).join('')}
            <input id="set-seed-custom" type="color" value="${escapeHtml(settings.seedColor)}" style="width:42px;height:34px;border:none;background:none;cursor:pointer" />
            <span class="mono muted">${escapeHtml(settings.seedColor)}</span>
          </div>
        </div>
      </div>

      <div class="md-card">
        <h3 class="md-card-title">${escapeHtml(t('settings.protocol'))}</h3>
        <div class="form-grid">
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('settings.defaultProtocol'))}</label>
            <select id="set-proto" class="native-select">
              <option value="AUTO" ${settings.defaultProtocolPreference === 'AUTO' ? 'selected' : ''}>AUTO (v2 preferred)</option>
              <option value="V2" ${settings.defaultProtocolPreference === 'V2' ? 'selected' : ''}>ACP v2</option>
              <option value="V1" ${settings.defaultProtocolPreference === 'V1' ? 'selected' : ''}>ACP v1</option>
            </select>
          </div>
          <div class="field-group">
            <label class="field-label">${escapeHtml(t('settings.timeout'))}</label>
            <input id="set-timeout" class="native-input" type="number" min="10" max="600" value="${settings.requestTimeoutSeconds}" />
          </div>
        </div>

        <div class="row-between">
          <span>${escapeHtml(t('settings.elicitationForm'))}</span>
          <md-switch id="set-elic-form" ${settings.enableElicitationForm ? 'selected' : ''}></md-switch>
        </div>

        <div class="row-between">
          <span>${escapeHtml(t('settings.elicitationUrl'))}</span>
          <md-switch id="set-elic-url" ${settings.enableElicitationUrl ? 'selected' : ''}></md-switch>
        </div>

        <div class="row">
          <md-filled-button id="btn-save-settings">${escapeHtml(t('common.save'))}</md-filled-button>
        </div>
      </div>

      <div class="md-card">
        <h3 class="md-card-title">${escapeHtml(t('settings.v1Restriction'))}</h3>
        <p class="muted" style="margin:0">${escapeHtml(t('settings.v1RestrictionDesc'))}</p>
      </div>
    </div>
  `;

  const savePartial = async (patch: Partial<typeof settings>) => {
    try {
      await store.saveSettings({ ...settings, ...patch });
      store.notify(t('settings.saved'));
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  };

  container.querySelector<HTMLSelectElement>('#set-lang')?.addEventListener('change', (ev) => {
    void savePartial({ language: (ev.target as HTMLSelectElement).value });
  });

  container.querySelector<HTMLSelectElement>('#set-theme')?.addEventListener('change', (ev) => {
    void savePartial({ themeMode: (ev.target as HTMLSelectElement).value as ThemeMode });
  });

  container.querySelectorAll<HTMLElement>('.color-swatch').forEach((btn) => {
    btn.addEventListener('click', () => {
      void savePartial({ seedColor: btn.dataset.hex! });
    });
  });

  container.querySelector<HTMLInputElement>('#set-seed-custom')?.addEventListener('change', (ev) => {
    void savePartial({ seedColor: (ev.target as HTMLInputElement).value });
  });

  container.querySelector('#btn-save-settings')?.addEventListener('click', () => {
    const defaultProtocolPreference = (container.querySelector<HTMLSelectElement>('#set-proto')?.value ||
      'AUTO') as ProtocolPreference;
    const requestTimeoutSeconds = Math.max(
      10,
      parseInt(container.querySelector<HTMLInputElement>('#set-timeout')?.value || '120', 10) || 120,
    );
    const enableElicitationForm = Boolean(
      (container.querySelector('#set-elic-form') as unknown as { selected?: boolean })?.selected,
    );
    const enableElicitationUrl = Boolean(
      (container.querySelector('#set-elic-url') as unknown as { selected?: boolean })?.selected,
    );
    void savePartial({
      defaultProtocolPreference,
      requestTimeoutSeconds,
      enableElicitationForm,
      enableElicitationUrl,
    });
  });
}
