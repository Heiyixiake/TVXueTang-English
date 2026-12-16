export const SYSTEM_LANGUAGE = 'system' as const;

/** The English edition ships with English as the only UI language */
export const SUPPORTED_LOCALES = ['en'] as const;

export type LocaleCode = (typeof SUPPORTED_LOCALES)[number];
export type LanguageSetting = typeof SYSTEM_LANGUAGE | LocaleCode;

export interface LanguageOption {
  code: LocaleCode;
  nativeLabel: string;
}

export const LANGUAGE_OPTIONS: LanguageOption[] = [
  { code: 'en', nativeLabel: 'English' },
];

/** English edition is locked: every input resolves to en. */
export function matchSupportedLocale(_tag?: string | null): LocaleCode | null {
  return 'en';
}

/** English edition is locked: "Follow system" and other languages are not offered; the setting is always en. */
export function normalizeLanguageSetting(_raw?: string | null): LanguageSetting {
  return 'en';
}

export function detectBrowserLocale(_candidates?: readonly string[]): LocaleCode {
  return 'en';
}

export function resolveLocaleCode(
  _setting?: LanguageSetting | string | null,
  _browserLanguages?: readonly string[],
): LocaleCode {
  return 'en';
}

export function formatMessage(
  template: string,
  params?: Record<string, string | number | null | undefined>,
): string {
  if (!params) return template;
  return template.replace(/\{([A-Za-z0-9_]+)\}/g, (all, key) => {
    const value = params[key];
    return value === undefined || value === null ? all : String(value);
  });
}
