"""Compare stored k6 summary exports without making network requests."""

import argparse
import json
import math
import re
import statistics
from pathlib import Path


ENDPOINTS = {
    "list_rt": "Auction list",
    "detail_rt": "Auction detail",
    "price_rt": "Dutch price",
    "login_rt": "Login",
    "buy_rt": "Dutch buy",
    "commit_rt": "Vickrey commit",
    "reveal_rt": "Vickrey reveal",
    "price_poll_rt": "Price polling",
    "detail_hot_rt": "Hot detail",
}
STATS = ("avg", "med", "p(95)", "p(99)")


def load_runs(directory, prefix):
    runs = {}
    for path in sorted(directory.glob(f"{prefix}_*_r*.json")):
        match = re.fullmatch(rf"{re.escape(prefix)}_(.+)_r\d+", path.stem)
        if not match:
            continue
        with path.open(encoding="utf-8") as source:
            metrics = json.load(source).get("metrics", {})
        if "http_reqs" not in metrics:
            raise ValueError(f"Missing http_reqs in {path}")
        runs.setdefault(match.group(1), []).append(metrics)
    if not runs:
        raise ValueError(f"No {prefix} run exports found in {directory}")
    return runs


def median_metric(runs, name, field):
    values = [run.get(name, {}).get(field) for run in runs]
    values = [value for value in values if isinstance(value, (int, float))
              and not isinstance(value, bool) and math.isfinite(value)]
    return statistics.median(values) if values else None


def number(value, digits=2):
    return "N/A" if value is None else f"{value:.{digits}f}"


def percent(value):
    return "N/A" if value is None else f"{value * 100:.2f}%"


def reduction_percent(before, after):
    """Positive means lower latency. A zero baseline has no defined change."""
    if before is None or after is None or before == 0:
        return "N/A"
    return f"{(before - after) / before * 100:.2f}%"


def render(phases):
    lines = [
        "# k6 Phase 1 / Phase 2 comparison",
        "",
        "Each cell is the median of available per-run values. Latencies are in ms. "
        "N/A means the metric was not exported. Counts may include setup traffic. "
        "Checks and HTTP failures are separate metrics.",
        "",
        "## Overall results",
        "",
        "| Scenario | Phase | Runs | Requests | RPS | Avg | Median | P95 | P99 | Checks passed | HTTP failed |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ]
    scenarios = sorted(set().union(*(phase.keys() for phase in phases)))
    for scenario in scenarios:
        for index, phase in enumerate(phases, 1):
            runs = phase.get(scenario, [])
            values = [
                scenario, f"P{index}", str(len(runs)),
                number(median_metric(runs, "http_reqs", "count"), 0),
                number(median_metric(runs, "http_reqs", "rate")),
                *(number(median_metric(runs, "http_req_duration", stat)) for stat in STATS),
                percent(median_metric(runs, "checks", "value")),
                percent(median_metric(runs, "http_req_failed", "value")),
            ]
            lines.append("| " + " | ".join(values) + " |")
    lines.extend(["", "## Endpoint latency", "",
                  "| Scenario | Endpoint | Phase | Avg | Median | P95 | P99 |",
                  "|---|---|---|---:|---:|---:|---:|"])
    for scenario in scenarios:
        for metric, label in ENDPOINTS.items():
            if not any(metric in run for phase in phases for run in phase.get(scenario, [])):
                continue
            for index, phase in enumerate(phases, 1):
                runs = phase.get(scenario, [])
                values = [scenario, label, f"P{index}",
                          *(number(median_metric(runs, metric, stat)) for stat in STATS)]
                lines.append("| " + " | ".join(values) + " |")
    lines.extend(["", "## Endpoint P95 change", "",
                  "Positive change means lower P95. Values compare medians of run-level P95s.", "",
                  "| Scenario | Endpoint | P1 P95 (ms) | P2 P95 (ms) | Reduction |",
                  "|---|---|---:|---:|---:|"])
    for scenario in scenarios:
        for metric, label in ENDPOINTS.items():
            before, after = (median_metric(phase.get(scenario, []), metric, "p(95)") for phase in phases)
            if before is None and after is None:
                continue
            lines.append("| " + " | ".join([scenario, label, number(before), number(after),
                                          reduction_percent(before, after)]) + " |")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("phase1", type=Path)
    parser.add_argument("phase2", type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    report = render([load_runs(args.phase1, "phase1"), load_runs(args.phase2, "phase2")])
    if args.output:
        args.output.write_text(report, encoding="utf-8")
    else:
        print(report, end="")


if __name__ == "__main__":
    main()
