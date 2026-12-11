import { useEffect, useState } from 'react';
import { Bell, ChevronRight, Search } from 'lucide-react';
import { useNotificationStore } from '@/stores/notificationStore';

interface TopBarProps {
  onOpenCommandPalette: () => void;
  onToggleNotifications: () => void;
  group: string;
  page: string;
  signedIn: boolean;
}

export default function TopBar({ onOpenCommandPalette, onToggleNotifications, group, page, signedIn }: TopBarProps) {
  const unread = useNotificationStore(s => s.unreadCount);
  const [time, setTime] = useState(() => new Date());
  useEffect(() => {
    const timer = window.setInterval(() => setTime(new Date()), 1000);
    return () => window.clearInterval(timer);
  }, []);
  return <header className="desk-topbar">
    <div className="desk-crumb"><span>{group}</span><ChevronRight size={13}/><b>{page}</b></div>
    <div className="desk-tools">
      <button className="desk-search" onClick={onOpenCommandPalette} title="Command Palette (Ctrl+K)" aria-label="Search workspace">
        <Search size={15}/><span>Search workspace</span><kbd>⌘ / Ctrl K</kbd>
      </button>
      <time className="desk-clock" dateTime={time.toISOString()}>{time.toISOString().slice(11,19)} UTC</time>
      {signedIn && <button className="desk-bell" title="Notifications" aria-label={unread ? `Notifications, ${unread} unread` : 'Notifications'}
        onClick={onToggleNotifications}><Bell size={18}/>{unread > 0 && <i/>}</button>}
    </div>
  </header>;
}
