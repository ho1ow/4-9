"""How long after a Dutch sale do clients polling GET /price through the gateway still see ACTIVE?
usage: python3 -I staleness_check.py [runs=5] [gateway=http://localhost:8000] [setup=http://localhost:8888]
"""
import http.client, json, random, string, sys, time, urllib.parse, statistics
from datetime import datetime, timedelta, timezone

RUNS = int(sys.argv[1]) if len(sys.argv) > 1 else 5
GW = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8000"
SETUP = sys.argv[3] if len(sys.argv) > 3 else "http://localhost:8888"


def call(base, method, path, body=None, token=None):
    u = urllib.parse.urlsplit(base)
    c = http.client.HTTPConnection(u.hostname, u.port, timeout=10)
    h = {"Content-Type": "application/json"}
    if token: h["Authorization"] = f"Bearer {token}"
    c.request(method, path, body=json.dumps(body) if body is not None else None, headers=h)
    r = c.getresponse(); out = (r.status, r.read().decode(), r.getheader("X-Cache-Status")); c.close(); return out


def user():
    n = "st" + "".join(random.choices(string.ascii_lowercase, k=8))
    call(SETUP, "POST", "/api/auth/register", {"username": n, "password": "Passw0rd!", "full_name": n})
    return json.loads(call(SETUP, "POST", "/api/auth/login", {"username": n, "password": "Passw0rd!"})[1])["result"]["access_token"]


seller, buyer = user(), user()
iso = lambda d: d.strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"
delays = []
for _ in range(RUNS):
    now = datetime.now(timezone.utc)
    s, b, _ = call(SETUP, "POST", "/api/auctions/dutch", {"title": "stale", "start_price": 10_000, "floor_price": 100, "step_decrement": 1,
                    "step_interval_seconds": 600, "start_time": iso(now - timedelta(seconds=1)), "end_time": iso(now + timedelta(hours=1))}, seller)
    aid = json.loads(b)["result"]["auction_id"]
    call(GW, "GET", f"/api/auctions/{aid}/price"); call(GW, "GET", f"/api/auctions/{aid}/price")   # cached (MISS then HIT)
    buyer_token = user()                                   # new buyer each run: buy is rate-limited per token
    t0 = time.time()
    st = call(GW, "POST", f"/api/auctions/{aid}/buy-dutch", token=buyer_token)[0]
    while True:
        s, b, cache = call(GW, "GET", f"/api/auctions/{aid}/price")
        if json.loads(b)["result"]["status"] == "SOLD":
            delays.append(time.time() - t0); break
        if time.time() - t0 > 30: delays.append(float("inf")); break
        time.sleep(0.05)
print(f"buy={st} SOLD visible through the gateway after: " + ", ".join(f"{d:.2f}s" for d in delays)
      + f"  (median {statistics.median(delays):.2f}s, max {max(delays):.2f}s)")
