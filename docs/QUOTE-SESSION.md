# Quote-driven paper execution

QuantEdge keeps a WebSocket open to the public Binance USD-M BTCUSDT best bid and offer. The operator arms a server-side strategy once. Each accepted update can change its decision. Browser rendering, the two-second status refresh and the 15-minute candle scheduler run independently. The session opens disarmed. Real exchange execution is disabled.

## What transfers from professional market infrastructure

A direct market feed and a short, measured path from event to decision let a participant act promptly. Physical location and the network still determine when that participant sees a market event. Nasdaq describes co-location as proximity to its matching engines and documents OUCH as its native order-entry protocol. A laptop using Binance's public internet feed has a different network path. A Java nanosecond timer measures elapsed local work. It cannot establish nanosecond arrival or fill latency. [Nasdaq co-location](https://www.nasdaqtrader.com/Trader.aspx?id=colo) · [Nasdaq OUCH](https://www.nasdaqtrader.com/Trader.aspx?id=OUCH) · [Binance individual book ticker](https://developers.binance.com/docs/derivatives/usds-margined-futures/websocket-market-streams/Individual-Symbol-Book-Ticker-Streams)

One example of a research signal is an imbalance between displayed bid and ask quantities. Gould and Bonart studied its relationship to the next mid-price move in ten Nasdaq stocks. A mid-price prediction cannot by itself pay the spread and taker fees. Its applicability to BTC perpetuals requires separate testing. We use it to exercise the paper execution path. [Gould and Bonart, *Queue Imbalance as a One-Tick-Ahead Price Predictor in a Limit Order Book*](https://arxiv.org/abs/1512.03492)

## From market update to ledger

1. A persistent connection reads bounded frames with one outstanding read. It checks the instrument, timestamp, prices, displayed sizes and increasing update ID. A quote older than 500 ms or more than 100 ms in the future is rejected. Stale input, reconnects and interrupted streaks reset the signal. The individual book-ticker stream reports changes to the best quote. IDs can skip between such updates.
2. The signal computes `(bid size − ask size) / (bid size + ask size)`. It requires at least 0.65, a spread of at most 2 basis points, and at least three qualifying updates spanning 20 ms. A subsequent qualifying quote can trigger entry once three completed, consecutive UTC minute closes have risen by at least 12 basis points from first to last. Gaps in minute coverage clear the trend history. These are experimental parameters.
3. A transaction checks the global entry switch, routing mode, balance, exposure, stop, loss limits and existing positions. The order risks at most 0.25% of realized paper equity at its modeled stop. A tighter workspace risk setting, remaining drawdown and daily loss budgets, existing open stop risk, leverage, visible quantity, 25% allocation and $150 notional can reduce it further. A gap through a stop can increase the actual loss. The engine periodically fetches public contract filters outside signal evaluation and blocks entries without valid filters. It rounds quantities down to market lots, verifies minimum notional against the visible bid as an approximation to the venue reference, and rounds simulated fill prices outward to ticks. [Binance exchange information](https://developers.binance.com/docs/derivatives/usds-margined-futures/market-data/rest-api/Exchange-Information)
4. A buy crosses the ask and a sell crosses the bid. Each side adds at least 1 basis point adverse slippage plus 5 basis points in fees. The ledger records fees, gross and net P&L. The minimum modeled round-trip hurdle is approximately 12 basis points plus spread and tick rounding. Full visible size must cover the simulated order. Updates can change before a real order arrives. The model omits order transit, exchange acknowledgements, queue priority, partial fills, market impact beyond the fixed slippage, and funding settlements.
5. A 0.6% bid stop, cost-adjusted target of at least 3R, 15-minute holding limit or operator Stop requests an exit at the next usable bid with sufficient size. Once triggered, the exit remains pending through a price rebound. The target increases to 3.5R or 4R when the latest 100 closed trades on this policy include at least 50 observations, positive net P&L and positive mean realized R, and the two-sided 95% Wilson lower win-rate bound reaches 60% or 70%. It reverts when evidence deteriorates. A stricter workspace minimum still applies. Book imbalance is a signal input. The displayed confidence uses past net outcomes. Dependence between trades limits statistical interpretation. A 30-second cooldown follows a close. Database locking serializes entry permission and position creation. Recovery drains an existing quote position after a restart. The Stop endpoint has its own authenticated request quota so dashboard polling cannot consume it. Pre-trade limits, stale-data checks and an operator stop follow controls described by FIA. [FIA automated trading risk controls](https://www.fia.org/sites/default/files/2024-07/FIA_WP_AUTOMATED%20TRADING%20RISK%20CONTROLS_FINAL_0.pdf)

Current results and reproduction are in the [quote risk study](../research/QUOTE-RISK.md). The dashboard shows the historical replay separately from the operator’s forward paper record.

## Previous policy observed on 11 December 2026

An isolated Chromium session used the production UI, Java 21 service, Redis, PostgreSQL and public BTCUSDT futures quotes. The account started at $500. The host was an Apple M4 Pro with 14 cores and 48 GiB RAM. Sampled one-minute system load was 2.50–2.70 and macOS reported no thermal or performance warnings. The test JVM was limited to two active processors. No builds ran during the measurement.

| Measurement | Result |
| --- | ---: |
| Browser click to successful Start response, one observation | 35.6 ms |
| Observed session through Stop and ledger check | 85.4 s |
| Book messages received between counter snapshots | 36,109 |
| Active evaluations / rejected messages | 35,948 / 148 |
| Local receipt through signal decision, final 2,048 evaluations, p50 / p99 | 2.17 / 54.92 µs |
| Exchange event to laptop receipt, 84 status samples, median / range | 62 / 60–485 ms |
| Local receipt through durable fill, four observed fills | 4.28–43.16 ms |
| Round trips / ending open positions | 2 / 0 |
| P&L after spread and slippage, before fees | −$0.1232 |
| Simulated fees / net P&L | $0.1875 / −$0.3107 |

Both entries were 0.002 BTC, about $93.79 each. One exit followed the time limit and one followed Stop. The dashboard returned to Disarmed and Flat. Chromium reported zero uncaught page errors and a 390-pixel content width in a 390-pixel mobile viewport. The backend passed 162 tests and the frontend passed 26, lint and its production build. The feed-delay sample is a periodic snapshot of accepted messages. The local decision window excludes inactive quotes and ledger time. The test measured a functioning paper pipeline over a single short market window.

## Measuring another session

Use a disposable single-operator paper workspace with public market data, automatic paper routing and a fresh ledger. Record CPU model, core count, RAM, background load and thermal readings before and after the run. Open Paper trading, record the counters, click Start and run for at least 85 seconds. Click Stop, wait for Disarmed and Flat, then reconcile closed trades with the ledger. A short run can produce zero fills.

The authenticated `GET /api/v1/paper/quote-session` returns cumulative counters. Decision p50/p99 use the most recent 2,048 active evaluations and include decoding and signal evaluation. Risk checks and durable PostgreSQL commits are included in the separate last-fill duration. The feed delay subtracts Binance's millisecond event timestamp from the laptop's wall clock, so clock skew affects it. Measuring browser click to the Start HTTP response includes browser scheduling and authorization. It measures arming, independently of when a trade qualifies.

## Qualification

The quote strategy is experimental. Readiness requires a timestamped quote history covering multiple regimes, walk-forward testing with historical funding and realistic fill delays, after-cost comparison to buy-and-hold, Monte Carlo drawdown and parameter-neighborhood checks. The platform's existing candle qualification covers a different strategy. The quote experiment provides no basis for a daily dollar return forecast. Earning $2,000 on the default $500 paper account would require a 400% daily return. [Existing strategy qualification](../research/RESULTS.md)
