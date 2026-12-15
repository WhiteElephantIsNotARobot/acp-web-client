import { api } from '../api/client';
import type { AvailableCommandDto, ContentBlockDto, PlanDto, SessionStateDto, TerminalDto, ToolCallDto } from '../api/types';
import { t } from '../i18n';
import { sessionKey, store } from '../state/store';
import { escapeHtml, renderMarkdown } from '../utils/markdown';

// Transient composer state preserved across store re-renders
let draftText = '';
let draftAttachments: ContentBlockDto[] = [];
let selectedAgentForNewSession = '';
let showAttachResourceForm = false;
let slashActiveIndex = 0;
let slashDismissed = false;

function getSlashMatch(text: string, caret: number): { query: string; end: number } | null {
  const before = text.slice(0, caret);
  const m = before.match(/^\/([^\s]*)$/);
  if (!m) return null;
  let end = caret;
  while (end < text.length && !/\s/.test(text[end])) {
    end++;
  }
  return { query: m[1].toLowerCase(), end };
}

function filterSlashCommands(commands: AvailableCommandDto[], query: string): AvailableCommandDto[] {
  if (!query) return commands;
  const prefix: AvailableCommandDto[] = [];
  const contains: AvailableCommandDto[] = [];
  for (const cmd of commands) {
    const lower = cmd.name.toLowerCase();
    if (lower.startsWith(query)) prefix.push(cmd);
    else if (lower.includes(query)) contains.push(cmd);
  }
  return [...prefix, ...contains];
}

function formatDiffLines(diff: string): string {
  return diff
    .split('\n')
    .map((line) => {
      if (line.startsWith('+') && !line.startsWith('+++')) {
        return `<span class="diff-line-add">${escapeHtml(line)}</span>`;
      }
      if (line.startsWith('-') && !line.startsWith('---')) {
        return `<span class="diff-line-del">${escapeHtml(line)}</span>`;
      }
      return escapeHtml(line);
    })
    .join('\n');
}

function renderContentBlocks(blocks: ContentBlockDto[]): string {
  return blocks
    .map((b) => {
      if (b.type === 'text') {
        return `<div class="markdown-body">${renderMarkdown(b.text || '')}</div>`;
      }
      if (b.type === 'image' && b.data) {
        const src = `data:${b.mimeType || 'image/png'};base64,${b.data}`;
        return `<img src="${src}" alt="attachment" style="max-width:320px;border-radius:10px;margin:6px 0" />`;
      }
      if (b.type === 'resource') {
        return `
          <div class="protocol-card" style="margin:6px 0">
            <div class="row-between">
              <span class="mono">${escapeHtml(b.uri || 'embedded-resource')}</span>
              ${b.mimeType ? `<span class="badge">${escapeHtml(b.mimeType)}</span>` : ''}
            </div>
            ${b.text ? `<pre class="diff-view">${escapeHtml(b.text)}</pre>` : ''}
          </div>`;
      }
      if (b.type === 'resource_link') {
        return `<div class="badge secondary"><md-icon style="font-size:16px">link</md-icon>${escapeHtml(b.title || b.name || b.uri || '')}</div>`;
      }
      return `<pre class="diff-view">${escapeHtml(JSON.stringify(b, null, 2))}</pre>`;
    })
    .join('');
}

function renderToolCall(tc: ToolCallDto, sess: SessionStateDto): string {
  const statusClass =
    tc.status === 'completed' ? 'success' : tc.status === 'failed' ? 'error' : 'primary';
  const showCancel = sess.protocolVersion === 2 && (tc.cancellable || tc.status === 'in_progress' || tc.status === 'pending');

  return `
    <div class="protocol-card">
      <div class="row-between">
        <div class="row">
          <md-icon style="font-size:18px">build</md-icon>
          <strong>${escapeHtml(tc.title || tc.name || tc.toolCallId)}</strong>
          ${tc.kind ? `<span class="badge">${escapeHtml(tc.kind)}</span>` : ''}
          <span class="badge ${statusClass}">${escapeHtml(tc.status)}</span>
        </div>
        ${
          showCancel
            ? `<md-text-button class="btn-cancel-tc" data-tc-id="${escapeHtml(tc.toolCallId)}">${escapeHtml(t('chat.cancelToolCall'))}</md-text-button>`
            : ''
        }
      </div>
      ${
        tc.locations.length > 0
          ? `<div class="row">${tc.locations
              .map((loc) => `<span class="badge mono">${escapeHtml(loc.path)}${loc.line ? `:${loc.line}` : ''}</span>`)
              .join('')}</div>`
          : ''
      }
      ${tc.content
        .map((c) => {
          if (c.type === 'diff') {
            const header = c.diffPath
              ? `<div class="mono muted">${escapeHtml(c.diffPath)}</div>`
              : c.diffChanges.length > 0
                ? `<div class="row">${c.diffChanges
                    .map((ch) => `<span class="badge mono">${escapeHtml(ch.operation)} ${escapeHtml(ch.path || '')}</span>`)
                    .join('')}</div>`
                : '';
            const body = c.diffPatch
              ? `<pre class="diff-view">${formatDiffLines(c.diffPatch)}</pre>`
              : `<pre class="diff-view">${formatDiffLines(`- ${c.oldText || ''}\n+ ${c.newText || ''}`)}</pre>`;
            return `${header}${body}`;
          }
          if (c.type === 'content' && c.content) {
            return renderContentBlocks([c.content]);
          }
          if (c.type === 'terminal' && c.terminalId) {
            return `<div class="badge secondary mono"><md-icon style="font-size:16px">terminal</md-icon> ${escapeHtml(c.terminalId)}</div>`;
          }
          return '';
        })
        .join('')}
      ${
        tc.rawInput || tc.rawOutput
          ? `<details>
              <summary class="muted" style="cursor:pointer;font-size:12px">${escapeHtml(t('chat.rawIo'))}</summary>
              <pre class="diff-view">${escapeHtml(JSON.stringify({ input: tc.rawInput, output: tc.rawOutput }, null, 2))}</pre>
            </details>`
          : ''
      }
    </div>
  `;
}

function renderTerminal(term: TerminalDto, sess: SessionStateDto): string {
  const showCancel = sess.protocolVersion === 2 && !term.exited;
  return `
    <div class="protocol-card">
      <div class="row-between">
        <div class="row">
          <md-icon style="font-size:18px">terminal</md-icon>
          <span class="mono" style="font-weight:500">${escapeHtml(term.command || term.terminalId)}</span>
          ${
            term.exited
              ? `<span class="badge ${term.exitCode === 0 ? 'success' : 'error'}">${escapeHtml(
                  t('chat.exited', { code: term.exitCode ?? (term.signal || '?') }),
                )}</span>`
              : `<span class="badge primary">${escapeHtml(t('chat.running'))}</span>`
          }
        </div>
        ${
          showCancel
            ? `<md-text-button class="btn-cancel-term" data-term-id="${escapeHtml(term.terminalId)}">${escapeHtml(t('chat.cancelTerminal'))}</md-text-button>`
            : ''
        }
      </div>
      ${term.cwd ? `<div class="mono muted">${escapeHtml(term.cwd)}</div>` : ''}
      <pre class="terminal-output">${escapeHtml(term.output || '')}</pre>
    </div>
  `;
}

function renderPlan(plan: PlanDto): string {
  if (plan.type === 'markdown' && plan.markdown) {
    return `<div class="protocol-card"><div class="row"><md-icon style="font-size:18px">checklist</md-icon><strong>${escapeHtml(t('chat.plan'))}</strong></div><div class="markdown-body">${renderMarkdown(plan.markdown)}</div></div>`;
  }
  if (plan.type === 'file' && plan.uri) {
    return `<div class="protocol-card"><div class="row"><md-icon style="font-size:18px">description</md-icon><strong>${escapeHtml(t('chat.plan'))}</strong><span class="mono muted">${escapeHtml(plan.uri)}</span></div></div>`;
  }
  return `
    <div class="protocol-card">
      <div class="row"><md-icon style="font-size:18px">checklist</md-icon><strong>${escapeHtml(t('chat.plan'))}</strong></div>
      <div class="stack" style="gap:6px">
        ${plan.entries
          .map((e) => {
            const icon =
              e.status === 'completed'
                ? 'check_circle'
                : e.status === 'in_progress'
                  ? 'pending'
                  : 'radio_button_unchecked';
            return `<div class="plan-entry">
              <md-icon style="font-size:18px">${icon}</md-icon>
              <span>${escapeHtml(e.content)}</span>
              <span class="badge">${escapeHtml(e.priority)}</span>
            </div>`;
          })
          .join('')}
      </div>
    </div>
  `;
}

export function renderChatView(container: HTMLElement): void {
  const { config, connections, sessions, remoteSessions, activeSessionKey } = store.state;
  const connectedAgents = config.agents.filter((a) => connections[a.id]?.status === 'CONNECTED');
  if (!selectedAgentForNewSession || !connectedAgents.some((a) => a.id === selectedAgentForNewSession)) {
    selectedAgentForNewSession = connectedAgents[0]?.id ?? '';
  }

  const activeSessionsList = Object.values(sessions);
  const currentSession = activeSessionKey ? sessions[activeSessionKey] ?? null : null;
  const currentConn = currentSession ? connections[currentSession.agentId] : null;
  const currentAgent = currentSession ? config.agents.find((a) => a.id === currentSession.agentId) : null;

  // Preserve scroll position if user wasn't at the very bottom
  const prevScroll = container.querySelector<HTMLElement>('.chat-scroll');
  const wasNearBottom = prevScroll
    ? prevScroll.scrollHeight - prevScroll.scrollTop - prevScroll.clientHeight < 80
    : true;

  container.className = 'view-container chat-layout';
  container.innerHTML = `
    <aside class="sessions-pane">
      <div class="sessions-header">
        <div class="row-between">
          <strong>${escapeHtml(t('chat.sessions'))}</strong>
          ${
            connectedAgents.length > 0
              ? `<md-icon-button id="btn-refresh-remote" title="${escapeHtml(t('common.refresh'))}"><md-icon>refresh</md-icon></md-icon-button>`
              : ''
          }
        </div>
        ${
          connectedAgents.length > 0
            ? `
          <select id="new-session-agent" class="native-select compact" style="width:100%">
            ${connectedAgents
              .map(
                (a) =>
                  `<option value="${escapeHtml(a.id)}" ${a.id === selectedAgentForNewSession ? 'selected' : ''}>${escapeHtml(a.name)} (v${connections[a.id]?.protocolVersion ?? '?'})</option>`,
              )
              .join('')}
          </select>
          <md-filled-tonal-button id="btn-new-session" style="width:100%">
            <md-icon slot="icon">add</md-icon>
            ${escapeHtml(t('chat.newSession'))}
          </md-filled-tonal-button>`
            : `<div class="muted" style="font-size:12.5px">${escapeHtml(t('chat.noConnectedAgents'))}</div>`
        }
      </div>

      <div class="sessions-list">
        <div class="field-label" style="padding:4px 8px">${escapeHtml(t('chat.activeSessions'))}</div>
        ${
          activeSessionsList.length === 0
            ? `<div class="muted" style="padding:8px;font-size:12.5px">${escapeHtml(t('chat.noSessions'))}</div>`
            : activeSessionsList
                .map((s) => {
                  const k = sessionKey(s.agentId, s.sessionId);
                  const ag = config.agents.find((a) => a.id === s.agentId);
                  const isActive = k === activeSessionKey;
                  return `
                    <button class="session-item ${isActive ? 'active' : ''}" data-agent="${escapeHtml(s.agentId)}" data-session="${escapeHtml(s.sessionId)}">
                      <span class="session-item-title">${escapeHtml(s.title || s.sessionId)}</span>
                      <span class="session-item-meta">
                        <span>${escapeHtml(ag?.name || s.agentId)}</span>
                        <span>· v${s.protocolVersion}</span>
                        <span>· ${escapeHtml(s.state)}</span>
                      </span>
                    </button>`;
                })
                .join('')
        }

        ${
          selectedAgentForNewSession && (remoteSessions[selectedAgentForNewSession]?.length ?? 0) > 0
            ? `
          <md-divider style="margin:8px 0"></md-divider>
          <div class="field-label" style="padding:4px 8px">${escapeHtml(t('chat.remoteSessions'))}</div>
          ${remoteSessions[selectedAgentForNewSession]
            .map((rs) => {
              const conn = connections[selectedAgentForNewSession];
              const isV1 = conn?.protocolVersion === 1;
              return `
                <div class="md-card" style="padding:10px;gap:6px">
                  <div class="session-item-title">${escapeHtml(rs.title || rs.sessionId)}</div>
                  ${rs.cwd ? `<div class="mono muted" style="font-size:11px;overflow:hidden;text-overflow:ellipsis">${escapeHtml(rs.cwd)}</div>` : ''}
                  <div class="row">
                    ${
                      isV1 && conn?.capabilities?.supportsSessionLoad
                        ? `<md-text-button class="btn-load-remote" data-agent="${escapeHtml(selectedAgentForNewSession)}" data-session="${escapeHtml(rs.sessionId)}">${escapeHtml(t('chat.loadV1'))}</md-text-button>`
                        : ''
                    }
                    <md-text-button class="btn-resume-remote" data-agent="${escapeHtml(selectedAgentForNewSession)}" data-session="${escapeHtml(rs.sessionId)}" data-replay="start">${escapeHtml(t('chat.resume'))}</md-text-button>
                    <md-text-button class="btn-delete-remote" data-agent="${escapeHtml(selectedAgentForNewSession)}" data-session="${escapeHtml(rs.sessionId)}">${escapeHtml(t('common.delete'))}</md-text-button>
                  </div>
                </div>`;
            })
            .join('')}`
            : ''
        }
      </div>
    </aside>

    <section class="chat-main">
      ${
        !currentSession
          ? renderEmptyChat(config.agents)
          : renderActiveSession(currentSession, currentAgent?.name ?? currentSession.agentId, currentConn?.capabilities?.supportsSessionFork ?? false)
      }
    </section>
  `;

  // Bind session pane events
  container.querySelector<HTMLSelectElement>('#new-session-agent')?.addEventListener('change', (ev) => {
    selectedAgentForNewSession = (ev.target as HTMLSelectElement).value;
    if (selectedAgentForNewSession) store.loadRemoteSessions(selectedAgentForNewSession);
    renderChatView(container);
  });

  container.querySelector('#btn-new-session')?.addEventListener('click', async () => {
    if (!selectedAgentForNewSession) return;
    try {
      await store.createSession(selectedAgentForNewSession);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelector('#btn-refresh-remote')?.addEventListener('click', () => {
    if (selectedAgentForNewSession) store.loadRemoteSessions(selectedAgentForNewSession);
  });

  container.querySelectorAll<HTMLElement>('.session-item').forEach((el) => {
    el.addEventListener('click', () => {
      store.setActiveSession(el.dataset.agent!, el.dataset.session!);
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-load-remote').forEach((el) => {
    el.addEventListener('click', async () => {
      try {
        const ws = store.getActiveWorkspace();
        const sess = await api.loadV1Session(el.dataset.agent!, el.dataset.session!, ws?.id);
        store.setActiveSession(sess.agentId, sess.sessionId);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-resume-remote').forEach((el) => {
    el.addEventListener('click', async () => {
      try {
        const ws = store.getActiveWorkspace();
        const sess = await api.resumeSession(el.dataset.agent!, el.dataset.session!, {
          workspaceId: ws?.id,
          replayFrom: el.dataset.replay,
        });
        store.setActiveSession(sess.agentId, sess.sessionId);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-delete-remote').forEach((el) => {
    el.addEventListener('click', async () => {
      try {
        await api.deleteSession(el.dataset.agent!, el.dataset.session!);
        await store.loadRemoteSessions(el.dataset.agent!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  // Quick start buttons on empty screen
  container.querySelectorAll<HTMLElement>('.btn-quick-start').forEach((btn) => {
    btn.addEventListener('click', async () => {
      const agentId = btn.dataset.agentId!;
      try {
        if (store.state.connections[agentId]?.status !== 'CONNECTED') {
          await store.connectAgent(agentId);
        }
        await store.createSession(agentId);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  if (!currentSession) return;

  // Scroll to bottom if previously near bottom
  const scrollEl = container.querySelector<HTMLElement>('.chat-scroll');
  if (scrollEl && wasNearBottom) {
    scrollEl.scrollTop = scrollEl.scrollHeight;
  }

  // Topbar actions
  container.querySelector('#btn-rename-session')?.addEventListener('click', async () => {
    const next = window.prompt(t('chat.sessionTitle'), currentSession.title || '');
    if (!next || !next.trim()) return;
    try {
      await api.setSessionTitle(currentSession.agentId, currentSession.sessionId, next.trim());
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelector('#btn-fork-session')?.addEventListener('click', async () => {
    try {
      const ws = store.getActiveWorkspace();
      const forked = await api.forkSession(currentSession.agentId, currentSession.sessionId, ws?.id);
      store.setActiveSession(forked.agentId, forked.sessionId);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelector('#btn-close-session')?.addEventListener('click', async () => {
    try {
      await api.closeSession(currentSession.agentId, currentSession.sessionId);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelector('#btn-delete-session')?.addEventListener('click', async () => {
    try {
      await api.deleteSession(currentSession.agentId, currentSession.sessionId);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  // Config options (v1 & v2)
  container.querySelectorAll<HTMLSelectElement>('.cfg-select').forEach((sel) => {
    sel.addEventListener('change', async () => {
      try {
        await api.setConfigOption(currentSession.agentId, currentSession.sessionId, {
          configId: sel.dataset.configId!,
          value: sel.value,
        });
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.cfg-bool').forEach((sw) => {
    sw.addEventListener('change', async () => {
      const boolValue = Boolean((sw as unknown as { selected: boolean }).selected);
      try {
        await api.setConfigOption(currentSession.agentId, currentSession.sessionId, {
          configId: sw.dataset.configId!,
          boolValue,
        });
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  // V1 Mode & Model selectors
  container.querySelector<HTMLSelectElement>('#v1-mode-select')?.addEventListener('change', async (ev) => {
    try {
      await api.setV1Mode(currentSession.agentId, currentSession.sessionId, (ev.target as HTMLSelectElement).value);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  container.querySelector<HTMLSelectElement>('#v1-model-select')?.addEventListener('change', async (ev) => {
    try {
      await api.setV1Model(currentSession.agentId, currentSession.sessionId, (ev.target as HTMLSelectElement).value);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });

  // V2 Tool call & terminal cancel
  container.querySelectorAll<HTMLElement>('.btn-cancel-tc').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.cancelToolCall(currentSession.agentId, currentSession.sessionId, btn.dataset.tcId!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });

  container.querySelectorAll<HTMLElement>('.btn-cancel-term').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        await api.cancelTerminal(currentSession.agentId, currentSession.sessionId, btn.dataset.termId!);
      } catch (e) {
        store.notify(e instanceof Error ? e.message : String(e), 'error');
      }
    });
  });



  // Attachments
  container.querySelector('#btn-attach-image')?.addEventListener('click', () => {
    container.querySelector<HTMLInputElement>('#image-file-input')?.click();
  });

  container.querySelector<HTMLInputElement>('#image-file-input')?.addEventListener('change', (ev) => {
    const file = (ev.target as HTMLInputElement).files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = String(reader.result || '');
      const base64 = dataUrl.includes(',') ? dataUrl.split(',')[1] : dataUrl;
      draftAttachments = [
        ...draftAttachments,
        { type: 'image', mimeType: file.type || 'image/png', data: base64, name: file.name },
      ];
      renderChatView(container);
    };
    reader.readAsDataURL(file);
  });

  container.querySelector('#btn-attach-text')?.addEventListener('click', () => {
    showAttachResourceForm = !showAttachResourceForm;
    renderChatView(container);
  });

  container.querySelector('#btn-confirm-resource')?.addEventListener('click', () => {
    const uri = container.querySelector<HTMLInputElement>('#res-uri')?.value.trim() || 'file:///note.txt';
    const text = container.querySelector<HTMLTextAreaElement>('#res-text')?.value || '';
    if (!text.trim()) return;
    draftAttachments = [...draftAttachments, { type: 'resource', uri, mimeType: 'text/plain', text }];
    showAttachResourceForm = false;
    renderChatView(container);
  });

  container.querySelectorAll<HTMLElement>('.btn-remove-att').forEach((btn) => {
    btn.addEventListener('click', () => {
      const idx = Number(btn.dataset.idx);
      draftAttachments = draftAttachments.filter((_, i) => i !== idx);
      renderChatView(container);
    });
  });

  // Composer send / cancel & slash command popup
  const textarea = container.querySelector<HTMLTextAreaElement>('#prompt-input');
  const slashMenu = container.querySelector<HTMLElement>('#slash-menu');
  if (textarea) {
    textarea.value = draftText;

    let currentSlashMatches: AvailableCommandDto[] = [];

    const hideSlashMenu = () => {
      currentSlashMatches = [];
      if (slashMenu) {
        slashMenu.hidden = true;
        slashMenu.innerHTML = '';
      }
    };

    const applySlashCommand = (cmd: AvailableCommandDto) => {
      const caret = textarea.selectionStart ?? textarea.value.length;
      const match = getSlashMatch(textarea.value, caret);
      const tail = match ? textarea.value.slice(match.end) : '';
      const prefix = `/${cmd.name}${tail.startsWith(' ') ? '' : ' '}`;
      const nextValue = prefix + tail;
      textarea.value = nextValue;
      draftText = nextValue;
      const nextCaret = `/${cmd.name} `.length;
      textarea.focus();
      textarea.setSelectionRange(nextCaret, nextCaret);
      slashDismissed = false;
      hideSlashMenu();
    };

    const renderSlashMenu = () => {
      if (!slashMenu || currentSession.availableCommands.length === 0 || slashDismissed) {
        hideSlashMenu();
        return;
      }
      const caret = textarea.selectionStart ?? textarea.value.length;
      const match = getSlashMatch(textarea.value, caret);
      if (!match) {
        hideSlashMenu();
        return;
      }
      const matches = filterSlashCommands(currentSession.availableCommands, match.query);
      if (matches.length === 0) {
        hideSlashMenu();
        return;
      }
      currentSlashMatches = matches;
      if (slashActiveIndex >= matches.length) slashActiveIndex = 0;
      if (slashActiveIndex < 0) slashActiveIndex = matches.length - 1;

      slashMenu.innerHTML = matches
        .map(
          (cmd, idx) => `
          <button type="button" class="slash-item ${idx === slashActiveIndex ? 'active' : ''}" role="option" aria-selected="${idx === slashActiveIndex}" data-idx="${idx}">
            <span class="slash-item-main">
              <span class="slash-item-name mono">/${escapeHtml(cmd.name)}</span>
              ${cmd.inputHint ? `<span class="slash-item-hint mono muted">${escapeHtml(cmd.inputHint)}</span>` : ''}
            </span>
            ${cmd.description ? `<span class="slash-item-desc muted">${escapeHtml(cmd.description)}</span>` : ''}
          </button>`,
        )
        .join('');
      slashMenu.hidden = false;

      slashMenu.querySelectorAll<HTMLElement>('.slash-item').forEach((item) => {
        item.addEventListener('mousedown', (ev) => {
          ev.preventDefault();
          const idx = Number(item.dataset.idx);
          const cmd = currentSlashMatches[idx];
          if (cmd) applySlashCommand(cmd);
        });
        item.addEventListener('mouseenter', () => {
          const idx = Number(item.dataset.idx);
          if (idx !== slashActiveIndex) {
            slashActiveIndex = idx;
            slashMenu.querySelectorAll<HTMLElement>('.slash-item').forEach((el, i) => {
              el.classList.toggle('active', i === slashActiveIndex);
              el.setAttribute('aria-selected', String(i === slashActiveIndex));
            });
          }
        });
      });

      slashMenu.querySelector<HTMLElement>('.slash-item.active')?.scrollIntoView({ block: 'nearest' });
    };

    textarea.addEventListener('input', () => {
      draftText = textarea.value;
      slashDismissed = false;
      slashActiveIndex = 0;
      renderSlashMenu();
    });

    textarea.addEventListener('click', () => {
      if (!slashDismissed) renderSlashMenu();
    });

    textarea.addEventListener('blur', () => {
      hideSlashMenu();
    });

    textarea.addEventListener('keydown', (ev) => {
      if (ev.isComposing) return;
      if (slashMenu && !slashMenu.hidden && currentSlashMatches.length > 0) {
        if (ev.key === 'ArrowDown') {
          ev.preventDefault();
          slashActiveIndex = (slashActiveIndex + 1) % currentSlashMatches.length;
          renderSlashMenu();
          return;
        }
        if (ev.key === 'ArrowUp') {
          ev.preventDefault();
          slashActiveIndex = (slashActiveIndex - 1 + currentSlashMatches.length) % currentSlashMatches.length;
          renderSlashMenu();
          return;
        }
        if ((ev.key === 'Enter' && !ev.ctrlKey && !ev.metaKey && !ev.shiftKey) || ev.key === 'Tab') {
          ev.preventDefault();
          const cmd = currentSlashMatches[slashActiveIndex];
          if (cmd) applySlashCommand(cmd);
          return;
        }
        if (ev.key === 'Escape') {
          ev.preventDefault();
          slashDismissed = true;
          hideSlashMenu();
          return;
        }
      }
      if ((ev.ctrlKey || ev.metaKey) && ev.key === 'Enter') {
        ev.preventDefault();
        void sendCurrentPrompt(currentSession, container);
      }
    });
  }

  container.querySelector('#btn-send-prompt')?.addEventListener('click', () => {
    void sendCurrentPrompt(currentSession, container);
  });

  container.querySelector('#btn-cancel-prompt')?.addEventListener('click', async () => {
    try {
      await api.cancelSession(currentSession.agentId, currentSession.sessionId);
    } catch (e) {
      store.notify(e instanceof Error ? e.message : String(e), 'error');
    }
  });
}

async function sendCurrentPrompt(sess: SessionStateDto, container: HTMLElement): Promise<void> {
  const text = draftText.trim();
  const blocks: ContentBlockDto[] = [];
  if (text) blocks.push({ type: 'text', text });
  blocks.push(...draftAttachments);
  if (blocks.length === 0) return;

  draftText = '';
  draftAttachments = [];
  slashActiveIndex = 0;
  slashDismissed = false;
  renderChatView(container);

  try {
    await api.sendPrompt(sess.agentId, sess.sessionId, blocks);
  } catch (e) {
    store.notify(e instanceof Error ? e.message : String(e), 'error');
  }
}

function renderEmptyChat(agents: { id: string; name: string; transport: string }[]): string {
  return `
    <div class="chat-empty">
      <md-icon style="font-size:48px;color:var(--md-sys-color-primary)">forum</md-icon>
      <h2 style="margin:0;font-weight:500">${escapeHtml(t('app.title'))}</h2>
      <p class="muted" style="margin:0">${escapeHtml(t('chat.selectSessionHint'))}</p>
      <div class="row" style="justify-content:center;margin-top:8px">
        ${agents
          .slice(0, 3)
          .map(
            (a) => `
          <md-filled-tonal-button class="btn-quick-start" data-agent-id="${escapeHtml(a.id)}">
            <md-icon slot="icon">bolt</md-icon>
            ${escapeHtml(a.name)}
          </md-filled-tonal-button>`,
          )
          .join('')}
      </div>
    </div>
  `;
}

function renderActiveSession(sess: SessionStateDto, agentName: string, canFork: boolean): string {
  const stateBadgeClass =
    sess.state === 'running' ? 'primary' : sess.state === 'requires_action' ? 'tertiary' : 'secondary';
  const stateLabel =
    sess.state === 'running'
      ? t('chat.running')
      : sess.state === 'requires_action'
        ? t('chat.requiresAction')
        : t('chat.idle');

  const usageParts: string[] = [];
  if (sess.usage?.used != null && sess.usage?.size != null) {
    usageParts.push(`${t('chat.usage')}: ${sess.usage.used.toLocaleString()} / ${sess.usage.size.toLocaleString()}`);
  } else if (sess.usage?.totalTokens != null) {
    usageParts.push(`${sess.usage.totalTokens.toLocaleString()} tok`);
  }
  if (sess.usage?.costAmount != null) {
    usageParts.push(`${t('chat.cost')}: ${sess.usage.costAmount.toFixed(4)} ${sess.usage.costCurrency || 'USD'}`);
  }

  const hasControls =
    sess.configOptions.length > 0 || sess.modes.length > 0 || sess.models.length > 0 || usageParts.length > 0;

  return `
    <div class="chat-topbar">
      <div class="row">
        <strong>${escapeHtml(sess.title || sess.sessionId)}</strong>
        <span class="badge primary">ACP v${sess.protocolVersion}</span>
        <span class="badge">${escapeHtml(agentName)}</span>
        <span class="badge ${stateBadgeClass}">${escapeHtml(stateLabel)}</span>
      </div>
      <div class="row">
        <md-icon-button id="btn-rename-session" title="${escapeHtml(t('chat.renameSession'))}"><md-icon>edit</md-icon></md-icon-button>
        ${
          canFork
            ? `<md-outlined-button id="btn-fork-session"><md-icon slot="icon">fork_right</md-icon>${escapeHtml(t('chat.fork'))}</md-outlined-button>`
            : ''
        }
        <md-text-button id="btn-close-session">${escapeHtml(t('common.close'))}</md-text-button>
        <md-icon-button id="btn-delete-session" title="${escapeHtml(t('common.delete'))}"><md-icon>delete</md-icon></md-icon-button>
      </div>
    </div>

    ${
      hasControls
        ? `
      <div class="chat-controls-bar">
        ${sess.configOptions
          .map((opt) => {
            if (opt.type === 'boolean') {
              return `<label class="row" style="font-size:13px">
                <span>${escapeHtml(opt.name)}</span>
                <md-switch class="cfg-bool" data-config-id="${escapeHtml(opt.id)}" ${opt.currentBoolean ? 'selected' : ''}></md-switch>
              </label>`;
            }
            if (opt.type === 'select') {
              return `<label class="row" style="font-size:13px">
                <span class="muted">${escapeHtml(opt.name)}:</span>
                <select class="native-select compact cfg-select" data-config-id="${escapeHtml(opt.id)}">
                  ${opt.options
                    .map(
                      (o) =>
                        `<option value="${escapeHtml(o.value)}" ${o.value === opt.currentValue ? 'selected' : ''}>${escapeHtml(o.name)}</option>`,
                    )
                    .join('')}
                </select>
              </label>`;
            }
            return '';
          })
          .join('')}

        ${
          sess.modes.length > 0
            ? `<label class="row" style="font-size:13px">
                <span class="muted">${escapeHtml(t('chat.mode'))}:</span>
                <select id="v1-mode-select" class="native-select compact">
                  ${sess.modes
                    .map(
                      (m) =>
                        `<option value="${escapeHtml(m.id)}" ${m.id === sess.currentModeId ? 'selected' : ''}>${escapeHtml(m.name)}</option>`,
                    )
                    .join('')}
                </select>
              </label>`
            : ''
        }

        ${
          sess.models.length > 0
            ? `<label class="row" style="font-size:13px">
                <span class="muted">${escapeHtml(t('chat.model'))}:</span>
                <select id="v1-model-select" class="native-select compact">
                  ${sess.models
                    .map(
                      (m) =>
                        `<option value="${escapeHtml(m.id)}" ${m.id === sess.currentModelId ? 'selected' : ''}>${escapeHtml(m.name)}</option>`,
                    )
                    .join('')}
                </select>
              </label>`
            : ''
        }

        ${usageParts.length > 0 ? `<span class="badge mono" style="margin-left:auto">${escapeHtml(usageParts.join(' · '))}</span>` : ''}
      </div>`
        : ''
    }

    ${sess.state === 'running' ? '<md-linear-progress indeterminate></md-linear-progress>' : ''}

    <div class="chat-scroll">
      ${sess.notices
        .map(
          (n) => `
        <div class="notice-banner ${n.severity === 'error' ? 'error' : ''}">
          <md-icon style="font-size:20px">${n.severity === 'error' ? 'error' : 'info'}</md-icon>
          <div>
            <strong>${escapeHtml(n.title)}</strong>
            ${n.description ? `<div>${escapeHtml(n.description)}</div>` : ''}
          </div>
        </div>`,
        )
        .join('')}

      ${sess.plans.map(renderPlan).join('')}

      ${sess.messages
        .map((m) => {
          if (m.role === 'thought') {
            return `
              <details class="msg-thought">
                <summary><md-icon style="font-size:16px">psychology</md-icon>${escapeHtml(t('chat.thought'))}</summary>
                <div style="margin-top:8px">${renderContentBlocks(m.blocks)}</div>
              </details>`;
          }
          const cls = m.role === 'user' ? 'user' : 'agent';
          return `<div class="msg-bubble ${cls}">${renderContentBlocks(m.blocks)}</div>`;
        })
        .join('')}

      ${sess.toolCalls.map((tc) => renderToolCall(tc, sess)).join('')}
      ${sess.terminals.map((term) => renderTerminal(term, sess)).join('')}

      ${
        sess.compactions.length > 0
          ? sess.compactions
              .map(
                (c) => `
              <div class="protocol-card">
                <div class="row-between">
                  <strong>${escapeHtml(t('chat.compactions'))}</strong>
                  <span class="badge">${escapeHtml(c.status)}</span>
                </div>
                ${renderContentBlocks(c.summary)}
              </div>`,
              )
              .join('')
          : ''
      }
    </div>

    <div class="composer">

      ${
        draftAttachments.length > 0
          ? `<div class="row">
              ${draftAttachments
                .map(
                  (att, idx) => `
                <span class="badge secondary">
                  ${escapeHtml(att.type === 'image' ? att.name || 'image' : att.uri || 'resource')}
                  <button class="btn-remove-att" data-idx="${idx}" style="border:none;background:none;cursor:pointer;color:inherit">×</button>
                </span>`,
                )
                .join('')}
            </div>`
          : ''
      }

      ${
        showAttachResourceForm
          ? `<div class="md-card" style="padding:12px">
              <div class="form-grid">
                <input id="res-uri" class="native-input" placeholder="${escapeHtml(t('chat.resourceUri'))}" value="file:///context.txt" />
              </div>
              <textarea id="res-text" class="native-textarea" placeholder="${escapeHtml(t('chat.resourceContent'))}"></textarea>
              <div class="row">
                <md-filled-tonal-button id="btn-confirm-resource">${escapeHtml(t('common.add'))}</md-filled-tonal-button>
              </div>
            </div>`
          : ''
      }

      <div class="composer-row">
        <input type="file" id="image-file-input" accept="image/*" style="display:none" />
        <md-icon-button id="btn-attach-image" title="${escapeHtml(t('chat.attachImage'))}"><md-icon>image</md-icon></md-icon-button>
        <md-icon-button id="btn-attach-text" title="${escapeHtml(t('chat.attachText'))}"><md-icon>note_add</md-icon></md-icon-button>
        <div class="composer-input-wrap">
          <div id="slash-menu" class="slash-menu" role="listbox" hidden></div>
          <textarea id="prompt-input" class="composer-textarea" placeholder="${escapeHtml(t('chat.placeholder'))}"></textarea>
        </div>
        ${
          sess.state === 'running'
            ? `<md-filled-tonal-button id="btn-cancel-prompt"><md-icon slot="icon">stop</md-icon>${escapeHtml(t('chat.stop'))}</md-filled-tonal-button>`
            : ''
        }
        <md-filled-button id="btn-send-prompt">
          <md-icon slot="icon">send</md-icon>
          ${escapeHtml(t('chat.send'))}
        </md-filled-button>
      </div>
    </div>
  `;
}
