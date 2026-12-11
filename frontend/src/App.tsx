import { BrowserRouter, Routes, Route, Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { lazy, Suspense, useState } from 'react';
import { useKeyboard } from '@/hooks/useKeyboard';
import { Toaster } from 'sonner';

import { useAuthStore } from '@/stores/authStore';
import { useWebSocket } from '@/hooks/useWebSocket';
import { navItems } from '@/components/layout/navigation';

import Sidebar from '@/components/layout/Sidebar';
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
  const { prices, connected } = useWebSocket();
  const [notifOpen, setNotifOpen] = useState(false);
  const [cmdPaletteOpen, setCmdPaletteOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);

  useKeyboard('mod+k', (e) => {
    e.preventDefault();
    setCmdPaletteOpen((p) => !p);
  });
  const navigate = useNavigate();
  const location = useLocation();

  return (
    <div className={sidebarCollapsed ? 'workspace-shell collapsed' : 'workspace-shell'}>
      <nav className="workspace-mobile-nav" aria-label="Workspace">
        <label htmlFor="workspace-page">Workspace</label>
        <select id="workspace-page" value={location.pathname} onChange={e => navigate(e.target.value)}>
          {!navItems.some(item => item.path === location.pathname) && <option value={location.pathname}>Setup</option>}
          {navItems.map(item => <option key={item.path} value={item.path}>{item.label}</option>)}
        </select>
        <button onClick={() => useAuthStore.getState().logout()}>Sign out</button>
      </nav>
      <Sidebar collapsed={sidebarCollapsed} onToggle={() => setSidebarCollapsed(c => !c)} />
      <LiveTicker prices={prices} connected={connected} />
      <TopBar
        onOpenCommandPalette={() => setCmdPaletteOpen(true)}
        onToggleNotifications={() => setNotifOpen(true)}
        connected={connected}
      />
      <main style={{
        gridArea: 'main',
        overflowY: 'auto',
        overflowX: 'hidden',
        padding: '1.5rem',
      }}>
        <div className="animate-in" key={location.pathname}>
          <Outlet />
        </div>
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
  return <AppLayout />;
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
      </Routes>
      </Suspense>
    </BrowserRouter>
  );
}
