"""Export endpoint trends from saved k6 summaries to a portable CSV.

No network requests are made. Rows represent individual runs, not pooled
percentiles or fixed-VU measurements.
"""

import argparse
import csv
import json
import math
import re
from pathlib import Path


TRENDS = {
    "list_rt": "Auction list",
    "detail_rt": "Auction detail",
    "price_rt": "Dutch price",
    "login_rt": "Login",
    "commit_rt": "Vickrey commit",
    "buy_rt": "Dutch buy",
    "reveal_rt": "Vickrey reveal",
    "price_poll_rt": "Price polling",
    "detail_hot_rt": "Hot detail",
}
FIELDS = ("phase", "scenario", "endpoint", "avg_ms", "p95_ms", "median_ms", "p99_ms", "source")


def latency(metric, field):
    value = metric.get(field)
    if value is None:
        return ""
    if isinstance(value, bool) or not isinstance(value, (int, float)) or not math.isfinite(value) or value < 0:
        raise ValueError(f"Invalid latency for {field}: {value!r}")
    return value


def collect_rows(directory, phase):
    pattern = re.compile(rf"phase{phase}_(.+)_r(\d+)\.json")
    for path in sorted(directory.glob(f"phase{phase}_*_r*.json")):
        if not pattern.fullmatch(path.name):
            continue
        with path.open(encoding="utf-8-sig") as source:
            metrics = json.load(source).get("metrics", {})
        if "http_reqs" not in metrics:
            raise ValueError(f"Missing http_reqs in {path}")
        for name, endpoint in TRENDS.items():
            metric = metrics.get(name)
            if not isinstance(metric, dict):
                continue
            values = [latency(metric, field) for field in ("avg", "p(95)", "med", "p(99)")]
            if all(value == "" for value in values):
                continue
            yield dict(zip(FIELDS, (phase, path.stem, endpoint, *values, path.as_posix())))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase1", type=Path)
    parser.add_argument("phase2", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    rows = [*collect_rows(args.phase1, 1), *collect_rows(args.phase2, 2)]
    if not rows:
        parser.error("No endpoint trends found in the supplied run directories")
    with args.output.open("w", newline="", encoding="utf-8-sig") as output:
        writer = csv.DictWriter(output, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(rows)
    print(f"Exported {len(rows)} rows to {args.output}")


if __name__ == "__main__":
    main()
