export interface LocaleMeta {
  code: string;
  label: string;
  nativeName: string;
  dir?: 'ltr' | 'rtl';
}

export type MessageDictionary = Record<string, string>;

interface RegisteredLocale {
  meta: LocaleMeta;
  messages: MessageDictionary;
}

type LocaleListener = (locale: string) => void;

const STORAGE_KEY = 'acp-web-client.locale';

/**
 * Extensible i18n registry.
 * Additional languages can be added at build time or runtime via `i18n.registerLocale(...)`.
 */
class I18nManager {
  private locales = new Map<string, RegisteredLocale>();
  private current = 'en';
  private fallback = 'en';
  private listeners = new Set<LocaleListener>();

  registerLocale(meta: LocaleMeta, messages: MessageDictionary): void {
    const existing = this.locales.get(meta.code);
    this.locales.set(meta.code, {
      meta,
      messages: existing ? { ...existing.messages, ...messages } : { ...messages },
    });
  }

  listLocales(): LocaleMeta[] {
    return Array.from(this.locales.values()).map((entry) => entry.meta);
  }

  getLocale(): string {
    return this.current;
  }

  initFromBrowserOrStorage(preferred?: string): string {
    const stored = preferred || window.localStorage.getItem(STORAGE_KEY) || navigator.language || 'en';
    const resolved = this.resolveLocale(stored);
    this.setLocale(resolved, false);
    return resolved;
  }

  resolveLocale(candidate: string): string {
    if (this.locales.has(candidate)) return candidate;
    const lower = candidate.toLowerCase();
    for (const code of this.locales.keys()) {
      if (code.toLowerCase() === lower) return code;
    }
    const prefix = lower.split('-')[0];
    for (const code of this.locales.keys()) {
      if (code.toLowerCase().startsWith(prefix)) return code;
    }
    return this.fallback;
  }

  setLocale(code: string, persist = true): void {
    const resolved = this.resolveLocale(code);
    this.current = resolved;
    const meta = this.locales.get(resolved)?.meta;
    document.documentElement.lang = resolved;
    document.documentElement.dir = meta?.dir ?? 'ltr';
    if (persist) {
      window.localStorage.setItem(STORAGE_KEY, resolved);
    }
    this.listeners.forEach((fn) => fn(resolved));
  }

  subscribe(listener: LocaleListener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  t(key: string, params?: Record<string, string | number>): string {
    const active = this.locales.get(this.current)?.messages[key];
    const fb = this.locales.get(this.fallback)?.messages[key];
    let text = active ?? fb ?? key;
    if (params) {
      for (const [k, v] of Object.entries(params)) {
        text = text.replaceAll(`{${k}}`, String(v));
      }
    }
    return text;
  }
}

export const i18n = new I18nManager();

export const t = (key: string, params?: Record<string, string | number>): string => i18n.t(key, params);
