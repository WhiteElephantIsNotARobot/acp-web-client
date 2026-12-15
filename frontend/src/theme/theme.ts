import { argbFromHex, hexFromArgb, themeFromSourceColor } from '@material/material-color-utilities';
import type { ThemeMode } from '../api/types';

export const PRESET_SEED_COLORS = [
  { name: 'Material Violet', hex: '#6750A4' },
  { name: 'Ocean Blue', hex: '#0061A4' },
  { name: 'Teal Mint', hex: '#006A6A' },
  { name: 'Forest Green', hex: '#386A20' },
  { name: 'Terracotta', hex: '#9C4146' },
  { name: 'Amber Gold', hex: '#825500' },
];

function isValidHex(hex: string): boolean {
  return /^#[0-9a-fA-F]{6}$/.test(hex);
}

/**
 * Generates and applies all Material Design 3 color roles (including surface container tiers)
 * from a Material You seed color and light/dark/system theme preference.
 */
export function applyMaterialTheme(seedColor: string, mode: ThemeMode): void {
  const safeHex = isValidHex(seedColor) ? seedColor : '#6750A4';
  const prefersDark = window.matchMedia?.('(prefers-color-scheme: dark)').matches ?? false;
  const isDark = mode === 'DARK' || (mode === 'SYSTEM' && prefersDark);

  const theme = themeFromSourceColor(argbFromHex(safeHex));
  const scheme = isDark ? theme.schemes.dark : theme.schemes.light;
  const neutral = theme.palettes.neutral;

  const root = document.documentElement;
  root.dataset.theme = isDark ? 'dark' : 'light';
  root.style.colorScheme = isDark ? 'dark' : 'light';

  const set = (token: string, argb: number) => {
    root.style.setProperty(`--md-sys-color-${token}`, hexFromArgb(argb));
  };

  set('primary', scheme.primary);
  set('on-primary', scheme.onPrimary);
  set('primary-container', scheme.primaryContainer);
  set('on-primary-container', scheme.onPrimaryContainer);

  set('secondary', scheme.secondary);
  set('on-secondary', scheme.onSecondary);
  set('secondary-container', scheme.secondaryContainer);
  set('on-secondary-container', scheme.onSecondaryContainer);

  set('tertiary', scheme.tertiary);
  set('on-tertiary', scheme.onTertiary);
  set('tertiary-container', scheme.tertiaryContainer);
  set('on-tertiary-container', scheme.onTertiaryContainer);

  set('error', scheme.error);
  set('on-error', scheme.onError);
  set('error-container', scheme.errorContainer);
  set('on-error-container', scheme.onErrorContainer);

  set('background', scheme.background);
  set('on-background', scheme.onBackground);
  set('surface', isDark ? neutral.tone(6) : neutral.tone(98));
  set('on-surface', scheme.onSurface);
  set('surface-variant', scheme.surfaceVariant);
  set('on-surface-variant', scheme.onSurfaceVariant);

  // MD3 Tonal Surface Container roles
  set('surface-dim', isDark ? neutral.tone(6) : neutral.tone(87));
  set('surface-bright', isDark ? neutral.tone(24) : neutral.tone(98));
  set('surface-container-lowest', isDark ? neutral.tone(4) : neutral.tone(100));
  set('surface-container-low', isDark ? neutral.tone(10) : neutral.tone(96));
  set('surface-container', isDark ? neutral.tone(12) : neutral.tone(94));
  set('surface-container-high', isDark ? neutral.tone(17) : neutral.tone(92));
  set('surface-container-highest', isDark ? neutral.tone(22) : neutral.tone(90));

  set('outline', scheme.outline);
  set('outline-variant', scheme.outlineVariant);
  set('inverse-surface', scheme.inverseSurface);
  set('inverse-on-surface', scheme.inverseOnSurface);
  set('inverse-primary', scheme.inversePrimary);
  set('scrim', scheme.scrim);
  set('shadow', scheme.shadow);
}
