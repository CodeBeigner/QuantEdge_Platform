import type { WebSocketPrice } from '@/types';

export default function LiveTicker({ prices, connected }: { prices: Record<string, WebSocketPrice>; connected: boolean }) {
  const rows = Object.values(prices).sort((a, b) => a.symbol.localeCompare(b.symbol));
  return <div className="desk-ticker" aria-label="Market data">
    <strong><i className={connected ? 'connected' : ''}/>15m closes</strong>
    {!connected && <span>Feed disconnected</span>}
    {connected && !rows.length && <span>Waiting for market data</span>}
    {rows.map(tick => <span key={tick.symbol}>{tick.symbol} <b>{tick.price.toLocaleString('en', { maximumFractionDigits: 4 })}</b>
      {' · '}<time dateTime={tick.timestamp}>{new Date(tick.timestamp).toISOString().slice(0,16).replace('T', ' ')} UTC</time>
    </span>)}
  </div>;
}
