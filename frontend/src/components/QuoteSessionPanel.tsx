import { useEffect, useRef } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Activity, Play, Square } from 'lucide-react';
import { api } from '@/services/api';
import replay from '@/research/quote-replay.json';

const key = ['paper-quote-session'];
const price = new Intl.NumberFormat('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const time = (value: number | null | undefined, unit: string) => value == null ? '—' : value.toLocaleString('en-US', { maximumFractionDigits: 2 }) + ' ' + unit;

export function QuoteSessionPanel() {
  const client = useQueryClient();
  const session = useQuery({ queryKey: key, queryFn: api.quoteSession, refetchInterval: 2000, retry: false });
  const control = useMutation({
    mutationFn: api.controlQuoteSession,
    onMutate: () => client.cancelQueries({ queryKey: key }),
    onSuccess: data => client.setQueryData(key, data),
    onSettled: () => client.invalidateQueries({ queryKey: key }),
  });
  const data = session.data;
  const lastFills = useRef<number | undefined>(undefined);
  useEffect(() => {
    const count = data?.fills;
    if (count == null) return;
    if (lastFills.current != null && count !== lastFills.current) {
      for (const name of ['paper-trades', 'paper-metrics', 'tradeLogs', 'market-paper-positions']) {
        void client.invalidateQueries({ queryKey: [name] });
      }
    }
    lastFills.current = count;
  }, [data?.fills, client]);
  const fresh = !session.isError && data?.feed === 'Receiving';
  const draining = !data?.armed && data?.openPosition;
  const label = data?.armed ? 'Stop paper trading' : 'Start paper trading';
  const error = control.error as (Error & { status?: number }) | null;
  return <section className="desk-panel quote-desk" aria-labelledby="quote-heading">
    <header className="quote-head">
      <div><div className="quote-instrument"><Activity size={15}/> BTCUSDT · Binance USD-M</div>
        <h2 id="quote-heading">Quote-driven session</h2>
        <p>Experimental book-pressure strategy · Up to 25% of paper equity per entry, capped at $150</p></div>
      <button className={'quote-control' + (data?.armed ? ' stop' : '')}
        disabled={control.isPending || !data || (!data.armed && (!fresh || draining))}
        onClick={() => control.mutate(data?.armed ? 'stop' : 'start')}>
        {data?.armed ? <Square size={14}/> : <Play size={15}/>}
        {control.isPending ? 'Updating…' : draining ? 'Closing position…' : label}
      </button>
    </header>
    {session.isError && <p className="quote-note" role="alert">Session status unavailable. <button onClick={() => session.refetch()}>Retry</button></p>}
    {session.isError && !data?.armed && <button className="desk-button" disabled={control.isPending}
      onClick={() => control.mutate('stop')}>Send stop command</button>}
    {error && <p className="quote-note" role="alert">{error.status === 403 ? 'Only the workspace operator can change this session.' :
      error.status === 409 ? 'Wait for a fresh quote before starting.' : 'The command could not be confirmed. Check the current session state.'}</p>}
    <div className="quote-strip">
      <div><span>Best bid</span><b className="gain">{fresh && data?.bid != null ? price.format(data.bid) : '—'}</b></div>
      <div><span>Best ask</span><b className="loss">{fresh && data?.ask != null ? price.format(data.ask) : '—'}</b></div>
      <div><span>Feed delay at receipt</span><b>{fresh && data ? time(data.arrivalLagMs, 'ms') : '—'}</b></div>
      <div><span>Local decision p99</span><b>{time(data?.p99Us, 'µs')}</b></div>
    </div>
    <div className="quote-state"><span className={'quote-light' + (fresh ? ' on' : '')}/><strong>{session.isError ? 'Status unavailable' : data?.feed ?? 'Connecting…'}</strong>
      <span>{data?.armed ? 'Armed' : draining ? 'Closing' : 'Disarmed'}</span>
      <span>{!data || session.isError ? 'Position unknown' : data.openPosition ? 'Long position open' : 'Flat'}</span></div>
    {data && <p className="quote-note">{data.message} · {data.evaluated.toLocaleString()} evaluated · {data.rejected.toLocaleString()} rejected</p>}
    {data?.evidence && <div className="quote-strip" aria-label="Paper strategy evidence">
      <div><span>{data.openPosition ? 'Open trade target' : 'Base reward target'}</span><b>{(data.plannedR ?? data.evidence.nextTargetR).toFixed(1)}R</b></div>
      <div><span>Planned stop risk</span><b>{data.plannedRisk == null ? '≤ 0.25%' : '$' + price.format(data.plannedRisk)}</b></div>
      <div><span>Net wins · last 100</span><b>{data.evidence.closed ? data.evidence.wins + ' / ' + data.evidence.closed : 'No closes yet'}</b></div>
      <div><span>Minute trend filter</span><b>{data.risingTrend ? 'Rising' : 'Waiting'}</b></div>
    </div>}
    <p className="quote-note">Historical replay · {(replay.variants.base.winRate * 100).toFixed(1)}% net wins
      ({replay.variants.base.wins}/{replay.variants.base.trades}) · {price.format(replay.variants.base.net)} USD · 60% goal missed</p>
    <details className="quote-details"><summary>Execution and latency details</summary>
      <p>Later test on three March sessions · {replay.holdout.variants.base.wins}/{replay.holdout.variants.base.trades} net wins ·
        {' '}{price.format(replay.holdout.variants.base.net)} USD. The two-hour exit experiment returned {price.format(replay.holdout.variants.two_hour.net)} USD.</p>
      <p>Start watches for sustained bid imbalance after three rising completed minute closes. A subsequent quote can trigger a buy at the ask. Stop blocks entries and closes an open position at the next sufficiently sized bid. Workspace risk limits and entry pauses apply.</p>
      <p>Targets begin at three times the modeled stop loss after costs. The strategy can target 3.5R or 4R after at least 50 closed trades with positive net returns and a 95% Wilson lower win-rate bound of 60% or 70%. Workspace limits can be stricter. Stops can slip through their trigger. The maximum planned holding time is 15 minutes.</p>
      <p>Entries respect venue lot sizes and minimum notional. Each side models 5 basis points in fees and at least 1 in slippage, rounded outward to a price tick. Funding and exchange queue priority are excluded. This strategy has not passed qualification.</p>
      <p>Counters cover this server run. Decision percentiles use the latest 2,048 active evaluations, from local receipt through signal evaluation. Last receipt to committed fill includes the risk checks and database write.</p>
      {data?.stale != null && <p>Discarded updates · {data.stale.toLocaleString()} stale · {data.outOfOrder.toLocaleString()} out of order · {data.future.toLocaleString()} future-dated · {data.invalid.toLocaleString()} invalid</p>}
      <dl><div><dt>Local decision p50</dt><dd>{time(data?.p50Us, 'µs')}</dd></div>
        <div><dt>Last receipt to committed fill</dt><dd>{time(data?.lastCommitUs == null ? null : data.lastCommitUs / 1000, 'ms')}</dd></div></dl>
    </details>
  </section>;
}
