import { t } from '@/i18n';
import {
  Bot,
  ChevronRight,
  CloudDownload,
  FileText,
  KeyRound,
  Palette,
  RadioTower,
  ShieldCheck,
  Tv,
  Users,
  Volume2,
} from 'lucide-react';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import type { PageId } from './AppNav';
import DevicePanel from './DevicePanel';
import SpeechSettings from './SpeechSettings';
import KeepAlivePanel from './KeepAlivePanel';
import LogsPage from './LogsPage';
import ChildrenPanel from './ChildrenPanel';
import FeedbackPanel from './FeedbackPanel';

export type SectionId =
  | 'device'
  | 'children'
  | 'keepalive'
  | 'display'
  | 'update'
  | 'security'
  | 'integration'
  | 'logs'
  | 'ai'
  | 'speech';

// TV学堂精简版设置分区：移除 AI 大模型配置、第三方集成、日志。
// 保留设备(含 ADB 权限修复)/孩子/朗读/显示/安全/更新。SectionId 类型保留完整以免联动文件编译报错。
export const sections: {
  id: SectionId;
  title: string;
  icon: any;
  group: 'daily' | 'system' | 'advanced';
}[] = [
  // TV学堂：权限修复放首位，用户一眼能找到（明确修复/补充权限 + ADB 指引）
  { id: 'keepalive', title: 'Permission Fix', icon: ShieldCheck, group: 'daily' },
  { id: 'device', title: 'Device Status', icon: Tv, group: 'daily' },
  { id: 'children', title: 'Children', icon: Users, group: 'daily' },
  { id: 'speech', title: 'Speech', icon: Volume2, group: 'daily' },
  { id: 'display', title: 'Display', icon: Palette, group: 'daily' },
  { id: 'security', title: 'Security PIN', icon: KeyRound, group: 'system' },
  { id: 'update', title: 'Check for Updates', icon: CloudDownload, group: 'system' },
];

const GROUP_ORDER: Array<{ key: 'daily' | 'system' | 'advanced'; label: string }> = [
  { key: 'daily', label: 'General' },
  { key: 'system', label: 'System' },
];

function renderSectionBody(
  activeSection: SectionId,
  sessionId: number,
  state: any,
  logout: () => void,
  go: (p: PageId, s?: SectionId) => void,
) {
  if (activeSection === 'children') return <ChildrenPanel sessionId={sessionId} />;
  if (activeSection === 'speech') return <SpeechSettings key={`${sessionId}-${state?.activeChild ?? ''}`} sessionId={sessionId} />;
  if (activeSection === 'keepalive') return <KeepAlivePanel sessionId={sessionId} />;
  if (activeSection === 'display') return <FeedbackPanel state={state} sessionId={sessionId} />;
  if (activeSection === 'logs') return <LogsPage sessionId={sessionId} />;
  return (
    <DevicePanel
      sessionId={sessionId}
      only={activeSection as any}
      onPasswordChanged={logout}
      onOpenKeepAlive={() => go('settings', 'keepalive')}
    />
  );
}

export function SettingsPage({
  section,
  go,
  sessionId,
  state,
  device,
  logout,
  localOnly,
}: {
  section: SectionId | null;
  go: (p: PageId, s?: SectionId) => void;
  sessionId: number;
  state: any;
  device?: any;
  logout: () => void;
  localOnly: boolean;
}) {
  const visibleSections = localOnly ? sections.filter((s) => s.id !== 'update') : sections;
  const resolvedSection: SectionId =
    section && !(localOnly && section === 'update') ? section : 'keepalive';

  const previewText = (id: SectionId): string => {
    if (id === 'device') return device?.name || '';
    if (id === 'update') return device?.version ? `v${device.version}` : '';
    return '';
  };

  return (
    <>
      {/* 移动端与平板：采用分组纯白大圆角列表，点选进入对应二级设置页 */}
      <div className="xl:hidden">
        {section === null ? (
          <div className="space-y-4">
            {GROUP_ORDER.map(({ key }) => {
              const items = visibleSections.filter((s) => s.group === key);
              if (!items.length) return null;
              return (
                <div key={key} className="overflow-hidden rounded-2xl bg-card">
                  {items.map((s, idx) => {
                    const meta = previewText(s.id);
                    return (
                      <div key={s.id}>
                        {idx > 0 && <div className="ms-13 h-px bg-border/80" />}
                        <button
                          type="button"
                          onClick={() => go('settings', s.id)}
                          className="flex w-full items-center gap-3.5 px-4 py-3.5 text-left transition-colors active:bg-accent"
                        >
                          <s.icon className="size-[19px] shrink-0 stroke-[1.75] text-foreground/75" />
                          <span className="min-w-0 flex-1 truncate text-[15px] font-normal text-foreground">
                            {s.title}
                          </span>
                          {meta && (
                            <span className="max-w-[40%] truncate text-sm text-muted-foreground">
                              {meta}
                            </span>
                          )}
                          <ChevronRight className="size-4 shrink-0 text-muted-foreground/60" />
                        </button>
                      </div>
                    );
                  })}
                </div>
              );
            })}
          </div>
        ) : (
          <div className="min-w-0">
            {renderSectionBody(resolvedSection, sessionId, state, logout, go)}
          </div>
        )}
      </div>

      {/* 宽屏桌面端：左侧分组导航 + 右侧限宽内容区 */}
      <Tabs
        value={resolvedSection}
        orientation="vertical"
        onValueChange={(value) => go('settings', value as SectionId)}
        className="hidden xl:grid xl:grid-cols-[13.5rem_minmax(0,1fr)] xl:items-start xl:gap-8"
      >
        <TabsList
          aria-label={t('settings.t007')}
          className="sticky top-14 block h-auto w-full space-y-4 bg-transparent p-0"
        >
          {GROUP_ORDER.map(({ key, label }) => {
            const items = visibleSections.filter((s) => s.group === key);
            if (!items.length) return null;
            return (
              <div key={key} className="space-y-0.5">
                <p className="px-2.5 pb-1 text-2xs font-semibold tracking-wider text-muted-foreground uppercase">
                  {label}
                </p>
                {items.map((s) => (
                  <TabsTrigger
                    key={s.id}
                    value={s.id}
                    className="flex w-full justify-start gap-2.5 rounded-md px-2.5 py-2 text-[13px] font-normal text-muted-foreground shadow-none transition-colors hover:bg-accent hover:text-foreground data-[state=active]:bg-accent data-[state=active]:font-medium data-[state=active]:text-foreground data-[state=active]:shadow-none"
                  >
                    <s.icon className="size-4 stroke-[1.75]" />
                    <span className="truncate">{s.title}</span>
                  </TabsTrigger>
                ))}
              </div>
            );
          })}
        </TabsList>
        <TabsContent value={resolvedSection} className="m-0 w-full min-w-0 max-w-3xl">
          {renderSectionBody(resolvedSection, sessionId, state, logout, go)}
        </TabsContent>
      </Tabs>
    </>
  );
}
