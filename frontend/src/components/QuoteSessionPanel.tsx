import { useEffect, useRef } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Activity, Play, Square } from 'lucide-react';
import { api } from '@/services/api';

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
    <details className="quote-details"><summary>Execution and latency details</summary>
      <p>Start watches fresh quotes for a sustained bid imbalance. A subsequent quote can trigger a buy at the ask. Stop blocks entries and closes an open position at the next sufficiently sized bid. Workspace risk limits and entry pauses apply.</p>
      <p>Entries respect venue lot sizes and minimum notional. Each side models 5 basis points in fees and at least 1 in slippage, rounded outward to a price tick. Funding and exchange queue priority are excluded. This strategy has not passed qualification.</p>
      <p>Counters cover this server run. Decision percentiles use the latest 2,048 active evaluations, from local receipt through signal evaluation. Last receipt to committed fill includes the risk checks and database write.</p>
      <dl><div><dt>Local decision p50</dt><dd>{time(data?.p50Us, 'µs')}</dd></div>
        <div><dt>Last receipt to committed fill</dt><dd>{time(data?.lastCommitUs == null ? null : data.lastCommitUs / 1000, 'ms')}</dd></div></dl>
    </details>
  </section>;
}
