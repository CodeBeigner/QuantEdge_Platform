import { useEffect, useState } from 'react';
import type snapshot from '../../public/research/qualification.json';
import { ArrowDownToLine, Check, CircleX, Clock3, Database, ShieldCheck } from 'lucide-react';
import { PageHeader } from '@/components/ui/PageHeader';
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

const annualSeries = [
  { key: 'net_return', label: 'Strategy' },
  { key: 'holding_return', label: 'Buy and hold' },
] as const;

function AnnualReturns({ folds }: { folds: Report['folds'] }) {
  const [series, setSeries] = useState<'both' | 'net_return' | 'holding_return'>('both');
  const visible = annualSeries.filter(item => series === 'both' || item.key === series);
  const values = folds.flatMap(row => annualSeries.map(item => row[item.key]));
  const step = Math.max(.25, Math.ceil(Math.max(...values.map(Math.abs)) * 2) / 4);
  const high = Math.max(step, Math.ceil(Math.max(...values) / step) * step);
  const low = Math.min(-step, Math.floor(Math.min(...values) / step) * step);
  const y = (value: number) => (high - value) * 100 / (high - low);
  const ticks = Array.from({ length: Math.round((high-low)/step) + 1 }, (_, i) => high - step*i);
  return <section className="desk-panel annual-panel" aria-labelledby="annual-heading">
    <div className="panel-heading"><div><h2 id="annual-heading">Annual net returns</h2><p>Out-of-sample performance by year</p></div>
      <select aria-label="Return series" value={series} onChange={e => setSeries(e.target.value as typeof series)}>
        <option value="both">Compare both</option>{annualSeries.map(item => <option key={item.key} value={item.key}>{item.label}</option>)}
      </select>
    </div>
    <div className="returns-legend">{visible.map(item => <span key={item.key}><i className={item.key}/>{item.label}</span>)}</div>
    <div className="bar-chart" role="group" aria-label="Annual returns">
      {ticks.map(tick => <div key={tick} className={'chart-rule ' + (tick === 0 ? 'zero' : '')} style={{top:y(tick)+'%'}}><span>{pct(tick)}</span></div>)}
      <div className="chart-years">{folds.map(row => <div key={row.year} className="chart-year" tabIndex={0}
        aria-label={row.year + ', ' + visible.map(item => item.label + ' ' + pct(row[item.key])).join(', ')}>
        {visible.map(item => <div className="bar-slot" key={item.key}><i className={'data-bar '+item.key}
          style={{top:y(Math.max(0,row[item.key]))+'%', height: Math.abs(row[item.key])*100/(high-low)+'%'}}/></div>)}
        <span className="chart-year-label">{row.year}</span>
        <span className="bar-tooltip" aria-hidden="true"><strong>{row.year}</strong>{visible.map(item => <span key={item.key}>{item.label} <b>{pct(row[item.key])}</b></span>)}</span>
      </div>)}</div>
    </div>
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
  return <div className="qualification">
    <PageHeader title="Strategy qualification" subtitle={report.strategy}>
      <a className="desk-button" href="/research/qualification.json" download><ArrowDownToLine size={16}/>Download evidence</a>
    </PageHeader>
    <div className="study-meta"><span><Database size={14}/>Binance USD-M</span><span><Clock3 size={14}/>Jan 2022 – Dec 2025</span><PaperAutomationStatus/></div>
    <div className="report-metrics">
      {[{name:'After-cost return',value:pct(candidate.net_return),note:'60-day candidate',tone:candidate.net_return < 0 ? 'loss' : 'gain'},
        {name:'Buy and hold',value:pct(holding.net_return),note:'Same market and costs',tone:holding.net_return < 0 ? 'loss' : 'gain'},
        {name:'Maximum drawdown',value:pct(candidate.max_drawdown),note:'Peak to trough',tone:''},
        {name:'Simulated fills',value:candidate.fills,note:'Across four test years',tone:''}].map(m =>
        <div key={m.name}><span>{m.name}</span><b className={m.tone}>{m.value}</b><small>{m.note}</small></div>)}
    </div>
    <div className="study-panels"><AnnualReturns folds={report.folds}/>
      <section className="desk-panel gate-panel">
        <div className="panel-heading"><div><h2>Qualification gates</h2><p>{passed} of 4 gates passed</p></div><ShieldCheck size={20}/></div>
        <ul className="study-gates">{checks.map(c => <li key={c.name}><details>
          <summary><span>{c.name}</span><b className={'chip '+(c.pass?'gain':'loss')}>{c.pass ? <Check/> : <CircleX/>}{c.pass ? 'Passed' : 'Failed'}</b></summary>
          <p>{c.detail}</p>
        </details></li>)}</ul>
        <strong className={'study-verdict '+(ready?'gain':'loss')}>{ready ? 'Ready for paper evaluation' : 'Failed qualification'}</strong>
      </section>
    </div>
    <section className="desk-panel"><div className="panel-heading"><h2>Strategy and benchmark</h2></div>
    <div className="scroll-table"><table><thead><tr><th>Strategy</th><th>Net return</th><th>Annualized</th><th>Drawdown</th><th>Calmar</th></tr></thead>
      <tbody>{comparisons.map(({ label, row }) => <tr key={label}><th>{label}</th><td className={row.net_return < 0 ? 'loss':'gain'}>{pct(row.net_return)}</td><td>{pct(row.cagr)}</td><td>{pct(row.max_drawdown)}</td><td>{ratio(row.calmar)}</td></tr>)}</tbody></table></div></section>
    <section className="desk-panel"><div className="panel-heading"><h2>Walk-forward results</h2></div>
    <div className="scroll-table"><table><thead><tr><th>Test year</th><th>Candidate</th><th>Holding</th><th>Bear days</th><th>Sideways days</th><th>Bull days</th></tr></thead>
      <tbody>{report.folds.map(f => <tr key={f.year}><th>{f.year}</th><td>{pct(f.net_return)}</td><td>{pct(f.holding_return)}</td><td>{f.regimes.bear ?? 0}</td><td>{f.regimes.sideways ?? 0}</td><td>{f.regimes.bull ?? 0}</td></tr>)}</tbody></table></div>
    <p className="panel-note">Each year uses a regime model fitted on the preceding year. The candidate can hold a long position or cash.
      Both portfolios pay 5 basis points in fees and 5 in slippage per side, plus historical funding on open positions.</p></section>
  </div>;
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
  return <span className="automation-status"><i/>Paper automation · {status}</span>;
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
  if (report) return <QualificationReport report={report}/>;
  return <section><PageHeader title="Strategy qualification" subtitle="Out-of-sample strategy research" />
    <PaperAutomationStatus/><p className="desk-notice" role="status">{error ? 'Qualification evidence unavailable. Status unverified.' : 'Loading qualification evidence…'}</p>
  </section>;
}
