# BTCUSDT quote policy study

**The 60% net win target failed.** On six historical windows the policy won 20 of 53 trades and lost $4.08. On three later windows it won 23 of 62 and lost $6.93. Each study started with $500. No trade in either base study reached the planned 3R take-profit. The different outcomes of early exits explain how a 3R target produced an average win smaller than the average loss. This policy is available for experimental paper trading. It has no live approval.

## Fixed decision and risk rules

The strategy requires three rising completed BTCUSDT minute closes with at least 12 basis points of movement from first to last, then persistent bid pressure of at least 0.65 and spread no wider than 2 basis points. It is long-only. Initial quoted stop distance is 0.6%, rounded up to a venue tick. One risk unit is the estimated loss at that stop, including adverse tick-rounded fills and fees on both sides. The target is the smallest conservative executable bid calculated to cover at least three such risk units in net profit. The 15-minute time exit, an operator stop, gaps or insufficient liquidity change realized R.

Quantity is rounded down to the venue lot and constrained by modeled loss, account equity, open risk, remaining daily loss and drawdown room, leverage, visible book size, a 25% allocation and a $150 ceiling. The planned stop risks at most 0.25% of realized equity, with tighter user settings honored. All scheduled autonomous paper entries also face a minimum quoted reward/risk floor of 3. Existing candle targets below that floor are rejected. The quote engine uses the after-cost target and sizing. This follows the stop-distance and loss-budget approach described by CME. [CME position sizing](https://www.cmegroup.com/education/courses/trade-and-risk-management/proper-position-size)

Dynamic targets use at most 100 previously closed trades on this policy. With at least 50 trades, positive net dollars and mean realized R, the strategy targets 3.5R when the 95% Wilson lower bound on net win rate reaches 60%, or 4R when it reaches 70%. It drops back to 3R when those criteria fail. Positive book imbalance alone never raises the target or the risk budget. The Wilson statistic is descriptive for correlated market observations. Paper confidence is unavailable until 50 closes. The dashboard separates observed paper outcomes from the historical experiment.

## Chronological replay

The initial dates were the 12th of six consecutive months from September 2023 through February 2024. After observing that the time exit dominated, a separate comparison used March 5, 12 and 19, 2024. Each session traded from 00:05 to 07:55 UTC with five minutes of prior warm-up and time to drain. Published funding records showed settlements at approximately 00:00, 08:00 and 16:00 UTC on every selected day. No replay position spanned a funding settlement. The forward ledger still omits funding.

Binance's published SHA-256 checksums were verified before replay. One archive interleaved updates more than 19 hours apart. The preparation script groups the requested window by minute, verifies every minute is present, and sorts by event timestamp and update ID before replay. Trials share the production pressure signal, minute filter, net bracket calculation, sizing and exit triggers. They model full visible size, tick and lot constraints, a $50 minimum, 5 basis points of fees and at least 1 basis point of slippage per side. Quotes can change during a combined 120 ms feed and simulated order delay. A delayed entry expires when its usable window passes. These are assumptions about execution. Historical depth beyond the best quote, the exact historical contract filters, queue priority, exchange acknowledgements and partial fills were unavailable to this replay. [Binance public market data](https://data.binance.vision/?prefix=data/futures/um/daily/bookTicker/BTCUSDT/)

| Sample and scenario | Net wins | Net P&L | Entry and exit fees | Mean net R |
| --- | ---: | ---: | ---: | ---: |
| Six windows, base | 20/53 (37.7%) | −$4.08 | $5.11 | −0.102 |
| Same six, imbalance 0.60 | 20/53 | −$4.05 | $5.11 | −0.102 |
| Same six, imbalance 0.70 | 20/53 | −$4.06 | $5.11 | −0.102 |
| Same six, 360 ms combined delay | 20/53 | −$4.08 | $5.11 | −0.102 |
| Three later windows, base | 23/62 (37.1%) | −$6.93 | $4.21 | −0.233 |
| Same three, two-hour holding limit | 5/26 (19.2%) | −$7.19 | $1.76 | −0.577 |

The first six windows processed 34,339,383 book messages through the final exit. Fifty-one base trades closed on time and two at session end. The average net winner was 0.82 times the average loser. The cost-matched holding benchmark bought BTC at each window's start using the same allocation cap and sold at its end. It gained $2.99. On the later 22,564,951 messages, the base strategy had 42 time exits, 18 stop exits and two session-end exits. Its average win was 0.68 times its average loss. Holding lost $5.13. Each later variant started fresh. The longer holding limit stays research-only.

A bootstrap resampled whole sessions with replacement into 2,000 paths of six sessions, seed 42. Its 95% empirical interval for the initial net win rate was 25–45%. The 99th-percentile closed-equity drawdown was 2.08% and the worst path 2.77%. This short sample omits intratrade drawdown and losses beyond the observed sessions. HMM-gated multi-regime walk-forward qualification and long-horizon Calmar remain unverified. All four initial variations lost money, so parameter stability of a profitable edge also failed. The sample does not support competition with institutional execution or a forecast of daily profits.

## Forward smoke test

On an Apple M4 Pro with 14 cores and 48 GiB RAM, one isolated browser armed the final build for 85 seconds against public Binance quotes. Between the start and stop snapshots, 31,080 messages arrived. The engine evaluated 16,484 and rejected 14,596 because their exchange event timestamps were more than 500 ms old at processing. There were zero invalid, future-dated or out-of-order rejects. No entry qualified. Stop returned the paper account to Disarmed and Flat. This interval illustrates why the local decoder benchmark cannot predict the freshness of a market feed. Device clock offset and network or application buffering can affect the age measurement.

The Chromium check reported zero uncaught page errors and no horizontal overflow at 390 pixels. All 168 backend and 26 frontend tests passed, alongside lint and the production build. The ledger integration test exercised entry and exit with real PostgreSQL transactions.

## Reproduction

Download each daily `BTCUSDT-bookTicker-YYYY-MM-DD.zip` and its `.CHECKSUM` sibling from the Binance archive above to a gitignored directory per study. Run from the repository root. The preparer writes new, sorted windows to a separate directory inside the repository.

```sh
python3 -IB research/quote_windows.py .tmp/quote-risk/windows .tmp/quote-risk/archives/*.zip
python3 -IB research/quote_windows.py .tmp/quote-risk/holdout-windows .tmp/quote-risk/holdout/*.zip
```

Compile the backend tests under Java 21. Set `QE_TEST_CP` to the project's test runtime classpath including compiled main and test classes, and use the following commands. The research runners use file inputs and place no orders.

```sh
QE_PACKAGE=com.QuantPlatformApplication.QuantPlatformApplication.service.quotes
java -Xmx384m -cp "$QE_TEST_CP" "$QE_PACKAGE.QuotePolicyReplay" .tmp/quote-risk/windows/*.zip > .tmp/quote-risk/ordered-replay.csv
java -Xmx384m -Dquote.holdout=true -cp "$QE_TEST_CP" "$QE_PACKAGE.QuotePolicyReplay" .tmp/quote-risk/holdout-windows/*.zip > .tmp/quote-risk/holdout.csv
python3 -IB research/quote_report.py .tmp/quote-risk/ordered-replay.csv .tmp/quote-risk/holdout.csv
```

The output is the dashboard's [checked-in data](../frontend/src/research/quote-replay.json). Hardware for this study and the latency measurements was Apple M4 Pro, 14 cores and 48 GiB RAM. Run the isolated decoder benchmark with the same test classpath, `QuoteDecodeBenchmark tree FILE` or `QuoteDecodeBenchmark stream FILE`. FILE is newline-delimited JSON with a `raw` field holding each Binance bookTicker object. Benchmark results and operating conditions are in [DECISIONS.md](../DECISIONS.md).
