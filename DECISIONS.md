# QuantEdge decisions

## Qualification contract, fixed before inspecting returns

The baseline at 13f7bfd had 234 passing service tests, 137/138 passing Java unit tests, a failed frontend build, and zero published strategy qualifications. Preserve the existing application and add a public paper-research dashboard with reproducible evidence. Manual research remains separate from qualification.

Evaluate one candidate, BTCUSDT USD-M perpetual daily trend (60-day mean, long or cash) with a causal three-state Gaussian HMM regime filter. Fix the 45- and 75-day neighbors now. Fit on the preceding calendar year, trade the following year, and roll from 2022 through 2025. Execute at 08:00 UTC after the prior daily close. Mark equity every eight hours, including actual funding settlements, 5 bp taker fees and 5 bp adverse slippage per side. Use the same instrument, period, starting capital and costs for passive holding.

Require positive after-cost returns in at least three of four annual folds, and at least 30 out-of-sample decision days in each HMM state. Require aggregate Calmar at least 1 and strictly higher than holding. A Calmar of 1 asks for annualized growth at least equal to the largest observed drawdown. Both neighboring parameters must also clear the Calmar hurdle and beat holding. Require the worst drawdown among 2,000 seeded 365-day block-bootstrap paths to be at most 35%. That loss requires about 54% growth to recover. These are screening choices for a paper prototype. Report every gate, failure and sample limitation.

Use one compute thread for the benchmark and four workers for archive retrieval. Reject timing samples when thermal pressure is reported or one-minute load exceeds half the logical cores. Record hardware and load with the output. Keep all archives and dependencies in the checkout.

## Isolate broker credentials and historical scoring

The baseline registered two external broker adapters by default and the browser could load stored Delta keys. Their registration or browser use now requires explicit opt-in. The Java replay rejects historical ML scoring until the model and features support an as-of timestamp. The baseline fee fixture had 500 bars against a 960-bar warmup. A seeded 1,450-bar fixture now reaches fills and exercises the fee assertion.

## Carry paper risk between scheduled evaluations

The old scheduler supplied zero exposure, zero daily realized loss and an empty position set at every tick. Reconstruct these inputs from the persisted system paper ledger before each symbol. The restart regression recovers a 525 balance, 540 high-water mark, 15 daily realized loss and 5 open entry notional from a 500 starting balance. The full Java suite passed 141 tests against a repo-local PostgreSQL 15 cluster, including the application-context tests. Broker adapters remain off in that profile.

## Persist a fractional system fill once

A PostgreSQL lifecycle test exposed a missing foreign-key owner for system paper trades. The automated router also rounded fractional contracts in the manual order book and could log a fill after rejection. Reserve a non-login ledger owner in migration V24, and use the fractional trade log as the single simulated book for the scheduler. Its integration test opens 0.01 contracts, rejects a duplicate signal and restores a 495 balance after a 5 loss. Stops take precedence if a completed post-entry candle touches both barriers. The manual order API remains a separate book.

## Publish the failed candidate and keep the research lab separate

The checksum-verified grid required 191 public archives, including eight daily mark files to recover 24 missing monthly rows. Two evaluations reproduced all financial results. On the 14-core Apple M4 Pro with 48 GiB RAM, the retained evaluation took 0.109 seconds after loading inputs, with nominal thermal state. Candidate Calmar was −0.096 versus 0.150 for holding. Worst simulated drawdown was 63.33%. Show the failure on the public dashboard and preserve the full evidence download. The authenticated agent lab no longer attaches a shared BTC backtest to an individual agent.

## Run integrated verification in CI

The previous workflow selected 14 Java classes. The new PR workflow starts PostgreSQL and Redis, runs the Java suite and migrations, tests the Python services and ML ingestion, and builds the dashboard. Local verification passed 142 Java tests, 234 service tests, 66 ML tests and three numerical regressions. A separate HTTP smoke check registered a temporary user, verified PAPER as the only broker, replayed 2,976 public BTC candles through the packaged app and read the paper ledger. That January 2024 manual replay returned 745 equity observations and zero trades. A DOM smoke test rendered the production bundle with both available and unavailable qualification evidence.

## Isolate Delta India account links from order routing

Wallet and margined-position reads use two signed GET requests. Store verified account links by authenticated user and environment in a table the execution adapters cannot access. The viewer is disabled by default, defaults to testnet when enabled, and requires its own 32-byte encryption key. The PostgreSQL and HTTP integration fixture verified decimal balances, empty positions, two-user isolation, encrypted storage, denied reads, preservation of a previous link, unlinking and anonymous denial. The Java suite passed 144 tests on Apple M4 Pro, 14 cores, 48 GiB RAM. No real Delta account was contacted.

Delta's account tool documentation describes wallet and position access with Read Data. Its REST troubleshooting page assigns Trading permission to those reads. Surface refusals, and keep order placement out of the viewer. Broker-hosted sign-in for independent apps remains unverified. [Account permissions](https://mcp.delta.exchange/docs/tools/account) · [REST authentication](https://docs.delta.exchange/#authentication)

## Admit fresh completed bars and serialize paper entries

Schedule public Binance synchronization just after each quarter hour and evaluate one minute later. Reject incomplete, stale or gapped warmups on any of the three clocks. Reject non-finite account values and prices. An entry takes a database lock on a persistent operator control before checking for an existing position. Pausing entries still permits exits. Simulated ticks have a separate opt-in topic, and synthetic history seeding is off by default. On Apple M4 Pro, 14 cores, 48 GiB RAM, the initial paper sync ingested 2,514 completed BTC/ETH candles across 15m, 1h and 4h. The next scheduled evaluation read all six windows and made zero trades. The Java suite passed 147 tests, including stale bars, invalid prices, duplicate entries, pause and exit handling. The control rationale follows the FIA guidance on stale market data and pre-trade controls. [FIA automated trading safeguards](https://www.fia.org/sites/default/files/2024-07/FIA_WP_AUTOMATED%20TRADING%20RISK%20CONTROLS_FINAL_0.pdf)

## Organize the workspace around research and trading

Keep qualification accessible before sign-in and return operators to their selected tool after authentication. Load specialized trading and chart screens on demand, and serve the fonts locally. The main JavaScript file fell from 286.38 kB to 101.52 kB gzip in matched production builds. A DOM check exercised nine workspace links, both annual return series and missing or malformed evidence. A public Binance request returned ten bid and ten ask levels for the market screen. The positions view now reads the paper ledger, and the ticker shows the timestamp of a completed candle. Host for build measurements was Apple M4 Pro, 14 cores and 48 GiB RAM.

## Run one loopback paper stack on the existing Mac

The launcher starts PostgreSQL, Redis, Spring and the dashboard with a persistent local database and dedicated generated application secrets. The local HTTP check returned healthy, listed PAPER as its sole broker and returned 503 for an offline optional service. Stop and restart preserved the candle archive, and the operator could pause and resume new entries. A post-startup sample of 13 workspace processes totaled 647 MiB RSS on Apple M4 Pro, 14 cores, 48 GiB RAM, nominal thermal state, one-minute load 2.59. No cloud subscription is needed for this configuration. [Operating and hosting notes](docs/LOCAL.md)

## Measure observed paper returns

The rolling paper monitor now annualizes daily realized equity returns over complete UTC days and uses the actual elapsed ledger history. The isolated drawdown fixture loses $60 on $600 of opening equity and reports 10%, even with reversed input order. With zero trades, drawdown and Sharpe are unavailable and no monitoring criteria pass. These are gross paper metrics. After-cost qualification is reported separately.

## Share one policy across paper controls and scheduler

Read the system paper ledger and its risk policy in both the scheduler and operator views. A saved 2.5% limit round-trips as 0.025. Tests verify that an out-of-range update is rejected, a blank workspace reports its $500 initial equity, and the scheduler reads the saved mode and limits. Local writes are restricted to the first registered account on the loopback launcher or an administrator. Personal preference rows remain intact.

## Require complete history for interactive backtests

A cached partial range triggers a public-market fallback. A remaining gap blocks the result. An HTTP fixture replays 1,152 contiguous 15-minute bars and finishes at its $500 opening balance on a flat market. Separate tests verify that closed-trade P&L reconciles with final equity after fees and modeled funding, and that four-hour and hourly bars use UTC boundaries. The interactive simulator uses fixed-rate funding. The separate qualification pipeline uses historical rates.

## Verify the workspace routes and error states

The sidebar, command palette and narrow-screen navigation share ten destinations. Reads can retry transient network failures. A write with a lost response is sent once. On Apple M4 Pro, 14 cores and 48 GiB RAM, 22 isolated frontend tests covered route rendering, keyboard navigation, sign-in redirection, risk editing, delayed chart responses, data-service failures and backtest percentages. The tests use synthetic inputs and a simulated DOM. Visual rendering on the operator’s screen remains unverified.

## Share navigation and chart the qualification evidence

Use one navigation layout on all ten workspace destinations and plot the four measured annual returns on a common scale. The downloadable report and the dashboard both show zero of four qualification gates passed. The production entry bundle is 101.19 kB gzip on Apple M4 Pro, 14 cores, 48 GiB RAM.

## Check trading screens at narrow and desktop widths

Use wrapping controls, scrollable data tables and full-height expanded trade details. On Apple M4 Pro, 14 cores, 48 GiB RAM, isolated Chromium rendered all 12 routes at 320, 390 and 1360 pixels wide. Twelve additional checks covered the ledger, trade log, portfolio risk and settings with a populated fixture. Across 48 checks there were zero uncaught page errors or horizontal page overflows. The 25 frontend regression tests and lint passed. Account, market and portfolio responses were fixtures. Qualification used the checked-in evidence.

## Move intrabar decisions onto a quote stream

Use a persistent Binance BTCUSDT book ticker and preserve the candle scheduler for candle strategies. On Apple M4 Pro, 14 cores and 48 GiB RAM, 35,948 active evaluations ran in 85.4 seconds. Final-window local decision p50/p99 was 2.17/54.92 µs. Sampled feed delay had a 62 ms median. This run supports keeping Java and prioritizing market-data and execution realism. [Measurements and sources](docs/QUOTE-SESSION.md)

## Bound paper orders with venue filters and workspace risk

A $25 proposed size failed the observed $50 minimum notional. Apply the current market lot, price tick and notional filters, cap each entry at 25% of paper equity and $150, and honor the shared risk limits. Two 0.002 BTC round trips on Apple M4 Pro, 14 cores and 48 GiB RAM lost $0.3107 after modeled costs. Keep book pressure experimental pending independent qualification.

## Separate the operator Stop quota from dashboard polling

The initial end-to-end run exhausted the shared 100-request window. Reserve a principal-specific quota for Stop. The regression test exercised an exhausted ordinary quota and the final browser test confirmed Stop left a flat, disarmed ledger. Apple M4 Pro, 14 cores, 48 GiB RAM. The final run passed 162 backend tests and 26 frontend tests.

## Stream incoming quote fields directly

Use a typed Jackson parser and pass single WebSocket frames directly into it. The benchmark compared both decoders on 8,000 identical archived live frames and checked every decoded field. Three fresh JVMs per variant, in alternating order, performed 192,000 warm-up and 96,000 measured decodes per process. On Apple M4 Pro, 14 cores and 48 GiB RAM, median run p99 fell from 916 to 584 ns (36%). Allocation fell from 2,104 to 1,168 bytes per quote (44%). Median run mean time fell from 519 to 463 ns. This measures decoding and a simple signal check. WebSocket transport, the database and actual order latency are outside the benchmark. Sampled one-minute load was 2.02–2.26 and macOS recorded no thermal or performance warnings.

## Project account equity in PostgreSQL before sizing

Use the same chronological closed-equity curve, peak and UTC daily loss in SQL. Load only open positions for the symbol, exposure and reserved-risk checks. A rollback-only 10,000-trade fixture matched the prior Java restoration for all three values. After two warm-ups, the median of five iterations was 42.317 ms for entity hydration and Java restoration, and 4.531 ms for the SQL projection. This isolates the equity calculation inside pre-trade checks. Apple M4 Pro, 14 cores, 48 GiB RAM, one-minute load 2.02–2.26 with no thermal or performance warnings.

## Size quote entries on modeled net stop loss

Limit modeled per-entry stop loss to the smaller of the workspace limit and 0.25% of realized equity. Reserve open stop risk against the remaining daily and drawdown budgets. Require a 3R net target, with evidence-based tiers of 3.5R and 4R. Never increase the risk budget on the basis of win rate. PostgreSQL tests reconcile net R, equity and recoverable paper exits. Regressions cover exhausted risk budgets, insufficient size, insufficient evidence and a rebound after a triggered stop. Apple M4 Pro, 14 cores and 48 GiB RAM. Separate scheduled autonomous paper entries reject proposed gross targets below 3R.

## Retain the 15-minute time exit in experimental paper trading

On Apple M4 Pro, 14 cores and 48 GiB RAM, six initial historical windows produced 20/53 wins and −$4.08 after costs. Three later sessions produced 23/62 wins and −$6.93. Extending the holding limit to two hours produced 5/26 wins and −$7.19 on the same later sessions. Keep the public dashboard verdict below qualification and separate observed outcomes from order-book imbalance. The feeds, matched holding benchmark, parameter sensitivity and session bootstrap are in the [quote study](research/QUOTE-RISK.md).

## Keep each launched paper build stable during later builds

Copy the JAR and built web assets to a per-run directory inside the repository. Repackaging a JAR in use previously produced a class-loading error on shutdown. All 35 production web assets matched the tested build. The launcher retains the existing paper database and entry controls. Apple M4 Pro, 14 cores and 48 GiB RAM.
