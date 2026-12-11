import { BrowserRouter, Routes, Route, Navigate, Outlet, useLocation, useNavigate, Link } from 'react-router-dom';
import { lazy, Suspense, useState } from 'react';
import { useKeyboard } from '@/hooks/useKeyboard';
import { Toaster } from 'sonner';

import { useAuthStore } from '@/stores/authStore';
import { useWebSocket } from '@/hooks/useWebSocket';
import { navItems } from '@/components/layout/navigation';

import Sidebar, { Brand } from '@/components/layout/Sidebar';
import TopBar from '@/components/layout/TopBar';
import LiveTicker from '@/components/layout/LiveTicker';
import CommandPalette from '@/components/layout/CommandPalette';
import NotificationPanel from '@/components/layout/NotificationPanel';

const AuthPage = lazy(() => import('@/pages/AuthPage').then(m => ({ default: m.AuthPage })));
const FirmSetupPage = lazy(() => import('@/pages/FirmSetupPage').then(m => ({ default: m.FirmSetupPage })));
const AgentsPage = lazy(() => import('@/pages/AgentsPage'));
import DashboardPage from '@/pages/DashboardPage';
const StrategiesPage = lazy(() => import('@/pages/StrategiesPage').then(m => ({ default: m.StrategiesPage })));
const BacktestPage = lazy(() => import('@/pages/BacktestPage').then(m => ({ default: m.BacktestPage })));
const PaperTradingPage = lazy(() => import('@/pages/PaperTradingPage'));
const RiskPage = lazy(() => import('@/pages/RiskPage'));
const SettingsPage = lazy(() => import('@/pages/SettingsPage'));
const TradePage = lazy(() => import('@/pages/TradePage'));
const TradeLogPage = lazy(() => import('@/pages/TradeLogPage'));
const RiskDashboardPage = lazy(() => import('@/pages/RiskDashboardPage'));

function AppLayout() {
  const location = useLocation();
  const signedIn = useAuthStore(s => s.isAuthenticated);
  const isDashboard = location.pathname === '/dashboard' || location.pathname === '/';
  const { prices, connected } = useWebSocket(signedIn && !isDashboard);
  const page = navItems.find(item => item.path === (isDashboard ? '/dashboard' : location.pathname));

  const [notifOpen, setNotifOpen] = useState(false);
  const [cmdPaletteOpen, setCmdPaletteOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);

  useKeyboard('mod+k', (e) => {
    e.preventDefault();
    setCmdPaletteOpen((p) => !p);
  });
  const navigate = useNavigate();

  return (
    <div className={['workspace-shell', sidebarCollapsed && 'collapsed', isDashboard && 'research-home'].filter(Boolean).join(' ')}>
      <a className="desk-skip" href="#workspace-content">Skip to content</a>
      <nav className="workspace-mobile-nav" aria-label="Workspace">
        <Brand compact />
        <select aria-label="Workspace page" value={isDashboard ? '/dashboard' : location.pathname} onChange={e => navigate(e.target.value)}>
          {!page && <option value={location.pathname}>Firm setup</option>}
          {navItems.map(item => <option key={item.path} value={item.path}>{item.label}</option>)}
        </select>
        {signedIn ? <button onClick={() => useAuthStore.getState().logout()}>Sign out</button> : <Link to="/auth">Sign in</Link>}
      </nav>
      <Sidebar collapsed={sidebarCollapsed} onToggle={() => setSidebarCollapsed(c => !c)} />
      {!isDashboard && <LiveTicker prices={prices} connected={connected} />}
      <TopBar onOpenCommandPalette={() => setCmdPaletteOpen(true)} onToggleNotifications={() => setNotifOpen(true)}
        group={page?.group ?? 'Workspace'} page={page?.label ?? 'Firm setup'} signedIn={signedIn} />
      <main className="desk-main" id="workspace-content" tabIndex={-1} key={location.pathname}>
        <div className="desk-content"><Outlet /></div>
      </main>
      <CommandPalette open={cmdPaletteOpen} onClose={() => setCmdPaletteOpen(false)} />
      <NotificationPanel open={notifOpen} onClose={() => setNotifOpen(false)} />
    </div>
  );
}

function ProtectedRoute() {
  const location = useLocation();
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  if (!isAuthenticated) return <Navigate to="/auth" state={{ returnTo: location.pathname }} replace />;
  return <Outlet />;
}

export default function App() {
  return (
    <BrowserRouter>
      <Toaster
        theme="dark"
        position="top-right"
        toastOptions={{
          style: {
            background: 'var(--surface-container-highest)',
            border: 'none',
            borderLeft: '3px solid var(--primary)',
            color: 'var(--on-surface)',
            fontFamily: 'var(--font-body)',
          },
        }}
      />
      <Suspense fallback={<p className="qe-loading" role="status">Loading workspace…</p>}>
        <Routes>
          <Route path="/auth" element={<AuthPage />} />
          <Route element={<AppLayout />}>
            <Route path="/" element={<DashboardPage />} />
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route element={<ProtectedRoute />}>
              <Route path="/firm-setup" element={<FirmSetupPage />} />
              <Route path="/agents" element={<AgentsPage />} />
              <Route path="/trade" element={<TradePage />} />
              <Route path="/strategies" element={<StrategiesPage />} />
              <Route path="/backtest" element={<BacktestPage />} />
              <Route path="/paper-trading" element={<PaperTradingPage />} />
              <Route path="/trade-log" element={<TradeLogPage />} />
              <Route path="/risk" element={<RiskPage />} />
              <Route path="/risk-dashboard" element={<RiskDashboardPage />} />
              <Route path="/settings" element={<SettingsPage />} />
              <Route path="*" element={<Navigate to="/dashboard" replace />} />
            </Route>
          </Route>
        </Routes>
      </Suspense>
    </BrowserRouter>
  );
}
