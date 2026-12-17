import { t } from '@/i18n';
import {
  BellRing,
  BookOpen,
  BookX,
  ChartColumn,
  KeyRound,
  Settings,
  ShieldCheck,
  SlidersHorizontal,
} from 'lucide-react';

const cardClass =
  'flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border';
const iconWrap = 'flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary';

/** Home "Manage" grid: the bottom nav is gone, so every feature entry lives here in a 2-column grid */
export default function ManageGrid({ planSummary, onReminder }: { planSummary: string; onReminder: () => void }) {
  return (
    <section className="space-y-2.5">
      <h2 className="px-1 text-xs font-medium text-muted-foreground">{t('home.sectionManage')}</h2>
      <div className="grid grid-cols-2 gap-2.5">
        <button type="button" onClick={() => (location.hash = '/rules')} className={cardClass}>
          <span className={iconWrap}><SlidersHorizontal className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardRules')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{planSummary}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/bank')} className={cardClass}>
          <span className={iconWrap}><BookOpen className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardBank')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardBankSub')}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/wrong')} className={cardClass}>
          <span className={iconWrap}><BookX className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardWrong')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardWrongSub')}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/records')} className={cardClass}>
          <span className={iconWrap}><ChartColumn className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardRecords')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardRecordsSub')}</span>
        </button>

        <button type="button" onClick={onReminder} className={cardClass}>
          <span className={iconWrap}><BellRing className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardReminder')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardReminderSub')}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/settings/keepalive')} className={cardClass}>
          <span className={iconWrap}><ShieldCheck className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardPermissions')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardPermissionsSub')}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/settings/security')} className={cardClass}>
          <span className={iconWrap}><KeyRound className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardSecurity')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardSecuritySub')}</span>
        </button>

        <button type="button" onClick={() => (location.hash = '/settings')} className={cardClass}>
          <span className={iconWrap}><Settings className="size-[18px]" /></span>
          <span className="text-[14px] font-medium text-foreground">{t('home.cardSettings')}</span>
          <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardSettingsSub')}</span>
        </button>
      </div>
    </section>
  );
}
