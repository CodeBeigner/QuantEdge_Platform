import { useQuery } from '@tanstack/react-query';
import { ArrowUpRight, Check, Minus, X, TrendingUp, TrendingDown, BookOpen, CalendarDays } from 'lucide-react';
import { Link } from 'react-router-dom';
import { QuoteSessionPanel } from '@/components/QuoteSessionPanel';
import { api } from '@/services/api';
import { PageHeader } from '@/components/ui/PageHeader';
import type { PaperGate, PaperMetrics, PaperTrade } from '@/types/paperTrading';

const currency = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD' });

function PaperSummary({ metrics }: { metrics: PaperMetrics }) {
  const observed = Math.max(0, Math.min(metrics.windowDays, metrics.observedDays));
  return <section className="paper-summary desk-panel" aria-label="Paper performance">
    <div className="paper-balance">
      <span className="metric-label">Realized paper P&amp;L</span>
      <b className={metrics.totalPnl < 0 ? 'loss' : metrics.totalPnl > 0 ? 'gain' : ''}>{currency.format(metrics.totalPnl)}</b>
      <p>Quote fills include modeled fees and slippage. Candle fills are gross. Both exclude funding.</p>
    </div>
    <div className="paper-coverage"><div className="coverage-label"><CalendarDays size={16}/><h2>Observation window</h2></div>
      <div className="coverage-total"><strong>{observed}</strong><span> / {metrics.windowDays} days</span></div>
      <div className="coverage-track" aria-hidden="true">{Array.from({length:metrics.windowDays}, (_,i) => <i key={i} className={i<observed?'elapsed':''}/>)}</div>
      <p>{metrics.tradeCount} closed trades · {metrics.winningTrades} wins</p>
    </div>
  </section>;
}

function GateDashboard({ metrics, gate }: { metrics: PaperMetrics; gate: PaperGate }) {
  const rows = [
    { label:'Sharpe ratio', target:'Above 1.5', value:metrics.sharpe?.toFixed(2), pass:gate.sharpePass },
    { label:'Maximum drawdown', target:'Below 15%', value:metrics.maxDrawdownPct == null ? null : (metrics.maxDrawdownPct * 100).toFixed(1)+'%', pass:gate.drawdownPass },
    { label:'Win rate', target:'55–65%', value:metrics.winRate == null ? null : (metrics.winRate * 100).toFixed(1)+'%', pass:gate.winRatePass },
    { label:'Closed trades', target:'More than 50', value:String(metrics.tradeCount), pass:gate.tradeCountPass },
    { label:'Observed history', target:'At least 28 days', value:metrics.observedDays+' days', pass:gate.windowPass },
  ];
  return <section className="desk-panel"><div className="panel-heading"><h2>Paper monitoring criteria</h2>
    <span className="desk-tag">{gate.allPass ? 'Criteria met' : 'Collecting evidence'}</span></div>
    <div className="paper-gates">{rows.map(row => <div key={row.label} className="paper-gate">
      <span className="metric-label">{row.label}</span><b>{row.value ?? '—'}</b><small>{row.target}</small>
      <span className={'gate-state '+(row.pass ? 'gain' : row.value == null || !metrics.tradeCount ? '' : 'loss')}>
        {row.pass ? <Check/> : row.value == null || !metrics.tradeCount ? <Minus/> : <X/>}
        {row.pass ? 'Passed' : row.value == null || !metrics.tradeCount ? 'Awaiting data' : 'Unmet'}
      </span>
    </div>)}</div>
  </section>;
}

function TradeRow({ trade }: { trade: PaperTrade }) {
  const isLong = trade.direction === 'LONG';
  const outcome = typeof trade.outcome?.outcome === 'string' ? trade.outcome.outcome : undefined;
  const pnl = trade.outcome?.realized_pnl as number | undefined;
  return (
    <tr className="border-b" style={{ borderColor: 'var(--outline-variant)' }}>
      <td className="py-2 px-3 text-sm font-mono" style={{ color: 'var(--on-surface)' }}>{trade.symbol}</td>
      <td className="py-2 px-3">
        <span className="inline-flex items-center gap-1 text-sm">
          {isLong ? <TrendingUp size={12} className="text-[#00ff88]" /> : <TrendingDown size={12} className="text-[#ef4444]" />}
          {trade.direction}
        </span>
      </td>
      <td className="py-2 px-3 text-sm" style={{ color: 'var(--on-surface-variant)' }}>{trade.strategyName}</td>
      <td className="py-2 px-3 text-sm font-mono">${trade.entryPrice.toFixed(2)}</td>
      <td className="py-2 px-3 text-sm">
        <span className={`px-2 py-0.5 rounded text-xs ${
          trade.status === 'OPEN' ? 'bg-blue-500/20 text-blue-400' : 'bg-gray-500/20 text-gray-400'
        }`}>
          {trade.status}
        </span>
      </td>
      <td className="py-2 px-3 text-sm">{outcome ?? '—'}</td>
      <td className="py-2 px-3 text-sm font-mono" style={{ color: (pnl ?? 0) >= 0 ? 'var(--tertiary)' : 'var(--error)' }}>
        {typeof pnl === 'number' ? `${pnl >= 0 ? '+' : ''}${pnl.toFixed(2)}` : '—'}
      </td>
    </tr>
  );
}

export default function PaperTradingPage() {
  const metrics = useQuery({
    queryKey: ['paper-metrics', 28],
    queryFn: () => api.getPaperMetrics(28),
    refetchInterval: 30_000,
  });
  const trades = useQuery({
    queryKey: ['paper-trades'],
    queryFn: () => api.getPaperTrades(),
    refetchInterval: 30_000,
  });

  return (
    <div className="paper-page">
      <PageHeader title="Paper trading" subtitle="Simulated performance over the last 28 days.">
        <Link className="desk-button" to="/dashboard">Strategy qualification<ArrowUpRight size={15}/></Link>
      </PageHeader>
      <QuoteSessionPanel />
      {metrics.isLoading && <p role="status">Loading paper metrics…</p>}
      {metrics.isError && <p role="alert">Paper metrics could not be refreshed. <button onClick={() => metrics.refetch()}>Retry</button></p>}
      {metrics.data && (
        <>
          <PaperSummary metrics={metrics.data.metrics}/>
          {metrics.data.metrics.missingPnlCount > 0 && <p role="status" className="desk-notice">{metrics.data.metrics.missingPnlCount} closed ledger records lack realized P&amp;L. Totals include priced records only.</p>}
          <GateDashboard metrics={metrics.data.metrics} gate={metrics.data.gate}/>
        </>
      )}

      {trades.isLoading && <p role="status">Loading paper history…</p>}
      {trades.isError && <p role="alert">Paper history could not be refreshed. <button onClick={() => trades.refetch()}>Retry</button></p>}
      {trades.data && (
        <div className="desk-panel">
          <div className="panel-heading"><h2>Trade history</h2><Link className="desk-inline-link" to="/trade-log">Open trade log<ArrowUpRight size={14}/></Link></div>
          {trades.data.length === 0 ? (
            <div className="paper-empty">
              <BookOpen size={23} strokeWidth={1.5}/><p>No paper positions have been recorded yet.</p>
            </div>
          ) : (
            <div className="scroll-table">
              <table className="w-full text-left">
                <thead>
                  <tr className="text-xs uppercase" style={{ color: 'var(--outline)' }}>
                    <th className="py-2 px-3">Symbol</th>
                    <th className="py-2 px-3">Direction</th>
                    <th className="py-2 px-3">Strategy</th>
                    <th className="py-2 px-3">Entry</th>
                    <th className="py-2 px-3">Status</th>
                    <th className="py-2 px-3">Outcome</th>
                    <th className="py-2 px-3">Realized P&L</th>
                  </tr>
                </thead>
                <tbody>
                  {trades.data.map(t => <TradeRow key={t.id} trade={t} />)}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}
    </div>
  );
}
