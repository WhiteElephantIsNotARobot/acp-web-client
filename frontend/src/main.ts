import '@material/web/all.js';
import 'highlight.js/styles/github-dark-dimmed.min.css';
import './styles/app.css';

// Register built-in locales (additional locales can be registered via i18n.registerLocale)
import './i18n/en';
import './i18n/zh-CN';

import { renderElicitationDialog } from './components/ElicitationDialog';
import { renderPermissionDialog } from './components/PermissionDialog';
import { i18n, t } from './i18n';
import { store, type NavTab } from './state/store';
import { escapeHtml } from './utils/markdown';
import { renderAgentsView } from './views/AgentsView';
import { renderChatView } from './views/ChatView';
import { renderMcpView } from './views/McpView';
import { renderSettingsView } from './views/SettingsView';
import { renderWorkspacesView } from './views/WorkspacesView';

const NAV_ITEMS: { id: NavTab; icon: string; labelKey: string }[] = [
  { id: 'chat', icon: 'forum', labelKey: 'nav.chat' },
  { id: 'agents', icon: 'smart_toy', labelKey: 'nav.agents' },
  { id: 'mcp', icon: 'extension', labelKey: 'nav.mcp' },
  { id: 'workspaces', icon: 'folder_open', labelKey: 'nav.workspaces' },
  { id: 'settings', icon: 'settings', labelKey: 'nav.settings' },
];

const root = document.getElementById('app')!;

root.innerHTML = `
  <nav class="nav-rail" id="nav-rail"></nav>
  <main class="main-shell">
    <div id="view-root" class="view-container"></div>
  </main>
  <div id="perm-dialog-root"></div>
  <div id="elic-dialog-root"></div>
  <div id="toast-root" class="toast-stack"></div>
`;

const navEl = document.getElementById('nav-rail')!;
const viewRoot = document.getElementById('view-root')!;
const permRoot = document.getElementById('perm-dialog-root')!;
const elicRoot = document.getElementById('elic-dialog-root')!;
const toastRoot = document.getElementById('toast-root')!;

function renderNav(): void {
  const { activeTab, wsConnected } = store.state;
  navEl.innerHTML = `
    <div class="nav-brand" title="${escapeHtml(t('app.subtitle'))}">
      <div class="nav-brand-badge">ACP</div>
    </div>
    <div class="nav-items">
      ${NAV_ITEMS.map(
        (item) => `
        <button class="nav-item ${activeTab === item.id ? 'active' : ''}" data-tab="${item.id}">
          <span class="nav-item-pill"><md-icon>${item.icon}</md-icon></span>
          <span>${escapeHtml(t(item.labelKey))}</span>
        </button>`,
      ).join('')}
    </div>
    <div class="nav-footer">
      <md-icon-button id="btn-quick-lang" title="${escapeHtml(t('settings.language'))}">
        <md-icon>translate</md-icon>
      </md-icon-button>
      <div class="ws-dot ${wsConnected ? 'connected' : ''}" title="${escapeHtml(wsConnected ? t('app.wsConnected') : t('app.wsDisconnected'))}"></div>
    </div>
  `;

  navEl.querySelectorAll<HTMLElement>('.nav-item').forEach((btn) => {
    btn.addEventListener('click', () => store.setTab(btn.dataset.tab as NavTab));
  });

  navEl.querySelector('#btn-quick-lang')?.addEventListener('click', () => {
    const locales = i18n.listLocales();
    const curIdx = locales.findIndex((l) => l.code === i18n.getLocale());
    const next = locales[(curIdx + 1) % locales.length];
    if (next) {
      void store.saveSettings({ ...store.state.config.settings, language: next.code });
    }
  });
}

function renderToasts(): void {
  toastRoot.innerHTML = store.state.toasts
    .map((item) => `<div class="toast-item ${item.kind === 'error' ? 'error' : ''}">${escapeHtml(item.message)}</div>`)
    .join('');
}

function renderApp(): void {
  renderNav();

  switch (store.state.activeTab) {
    case 'chat':
      renderChatView(viewRoot);
      break;
    case 'agents':
      renderAgentsView(viewRoot);
      break;
    case 'mcp':
      renderMcpView(viewRoot);
      break;
    case 'workspaces':
      renderWorkspacesView(viewRoot);
      break;
    case 'settings':
      renderSettingsView(viewRoot);
      break;
  }

  renderPermissionDialog(permRoot, store.state.pendingPermissions[0] ?? null);
  renderElicitationDialog(elicRoot, store.state.pendingElicitations[0] ?? null);
  renderToasts();
}

store.subscribe(renderApp);
i18n.subscribe(renderApp);

void store.bootstrap();
