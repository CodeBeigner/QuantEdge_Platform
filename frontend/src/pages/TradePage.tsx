import { useState, useRef, useEffect, useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import {
  createChart,
  CandlestickSeries,
  HistogramSeries,
  ColorType,
  CrosshairMode,
} from 'lightweight-charts';
import type { IChartApi, Time } from 'lightweight-charts';
import { api } from '@/services/api';

/* ─── Constants ─── */
const SYMBOLS = ['BTCUSD', 'ETHUSD', 'SOLUSD', 'XRPUSD'] as const;
type Symbol = (typeof SYMBOLS)[number];

const TIMEFRAMES = ['15m', '1h', '4h'] as const;
type Timeframe = (typeof TIMEFRAMES)[number];

/* ─── Symbol / Interval Helpers ─── */
const toBinanceSymbol = (s: string): string => {
  const map: Record<string, string> = { BTCUSD: 'BTCUSDT', ETHUSD: 'ETHUSDT', SOLUSD: 'SOLUSDT', XRPUSD: 'XRPUSDT' };
  return map[s] || s;
};

const daysForTimeframe: Record<Timeframe, number> = { '15m': 3, '1h': 14, '4h': 60 };

interface OrderBookLevel {
  price: number;
  size: number;
  total: number;
}

function levels(rows: [string, string][]): OrderBookLevel[] {
  let total = 0;
  return rows.map(([price, size]) => {
    total += Number(size);
    return { price: Number(price), size: Number(size), total };
  });
}

/* ─── Price Formatter ─── */
function fmtPrice(n: number, symbol: Symbol): string {
  const decimals: Record<Symbol, number> = { BTCUSD: 1, ETHUSD: 2, SOLUSD: 2, XRPUSD: 4 };
  return n.toFixed(decimals[symbol]);
}

/* ─── Shared Inline Styles ─── */
const cardBg = '#1a2235';
const monoFont = 'var(--font-mono)';
const bodyFont = 'var(--font-body)';
const textMuted = 'var(--outline)';
const textPrimary = 'var(--on-surface)';

/* ───────────────────────────────────────────────────────────────────────────────
   CHART COMPONENT
   ─────────────────────────────────────────────────────────────────────────────── */
function CandlestickChart({ symbol, timeframe }: { symbol: Symbol; timeframe: Timeframe }) {
  const containerRef = useRef<HTMLDivElement>(null);
  const chartRef = useRef<IChartApi | null>(null);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const candleSeriesRef = useRef<any>(null);
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const volumeSeriesRef = useRef<any>(null);

  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  // Create chart once on mount
  useEffect(() => {
    if (!containerRef.current) return;

    const chart = createChart(containerRef.current, {
      layout: {
        background: { type: ColorType.Solid, color: 'transparent' },
        textColor: '#8c909f',
        fontFamily: 'IBM Plex Mono, monospace',
        fontSize: 11,
      },
      grid: {
        vertLines: { color: 'rgba(66, 71, 84, 0.15)' },
        horzLines: { color: 'rgba(66, 71, 84, 0.15)' },
      },
      crosshair: {
        mode: CrosshairMode.Normal,
        vertLine: { color: 'rgba(173, 198, 255, 0.3)', width: 1, labelBackgroundColor: '#303443' },
        horzLine: { color: 'rgba(173, 198, 255, 0.3)', width: 1, labelBackgroundColor: '#303443' },
      },
      rightPriceScale: {
        borderColor: 'rgba(66, 71, 84, 0.3)',
        scaleMargins: { top: 0.05, bottom: 0.2 },
      },
      timeScale: {
        borderColor: 'rgba(66, 71, 84, 0.3)',
        timeVisible: true,
        secondsVisible: false,
      },
      handleScroll: { vertTouchDrag: false },
    });

    const cSeries = chart.addSeries(CandlestickSeries, {
      upColor: '#00e479',
      downColor: '#ff6b6b',
      borderUpColor: '#00e479',
      borderDownColor: '#ff6b6b',
      wickUpColor: '#00e479',
      wickDownColor: '#ff6b6b',
    });

    const vSeries = chart.addSeries(HistogramSeries, {
      priceFormat: { type: 'volume' },
      priceScaleId: '',
    });
    vSeries.priceScale().applyOptions({
      scaleMargins: { top: 0.85, bottom: 0 },
    });

    chartRef.current = chart;
    candleSeriesRef.current = cSeries;
    volumeSeriesRef.current = vSeries;

    // Resize observer
    const ro = new ResizeObserver((entries) => {
      for (const entry of entries) {
        const { width, height } = entry.contentRect;
        chart.applyOptions({ width, height });
      }
    });
    ro.observe(containerRef.current);

    return () => {
      ro.disconnect();
      chart.remove();
      chartRef.current = null;
    };
  }, []);

  // Fetch real candle data when symbol or timeframe changes
  useEffect(() => {
    if (!candleSeriesRef.current || !volumeSeriesRef.current) return;

    let cancelled = false;

    const fetchData = () => {
      setLoading(true);
      setError(null);

      const binanceSymbol = toBinanceSymbol(symbol);
      const days = daysForTimeframe[timeframe];

      api.getCandles(binanceSymbol, timeframe, days)
        .then((data) => {
          if (cancelled) return;
          if (!data || data.length === 0) {
            setError('No candle data returned');
            setLoading(false);
            return;
          }
          candleSeriesRef.current?.setData(
            data.map((d) => ({
              time: d.time as Time,
              open: d.open,
              high: d.high,
              low: d.low,
              close: d.close,
            }))
          );
          volumeSeriesRef.current?.setData(
            data.map((d) => ({
              time: d.time as Time,
              value: d.volume,
              color: d.close >= d.open
                ? 'rgba(0, 228, 121, 0.3)'
                : 'rgba(255, 180, 171, 0.3)',
            }))
          );
          chartRef.current?.timeScale().fitContent();
          setLoading(false);
        })
        .catch((err) => {
          if (cancelled) return;
          console.error('Failed to fetch candle data:', err);
          setError('Chart data unavailable');
          setLoading(false);
        });
    };

    fetchData();

    return () => { cancelled = true; };
  }, [symbol, timeframe]);

  const handleRetry = useCallback(() => {
    // Trigger re-fetch by toggling a dummy state — instead we just re-run the effect
    setError(null);
    setLoading(true);
    const binanceSymbol = toBinanceSymbol(symbol);
    const days = daysForTimeframe[timeframe];

    api.getCandles(binanceSymbol, timeframe, days)
      .then((data) => {
        if (!data || data.length === 0) {
          setError('No candle data returned');
          setLoading(false);
          return;
        }
        candleSeriesRef.current?.setData(
          data.map((d) => ({
            time: d.time as Time,
            open: d.open,
            high: d.high,
            low: d.low,
            close: d.close,
          }))
        );
        volumeSeriesRef.current?.setData(
          data.map((d) => ({
            time: d.time as Time,
            value: d.volume,
            color: d.close >= d.open
              ? 'rgba(0, 228, 121, 0.3)'
              : 'rgba(255, 180, 171, 0.3)',
          }))
        );
        chartRef.current?.timeScale().fitContent();
        setLoading(false);
      })
      .catch(() => {
        setError('Chart data unavailable');
        setLoading(false);
      });
  }, [symbol, timeframe]);

  return (
    <div
      ref={containerRef}
      style={{ width: '100%', height: '100%', minHeight: 300, position: 'relative' }}
    >
      {/* Loading overlay */}
      {loading && (
        <div style={{
          position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center',
          zIndex: 10, background: 'rgba(26, 34, 53, 0.7)', pointerEvents: 'none',
        }}>
          <span style={{ fontFamily: monoFont, fontSize: '0.8125rem', color: textMuted }}>
            Loading chart data...
          </span>
        </div>
      )}

      {/* Error overlay */}
      {error && !loading && (
        <div style={{
          position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center',
          zIndex: 10, background: 'rgba(26, 34, 53, 0.85)', gap: 12,
        }}>
          <span style={{ fontFamily: monoFont, fontSize: '0.8125rem', color: textMuted }}>
            {error}
          </span>
          <button
            onClick={handleRetry}
            style={{
              padding: '6px 16px', border: '1px solid rgba(66, 71, 84, 0.4)', background: 'var(--surface-container-highest)',
              color: textPrimary, fontFamily: monoFont, fontSize: '0.75rem', cursor: 'pointer',
            }}
          >
            Retry
          </button>
        </div>
      )}
    </div>
  );
}

/* ───────────────────────────────────────────────────────────────────────────────
   ORDER BOOK COMPONENT
   ─────────────────────────────────────────────────────────────────────────────── */
function OrderBook({ symbol }: { symbol: Symbol }) {
  const query = useQuery({
    queryKey: ['binance-depth', symbol], queryFn: () => api.getDepth(toBinanceSymbol(symbol)), refetchInterval: 5000, retry: 1,
  });
  if (query.isError || !query.data) return <p role="status" style={{padding: 12}}>{query.isError ? 'Market depth unavailable' : 'Loading order book…'}</p>;
  const book = { asks: levels(query.data.asks).reverse(), bids: levels(query.data.bids) };
  const maxTotal = Math.max(
    book.asks[0]?.total ?? 1,
    book.bids[book.bids.length - 1]?.total ?? 1,
  );
  const spread = book.asks.length && book.bids.length
    ? +(book.asks[book.asks.length - 1].price - book.bids[0].price).toFixed(4)
    : 0;
  const spreadPct = book.bids[0]?.price
    ? ((spread / book.bids[0].price) * 100).toFixed(3)
    : '0';

  const rowStyle: React.CSSProperties = {
    display: 'grid',
    gridTemplateColumns: '1fr 1fr',
    height: 18,
    alignItems: 'center',
    fontFamily: monoFont,
    fontSize: '0.6875rem',
    position: 'relative',
    padding: '0 8px',
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%' }}>
      {/* Header */}
      <div style={{
        display: 'flex', justifyContent: 'space-between', alignItems: 'center',
        padding: '8px 10px', borderBottom: `1px solid rgba(66, 71, 84, 0.2)`,
      }}>
        <span style={{ fontFamily: bodyFont, fontSize: '0.6875rem', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.06em', color: textPrimary }}>
          Binance depth · {new Date(query.data.T).toLocaleTimeString()}
        </span>
        <span style={{ fontFamily: monoFont, fontSize: '0.625rem', color: textMuted }}>
          Spread: {spread} ({spreadPct}%)
        </span>
      </div>

      {/* Asks */}
      <div style={{ flex: 1, overflow: 'hidden', display: 'flex', flexDirection: 'column', justifyContent: 'flex-end' }}>
        {book.asks.map((level, i) => {
          const depthPct = (level.total / maxTotal) * 100;
          return (
            <div key={`ask-${i}`} style={rowStyle}>
              <div style={{
                position: 'absolute', right: 0, top: 0, bottom: 0,
                width: `${depthPct}%`, background: 'rgba(255, 107, 107, 0.08)',
              }} />
              <span style={{ color: '#ff6b6b', position: 'relative', zIndex: 1 }}>{fmtPrice(level.price, symbol)}</span>
              <span style={{ textAlign: 'right', color: textPrimary, position: 'relative', zIndex: 1 }}>{level.size.toFixed(3)}</span>
            </div>
          );
        })}
      </div>

      {/* Spread row */}
      <div style={{
        display: 'flex', justifyContent: 'center', alignItems: 'center',
        padding: '4px 10px', background: 'var(--surface-container-highest)',
        fontFamily: monoFont, fontSize: '0.75rem', fontWeight: 600, color: textPrimary,
        gap: 8,
      }}>
        <span>{fmtPrice(book.asks[book.asks.length - 1]?.price ?? 0, symbol)}</span>
        <span style={{ fontSize: '0.5625rem', color: textMuted }}>SPREAD {spread}</span>
      </div>

      {/* Bids */}
      <div style={{ flex: 1, overflow: 'hidden' }}>
        {book.bids.map((level, i) => {
          const depthPct = (level.total / maxTotal) * 100;
          return (
            <div key={`bid-${i}`} style={rowStyle}>
              <div style={{
                position: 'absolute', right: 0, top: 0, bottom: 0,
                width: `${depthPct}%`, background: 'rgba(0, 228, 121, 0.08)',
              }} />
              <span style={{ color: '#00e479', position: 'relative', zIndex: 1 }}>{fmtPrice(level.price, symbol)}</span>
              <span style={{ textAlign: 'right', color: textPrimary, position: 'relative', zIndex: 1 }}>{level.size.toFixed(3)}</span>
            </div>
          );
        })}
      </div>
    </div>
  );
}

/* ───────────────────────────────────────────────────────────────────────────────
   ORDER ENTRY COMPONENT
   ─────────────────────────────────────────────────────────────────────────────── */
function PaperPositions() {
  const query = useQuery({ queryKey: ['market-paper-positions'], queryFn: () => api.getPaperTrades('OPEN'), refetchInterval: 15000 });
  return <section style={{padding: '1rem', background: cardBg}}>
    <h2 style={{fontWeight: 600}}>Open paper positions</h2>
    {query.isError ? <p>Paper ledger unavailable.</p> : !query.data ? <p>Loading positions…</p>
      : query.data.length ? <ul>{query.data.map(p => <li key={p.tradeId}>{p.symbol} · {p.direction} · {p.positionSize} at {p.entryPrice}</li>)}</ul>
      : <p>No open paper positions.</p>}
    <a className="underline" href="/paper-trading">Open paper ledger</a>
  </section>;
}

export default function TradePage() {
  const [symbol, setSymbol] = useState<Symbol>('BTCUSD');
  const [timeframe, setTimeframe] = useState<Timeframe>('1h');

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 8, height: 'calc(100vh - 130px)' }}>
      {/* ── TOP: L-Shape Grid ── */}
      <div
        className="trade-grid"
        style={{
          display: 'grid',
          gridTemplateColumns: '1fr 320px',
          gridTemplateRows: '1fr',
          gap: 8,
          flex: 1,
          minHeight: 0,
        }}
      >
        {/* ─ LEFT: Chart Panel ─ */}
        <div style={{
          background: cardBg,
          display: 'flex',
          flexDirection: 'column',
          overflow: 'hidden',
          minHeight: 0,
        }}>
          {/* Symbol selector row */}
          <div style={{
            display: 'flex', alignItems: 'center', gap: 4,
            padding: '8px 10px', borderBottom: '1px solid rgba(66, 71, 84, 0.2)',
            flexWrap: 'wrap',
          }}>
            {SYMBOLS.map((s) => (
              <button
                key={s}
                onClick={() => setSymbol(s)}
                style={{
                  padding: '4px 10px',
                  fontFamily: monoFont,
                  fontSize: '0.6875rem',
                  fontWeight: symbol === s ? 600 : 400,
                  color: symbol === s ? textPrimary : textMuted,
                  background: symbol === s ? 'var(--surface-container-highest)' : 'transparent',
                  border: symbol === s ? '1px solid rgba(66, 71, 84, 0.4)' : '1px solid transparent',
                  cursor: 'pointer',
                  transition: 'all 100ms ease-out',
                  letterSpacing: '0.02em',
                }}
              >
                {s}
              </button>
            ))}
            <span style={{ fontFamily: monoFont, fontSize: '0.625rem', color: textMuted, marginLeft: 4 }}>+4 more</span>
          </div>

          {/* Timeframe row */}
          <div style={{
            display: 'flex', alignItems: 'center', gap: 4,
            padding: '6px 10px', borderBottom: '1px solid rgba(66, 71, 84, 0.15)',
          }}>
            {TIMEFRAMES.map((tf) => (
              <button
                key={tf}
                onClick={() => setTimeframe(tf)}
                style={{
                  padding: '3px 12px',
                  fontFamily: monoFont,
                  fontSize: '0.625rem',
                  fontWeight: 500,
                  color: timeframe === tf ? '#fff' : textMuted,
                  background: timeframe === tf
                    ? 'linear-gradient(135deg, var(--primary), var(--primary-container))'
                    : 'transparent',
                  border: 'none',
                  borderRadius: 10,
                  cursor: 'pointer',
                  transition: 'all 100ms ease-out',
                  letterSpacing: '0.04em',
                }}
              >
                {tf}
              </button>
            ))}
            <span style={{
              marginLeft: 'auto',
              fontFamily: monoFont,
              fontSize: '0.6875rem',
              fontWeight: 600,
              color: textPrimary,
            }}>
              {symbol}
            </span>
          </div>

          {/* Chart area */}
          <div style={{ flex: 1, minHeight: 0, position: 'relative' }}>
            <CandlestickChart symbol={symbol} timeframe={timeframe} />
          </div>
        </div>

        {/* ─ RIGHT: Order Book + Order Entry ─ */}
        <div style={{
          display: 'grid',
          gridTemplateRows: '1fr auto',
          gap: 8,
          minHeight: 0,
          overflow: 'hidden',
        }}>
          {/* Order Book */}
          <div style={{
            background: cardBg,
            overflow: 'hidden',
            minHeight: 0,
          }}>
            <OrderBook symbol={symbol} />
          </div>

          {/* Order Entry */}
          <div style={{
            background: cardBg,
            overflow: 'auto',
          }}>
            <div style={{
              padding: '8px 10px 4px',
              borderBottom: '1px solid rgba(66, 71, 84, 0.2)',
            }}>
              <span style={{ fontFamily: bodyFont, fontSize: '0.6875rem', fontWeight: 600, textTransform: 'uppercase', letterSpacing: '0.06em', color: textPrimary }}>
                Broker account
              </span>
            </div>
            <div style={{padding: 12}}><p>Review wallet balances and derivatives positions in the account viewer.</p>
              <a className="underline" href="/settings">Open Delta account</a></div>
          </div>
        </div>
      </div>

      {/* ── BOTTOM: Tabbed Table ── */}
      <PaperPositions />

      {/* ── Responsive Media Query Style ── */}
      <style>{`
        .trade-grid {
          grid-template-columns: 1fr 320px;
        }
        @media (max-width: 768px) {
          .trade-grid {
            grid-template-columns: 1fr !important;
            grid-template-rows: 400px auto auto !important;
          }
        }
      `}</style>
    </div>
  );
}
