"""Summarize k6 --summary-export files in bench/results (median over repeats `<label>_rN`).

usage: python3 -I scripts/summarize.py [label-prefix]
"""
import glob, json, os, re, statistics, sys

RESULTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "results")
prefix = sys.argv[1] if len(sys.argv) > 1 else ""
TRENDS = ["read_rt", "list_rt", "detail_rt", "price_rt", "price_poll_rt", "login_rt", "buy_rt", "commit_rt", "reveal_rt", "detail_hot_rt"]


def metric(m, key, field):
    v = m.get(key) or {}
    return v.get(field)


runs = {}
for path in sorted(glob.glob(os.path.join(RESULTS, f"{prefix}*.json"))):
    label = os.path.basename(path)[:-5]
    if label.startswith("suite"):
        continue
    m = json.load(open(path)).get("metrics", {})
    base = re.sub(r"_r\d+$", "", label)
    row = {
        "rps": metric(m, "http_reqs", "rate") or 0,
        "fail": (metric(m, "http_req_failed", "value") or 0) * 100,
        "dropped": metric(m, "dropped_iterations", "count") or 0,
        "buy_200": metric(m, "buy_200", "count"), "buy_409": metric(m, "buy_409", "count"),
        "buy_other": metric(m, "buy_other", "count"),
        "reveal_200": metric(m, "reveal_200", "count"), "reveal_other": metric(m, "reveal_other", "count"),
    }
    for t in TRENDS:
        if metric(m, t, "avg") is not None:
            row[t] = (metric(m, t, "p(95)"), metric(m, t, "p(99)"))
    runs.setdefault(base, []).append(row)

lines = ["| scenario | n | req/s | fail % | dropped | p95 / p99 (ms) | buy 200/409/other |", "|---|---|---|---|---|---|---|"]
for base, rows in runs.items():
    med = lambda k: statistics.median([r[k] for r in rows if r.get(k) is not None]) if any(r.get(k) is not None for r in rows) else None
    trends = []
    for t in TRENDS:
        vals = [r[t] for r in rows if t in r]
        if vals:
            trends.append(f"{t[:-3]} {statistics.median(v[0] for v in vals):.0f}/{statistics.median(v[1] for v in vals):.0f}")
    z = lambda k: med(k) or 0
    buys = "" if med("buy_200") is None and med("buy_409") is None else f"{z('buy_200'):.0f}/{z('buy_409'):.0f}/{z('buy_other'):.0f}"
    if med("reveal_200") is not None or med("reveal_other") is not None:
        buys = f"reveal ok/fail {z('reveal_200'):.0f}/{z('reveal_other'):.0f}"
    lines.append(f"| {base} | {len(rows)} | {med('rps'):.0f} | {med('fail'):.2f} | {med('dropped'):.0f} | {'; '.join(trends)} | {buys} |")
print("\n".join(lines))
open(os.path.join(RESULTS, f"summary{('_' + prefix) if prefix else ''}.md"), "w").write("\n".join(lines) + "\n")
