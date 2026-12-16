import type { LanguageSetting } from '@/i18n';

/**
 * 中文版锁定简体中文，不再提供语言切换控件。
 * 保留组件导出与原有 Props 签名，调用方（登录页、设置页）无需改动即可继续编译。
 */
export function LanguageSelect(_props: {
  value?: LanguageSetting;
  onChange?: (next: LanguageSetting) => void;
  disabled?: boolean;
  compact?: boolean;
}) {
  return null;
}
