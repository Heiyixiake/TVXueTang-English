import { Fragment, createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import en from './locales/en.json';
import {
  LANGUAGE_OPTIONS,
  SYSTEM_LANGUAGE,
  formatMessage,
  normalizeLanguageSetting,
  resolveLocaleCode,
  type LanguageSetting,
  type LocaleCode,
} from './locale-meta';

export type MessageKey = keyof typeof en;
export type MessageParams = Record<string, string | number | null | undefined>;

const STORAGE_KEY = 'sotv_ui_language';
const dictionary: Record<string, string> = en;
const LOCKED_LOCALE: LocaleCode = 'en';

function readStoredSetting(): LanguageSetting {
  try {
    return normalizeLanguageSetting(window.localStorage.getItem(STORAGE_KEY));
  } catch {
    return LOCKED_LOCALE;
  }
}

function persistSetting(_value: LanguageSetting) {
  try {
    // English edition is locked; no language preference is stored
    window.localStorage.removeItem(STORAGE_KEY);
  } catch {
    // Ignore storage errors in private mode or restricted environments
  }
}

let activeCode: LocaleCode = LOCKED_LOCALE;
const listeners = new Set<() => void>();

function notifyListeners() {
  for (const fn of listeners) fn();
}

export function setActiveLocale(_code: LocaleCode) {
  activeCode = LOCKED_LOCALE;
  if (typeof document !== 'undefined') document.documentElement.lang = LOCKED_LOCALE;
  notifyListeners();
}

export function getActiveLocale(): LocaleCode {
  return activeCode;
}

export function t(key: MessageKey | string, params?: MessageParams): string {
  const raw = Object.prototype.hasOwnProperty.call(dictionary, key) ? dictionary[key] : key;
  return formatMessage(raw, params);
}

interface I18nContextValue {
  setting: LanguageSetting;
  locale: LocaleCode;
  setLanguage: (next: LanguageSetting) => void;
  syncFromDevice: (deviceLang?: string | null) => void;
  t: (key: MessageKey | string, params?: MessageParams) => string;
}

const I18nContext = createContext<I18nContextValue>({
  setting: LOCKED_LOCALE,
  locale: LOCKED_LOCALE,
  setLanguage: () => {},
  syncFromDevice: () => {},
  t,
});

export function I18nProvider({ children }: { children: ReactNode }) {
  const [tick, setTick] = useState(0);
  const locale: LocaleCode = resolveLocaleCode(readStoredSetting());

  useEffect(() => {
    const onTick = () => setTick((n) => n + 1);
    listeners.add(onTick);
    return () => { listeners.delete(onTick); };
  }, []);

  useEffect(() => {
    setActiveLocale(locale);
  }, [locale]);

  const setLanguage = useCallback((next: LanguageSetting) => {
    persistSetting(normalizeLanguageSetting(next));
  }, []);

  const syncFromDevice = useCallback((_deviceLang?: string | null) => {
    persistSetting(LOCKED_LOCALE);
  }, []);

  const value = useMemo<I18nContextValue>(
    () => ({ setting: LOCKED_LOCALE, locale, setLanguage, syncFromDevice, t }),
    [locale, tick, setLanguage, syncFromDevice],
  );

  return (
    <I18nContext.Provider value={value}>
      <Fragment key={`${locale}:${tick}`}>{children}</Fragment>
    </I18nContext.Provider>
  );
}

export function useI18n() {
  return useContext(I18nContext);
}

export function useT() {
  return useContext(I18nContext).t;
}

export { LANGUAGE_OPTIONS, SYSTEM_LANGUAGE, normalizeLanguageSetting, resolveLocaleCode };
export type { LanguageSetting, LocaleCode };
