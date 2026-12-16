import { useEffect, useRef } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { toast } from 'sonner';
import { Switch } from '@/components/ui/switch';
import { FieldError } from '@/components/ui/field';
import { api } from './api';
import { t } from './i18n';
import { fieldLabels, collectErrorMessages } from './components/rules/RulePrimitives';
import RewardModeTab from './components/rules/RewardModeTab';
import { normalizeRules, ruleSchema, type Rules } from './schema';

export { Choice, Panel, Row } from './components/rules/RulePrimitives';

/**
 * TV学堂 · 奖励设置页（简洁版）
 * 只暴露两种奖励模式：做题赚时长 / 每日配额。底层复用现有 config 字段，不改后端。
 */
export default function RulesPage({ state, sessionId, switchingChild = false }: { state: any; sessionId: number; switchingChild?: boolean }) {
  const initial = normalizeRules(state?.config);
  const form = useForm<Rules>({ resolver: zodResolver(ruleSchema), defaultValues: initial });
  const c = form.watch();
  const client = useQueryClient();

  const change = (key: any, value: any) =>
    form.setValue(key, value, { shouldDirty: true, shouldValidate: true });

  const configSnapshot = state?.config ? JSON.stringify(state.config) : '';
  const activeChildId = state?.activeChild ?? state?.child?.id ?? '';
  const lastChildId = useRef(activeChildId);
  useEffect(() => {
    if (state?.config && !form.formState.isDirty) {
      form.reset(normalizeRules(state.config));
      lastChildId.current = activeChildId;
    }
  }, [activeChildId, configSnapshot]);

  const failedSignature = useRef('');
  const validationToast = useRef('');
  const save = useMutation({
    mutationFn: (value: Rules) => api('/api/config', 'PUT', value),
    onSuccess: (r, body) => {
      failedSignature.current = '';
      if (JSON.stringify(form.getValues()) === JSON.stringify(body)) {
        form.reset(normalizeRules(r.config));
      }
      client.invalidateQueries({ queryKey: ['state', sessionId] });
      client.invalidateQueries({ queryKey: ['speech', sessionId] });
      toast.success(t('common.t011'));
    },
    onError: (e: any, body) => {
      failedSignature.current = JSON.stringify(body);
      toast.error(e.message);
    },
  });

  useEffect(() => {
    if (!form.formState.isDirty || save.isPending || switchingChild) return;
    const signature = JSON.stringify(c);
    if (failedSignature.current === signature) return;
    const timer = window.setTimeout(async () => {
      if (await form.trigger()) {
        validationToast.current = '';
        save.mutate(form.getValues());
      } else {
        const parsed = ruleSchema.safeParse(form.getValues());
        const msg = (!parsed.success ? parsed.error.issues[0]?.message : undefined) || t('rules.t140');
        if (msg && validationToast.current !== msg) {
          validationToast.current = msg;
          toast.error(msg);
        }
      }
    }, 800);
    return () => window.clearTimeout(timer);
  }, [JSON.stringify(c), form.formState.isDirty, save.isPending, switchingChild]);

  const toggle = (key: any) => (
    <Controller
      name={key}
      control={form.control}
      render={({ field }) => (
        <Switch
          aria-label={fieldLabels[key] || key}
          className="w-8! shrink-0"
          checked={!!field.value}
          onCheckedChange={field.onChange}
        />
      )}
    />
  );

  const number = (key: any, min: number, max: number) => {
    const current = Number((c as any)[key]);
    return (
      <input
        type="number"
        min={min}
        max={max}
        aria-label={fieldLabels[key] || key}
        className="h-9 w-20 rounded-lg border bg-background px-2 text-center text-sm"
        value={Number.isFinite(current) ? current : min}
        onChange={(e) => change(key, Number(e.target.value))}
      />
    );
  };

  const errorMessages = collectErrorMessages(form.formState.errors).map(item => (
    <FieldError key={item.key}>{item.text}</FieldError>
  ));

  return (
    <form onSubmit={form.handleSubmit(v => save.mutate(v), () => {})} className="space-y-4">
      <div className="rounded-xl bg-secondary/40 p-4">
        <h2 className="text-base font-semibold">{t('rules.t138')}</h2>
        <p className="mt-1 text-xs text-muted-foreground">{t('rules.t139')}</p>
      </div>
      <RewardModeTab form={form} c={c} change={change} toggle={toggle} number={number} />
      {errorMessages.length > 0 && <div className="space-y-2">{errorMessages}</div>}
    </form>
  );
}
