"""Walk-forward qualification for the paper dashboard. Run from repository root."""
import argparse
import ctypes
import json
import os
import platform
import subprocess
import time
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path

import numpy as np

from research.archives import ROOT, STEP, load, timestamp
from services.stress_test.hmm_layer import fit_hmm

DAY = 3 * STEP
FEE = 0.0005
SLIP = 0.0005
WINDOWS = (45, 60, 75)
YEARS = range(2022, 2026)
START, END = timestamp(2022), timestamp(2026)
REPORT = ROOT / "frontend/public/research/qualification.json"


def filter_step(model, posterior, observation):
    """Forward update only. Rescale log emissions before normalizing."""
    means = model.means_.ravel()
    variance = model.covars_.ravel()
    log_likelihood = -0.5 * (np.log(variance) + (observation - means) ** 2 / variance)
    weights = (posterior @ model.transmat_) * np.exp(log_likelihood - log_likelihood.max())
    if not np.isfinite(weights.sum()) or weights.sum() <= 0:
        raise ValueError("Invalid HMM posterior")
    return weights / weights.sum()


def walk_forward(data):
    candles = data["klines"]
    days = np.arange(timestamp(2021), END, DAY, dtype=np.int64)
    closes = np.array([candles[t + 2 * STEP][1] for t in days])
    daily_log_pct = 100 * np.diff(np.log(closes), prepend=np.log(candles[days[0]][0]))
    signals = {w: {} for w in WINDOWS}
    regimes = {}
    for year in YEARS:
        train = (days >= timestamp(year - 1)) & (days < timestamp(year))
        model, probabilities, _ = fit_hmm(daily_log_pct[train])
        posterior = probabilities[-1]
        names = dict(zip(np.argsort(model.means_.ravel()), ("bear", "sideways", "bull")))
        for i in np.flatnonzero((days >= timestamp(year)) & (days < timestamp(year + 1))):
            if days[i] != timestamp(year):
                posterior = filter_step(model, posterior, daily_log_pct[i - 1])
            regime = names[np.argmax(posterior)]
            decision = int(days[i] + STEP)
            regimes[decision] = regime
            for window in WINDOWS:
                signals[window][decision] = bool(regime != "bear" and closes[i-1] > closes[i-window:i].mean())
    return signals, regimes


def simulate(data, signals, start=START, end=END):
    """USD-M linear contract, long or flat. Incoming inventory pays settlement."""
    equity, quantity = 1.0, 0.0
    previous_mark = data["markPriceKlines"][start][0]
    curve = []
    trades = 0
    fees = funding = slippage = 0.0
    for ts in range(start, end + 1, STEP):
        mark = data["markPriceKlines"][ts][0]
        price = data["klines"][ts][0]
        payment = quantity * mark * data["fundingRate"][ts]
        equity += quantity * (mark - previous_mark) - payment
        funding += payment
        target = False if ts == end else signals.get(ts, quantity > 0)
        if target != (quantity > 0):
            fill = price * (1 + SLIP if target else 1 - SLIP)
            new_quantity = equity / (fill * (1 + FEE)) if target else 0.0
            change = new_quantity - quantity
            fee = abs(change) * fill * FEE
            fees += fee
            slippage += abs(change) * abs(price - fill)
            equity += change * (mark - fill) - fee
            trades += 1
            quantity = new_quantity
        if equity <= 0 or not np.isfinite(equity):
            raise ValueError("Insolvency or invalid equity")
        curve.append(equity)
        previous_mark = mark
    return np.array(curve), dict(fills=trades, fees=fees, funding=funding, slippage=slippage)


def metrics(curve, days):
    drawdown = float(np.max(1 - curve / np.maximum.accumulate(curve)))
    cagr = float((curve[-1] / curve[0]) ** (365.25 / days) - 1)
    return dict(net_return=float(curve[-1] / curve[0] - 1), cagr=cagr, max_drawdown=drawdown,
                calmar=cagr / drawdown if drawdown > 0 else None)


def stress(curve):
    daily = curve[::3]
    returns = daily[1:] / daily[:-1] - 1
    rng = np.random.default_rng(42)
    drawdowns = []
    for _ in range(20):
        starts = rng.integers(0, len(returns) - 6, size=(100, 53))
        indices = (starts[..., None] + np.arange(7)).reshape(100, -1)[:, :365]
        paths = np.column_stack([np.ones(100), np.cumprod(1 + returns[indices], axis=1)])
        drawdowns.extend(np.max(1 - paths / np.maximum.accumulate(paths, axis=1), axis=1))
    return dict(paths=2000, horizon_days=365, block_days=7, seed=42,
                worst_drawdown=float(max(drawdowns)), p99_drawdown=float(np.quantile(drawdowns, .99)))


def machine():
    def sysctl(key):
        return subprocess.check_output(["sysctl", "-n", key], text=True).strip()
    # NSProcessInfo reports the current thermal state, including pressure below throttling.
    ctypes.CDLL("/System/Library/Frameworks/Foundation.framework/Foundation")
    objc = ctypes.CDLL("/usr/lib/libobjc.A.dylib")
    objc.objc_getClass.argtypes = [ctypes.c_char_p]
    objc.objc_getClass.restype = ctypes.c_void_p
    objc.sel_registerName.argtypes = [ctypes.c_char_p]
    objc.sel_registerName.restype = ctypes.c_void_p
    send = ctypes.CFUNCTYPE(ctypes.c_void_p, ctypes.c_void_p, ctypes.c_void_p)(("objc_msgSend", objc))
    info = send(objc.objc_getClass(b"NSProcessInfo"), objc.sel_registerName(b"processInfo"))
    return dict(cpu=sysctl("machdep.cpu.brand_string"), physical_cores=int(sysctl("hw.physicalcpu")),
                logical_cores=int(sysctl("hw.logicalcpu")), ram_gib=int(sysctl("hw.memsize")) / 2**30,
                os=platform.mac_ver()[0], load_1m=os.getloadavg()[0],
                thermal_state=int(send(info, objc.sel_registerName(b"thermalState")) or 0))


def evaluate(data, digest):
    signals, regimes = walk_forward(data)
    days = (END - START) / DAY
    passive, passive_costs = simulate(data, {START + STEP: True})
    benchmark = dict(**metrics(passive, days), **passive_costs)
    variants = []
    for window in WINDOWS:
        curve, costs = simulate(data, signals[window])
        variants.append(dict(days=window, **metrics(curve, days), **costs))
        if window == 60:
            principal = curve
    folds = []
    for year in YEARS:
        start, stop = timestamp(year), timestamp(year + 1)
        left, right = (start - START) // STEP, (stop - START) // STEP
        counts = Counter(v for k, v in regimes.items() if start <= k < stop)
        folds.append(dict(year=year, regimes=dict(counts),
                          net_return=float(principal[right] / principal[left] - 1),
                          holding_return=float(passive[right] / passive[left] - 1)))
    scenarios = stress(principal)
    def passes(row):
        return row["calmar"] is not None and row["calmar"] >= 1 and row["calmar"] > benchmark["calmar"]
    gates = dict(walk_forward=sum(f["net_return"] > 0 for f in folds) >= 3 and
                 all(list(regimes.values()).count(r) >= 30 for r in ("bear", "sideways", "bull")),
                 monte_carlo=scenarios["worst_drawdown"] <= .35, calmar=passes(variants[1]),
                 stability=all(passes(v) for v in (variants[0], variants[2])))
    return dict(strategy="BTC perpetual · regime-filtered trend", symbol="BTCUSDT",
                start="2022-01-01", end_exclusive="2026-01-01", qualified=all(gates.values()),
                gates=gates, candidate=variants[1], holding=benchmark, neighbors=[variants[0], variants[2]],
                folds=folds, stress=scenarios, archive_manifest_sha256=digest,
                fee_bps_per_side=5, slippage_bps_per_side=5, capital_basis_usd=1,
                observations=int(len(principal)), regime_days=dict(Counter(regimes.values())))


def main():
    args = argparse.ArgumentParser()
    args.add_argument("--output", type=Path, default=REPORT)
    output = args.parse_args().output.resolve()
    if ROOT not in output.parents:
        raise ValueError("Choose an output inside the repository")
    data, digest = load()
    import threading
    samples = [machine()]
    stop = threading.Event()
    def monitor():
        while not stop.wait(1):
            samples.append(machine())
    worker = threading.Thread(target=monitor)
    worker.start()
    start = time.perf_counter()
    try:
        report = evaluate(data, digest)
    finally:
        stop.set()
        worker.join()
    elapsed = time.perf_counter() - start
    samples.append(machine())
    if any(s["thermal_state"] != 0 or s["load_1m"] > s["logical_cores"] / 2 for s in samples):
        raise SystemExit(f"Discarded benchmark under load or thermal pressure: {samples[-1]}")
    from importlib.metadata import version
    report["versions"] = {name: version(name) for name in ["numpy", "scipy", "hmmlearn", "scikit-learn"]}
    report["versions"]["python"] = platform.python_version()
    report["measurement"] = dict(machine=samples[0], max_load_1m=max(s["load_1m"] for s in samples),
                                 max_thermal_state=max(s["thermal_state"] for s in samples), samples=len(samples),
                                 seconds=elapsed, recorded_utc=datetime.now(timezone.utc).isoformat())
    output.parent.mkdir(parents=True, exist_ok=True)
    from research.archives import atomic_write
    atomic_write(output, (json.dumps(report, indent=2, allow_nan=False) + "\n").encode())
    print(output, report["gates"], report["candidate"], report["holding"])


if __name__ == "__main__":
    main()
