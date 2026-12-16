import { CloudDownload, KeyRound, Palette, ShieldCheck, Tv, Users, Volume2 } from 'lucide-react';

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

// Lightweight metadata for the parent console settings sections. Kept apart from
// SettingsPage so the sidebar, router and global search do not pull the whole
// settings chunk (device panel, speech, backup, ...) into the initial bundle.
export const sections: {
  id: SectionId;
  title: string;
  icon: any;
  group: 'daily' | 'system' | 'advanced';
}[] = [
  { id: 'keepalive', title: 'Permission Fix', icon: ShieldCheck, group: 'daily' },
  { id: 'device', title: 'Device Status', icon: Tv, group: 'daily' },
  { id: 'children', title: 'Children', icon: Users, group: 'daily' },
  { id: 'speech', title: 'Speech', icon: Volume2, group: 'daily' },
  { id: 'display', title: 'Display', icon: Palette, group: 'daily' },
  { id: 'security', title: 'Security PIN', icon: KeyRound, group: 'system' },
  { id: 'update', title: 'Check for Updates', icon: CloudDownload, group: 'system' },
];
