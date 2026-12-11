"""Checksum-verified public USD-M 8-hour trade, mark and funding archives."""
import csv
import hashlib
import io
import os
import time
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / ".tmp" / "market" / "BTCUSDT"
STEP = 8 * 3600 * 1000
BASE = "https://data.binance.vision/data/futures/um/monthly"


def timestamp(year, month=1, day=1):
    return int(datetime(year, month, day, tzinfo=timezone.utc).timestamp() * 1000)


def retrieve(url):
    for attempt in range(3):
        try:
            with urllib.request.urlopen(url, timeout=35) as response:
                return response.read()
        except OSError:
            if attempt == 2:
                raise
            time.sleep(1 + attempt)


def atomic_write(path, data):
    from tempfile import NamedTemporaryFile
    with NamedTemporaryFile(dir=path.parent, delete=False) as f:
        f.write(data)
    os.replace(f.name, path)


def archive(job):
    kind, month = job
    part = "fundingRate" if kind == "fundingRate" else "8h"
    name = f"BTCUSDT-{part}-{month}.zip"
    frequency = "monthly" if len(month) == 7 else "daily"
    folder = CACHE / kind
    folder.mkdir(parents=True, exist_ok=True)
    path = folder / name
    url = f"{BASE.removesuffix('/monthly')}/{frequency}/{kind}/BTCUSDT/" + ("" if kind == "fundingRate" else "8h/") + name
    checksum = path.with_suffix(".sha256")
    expected = checksum.read_text().strip() if checksum.exists() else retrieve(url + ".CHECKSUM").decode().split()[0]
    payload = path.read_bytes() if path.exists() else retrieve(url)
    digest = hashlib.sha256(payload).hexdigest()
    if digest != expected:
        raise ValueError(f"Checksum mismatch for {url}")
    if not path.exists():
        atomic_write(path, payload)
    if not checksum.exists():
        atomic_write(checksum, digest.encode())
    values = {}
    with zipfile.ZipFile(io.BytesIO(payload)) as z:
        names = z.namelist()
        if len(names) != 1:
            raise ValueError(f"Unexpected archive members: {url}")
        with z.open(names[0]) as stream:
            for row in csv.reader(io.TextIOWrapper(stream)):
                if not row[0].isdigit():
                    continue
                ts = int(row[0])
                if kind == "fundingRate":
                    boundary = round(ts / STEP) * STEP
                    if abs(ts - boundary) > 60000 or int(row[1]) != 8:
                        raise ValueError(f"Unsupported settlement at {ts}")
                    ts = boundary
                    value = float(row[2])
                else:
                    value = (float(row[1]), float(row[4]))
                if ts in values:
                    raise ValueError(f"Duplicate timestamp {ts} in {url}")
                values[ts] = value
    return kind, values, f"{kind}/{name} {digest}"


def load():
    months = [f"{year}-{month:02d}" for year in range(2021, 2026) for month in range(1, 13)]
    jobs = [(kind, month) for month in months + ["2026-01"]
            for kind in ("klines", "markPriceKlines", "fundingRate")]
    data = {k: {} for k, _ in jobs}
    manifest = []
    with ThreadPoolExecutor(max_workers=4) as pool:
        for kind, batch, line in pool.map(archive, jobs):
            if data[kind].keys() & batch.keys():
                raise ValueError("Overlapping archive rows")
            data[kind].update(batch)
            manifest.append(line)
    grid = range(timestamp(2021), timestamp(2026) + 1, STEP)
    missing_days = sorted({datetime.fromtimestamp(ts / 1000, timezone.utc).date().isoformat()
                           for ts in grid if ts not in data["markPriceKlines"]})
    for day in missing_days:
        kind, batch, line = archive(("markPriceKlines", day))
        for ts, value in batch.items():
            if ts in data[kind] and value != data[kind][ts]:
                raise ValueError(f"Conflicting daily and monthly mark at {ts}")
            data[kind][ts] = value
        manifest.append(line)
    for ts in grid:
        for kind, rows in data.items():
            if ts not in rows:
                raise ValueError(f"Missing {kind} at {ts}")
    return data, hashlib.sha256("\n".join(manifest).encode()).hexdigest()


if __name__ == "__main__":
    print("Archive manifest SHA-256", load()[1])
