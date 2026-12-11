// @vitest-environment jsdom
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import { act } from 'react';
import { createRoot, type Root } from 'react-dom/client';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import App from '../src/App';
import qualification from '../public/research/qualification.json';
import { api } from '../src/services/api';
import { useAuthStore } from '../src/stores/authStore';

const { setChartData } = vi.hoisted(() => ({ setChartData: vi.fn() }));
vi.mock('../src/hooks/useWebSocket', () => ({ useWebSocket: () => ({ connected: false, prices: {} }) }));
vi.mock('lightweight-charts', () => ({
  CandlestickSeries: {}, HistogramSeries: {}, ColorType: { Solid: 'solid' }, CrosshairMode: { Normal: 0 },
  createChart: () => ({ addSeries: () => ({ setData: setChartData, priceScale: () => ({ applyOptions() {} }) }),
    applyOptions() {}, remove() {}, timeScale: () => ({ fitContent() {} }) }),
}));

const limits = { executionMode: 'AUTONOMOUS', riskPerTradePct: .01, maxEffectiveLeverage: 5,
  dailyLossHaltPct: .05, maxDrawdownPct: .15, maxConcurrentPositions: 3, maxStopDistancePct: .02,
  minRiskRewardRatio: 1.5, feeImpactThreshold: .2 };
const health = { status: 'UP', components: { account: { balance: 480, peakEquity: 500,
  dailyRealizedLoss: 5, exposure: 240, openPositions: 1 }, riskEngine: { status: 'UP' },
  telegram: { status: 'DISABLED' }, strategies: { status: 'UP', count: 3 } } };
const metrics = { metrics: { tradeCount: 0, winRate: null, sharpe: null, maxDrawdownPct: null,
  totalPnl: 0, winningTrades: 0, windowDays: 28, observedDays: 0, missingPnlCount: 0 }, gate: {} };
const replies = new Map<string, unknown>();
let root: Root, client: QueryClient, host: HTMLDivElement;
let sent: { path: string; body: unknown }[];
beforeEach(() => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true);
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} });
  Element.prototype.scrollIntoView = () => {};
  sent = [];
  replies.clear();
  for (const [path, value] of Object.entries({ '/api/v1/risk-config': limits, '/api/v1/system/health': health,
    '/api/v1/paper/quote-session': { enabled: false, armed: false, openPosition: false,
      feed: 'Disabled', evaluated: 0, rejected: 0 }, '/api/v1/paper/metrics': metrics, '/api/v1/trade-logs': [], '/api/v1/paper/trades': [],
    '/api/v1/backtests/multi-tf/candles': [], '/api/v1/agents': [], '/api/v1/paper/automation':
      { schedulerEnabled: true, entriesAllowed: false }, '/api/v1/market-data/depth/BTCUSDT': { bids: [], asks: [] }
  })) replies.set(path, value);
  vi.stubGlobal('fetch', vi.fn(async (url: string, options?: RequestInit) => {
    const path = new URL(url, 'https://fixture.invalid').pathname;
    if (options?.method === 'PUT') {
      const body = JSON.parse(String(options.body));
      sent.push({ path, body });
      replies.set(path, { ...limits, ...body });
    }
    if (options?.method === 'POST' && path.startsWith('/api/v1/paper/quote-session/')) {
      sent.push({ path, body: null });
      const state = { ...(replies.get('/api/v1/paper/quote-session') as object), armed: path.endsWith('/start') };
      replies.set('/api/v1/paper/quote-session', state);
      replies.set(path, state);
    }
    const value = replies.get(path);
    return new Response(JSON.stringify(value ?? { error: 'Fixture unavailable' }),
      { status: value == null ? 503 : 200, headers: { 'Content-Type': 'application/json' } });
  }));
  useAuthStore.setState({ isAuthenticated: true });
  client = new QueryClient({ defaultOptions: { queries: { retry: false, gcTime: Infinity } } });
  host = document.createElement('div');
  document.body.append(host);
  root = createRoot(host);
});
afterEach(async () => {
  await act(async () => root.unmount());
  client.clear();
  host.remove();
  vi.unstubAllGlobals();
});

async function open(path: string) {
  history.replaceState(null, '', path);
  await act(async () => root.render(<QueryClientProvider client={client}><App /></QueryClientProvider>));
}
async function until(check: () => void) {
  const deadline = Date.now() + 4000;
  while (true) {
    await act(async () => { await new Promise(resolve => setTimeout(resolve, 20)); });
    try { check(); return; }
    catch (error) { if (Date.now() >= deadline) throw error; }
  }
}
const content = () => host.querySelector('main')?.textContent ?? host.textContent ?? '';
const click = (el: Element) => act(async () => (el as HTMLElement).click());

it.each([
  ['/dashboard', 'Qualification evidence unavailable'], ['/agents', 'Agent Interface'],
  ['/trade', 'Open paper positions'], ['/strategies', 'Paper routing'], ['/backtest', 'Backtest'],
  ['/paper-trading', 'No paper positions have been recorded yet'], ['/trade-log', 'Trade Log'],
  ['/risk', 'Budget Utilization'], ['/risk-dashboard', 'optional portfolio risk service'],
  ['/settings', 'Delta Exchange'], ['/firm-setup', 'Firm onboarding'],
])('loads %s through the application router', async (path, expected) => {
  await open(path);
  await until(() => expect(content()).toContain(expected));
  expect(location.pathname).toBe(path);
});

it('compares annual returns on the public report and shows the result of each gate', async () => {
  replies.set('/research/qualification.json', qualification);
  useAuthStore.setState({ isAuthenticated: false });
  await open('/');
  await until(() => expect(content()).toContain('Annual net returns'));
  expect(host.querySelector('.rail-nav [aria-current="page"]')?.textContent).toContain('Qualification');
  expect(host.querySelectorAll('.chart-year')).toHaveLength(qualification.folds.length);
  const select = host.querySelector<HTMLSelectElement>('[aria-label="Return series"]')!;
  await act(async () => {
    select.value = 'holding_return';
    select.dispatchEvent(new Event('change', { bubbles: true }));
  });
  expect(host.querySelectorAll('.data-bar.net_return')).toHaveLength(0);
  expect(host.querySelectorAll('.data-bar.holding_return')).toHaveLength(qualification.folds.length);
  expect(host.querySelector('.study-verdict')?.textContent).toBe('Failed qualification');
  expect(host.querySelectorAll('.study-gates .loss')).toHaveLength(4);
});

it('distinguishes an empty paper observation window from measured performance', async () => {
  await open('/paper-trading');
  await until(() => expect(content()).toContain('Paper monitoring criteria'));
  expect(host.querySelectorAll('.coverage-track i')).toHaveLength(28);
  expect(host.querySelectorAll('.coverage-track .elapsed')).toHaveLength(0);
  expect(content()).toContain('Awaiting data');
  expect(content()).toContain('No paper positions have been recorded yet');
  expect(host.querySelector('[aria-label="Close notifications"]')).toBeNull();
});

it('starts and stops a paper session once per operator click', async () => {
  replies.set('/api/v1/paper/quote-session', { enabled: true, armed: false, feed: 'Receiving',
    evaluated: 0, rejected: 0, bid: 100, ask: 100.01, openPosition: false, risingTrend: true,
    plannedRisk: null, plannedR: null, evidence: { closed: 10, wins: 4, nextTargetR: 3, winLower95: .17, netPnl: -1, sumR: -1 } });
  await open('/paper-trading');
  const button = () => host.querySelector<HTMLButtonElement>('.quote-control')!;
  await until(() => expect(button()?.disabled).toBe(false));
  expect(content()).toContain('4 / 10');
  expect(content()).toContain('60% goal missed');
  expect(content()).toContain('3.0R');
  expect(content()).toContain('≤ 0.25%');
  await click(button());
  await until(() => expect(button().textContent).toContain('Stop paper trading'));
  await click(button());
  await until(() => expect(button().textContent).toContain('Start paper trading'));
  expect(sent.map(r => r.path)).toEqual(['/api/v1/paper/quote-session/start', '/api/v1/paper/quote-session/stop']);
});

it('reports alert-only automation on the public dashboard', async () => {
  replies.set('/api/v1/paper/automation', { schedulerEnabled: true, entriesAllowed: true, executionMode: 'HUMAN_IN_LOOP' });
  await open('/dashboard');
  await until(() => expect(host.textContent).toContain('Alerts only'));
  expect(host.textContent).not.toContain('Experimental entries enabled');
});

it('offers a retry when the agent list fails', async () => {
  replies.delete('/api/v1/agents');
  await open('/agents');
  await until(() => expect(content()).toContain('Agent list could not be loaded'));
  expect(content()).not.toContain('No agents yet');
});

it('keeps a protected destination when sign-in is required', async () => {
  useAuthStore.setState({ isAuthenticated: false });
  await open('/paper-trading');
  await until(() => expect(location.pathname).toBe('/auth'));
  expect(history.state.usr.returnTo).toBe('/paper-trading');
});

it('offers a retry when health responds without paper account balances', async () => {
  replies.set('/api/v1/system/health', { status: 'UP', components: {} });
  await open('/risk');
  await until(() => expect(content()).toContain('Risk limits or account balances could not be loaded'));
  expect(content()).not.toContain('Within account loss limits');
});

it('converts editable percentages once and displays ledger exposure and daily loss', async () => {
  await open('/risk');
  await until(() => expect(content()).toContain('Budget Utilization'));
  const row = Array.from(host.querySelectorAll('tr')).find(r => r.textContent?.includes('Risk per trade'))!;
  expect(row.textContent).toContain('1.0%');
  expect(content()).toContain('$5 / $25');
  expect(content()).toContain('0.50x / 5.0x');
  await click(row.querySelector('button')!);
  const input = row.querySelector('input')!;
  expect(input.value).toBe('1');
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, '2.5');
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
  await click(row.querySelector('button')!);
  await until(() => expect(row.textContent).toContain('2.5%'));
  expect(sent).toEqual([{ path: '/api/v1/risk-config', body: { riskPerTradePct: .025 } }]);
});

it('shows separate recoverable failures for metrics and paper history', async () => {
  replies.delete('/api/v1/paper/metrics');
  replies.delete('/api/v1/paper/trades');
  await open('/paper-trading');
  await until(() => expect(host.querySelectorAll('[role=alert]').length).toBe(2));
  expect(content()).not.toContain('No paper positions');
  replies.set('/api/v1/paper/trades', []);
  const panel = [...host.querySelectorAll('[role=alert]')].find(p => p.textContent?.includes('history'))!;
  await click(panel.querySelector('button')!);
  await until(() => expect(content()).toContain('No paper positions'));
});

it('opens a legacy trade with missing outcome numbers', async () => {
  replies.set('/api/v1/trade-logs', [{ tradeId: 'legacy', id: 1, direction: 'BUY', symbol: 'TEST',
    strategyName: 'Trend', entryPrice: 100, stopLossPrice: 99, takeProfitPrice: 103, effectiveLeverage: 1,
    confidence: .8, status: 'CLOSED', outcome: { result: 'WIN' }, createdAt: '2026-01-01T00:00:00Z' }]);
  await open('/trade-log');
  await until(() => expect(host.querySelector('[aria-label="Trade legacy"]')).toBeTruthy());
  await click(host.querySelector('[aria-label="Trade legacy"]')!);
  await until(() => expect(content()).toContain('R-Multiple'));
  expect(content()).not.toContain('NaN');
});

it('navigates from the command palette using the keyboard', async () => {
  await open('/risk');
  await until(() => expect(content()).toContain('Budget Utilization'));
  await click(host.querySelector('[title*="Command Palette"]')!);
  const input = host.querySelector('[aria-label="Search commands and pages"]')!;
  await act(async () => {
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value')!.set!.call(input, 'Trade Log');
    input.dispatchEvent(new Event('input', { bubbles: true }));
  });
  await act(async () => input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true })));
  await until(() => expect(location.pathname).toBe('/trade-log'));
});

it('ignores a late retry for the previous market symbol', async () => {
  type Bars = Awaited<ReturnType<typeof api.getCandles>>;
  let finishRetry!: (bars: Bars) => void;
  const pending = new Promise<Bars>(resolve => { finishRetry = resolve; });
  const candle = (price: number) => ({ time: 1000, open: price, high: price, low: price, close: price });
  const bars = (price: number): Bars => [{ ...candle(price), volume: 1 }];
  const candles = vi.spyOn(api, 'getCandles').mockResolvedValueOnce([]).mockReturnValueOnce(pending).mockResolvedValue(bars(200));
  try {
    await open('/trade');
    const button = (text: string) => Array.from(host.querySelectorAll('main button')).find(b => b.textContent === text)!;
    await until(() => expect(button('Retry')).toBeTruthy());
    await click(button('Retry'));
    await click(button('ETHUSD'));
    await until(() => expect(setChartData).toHaveBeenCalledWith([candle(200)]));
    await act(async () => finishRetry(bars(100)));
    expect(setChartData).not.toHaveBeenCalledWith([candle(100)]);
  } finally {
    candles.mockRestore();
    setChartData.mockClear();
  }
});

it('sends optional dates correctly and displays backtest win rates as percentages', async () => {
  const result = { initialCapital: 500, finalCapital: 510, totalReturnPct: 2, sharpeRatio: 1,
    maxDrawdownPct: 1, winRate: 60, totalTrades: 10, winningTrades: 6, losingTrades: 4,
    profitFactor: 1.2, totalFees: 2, totalSlippage: 1, totalFundingPaid: 0,
    equityCurve: [], tradeLog: [], perStrategyWinRate: { trend_continuation: 60 } };
  replies.set('/api/v1/backtests/multi-tf', result);
  await open('/backtest');
  const runButton = () => Array.from(host.querySelectorAll('button')).find(b => b.textContent?.trim() === 'Run Backtest')!;
  await until(() => expect(runButton()).toBeTruthy());
  await click(runButton());
  await until(() => expect(content()).toContain('60.00%'));
  expect(content().match(/60\.00%/g)).toHaveLength(2);
  expect(content()).not.toContain('6000.00%');
  const call = vi.mocked(fetch).mock.calls.find(([url]) => String(url).endsWith('/backtests/multi-tf'))!;
  expect(JSON.parse(String(call[1]?.body))).toEqual({ symbol: 'BTCUSD', initialCapital: 500, slippageBps: 10 });
});

it('distinguishes a trade-log service failure from an empty ledger', async () => {
  replies.delete('/api/v1/trade-logs');
  await open('/trade-log');
  await until(() => expect(content()).toContain('Trade log could not be loaded'));
});

it('does not replay a write after a lost response', async () => {
  const transport = vi.mocked(fetch).mockRejectedValue(new TypeError('Disconnected'));
  await expect(api.updateRiskConfig({ riskPerTradePct: .01 })).rejects.toThrow('Disconnected');
  expect(transport).toHaveBeenCalledTimes(1);
});
