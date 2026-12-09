"""Summarize k6 JSON exports using medians across repeated scenario labels.

usage: python3 -I scripts/summarize.py [label-prefix]
"""

import glob
import json
import re
import statistics
import sys
from pathlib import Path


RESULTS = Path(__file__).resolve().parents[1] / "results"
PREFIX = sys.argv[1] if len(sys.argv) > 1 else ""
TRENDS = (
    "read_rt", "list_rt", "detail_rt", "price_rt", "price_poll_rt", "login_rt",
    "buy_rt", "commit_rt", "reveal_rt", "detail_hot_rt",
)


def metric(metrics, name, field):
    return (metrics.get(name) or {}).get(field)


def median(rows, name):
    values = [row[name] for row in rows if row.get(name) is not None]
    return statistics.median(values) if values else None


def fmt(value, digits=0):
    return "n/a" if value is None else f"{value:.{digits}f}"


def load_runs():
    runs = {}
    for path in sorted(glob.glob(str(RESULTS / f"{PREFIX}*.json"))):
        name = Path(path).name
        if name.startswith("suite") or name.endswith(("_metadata.json", "_run_manifest.json")):
            continue
        with open(path, encoding="utf-8") as result_file:
            metrics = json.load(result_file).get("metrics", {})
        label = Path(path).stem
        base = re.sub(r"_r\d+$", "", label)
        row = {
            "rps": metric(metrics, "http_reqs", "rate"),
            "fail_percent": (metric(metrics, "http_req_failed", "value") * 100)
            if metric(metrics, "http_req_failed", "value") is not None else None,
            "dropped": metric(metrics, "dropped_iterations", "count"),
            "buy_200": metric(metrics, "buy_200", "count"),
            "buy_409": metric(metrics, "buy_409", "count"),
            "buy_other": metric(metrics, "buy_other", "count"),
            "login_total": metric(metrics, "login_total", "count"),
            "login_200": metric(metrics, "login_200", "count"),
            "login_429": metric(metrics, "login_429", "count"),
            "login_503": metric(metrics, "login_503", "count"),
            "login_other": metric(metrics, "login_other", "count"),
            "reveal_200": metric(metrics, "reveal_200", "count"),
            "reveal_other": metric(metrics, "reveal_other", "count"),
        }
        if row["login_total"] is not None:
            status_total = sum(row[name] or 0 for name in ("login_200", "login_429", "login_503", "login_other"))
            if status_total != row["login_total"]:
                raise ValueError(
                    f"{name}: login status counters total {status_total} does not match login_total {row['login_total']}"
                )
        for trend in TRENDS:
            p95 = metric(metrics, trend, "p(95)")
            p99 = metric(metrics, trend, "p(99)")
            if p95 is not None or p99 is not None:
                row[trend] = (p95, p99)
        runs.setdefault(base, []).append(row)
    return runs


def render(runs):
    lines = [
        "| Scenario | Runs | req/s | Failed % | Dropped | Endpoint p95 / p99 (ms) | Login 200 / 429 / 503 / other | Buy 200 / 409 / other |",
        "|---|---:|---:|---:|---:|---|---|---|",
    ]
    for scenario, rows in runs.items():
        trends = []
        for trend in TRENDS:
            values = [row[trend] for row in rows if trend in row]
            if values:
                p95_values = [value[0] for value in values if value[0] is not None]
                p99_values = [value[1] for value in values if value[1] is not None]
                p95 = fmt(statistics.median(p95_values)) if p95_values else "n/a"
                p99 = fmt(statistics.median(p99_values)) if p99_values else "n/a"
                trends.append(f"{trend[:-3]} {p95} / {p99}")
        buy_fields = ("buy_200", "buy_409", "buy_other")
        if any(median(rows, field) is not None for field in buy_fields):
            buys = " / ".join(fmt(median(rows, field)) for field in buy_fields)
        elif median(rows, "reveal_200") is not None or median(rows, "reveal_other") is not None:
            buys = f"reveal {fmt(median(rows, 'reveal_200'))} / {fmt(median(rows, 'reveal_other'))}"
        else:
            buys = "n/a"
        if median(rows, "login_total") is not None:
            login_counts = " / ".join(
                fmt(median(rows, name) or 0)
                for name in ("login_200", "login_429", "login_503", "login_other")
            )
        else:
            login_counts = "n/a"
        lines.append(
            f"| {scenario} | {len(rows)} | {fmt(median(rows, 'rps'))} | "
            f"{fmt(median(rows, 'fail_percent'), 2)} | {fmt(median(rows, 'dropped'))} | "
            f"{'; '.join(trends) or 'n/a'} | {login_counts} | {buys} |"
        )
    return "\n".join(lines) + "\n"


runs = load_runs()
if not runs:
    raise SystemExit(f"No k6 result files found in {RESULTS} with prefix {PREFIX!r}")
summary = render(runs)
destination = RESULTS / f"summary_{PREFIX}.md" if PREFIX else RESULTS / "summary.md"
destination.write_text(summary, encoding="utf-8")
print(summary, end="")
print(f"Wrote {destination}")
