"""Prepare complete, chronological UTC 00:00–08:00 BTC book-ticker windows for QuotePolicyReplay."""
import argparse
from collections import OrderedDict
from datetime import date, datetime, time, timezone
import hashlib
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED


def prepare(archive, destination):
    expected = Path(str(archive) + ".CHECKSUM").read_text().split()[0]
    with archive.open("rb") as compressed:
        digest = hashlib.sha256()
        for block in iter(lambda: compressed.read(2**20), b""):
            digest.update(block)
    if digest.hexdigest() != expected:
        raise ValueError(f"Checksum mismatch for {archive.name}")
    day = date.fromisoformat(archive.stem[-10:])
    start = int(datetime.combine(day, time(), timezone.utc).timestamp()) * 1000
    with TemporaryDirectory(dir=destination) as scratch:
        tmp = Path(scratch)
        writers = OrderedDict()
        try:
            with ZipFile(archive) as source, source.open(archive.stem + ".csv") as rows:
                header = rows.readline()
                for row in rows:
                    minute = (int(row.rsplit(b",", 1)[1]) - start) // 60_000
                    if not 0 <= minute < 480:
                        continue
                    handle = writers.pop(minute, None)
                    if handle is None:
                        if len(writers) >= 8:
                            writers.popitem(last=False)[1].close()
                        handle = (tmp / str(minute)).open("ab")
                    writers[minute] = handle
                    handle.write(row)
        finally:
            for handle in writers.values():
                handle.close()
        outfile = tmp / archive.name
        count = 0
        with ZipFile(outfile, "w", compression=ZIP_DEFLATED, compresslevel=1, allowZip64=True) as target:
            with target.open(archive.stem + ".csv", "w", force_zip64=True) as stream:
                stream.write(header)
                for minute in range(480):
                    part = tmp / str(minute)
                    if not part.exists():
                        raise ValueError(f"No quotes for {day} UTC minute {minute}")
                    rows = part.read_bytes().splitlines(keepends=True)
                    rows.sort(key=lambda row: (int(row.rsplit(b",", 1)[1]), int(row.split(b",", 1)[0])))
                    stream.writelines(rows)
                    count += len(rows)
        outfile.replace(destination / archive.name)
        print(f"{day} {count:,} ordered quotes in 480 minutes", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path)
    parser.add_argument("archives", type=Path, nargs="+")
    args = parser.parse_args()
    args.destination.mkdir(parents=True, exist_ok=True)
    for archive in sorted(args.archives):
        if archive.resolve().parent == args.destination.resolve():
            raise ValueError("Use a different directory for prepared windows")
        prepare(archive, args.destination)
