"""Combine k6 availability summaries with fault-window and recovery-probe timestamps."""

import csv
import json
import sys
from datetime import datetime
from pathlib import Path


RESULTS = Path(__file__).resolve().parents[1] / "results"
TAG = sys.argv[1] if len(sys.argv) > 1 else "phase2"
SCENARIOS = ("kill_app2", "kill_redis", "kill_replica", "restart_primary")


def parse_time(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))


def read_events(path):
    with path.open(newline="", encoding="utf-8") as stream:
        rows = list(csv.DictReader(stream))
    return {row["event"]: parse_time(row["timestamp_utc"]) for row in rows}


def read_probes(path):
    with path.open(newline="", encoding="utf-8") as stream:
        return [
            {
                "time": parse_time(row["timestamp_utc"]),
                "status": int(row["status"]),
                "duration": float(row["duration_seconds"]) if row["duration_seconds"] else None,
            }
            for row in csv.DictReader(stream)
        ]


lines = [
    "# Phase 2 availability results",
    "",
    "Run `scripts/availability.sh` before using this report. Recovery is sampled by a 4 Hz GET probe; it is an observed bound, not an exact server-side recovery timestamp.",
    "",
    "| Fault | k6 failed % | k6 read p95 / p99 (ms) | Dropped | Probe failures during fault | First successful probe after restore |",
    "|---|---:|---:|---:|---:|---:|",
]

for scenario in SCENARIOS:
    prefix = f"{TAG}_avail_{scenario}"
    events_path = RESULTS / f"{prefix}_events.csv"
    probes_path = RESULTS / f"{prefix}_probe.csv"
    k6_path = RESULTS / f"{prefix}.json"
    missing = [path.name for path in (events_path, probes_path, k6_path) if not path.is_file()]
    if missing:
        raise SystemExit(f"Missing {', '.join(missing)}; rerun scripts/availability.sh TAG={TAG}")

    events = read_events(events_path)
    probes = read_probes(probes_path)
    with k6_path.open(encoding="utf-8") as stream:
        metrics = json.load(stream).get("metrics", {})

    fault_start = events["fault_injected"]
    restored = events["fault_restored"]
    window = [probe for probe in probes if fault_start <= probe["time"] <= restored]
    failures = sum(probe["status"] != 200 for probe in window)
    post_restore = [probe for probe in probes if probe["time"] >= restored and probe["status"] == 200]
    recovery = max(0.0, (post_restore[0]["time"] - restored).total_seconds()) if post_restore else None

    read_p95 = (metrics.get("read_rt") or {}).get("p(95)")
    read_p99 = (metrics.get("read_rt") or {}).get("p(99)")
    failure_rate = (metrics.get("http_req_failed") or {}).get("value")
    dropped = (metrics.get("dropped_iterations") or {}).get("count")
    p95_text = "n/a" if read_p95 is None else f"{read_p95:.0f}"
    p99_text = "n/a" if read_p99 is None else f"{read_p99:.0f}"
    latency = f"{p95_text} / {p99_text}"
    fail_percent = "n/a" if failure_rate is None else f"{failure_rate * 100:.2f}%"
    duration = "n/a" if recovery is None else f"{recovery:.2f} s"
    lines.append(
        f"| {scenario} | {fail_percent} | {latency} | {dropped if dropped is not None else 'n/a'} | "
        f"{failures}/{len(window)} | {duration} |"
    )

destination = RESULTS / f"availability_{TAG}.md"
destination.write_text("\n".join(lines) + "\n", encoding="utf-8")
print(f"Wrote {destination}")
