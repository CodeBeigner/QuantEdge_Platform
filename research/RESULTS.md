# Paper strategy qualification

**No strategy qualified.** The predeclared 60-day BTCUSDT trend rule failed all four gates. The comparison uses a fully funded long position in the same Binance USD-M perpetual. January 2022 through December 2025 supplied 1,461 out-of-sample days, with 2021 as the first training year.

| Portfolio | Net return | Annualized return | Maximum drawdown | Calmar | Fills |
|---|---:|---:|---:|---:|---:|
| 60-day candidate | −15.90% | −4.24% | 44.32% | −0.096 | 252 |
| Buy and hold | +48.70% | +10.43% | 69.47% | 0.150 | 2 |
| 45-day neighbor | +7.21% | +1.76% | 41.69% | 0.042 | 250 |
| 75-day neighbor | −16.15% | −4.31% | 42.84% | −0.101 | 264 |

| Test year | Candidate | Holding | Bear / sideways / bull decision days |
|---|---:|---:|---:|
| 2022 | −44.21% | −67.69% | 23 / 322 / 20 |
| 2023 | +93.54% | +152.65% | 29 / 216 / 120 |
| 2024 | −11.79% | +111.70% | 212 / 41 / 113 |
| 2025 | −11.70% | −13.95% | 228 / 28 / 109 |

One year was profitable against a requirement of three. All three regimes exceeded the 30-day minimum. The candidate and both neighbors fell below the 1.00 Calmar threshold and below holding. A moving-block bootstrap of daily net returns produced a 53.52% 99th-percentile drawdown and a 63.33% worst simulated drawdown, against the 35% limit. The simulation used 2,000 one-year paths, seven-day blocks and seed 42.

## Method

- Fit a three-state Gaussian HMM anew on each preceding calendar year's daily log returns. Sort states by fitted mean. Update the out-of-sample posterior with a forward filter. Each 08:00 UTC decision uses the preceding daily close. The strategy enters long above its trailing mean when the filtered regime is sideways or bull.
- Mark open exposure every eight hours. Charge actual signed funding on inventory held through each settlement. Apply 5 bp adverse slippage and 5 bp taker fees on both purchases and sales. Liquidate at the terminal boundary. Annual folds share a continuous equity curve.
- Verify archive SHA-256 checksums and require a complete aligned timestamp grid. Eight daily mark-price archives supplied 24 observations missing from the monthly files. The run used 191 archives. The manifest digest, software versions, sampled system load and numerical results are in the [machine-readable report](../frontend/public/research/qualification.json).
- Two runs reproduced every strategy metric and gate. The recorded run used an Apple M4 Pro, 14 physical/logical cores and 48 GiB RAM. Numerical work was limited to one thread. Thermal state was nominal, maximum sampled one-minute load was 2.35, and evaluation took 0.109 seconds after loading the data. Timing excludes downloads and archive validation.

The paper candidate had 252 fills. Per dollar of starting equity, fees consumed 0.1152, modeled slippage 0.1152 and net funding 0.1197. Lower turnover is a concrete hypothesis for a new preregistered candidate. The four test years have now been examined. A subsequent design needs fresh held-out evidence. This evaluation covers one perpetual, one fixed cost assumption and eight-hour marks. Intrabar drawdowns can exceed the reported drawdowns.

## Reproduce on macOS

From the repository root, use Python 3.9 through 3.12 and install the packages in the project. The benchmark uses macOS thermal telemetry and writes its report only after the load and thermal checks pass.

```sh
mkdir -p .tmp/python .tmp/cache .tmp/tmp
export TMPDIR="$PWD/.tmp/tmp" PIP_CACHE_DIR="$PWD/.tmp/cache"
python3 -m pip install --target "$PWD/.tmp/python" -r research/requirements.txt
export PYTHONPATH="$PWD/.tmp/python:$PWD" PYTHONNOUSERSITE=1 PYTHONDONTWRITEBYTECODE=1
export OMP_NUM_THREADS=1 OPENBLAS_NUM_THREADS=1 VECLIB_MAXIMUM_THREADS=1
python3 -m research.qualify
```

The dashboard serves the stored report independently of the database. The Java backtest lab and paper ledger are separate experimental workflows. Their outputs do not confer a qualification status.
