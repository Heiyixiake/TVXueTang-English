import type { ReactNode } from 'react';
import { Controller } from 'react-hook-form';
import type { UseFormReturn } from 'react-hook-form';
import { Check, Coins, CalendarDays, Info } from 'lucide-react';
import { Switch } from '@/components/ui/switch';
import { fieldLabels } from './RulePrimitives';
import type { Rules } from '@/schema';

/**
 * TV学堂奖励机制（简洁版）
 *
 * 两种模式，均复用现有 config 字段，不改后端：
 *  - earn（做题赚时长，默认）：difficultyRewardEnabled=true，按题目难度奖励观看分钟数；
 *    dailyMinutes 作为每天可赚/可看的上限。
 *  - quota（每日配额）：difficultyRewardEnabled=false，完成当天轮次即可解锁
 *    dailyMinutes 固定观看时长；roundsPerDay + questionsPerRound 决定每天的学习量。
 */
type Props = {
  form: UseFormReturn<Rules>;
  c: Rules;
  change: (key: any, value: any) => void;
  toggle: (key: any) => ReactNode;
  number: (key: any, min: number, max: number) => ReactNode;
};

const DIFF_LABELS: Record<string, string> = {
  '1': 'Very easy', '2': 'Easy', '3': 'Medium', '4': 'Hard', '5': 'Very hard',
};

const GRADES = ['Grade 1', 'Grade 2', 'Grade 3', 'Grade 4', 'Grade 5', 'Grade 6'];

export default function RewardModeTab({ form, c, change, toggle, number }: Props) {
  const earnMode = c.difficultyRewardEnabled !== false;
  const levels: string[] = Array.isArray(c.quizLevels) ? (c.quizLevels as string[]) : [];

  const toggleGrade = (grade: string) => {
    // 空数组 = 全部年级；此时点某个年级表示「只选它」
    if (levels.length === 0) { change('quizLevels', [grade]); return; }
    const next = levels.includes(grade) ? levels.filter(g => g !== grade) : [...levels, grade];
    // 取消到空 = 回到全部年级
    change('quizLevels', next);
  };

  const setMode = (earn: boolean) => {
    change('difficultyRewardEnabled', earn);
    // 两种模式都需要监督开启；做题上限始终生效
    change('dailyLimitEnabled', true);
    change('supervisionEnabled', true);
    // 配额模式锁轮次；赚时长模式不锁轮次（想多学就多学）
    change('roundsLimitEnabled', !earn);
  };

  return (
    <div className="space-y-5">
      <div className="rounded-xl bg-secondary/60 p-3 text-[13px] leading-relaxed text-muted-foreground">
        <Info className="mb-1 size-4" />
        Choose how learning earns screen time. Changes are saved automatically and synced to the TV.
      </div>

      {/* 做题年级 */}
      <section className="rounded-xl border bg-card p-4">
        <div className="mb-1 text-sm font-medium">Quiz grades</div>
        <div className="mb-3 text-xs text-muted-foreground">Choose the grades your child practises; leave all unselected to practise every grade.</div>
        <div className="flex flex-wrap gap-2">
          {GRADES.map(g => {
            const active = levels.length === 0 || levels.includes(g);
            return (
              <button
                key={g}
                type="button"
                onClick={() => toggleGrade(g)}
                className={`rounded-full border px-3 py-1.5 text-xs transition-colors ${
                  active ? 'border-primary bg-primary text-primary-foreground' : 'border-border bg-background text-muted-foreground'
                }`}
              >{g}</button>
            );
          })}
        </div>
        {levels.length === 0 && <div className="mt-2 text-[11px] text-muted-foreground">Current: all grades</div>}
      </section>

      {/* 模式选择 */}
      <div className="grid grid-cols-2 gap-3">
        <button
          type="button"
          onClick={() => setMode(true)}
          className={`relative flex flex-col items-start gap-2 rounded-2xl border-2 p-4 text-start transition-colors ${
            earnMode ? 'border-primary bg-primary/5' : 'border-border bg-card'
          }`}
        >
          {earnMode && <Check className="absolute end-3 top-3 size-4 text-primary" />}
          <Coins className="size-6 text-primary" />
          <span className="text-sm font-semibold">Earn time by quizzing</span>
          <span className="text-xs leading-relaxed text-muted-foreground">Correct answers add watch time: the more they learn, the more they earn, up to a daily cap.</span>
        </button>
        <button
          type="button"
          onClick={() => setMode(false)}
          className={`relative flex flex-col items-start gap-2 rounded-2xl border-2 p-4 text-start transition-colors ${
            !earnMode ? 'border-primary bg-primary/5' : 'border-border bg-card'
          }`}
        >
          {!earnMode && <Check className="absolute end-3 top-3 size-4 text-primary" />}
          <CalendarDays className="size-6 text-primary" />
          <span className="text-sm font-semibold">Daily quota</span>
          <span className="text-xs leading-relaxed text-muted-foreground">Finish the daily set of questions to unlock a fixed amount of watch time for the day.</span>
        </button>
      </div>

      {earnMode ? (
        <section className="space-y-4">
          <h3 className="text-sm font-semibold">Earn time · Settings</h3>
          <div className="rounded-xl border bg-card p-4">
            <div className="mb-3 flex items-center justify-between gap-3">
              <div>
                <div className="text-sm font-medium">Minutes rewarded per question</div>
                <div className="text-xs text-muted-foreground">Watch minutes rewarded by question difficulty</div>
              </div>
            </div>
            <div className="space-y-2">
              {['1', '2', '3', '4', '5'].map((star) => (
                <div key={star} className="flex items-center justify-between gap-3 rounded-lg bg-secondary/50 px-3 py-2">
                  <span className="text-[13px]">{DIFF_LABELS[star]} question</span>
                  <div className="flex items-center gap-2">
                    <Controller
                      name={`difficultyRewards.${star}`}
                      control={form.control}
                      render={({ field }) => (
                        <input
                          type="number"
                          min={0.1}
                          max={120}
                          step={0.5}
                          aria-label={`${DIFF_LABELS[star]} question reward minutes`}
                          className="h-9 w-20 rounded-lg border bg-background px-2 text-center text-sm"
                          value={Number(field.value ?? 1)}
                          onChange={(e) => field.onChange(Number(e.target.value))}
                        />
                      )}
                    />
                    <span className="w-10 text-xs text-muted-foreground">min</span>
                  </div>
                </div>
              ))}
            </div>
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Daily watch limit</div>
              <div className="text-xs text-muted-foreground">Maximum minutes of viewing per day</div>
            </div>
            {number('dailyMinutes', 1, 480)}
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Questions per round</div>
              <div className="text-xs text-muted-foreground">How many questions in one round</div>
            </div>
            {number('questionsPerRound', 1, 100)}
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Read questions aloud</div>
              <div className="text-xs text-muted-foreground">Automatically read the question aloud</div>
            </div>
            {toggle('autoRead')}
          </div>
        </section>
      ) : (
        <section className="space-y-4">
          <h3 className="text-sm font-semibold">Daily quota · Settings</h3>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Daily watch time</div>
              <div className="text-xs text-muted-foreground">Minutes unlocked after finishing the quota</div>
            </div>
            {number('dailyMinutes', 1, 480)}
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Rounds per day</div>
              <div className="text-xs text-muted-foreground">Complete these rounds to finish the quota</div>
            </div>
            {number('roundsPerDay', 1, 100)}
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Questions per round</div>
              <div className="text-xs text-muted-foreground">How many questions in one round</div>
            </div>
            {number('questionsPerRound', 1, 100)}
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Pass ratio</div>
              <div className="text-xs text-muted-foreground">Share of correct answers needed to pass ({Math.round((c.passRatio ?? 0.6) * 100)}%)</div>
            </div>
            <input
              type="range"
              min={0.1}
              max={1}
              step={0.05}
              aria-label={fieldLabels['passRatio'] || 'Pass ratio'}
              className="w-32"
              value={Number(c.passRatio ?? 0.6)}
              onChange={(e) => change('passRatio', Number(e.target.value))}
            />
          </div>
          <div className="flex items-center justify-between gap-3 rounded-xl border bg-card p-4">
            <div>
              <div className="text-sm font-medium">Read questions aloud</div>
              <div className="text-xs text-muted-foreground">Automatically read the question aloud</div>
            </div>
            {toggle('autoRead')}
          </div>
        </section>
      )}
    </div>
  );
}
