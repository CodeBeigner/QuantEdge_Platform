import { useEffect, useState } from 'react';
import type snapshot from '../../public/research/qualification.json';
import { Activity, BookOpen, ChartColumn, ClipboardList, FlaskConical, Layers, Radio, Shield, Wallet } from 'lucide-react';
import './qualification.css';

type Report = typeof snapshot;
const pct = (n: number) => new Intl.NumberFormat('en', { style: 'percent', maximumFractionDigits: 2 }).format(n);
const ratio = (n: number | null) => n == null ? 'Undefined' : n.toFixed(2);

function usable(report: Report) {
  const metric = (row: Report['holding']) => row && [row.net_return, row.cagr, row.max_drawdown].every(Number.isFinite)
    && (row.calmar === null || Number.isFinite(row.calmar));
  return report && typeof report.strategy === 'string' && typeof report.qualified === 'boolean'
    && metric(report.candidate) && Number.isFinite(report.candidate.fills) && metric(report.holding)
    && Array.isArray(report.neighbors) && report.neighbors.length === 2
    && report.neighbors.every(n => metric(n) && Number.isFinite(n.days))
    && Array.isArray(report.folds) && report.folds.length === 4
    && report.folds.every((f, i) => f?.year === 2022 + i && Number.isFinite(f.net_return)
      && Number.isFinite(f.holding_return) && f.regimes && typeof f.regimes === 'object')
    && Number.isFinite(report.stress?.worst_drawdown)
    && ['walk_forward', 'monte_carlo', 'calmar', 'stability'].every(k => typeof report.gates?.[k as keyof Report['gates']] === 'boolean');
}

const workspaces = [
  { group: 'Research', items: [
    { name: 'Qualification', href: '/dashboard', Icon: ChartColumn },
    { name: 'Strategies', href: '/strategies', Icon: Layers },
    { name: 'Backtest lab', href: '/backtest', Icon: FlaskConical },
    { name: 'Strategy agents', href: '/agents', Icon: Radio },
  ] },
  { group: 'Trading', items: [
    { name: 'Market depth', href: '/trade', Icon: Activity },
    { name: 'Paper portfolio', href: '/paper-trading', Icon: ClipboardList },
    { name: 'Trade log', href: '/trade-log', Icon: BookOpen },
    { name: 'Risk limits', href: '/risk', Icon: Shield },
    { name: 'Broker account', href: '/settings', Icon: Wallet },
  ] },
];

function AnnualReturns({ folds }: { folds: Report['folds'] }) {
  const [series, setSeries] = useState<'net_return' | 'holding_return'>('net_return');
  const maximum = Math.max(.01, ...folds.flatMap(row => [Math.abs(row.net_return), Math.abs(row.holding_return)]));
  return <section className="qe-panel qe-chart" aria-labelledby="annual-heading">
    <div className="qe-section-title"><h2 id="annual-heading">Annual net returns</h2>
      <div className="qe-toggle" role="group" aria-label="Return series">
        {(['net_return', 'holding_return'] as const).map(key =>
          <button key={key} aria-pressed={series === key} onClick={() => setSeries(key)}>{key === 'net_return' ? 'Strategy' : 'Buy and hold'}</button>)}
      </div>
    </div>
    <ul aria-label="Annual returns">{folds.map(row => {
      const value = row[series];
      const width = 50 * Math.abs(value) / maximum;
      return <li key={row.year}><span>{row.year}</span><div className="qe-plot" aria-hidden="true">
        <i className={value < 0 ? 'negative' : 'positive'} style={{ left: (value < 0 ? 50 - width : 50) + '%', width: width + '%' }} />
      </div><b>{pct(value)}</b></li>;
    })}</ul>
  </section>;
}

export function QualificationReport({ report }: { report: Report }) {
  const { candidate, holding, stress, gates } = report;
  const passed = Object.values(gates).filter(value => value === true).length;
  const ready = report.qualified && passed === 4;
  const positive = report.folds.filter(f => f.net_return > 0).length;
  const comparisons = [
    { label: '60-day candidate', row: candidate },
    { label: 'Buy and hold', row: holding },
    ...report.neighbors.map(row => ({ label: row.days + '-day neighbor', row })),
  ];
  const checks = [
    { name: 'Walk-forward', pass: gates.walk_forward, detail: positive + '/4 profitable years. Requires at least three and 30 decision days in each regime.' },
    { name: 'Monte Carlo', pass: gates.monte_carlo, detail: pct(stress.worst_drawdown) + ' worst drawdown across 2,000 one-year paths. Limit 35%.' },
    { name: 'Calmar', pass: gates.calmar, detail: ratio(candidate.calmar) + ' against ' + ratio(holding.calmar) + ' for holding. Requires at least 1.00 and a higher ratio than holding.' },
    { name: 'Parameter stability', pass: gates.stability, detail: 'Both neighboring windows must clear the same Calmar hurdle.' },
  ];
  return <>
    <header><span className="qe-scope">Paper research · Binance USD-M</span>
      <h1>Strategy qualification</h1>
      <p>{report.strategy} · Out of sample, January 2022 through December 2025</p>
    </header>
    <section className="qe-verdict" aria-label="Qualification result">
      <strong className={ready ? 'qe-pass' : 'qe-fail'}>{ready ? 'Ready for paper evaluation' : 'Failed qualification'}</strong>
      <span>{passed} of 4 gates passed</span>
    </section>
    <div className="qe-stats">
      <div><span>After-cost return</span><b>{pct(candidate.net_return)}</b></div>
      <div><span>Buy and hold</span><b>{pct(holding.net_return)}</b></div>
      <div><span>Maximum drawdown</span><b>{pct(candidate.max_drawdown)}</b></div>
      <div><span>Simulated fills</span><b>{candidate.fills}</b></div>
    </div>
    <AnnualReturns folds={report.folds} />
    <h2>Qualification gates</h2>
    <ul className="qe-checks">{checks.map(c => <li key={c.name}><div><b>{c.name}</b>
      <span className={c.pass ? 'qe-pass' : 'qe-fail'}>{c.pass ? 'Passed' : 'Failed'}</span></div><p>{c.detail}</p></li>)}</ul>
    <h2>Strategy and benchmark</h2>
    <div className="qe-table"><table><thead><tr><th>Strategy</th><th>Net return</th><th>Annualized</th><th>Drawdown</th><th>Calmar</th></tr></thead>
      <tbody>{comparisons.map(({ label, row }) => <tr key={label}><th>{label}</th><td>{pct(row.net_return)}</td><td>{pct(row.cagr)}</td><td>{pct(row.max_drawdown)}</td><td>{ratio(row.calmar)}</td></tr>)}</tbody></table></div>
    <h2>Walk-forward results</h2>
    <div className="qe-table"><table><thead><tr><th>Test year</th><th>Candidate</th><th>Holding</th><th>Bear days</th><th>Sideways days</th><th>Bull days</th></tr></thead>
      <tbody>{report.folds.map(f => <tr key={f.year}><th>{f.year}</th><td>{pct(f.net_return)}</td><td>{pct(f.holding_return)}</td><td>{f.regimes.bear ?? 0}</td><td>{f.regimes.sideways ?? 0}</td><td>{f.regimes.bull ?? 0}</td></tr>)}</tbody></table></div>
    <p>Each year uses a regime model fitted on the preceding year. The candidate can hold a long position or cash.
      Both portfolios pay 5 basis points in fees and 5 in slippage per side, plus historical funding on open positions.</p>
    <p><a href="/research/qualification.json" download>Download benchmark evidence</a></p>
  </>;
}

function PaperAutomationStatus() {
  const [status, setStatus] = useState('Status unavailable');
  useEffect(() => {
    const controller = new AbortController();
    async function update() {
      try {
        const response = await fetch('/api/v1/paper/automation', { signal: controller.signal, cache: 'no-store' });
        if (!response.ok) throw new Error();
        const data = await response.json();
        if (typeof data.schedulerEnabled !== 'boolean' || typeof data.entriesAllowed !== 'boolean') throw new Error();
        if (!data.schedulerEnabled) setStatus('Scheduler off');
        else if (!data.entriesAllowed) setStatus('New entries paused');
        else if (data.executionMode === 'AUTONOMOUS') setStatus('Experimental entries enabled');
        else if (data.executionMode === 'HUMAN_IN_LOOP') setStatus('Alerts only');
        else setStatus('Routing mode unavailable');
      } catch {
        if (!controller.signal.aborted) setStatus('Status unavailable');
      }
    }
    void update();
    const timer = window.setInterval(update, 30_000);
    return () => { controller.abort(); window.clearInterval(timer); };
  }, []);
  return <div className="qe-automation"><strong>Paper automation</strong><span>{status}</span></div>;
}

export default function DashboardPage() {
  const [report, setReport] = useState<Report>();
  const [error, setError] = useState(false);
  useEffect(() => {
    const ctrl = new AbortController();
    fetch('/research/qualification.json', { signal: ctrl.signal, cache: 'no-cache' })
      .then(async r => {
        if (!r.ok) throw new Error('Report unavailable');
        const result: Report = await r.json();
        if (!usable(result)) {
          throw new Error('Incomplete evidence');
        }
        setReport(result);
      }).catch(() => { if (!ctrl.signal.aborted) setError(true); });
    return () => ctrl.abort();
  }, []);
  return <div className="qe-shell">
    <a className="qe-skip" href="#qualification">Skip to qualification</a>
    <aside className="qe-rail"><a className="qe-brand" href="/dashboard"><span aria-hidden="true">Q</span>QuantEdge</a>
      <nav aria-label="Workspace navigation">{workspaces.map(group => <div key={group.group}>
        <h2>{group.group}</h2>{group.items.map(({ name, href, Icon }) => <a key={href} href={href}
          aria-current={href === '/dashboard' ? 'page' : undefined}><Icon size={16} aria-hidden="true" />{name}</a>)}
      </div>)}</nav><PaperAutomationStatus />
    </aside>
    <main className="qe-report" id="qualification" tabIndex={-1}>
    {report ? <QualificationReport report={report} /> : <p role="status">{error ? 'Qualification evidence unavailable. Status unverified.' : 'Loading qualification evidence…'}</p>}
  </main></div>;
}
