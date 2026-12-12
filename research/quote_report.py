"""Summarize QuotePolicyReplay stdout into the paper dashboard's static evidence file."""
import csv
from collections import Counter, defaultdict
from datetime import datetime, timezone
import json
import math
import random
import statistics
import sys


def summarize(rows, expected, trials):
    by_trial, windows = defaultdict(list), {}
    for row in csv.reader(rows):
        if row[0] == "window":
            windows[row[1]] = {"quotes": int(row[2]), "holdingNet": float(row[3])}
        elif row[0] == "trade":
            _, trial, event, reason, net, r, fees, target = row
            day = datetime.fromtimestamp(int(event) / 1000, timezone.utc).date().isoformat()
            by_trial[trial].append((day, reason, float(net), float(r), float(fees), float(target)))
    if list(windows) != expected:
        raise ValueError("Missing or reordered replay windows")
    report = {"windows": windows, "variants": {}}
    for trial in trials:
        trades = by_trial[trial]
        net = [t[2] for t in trades]
        wins = [p for p in net if p > 0]
        losses = [p for p in net if p < 0]
        n = len(trades)
        report["variants"][trial] = {
            "trades": n, "wins": len(wins), "winRate": len(wins)/n if n else None, "net": sum(net),
            "fees": sum(t[4] for t in trades), "meanR": statistics.mean(t[3] for t in trades) if n else None,
            "averageWinLoss": statistics.mean(wins)/-statistics.mean(losses) if wins and losses else None,
            "exitCounts": dict(Counter(t[1] for t in trades)),
        }
    base = by_trial["base"]
    days = [[t[2] for t in base if t[0] == d] for d in expected]
    for day, pnls in zip(expected, days):
        windows[day].update(trades=len(pnls), wins=sum(p>0 for p in pnls), net=sum(pnls))
    rng = random.Random(42)
    drawdowns, rates = [], []
    for _ in range(2000):
        sample = [p for day in rng.choices(days, k=len(days)) for p in day]
        equity = peak = 500
        drawdown = 0
        for pnl in sample:
            equity += pnl
            peak = max(peak, equity)
            drawdown = max(drawdown, 1 - equity / peak)
        drawdowns.append(drawdown)
        if sample:
            rates.append(sum(p>0 for p in sample)/len(sample))
    def percentile(values, p):
        return sorted(values)[math.ceil(len(values)*p)-1]
    report["sessionBootstrap"] = {"paths":len(drawdowns), "seed":42, "p99Drawdown":percentile(drawdowns,.99),
        "worstDrawdown":max(drawdowns), "winRateInterval":[percentile(rates,.025),percentile(rates,.975)] if rates else None}
    report["holdingNet"] = sum(d["holdingNet"] for d in windows.values())
    return report


if __name__ == "__main__":
    months = ["2023-09", "2023-10", "2023-11", "2023-12", "2024-01", "2024-02"]
    with open(sys.argv[1], encoding="utf-8") as rows:
        report = summarize(rows, [month + "-12" for month in months], ("base", "lower", "higher", "delay"))
    with open(sys.argv[2], encoding="utf-8") as rows:
        report["holdout"] = summarize(rows, ["2024-03-05", "2024-03-12", "2024-03-19"], ("base", "two_hour"))
    print(json.dumps(report, indent=2, allow_nan=False))
