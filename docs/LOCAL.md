# Single-operator paper workspace

Open [QuantEdge on this Mac](http://127.0.0.1:4173). The public dashboard shows the after-cost strategy evidence. Signing in opens market depth, backtests, paper positions, the trade log, risk and account settings. An account belongs to the local database. An experimental paper fill records a simulated position. Quote-driven trades book P&L after simulated fees and slippage. Scheduled candle trades record gross P&L. The separate qualification report accounts for fees, slippage and historical funding.

## Running locally

Run the following from this repository in a VS Code terminal on Apple Silicon macOS. The prepared checkout already has its toolchains and application build. On a fresh checkout, run `sh scripts/prepare-local.sh` first. It needs existing macOS command-line build tools, Python 3 with pip, curl, tar and unzip. Its downloads, compilation and package caches stay in this repository.

```sh
python3 -IB scripts/local-paper.py --research-paper
```

The terminal prints the URL once the app, database, Redis and dashboard proxy are healthy. In another terminal, these commands control the same paper workspace.

| Action | Command |
| --- | --- |
| Pause new autonomous paper entries and continue monitoring exits | `python3 -IB scripts/local-paper.py --pause-entries` |
| Allow experimental paper entries again | `python3 -IB scripts/local-paper.py --resume-entries` |
| Stop all four workspace services | `python3 -IB scripts/local-paper.py --stop` |

Run the launcher without flags for on-demand research with scheduled jobs off. Adding `--delta-testnet` enables the testnet account viewer with a dedicated encryption key. The standard launcher keeps exchange order execution off. It uses loopback ports 4173, 48080, 45432 and 46379. Logs are in `.tmp/local-paper-logs/`. PostgreSQL, the application signing keys and the paper entry switch persist across restarts in the gitignored `.local-paper/`. To back up this directory consistently, first stop the launcher and keep its database and key files together.

Under **Risk**, enter limits as percentages. For example, entering 2.5% saves a 0.025 fraction. **Settings → Execution** changes how the next scheduled evaluation handles signals. Automatic paper fills also require scheduling and new entries to be enabled. Alerts-only mode leaves simulated positions unopened. In the loopback launcher the first registered workspace account can change the shared policy. Other deployments require an administrator for writes. Existing personal preference rows are preserved.

The minimum stack includes the React build, Spring Boot, PostgreSQL and Redis. Market data sync, paper risk checks and position monitoring run in Spring. ML training, the optional Python services and observability servers can be run separately for their respective experiments. The default preview identifies optional-service requests as offline. The Mac must be awake, connected and running the launcher for scheduled processing.

## Starting a quote-driven paper session

Open **Paper trading → Quote-driven session** as the workspace operator. With BTCUSDT quotes arriving, click **Start paper trading** once. The server evaluates usable public Binance USD-M futures book updates while armed, even after you close the tab. A click arms the strategy. Its entry signal, the workspace entry switch, automatic paper routing and risk limits determine whether it opens a position. The local launcher enables the feed in either startup mode. The quote engine starts at a 3R after-cost target and waits for three completed rising UTC minute closes. A build during a running session takes effect on the next launcher restart. Scheduled candle strategies still require `--research-paper`.

**Stop paper trading** disarms this quote strategy and closes its open position at the next sufficiently sized, fresh bid. Check for **Disarmed · Flat**. While the feed is unavailable, an open position can remain pending. To pause the separate candle strategies as well, use the workspace entry switch. A server restart always disarms the quote strategy and recovers any open quote position for exit.

The panel distinguishes exchange-to-laptop delay, local signal evaluation, and receipt-to-committed-fill latency. The quote strategy is a single-instrument, long-only experiment. The research, measured results, fill assumptions and qualification gaps are in [Quote-driven paper execution](QUOTE-SESSION.md).

## Account linking

The Delta India account viewer reads crypto derivatives wallet balances and margined positions. It stores a verified link for the signed-in user, encrypted under a dedicated AES-256-GCM key. Its credentials are isolated from execution adapters. Sign-in through Delta for independent third-party applications has not been verified. The published account guide describes Read Data permission. The REST troubleshooting guide describes a different requirement for these reads. An account permission refusal is surfaced to the user. Testing used a synthetic signed exchange transport and a real PostgreSQL database. [Delta account tools](https://mcp.delta.exchange/docs/tools/account) · [Delta REST authentication](https://docs.delta.exchange/#authentication)

## Hosting after the laptop

The local deployment incurs no cloud hosting charge. An observed post-startup process-tree sum was 647 MiB RSS on an Apple M4 Pro with 14 cores and 48 GiB RAM, nominal thermal state and a one-minute load of 2.59. Shared pages may count more than once. This observation does not size historical backfills, concurrent training or a full trading day.

| Option checked 11 December 2026 | Fit for one operator |
| --- | --- |
| Oracle Cloud Always Free | The A1 home-region allowance is 1,500 OCPU-hours and 9,000 GB-hours per month. One VM at 2 OCPUs and 12 GB fits even a 31-day month. Check capacity in an appropriate home region. Idle instances can be reclaimed. An independent backup and a tested restore are prerequisites for treating the VM as durable. [Oracle free resources](https://docs.oracle.com/en-us/iaas/Content/FreeTier/freetier_topic-Always_Free_Resources.htm) |
| Render Free | Suitable for a static research dashboard. Free web services sleep after 15 minutes without incoming traffic, which interrupts a paper scheduler. [Render free instances](https://render.com/docs/free) |

A hosted paper deployment would need private database ports and authenticated operator routes before network exposure. The existing development API exposes several routes publicly. A later Delta production account connection also needs Delta's environment and IP requirements verified. No provider resources have been provisioned.

## What remains before real execution

The evaluated BTC strategy failed all four qualification gates. The scheduled Java strategies are separate experimental candidates. Each needs its own same-venue out-of-sample proof and a sustained paper run with reconciled fills. The scheduled simulator uses completed candles. The quote-driven simulator uses observed best bid and ask updates. Queue position, partial fills, venue disconnects, funding in the running ledger and venue-side cancellation require separate verification. The stored pause stops new simulated entries and permits exits. It does not cancel orders resting at an exchange. The implementation and latency measurements do not establish HFT capability. [Qualification results](../research/RESULTS.md) · [FIA automated trading controls](https://www.fia.org/sites/default/files/2024-07/FIA_WP_AUTOMATED%20TRADING%20RISK%20CONTROLS_FINAL_0.pdf)
