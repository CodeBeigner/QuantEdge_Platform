import { useEffect, useState } from 'react';
import type snapshot from '../../public/research/qualification.json';
import './qualification.css';

type Report = typeof snapshot;
const pct = (n: number) => new Intl.NumberFormat('en', { style: 'percent', maximumFractionDigits: 2 }).format(n);
const ratio = (n: number | null) => n == null ? 'Undefined' : n.toFixed(2);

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

export default function DashboardPage() {
  const [report, setReport] = useState<Report>();
  const [error, setError] = useState(false);
  useEffect(() => {
    const ctrl = new AbortController();
    fetch('/research/qualification.json', { signal: ctrl.signal, cache: 'no-cache' })
      .then(async r => {
        if (!r.ok) throw new Error('Report unavailable');
        const result: Report = await r.json();
        if (!result.candidate || !result.holding || !Array.isArray(result.folds) ||
            !['walk_forward', 'monte_carlo', 'calmar', 'stability'].every(k => typeof result.gates?.[k as keyof Report['gates']] === 'boolean')) {
          throw new Error('Incomplete evidence');
        }
        setReport(result);
      }).catch(() => { if (!ctrl.signal.aborted) setError(true); });
    return () => ctrl.abort();
  }, []);
  return <main className="qe-report">
    <nav aria-label="Research navigation"><b>QuantEdge</b><a href="/agents">Agents</a><a href="/backtest">Backtest lab</a><a href="/paper-trading">Paper ledger</a></nav>
    {report ? <QualificationReport report={report} /> : <p role="status">{error ? 'Qualification evidence unavailable. Status unverified.' : 'Loading qualification evidence…'}</p>}
  </main>;
}
