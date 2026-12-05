"""Seed auctions through the public API (half Vickrey, half Dutch).

usage: python3 -I seed.py [count=5000] [base_url=http://localhost:8888]
"""
import json, random, string, sys, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta, timezone

N = int(sys.argv[1]) if len(sys.argv) > 1 else 5000
B = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8888"
if N < 1:
    raise SystemExit("count must be a positive integer")
random.seed(int(__import__("os").environ.get("SEED_RANDOM_SEED", "20261205")))


def req(method, path, body, token=None):
    h = {"Content-Type": "application/json"}
    if token:
        h["Authorization"] = f"Bearer {token}"
    r = urllib.request.Request(B + path, data=json.dumps(body).encode(), method=method, headers=h)
    try:
        with urllib.request.urlopen(r, timeout=30) as resp:
            return resp.status, resp.read().decode()
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode()


def iso(dt):
    return dt.strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


def seller():
    name = "seed_" + "".join(random.choices(string.ascii_lowercase, k=10))
    status, body = req("POST", "/api/auth/register", {"username": name, "password": "Passw0rd!", "full_name": name})
    if status != 201:
        raise RuntimeError(f"seller registration failed with HTTP {status}: {body[:200]}")
    status, body = req("POST", "/api/auth/login", {"username": name, "password": "Passw0rd!"})
    if status != 200:
        raise RuntimeError(f"seller login failed with HTTP {status}: {body[:200]}")
    return json.loads(body)["result"]["access_token"]


SELLERS = [seller() for _ in range(20)]


def one(i):
    now = datetime.now(timezone.utc)
    tok = SELLERS[i % len(SELLERS)]
    if i % 2:  # Vickrey: start_time must be >= now - 10s
        status = req("POST", "/api/auctions", {
            "title": f"Seed V{i}", "reserve_price": 100 + i, "start_time": iso(now),
            "commit_end_time": iso(now + timedelta(hours=6)), "reveal_end_time": iso(now + timedelta(hours=12))}, tok)[0]
    else:
        status = req("POST", "/api/auctions/dutch", {
        "title": f"Seed D{i}", "start_price": 1_000_000, "floor_price": 1000, "step_decrement": 1000,
        "step_interval_seconds": 60, "start_time": iso(now - timedelta(minutes=1)),
        "end_time": iso(now + timedelta(hours=12))}, tok)[0]
    if status != 201:
        raise RuntimeError(f"auction seed {i} failed with HTTP {status}")
    return status


with ThreadPoolExecutor(32) as ex:
    codes = list(ex.map(one, range(N)))
print("seeded:", {c: codes.count(c) for c in sorted(set(codes))})
if len(codes) != N or any(code != 201 for code in codes):
    raise SystemExit(f"seed incomplete: expected {N} created auctions, got {len(codes)} successful requests")
