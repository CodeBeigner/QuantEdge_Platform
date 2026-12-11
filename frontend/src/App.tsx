import { BrowserRouter, Routes, Route, Navigate, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { lazy, Suspense, useState, useEffect } from 'react';
import { useKeyboard } from '@/hooks/useKeyboard';
import { Toaster } from 'sonner';

import { useAuthStore } from '@/stores/authStore';
import { useWebSocket } from '@/hooks/useWebSocket';
import { api } from '@/services/api';
import type { FirmProfile } from '@/types';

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
  const [, setFirm] = useState<FirmProfile | null>(null);
  const [firmLoading, setFirmLoading] = useState(true);
  const [notifOpen, setNotifOpen] = useState(false);
  const [cmdPaletteOpen, setCmdPaletteOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);

  useKeyboard('mod+k', (e) => {
    e.preventDefault();
    setCmdPaletteOpen((p) => !p);
  });
  const navigate = useNavigate();
  const location = useLocation();

  useEffect(() => {
    api.getFirm().then((f) => {
      setFirm(f);
      setFirmLoading(false);
    }).catch(err => { console.error('Failed to fetch firm profile:', err); setFirmLoading(false); });
  }, []);

  if (firmLoading) {
    return (
      <div style={{ minHeight: '100vh', display: 'flex', alignItems: 'center', justifyContent: 'center', background: 'var(--surface)' }}>
        <div style={{ textAlign: 'center' }}>
          <div style={{
            width: 56, height: 56, margin: '0 auto 1rem',
            background: 'linear-gradient(135deg, var(--primary), var(--primary-container))',
            display: 'flex', alignItems: 'center', justifyContent: 'center',
            fontFamily: 'var(--font-display)', fontWeight: 700, fontSize: '1.5rem',
            color: 'var(--surface-container-lowest)',
          }}>
            Q
          </div>
          <p style={{ fontFamily: 'var(--font-mono)', fontSize: '0.75rem', color: 'var(--outline)' }}>
            Loading QuantEdge...
          </p>
        </div>
      </div>
    );
  }

  return (
    <div
      style={{
        display: 'grid',
        gridTemplateColumns: sidebarCollapsed ? 'var(--sidebar-collapsed) 1fr' : 'var(--sidebar-width) 1fr',
        gridTemplateRows: 'var(--ticker-height) var(--topbar-height) 1fr',
        gridTemplateAreas: '"sidebar ticker" "sidebar topbar" "sidebar main"',
        height: '100vh',
        width: '100vw',
        overflow: 'hidden',
        transition: 'grid-template-columns 200ms ease-out',
      }}
    >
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
