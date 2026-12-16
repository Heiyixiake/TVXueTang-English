import { t } from '@/i18n';
import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  BellRing,
  BookOpen,
  ChartColumn,
  ChartNoAxesCombined,
  ChevronRight,
  KeyRound,
  LockKeyhole,
  LockKeyholeOpen,
  ShieldCheck,
  SlidersHorizontal,
} from 'lucide-react';
import { toast } from 'sonner';
import { api } from './api';
import RemoteActionDialog, { type CustomRemoteAction } from './components/remote/RemoteActionDialog';
import ReminderDialog from './components/remote/ReminderDialog';
import HomeActionNotices from './components/remote/HomeActionNotices';
import RemoteSummaryCard from './components/remote/RemoteSummaryCard';
import { defaults } from './schema';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { FieldDescription } from '@/components/ui/field';

const fmt = (seconds: number) => {
  const minutes = Math.ceil(seconds / 60);
  if (minutes >= 60) {
    const h = Math.floor(minutes / 60);
    const m = minutes % 60;
    return m ? `${t('remote.hoursOnly', { p1: h })}${t('remote.t114', { p1: m })}` : t('remote.hoursOnly', { p1: h });
  }
  return t('keepalive.t010', { p1: minutes });
};

const reasonText: Record<string, string> = {
  get quota() { return t('remote.t115'); },
  get rounds() { return t('remote.t116'); },
  get schedule() { return t('remote.t117'); },
  get timeup() { return t('remote.t118'); },
  get rest() { return t('remote.t119'); },
  get feedback() { return t('remote.t120'); },
  get app_restricted() { return t('rules.appAccessLabel'); },
  get ''() { return t('remote.t121'); },
};

export default function RemotePage({
  state,
  sessionId,
  device,
  update,
  localOnly,
}: {
  state: any;
  sessionId: number;
  device?: any;
  update?: any;
  localOnly?: boolean;
}) {
  const client = useQueryClient();
  const history = useQuery({
    queryKey: ['history', sessionId],
    queryFn: () => api('/api/history?days=7'),
  });
  const days = history.data?.items || [];
  const learning = state?.learning;
  const study = state?.study || {};
  const supervisionEnabled = state?.config?.supervisionEnabled !== false;
  const override = learning?.override;

  const [now, setNow] = useState(Date.now());
  const [base, setBase] = useState({ at: Date.now(), left: 0 });
  useEffect(() => {
    setBase({ at: Date.now(), left: override?.remainingSeconds || 0 });
  }, [override?.remainingSeconds, override?.at]);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const left = Math.max(0, base.left - Math.max(0, Math.floor((now - base.at) / 1000)));

  const switchMode = useMutation({
    mutationFn: (patch: Record<string, any>) =>
      api('/api/config', 'PUT', { ...defaults, ...(state?.config || {}), ...patch }),
    onSuccess: (result, patch) => {
      client.setQueryData(['state', sessionId], (old: any) =>
        old ? { ...old, config: result.config } : old,
      );
      client.invalidateQueries({ queryKey: ['state', sessionId] });
      if ('supervisionEnabled' in patch) {
        toast.success(
          patch.supervisionEnabled ? t('remote.t122') : t('remote.t123'),
        );
      } else {
        toast.success(t('remote.t124'));
      }
    },
    onError: (error: any) => toast.error(error.message),
  });

  const run = useMutation({
    mutationFn: (body: { action: string; minutes?: number; label: string; untilShutdown?: boolean }) =>
      api('/api/remote', 'POST', {
        action: body.action,
        minutes: body.minutes || 0,
        untilShutdown: body.untilShutdown || false,
      }),
    onSuccess: (result, body) => {
      client.setQueryData(['state', sessionId], (old: any) =>
        old ? { ...old, learning: result.learning } : old,
      );
      client.invalidateQueries({ queryKey: ['state', sessionId] });
      toast.success(body.label);
    },
    onError: (error: any) => toast.error(error.message),
  });
  const go = (action: string, minutes: number, label: string) => run.mutate({ action, minutes, label });
  const mode = override?.mode as 'unlock' | 'lock' | 'indefinite' | undefined;
  const untilShutdown = mode === 'unlock' && override?.untilShutdown === true;

  const [adjustSign, setAdjustSign] = useState(1);
  const [confirmOpen, setConfirmOpen] = useState(false);
  const [reminderOpen, setReminderOpen] = useState(false);
  const [custom, setCustom] = useState<CustomRemoteAction | null>(null);

  function submitCustom() {
    const minutes = Number(custom?.minutes);
    if (!custom) return;
    if (custom.mode === 'unlock' && custom.untilShutdown) {
      run.mutate({ action: 'unlock', minutes: 0, untilShutdown: true, label: t('remote.t125') });
      setCustom(null);
      return;
    }
    if (custom.mode === 'credit') {
      if (!Number.isInteger(minutes) || minutes < 1 || minutes > 480) {
        return toast.error(t('remote.t126'));
      }
      go(
        'credit',
        minutes * adjustSign,
        adjustSign > 0 ? t('remote.t127', { p1: minutes }) : t('remote.t128', { p1: minutes }),
      );
      setCustom(null);
      return;
    }
    if (
      custom.mode !== 'indefinite' &&
      (!Number.isInteger(minutes) || minutes < 1 || minutes > (custom.mode === 'unlock' ? 1440 : 10080))
    ) {
      return toast.error(custom.mode === 'unlock' ? t('remote.t129') : t('remote.t130'));
    }
    go(
      custom.mode,
      minutes,
      custom.mode === 'unlock' ? t('remote.t131', { p1: fmt(minutes * 60) }) : t('remote.t132', { p1: fmt(minutes * 60) }),
    );
    setCustom(null);
  }

  if (!learning) return <FieldDescription className="py-16 text-center">{t('remote.t133')}</FieldDescription>;
  const used = Number(learning.usedMinutes || 0);
  const limit =
    learning.todayLimitMinutes === null
      ? null
      : Number(learning.todayLimitMinutes ?? state.config?.dailyMinutes ?? 40);
  const blocked = supervisionEnabled && (mode === 'lock' || (!mode && !learning.free && !!learning.reason));
  const unlimited = !supervisionEnabled || mode === 'indefinite';
  const remaining = mode ? left : (learning.remainingSeconds || 0) + (learning.freeQuotaSeconds || 0);
  const open = (action: 'unlock' | 'lock') => setCustom({ mode: action, minutes: '30' });
  const quickStudy = !!(state.config?.memorizeFirst || state.config?.spacedRepetitionEnabled);
  const statusLabel =
    mode === 'indefinite'
      ? t('remote.t134')
      : mode === 'unlock'
        ? t('remote.t135')
        : mode === 'lock'
          ? t('remote.t136')
          : learning.free
            ? t('remote.t028')
            : reasonText[learning.reason] || t('remote.t121');

  const planSummary = !supervisionEnabled
    ? state.config?.memorizeFirst
      ? t('rules.t025')
      : t('remote.t137', { p1: state.config?.questionsPerRound || 0 })
    : t('remote.planSummary', {
        p1: state.config?.questionsPerRound || 0,
        p2: state.config?.difficultyRewardEnabled
          ? t('remote.t138')
          : t('remote.t139', { p1: state.config?.sessionMinutes || 0 }),
      });

  return (
    <div className="space-y-4 pb-6">
      <HomeActionNotices
        supervisionEnabled={supervisionEnabled}
        questionCount={state?.questions}
        device={device}
        update={update}
        localOnly={localOnly}
      />

      <div className="grid grid-cols-2 rounded-xl bg-secondary p-1" role="tablist" aria-label={t('remote.t140')}>
        <button
          type="button"
          role="tab"
          aria-selected={!supervisionEnabled}
          disabled={switchMode.isPending}
          onClick={() => {
            if (supervisionEnabled) switchMode.mutate({ supervisionEnabled: false });
          }}
          className={`rounded-lg px-3 py-2 text-[13px] transition-colors ${
            !supervisionEnabled
              ? 'bg-card font-semibold text-foreground shadow-xs'
              : 'font-normal text-muted-foreground hover:text-foreground'
          }`}
        >{t('remote.t141')}</button>
        <button
          type="button"
          role="tab"
          aria-selected={supervisionEnabled}
          disabled={switchMode.isPending}
          onClick={() => {
            if (!supervisionEnabled) switchMode.mutate({ supervisionEnabled: true });
          }}
          className={`rounded-lg px-3 py-2 text-[13px] transition-colors ${
            supervisionEnabled
              ? 'bg-card font-semibold text-foreground shadow-xs'
              : 'font-normal text-muted-foreground hover:text-foreground'
          }`}
        >{t('remote.t142')}</button>
      </div>

      <RemoteSummaryCard
        sessionId={sessionId}
        supervisionEnabled={supervisionEnabled}
        quickStudy={quickStudy}
        questionCount={state?.questions}
        study={study}
        learning={learning}
        config={state.config}
        mode={mode}
        statusLabel={statusLabel}
        used={used}
        limit={limit}
        blocked={blocked}
        unlimited={unlimited}
        untilShutdown={untilShutdown}
        remaining={remaining}
        pending={run.isPending}
        switching={switchMode.isPending}
        onCancelOverride={() => go('cancel', 0, t('remote.t143'))}
        onOpenUnlock={() => open('unlock')}
        onOpenLock={() => open('lock')}
        onOpenCredit={() => {
          setAdjustSign(1);
          setCustom({ mode: 'credit', minutes: '15' });
        }}
        onEnableQuickStudy={() =>
          switchMode.mutate({ memorizeFirst: true, spacedRepetitionEnabled: true })
        }
      />

      {/* 常用管理：统一的 2 列卡片网格，替代原先层层堆叠的列表行 */}
      <section className="space-y-2.5">
        <h2 className="px-1 text-xs font-medium text-muted-foreground">{t('home.sectionManage')}</h2>
        <div className="grid grid-cols-2 gap-2.5">
          <button
            type="button"
            onClick={() => (location.hash = '/rules')}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <SlidersHorizontal className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardRules')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{planSummary}</span>
          </button>

          <button
            type="button"
            onClick={() => setReminderOpen(true)}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <BellRing className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardReminder')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardReminderSub')}</span>
          </button>

          <button
            type="button"
            onClick={() => (location.hash = '/settings/keepalive')}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <ShieldCheck className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardPermissions')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardPermissionsSub')}</span>
          </button>

          <button
            type="button"
            onClick={() => (location.hash = '/bank')}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <BookOpen className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardBank')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardBankSub')}</span>
          </button>

          <button
            type="button"
            onClick={() => (location.hash = '/records')}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <ChartColumn className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardRecords')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardRecordsSub')}</span>
          </button>

          <button
            type="button"
            onClick={() => (location.hash = '/settings/security')}
            className="flex flex-col items-start gap-2 rounded-2xl bg-card p-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
          >
            <span className="flex size-9 items-center justify-center rounded-xl bg-primary/10 text-primary">
              <KeyRound className="size-[18px]" />
            </span>
            <span className="text-[14px] font-medium text-foreground">{t('home.cardSecurity')}</span>
            <span className="line-clamp-1 text-[11px] text-muted-foreground">{t('home.cardSecuritySub')}</span>
          </button>
        </div>
      </section>

      {/* 学情速览：只保留一行汇总，完整趋势在「学情」页，避免首页信息过载 */}
      {days.length > 0 && (
        <button
          type="button"
          onClick={() => (location.hash = '/records')}
          className="flex w-full items-center gap-3 rounded-2xl bg-card px-4 py-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border"
        >
          <span className="flex size-9 shrink-0 items-center justify-center rounded-xl bg-secondary text-foreground/75">
            <ChartNoAxesCombined className="size-[18px]" />
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-[14px] font-medium text-foreground">{t('home.weekSummary')}</span>
            <span className="block text-[11px] text-muted-foreground">
              {days.length} {t('remote.t149')} · {days[0]?.accuracy ?? 0}% · {Number(days[0]?.watch ?? 0).toFixed(0)} {t('common.t024')}
            </span>
          </span>
          <ChevronRight className="size-4 shrink-0 text-muted-foreground/60" />
        </button>
      )}

      {/* 暂停/恢复管控：从功能列表移出，按需单独呈现 */}
      {supervisionEnabled && (!mode || mode === 'indefinite') && (
        <button
          type="button"
          disabled={run.isPending}
          onClick={() => (mode === 'indefinite' ? go('cancel', 0, t('remote.t145')) : setConfirmOpen(true))}
          className={`flex w-full items-center gap-3 rounded-2xl bg-card px-4 py-3.5 text-left transition-colors active:bg-accent dark:border dark:border-border ${mode === 'indefinite' ? 'text-primary' : 'text-destructive'}`}
        >
          {mode === 'indefinite' ? <LockKeyhole className="size-[18px] shrink-0" /> : <LockKeyholeOpen className="size-[18px] shrink-0" />}
          <span className="min-w-0 flex-1 text-[14px] font-medium">{mode === 'indefinite' ? t('remote.t146') : t('remote.t147')}</span>
          <ChevronRight className="size-4 shrink-0 opacity-60" />
        </button>
      )}

      <Dialog open={confirmOpen} onOpenChange={setConfirmOpen}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>{t('remote.t151')}</DialogTitle>
            <DialogDescription>{t('remote.t152')}</DialogDescription>
          </DialogHeader>
          <DialogFooter>
            <Button variant="outline" onClick={() => setConfirmOpen(false)}>{t('common.t001')}</Button>
            <Button
              variant="destructive"
              disabled={run.isPending}
              onClick={() => {
                go('indefinite', 0, t('remote.t134'));
                setConfirmOpen(false);
              }}
            >{t('remote.t153')}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <RemoteActionDialog
        custom={custom}
        isTv={state?.device?.flavor === 'tv'}
        adjustSign={adjustSign}
        balanceMinutes={Math.ceil(((learning.remainingSeconds || 0) + (learning.freeQuotaSeconds || 0)) / 60)}
        pending={run.isPending}
        onChangeCustom={setCustom}
        onChangeAdjustSign={setAdjustSign}
        onSubmit={submitCustom}
      />
      <ReminderDialog open={reminderOpen} onOpenChange={setReminderOpen} />
    </div>
  );
}
