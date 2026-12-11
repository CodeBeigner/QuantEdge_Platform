import type { WebSocketPrice } from '@/types';

export default function LiveTicker({ prices, connected }: { prices: Record<string, WebSocketPrice>; connected: boolean }) {
  const rows = Object.values(prices).sort((a, b) => a.symbol.localeCompare(b.symbol));
  return <div aria-label="Market data" style={{ gridArea: 'ticker', display: 'flex', alignItems: 'center', gap: '1.1rem',
    overflowX: 'auto', whiteSpace: 'nowrap', padding: '0 .9rem', background: 'var(--surface-container-lowest)',
    color: 'var(--on-surface-variant)', font: '.73rem var(--font-mono)' }}>
    <strong>15m closes</strong>
    {!connected && <span>Feed disconnected</span>}
    {connected && !rows.length && <span>Waiting for market data</span>}
    {rows.map(tick => <span key={tick.symbol}>
      {tick.symbol} <b>{tick.price.toLocaleString('en', { maximumFractionDigits: 4 })}</b>
      {' · '}<time dateTime={tick.timestamp}>{new Date(tick.timestamp).toISOString().slice(0, 16).replace('T', ' ')} UTC</time>
    </span>)}
  </div>;
}
