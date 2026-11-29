"""A8 check: open N SSE price streams on one Dutch auction, wait for a price step, buy it, and count
the events every client received. Run against a LOCAL/VM stack only.

usage: python3 -I sse_check.py [clients=200] [gateway=http://localhost:8000] [setup=http://localhost:8888]
"""
import http.client, json, random, string, sys, threading, time, urllib.parse
from datetime import datetime, timedelta, timezone

N = int(sys.argv[1]) if len(sys.argv) > 1 else 200
GW = sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8000"
SETUP = sys.argv[3] if len(sys.argv) > 3 else "http://localhost:8888"


def call(base, method, path, body=None, token=None):
    u = urllib.parse.urlsplit(base)
    c = http.client.HTTPConnection(u.hostname, u.port, timeout=30)
    h = {"Content-Type": "application/json"}
    if token: h["Authorization"] = f"Bearer {token}"
    c.request(method, path, body=json.dumps(body) if body is not None else None, headers=h)
    r = c.getresponse(); out = (r.status, r.read().decode()); c.close(); return out


def user():
    n = "sse" + "".join(random.choices(string.ascii_lowercase, k=8))
    call(SETUP, "POST", "/api/auth/register", {"username": n, "password": "Passw0rd!", "full_name": n})
    return json.loads(call(SETUP, "POST", "/api/auth/login", {"username": n, "password": "Passw0rd!"})[1])["result"]["access_token"]


seller, buyer = user(), user()
now = datetime.now(timezone.utc)
iso = lambda d: d.strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"
s, b = call(SETUP, "POST", "/api/auctions/dutch", {"title": "SSE test", "start_price": 10_000, "floor_price": 100, "step_decrement": 100,
            "step_interval_seconds": 3, "start_time": iso(now - timedelta(seconds=1)), "end_time": iso(now + timedelta(hours=1))}, seller)
auction = json.loads(b)["result"]["auction_id"]

events = [[] for _ in range(N)]
opened = threading.Barrier(N + 1, timeout=60)


def listen(i):
    u = urllib.parse.urlsplit(GW)
    c = http.client.HTTPConnection(u.hostname, u.port, timeout=40)
    c.request("GET", f"/api/auctions/{auction}/price/stream", headers={"Accept": "text/event-stream", "X-Forwarded-For": f"10.{i // 250}.{i % 250}.1"})
    r = c.getresponse()
    try: opened.wait()
    except threading.BrokenBarrierError: pass
    if r.status != 200: events[i].append(("http", r.status)); return
    name = None
    for raw in r:
        line = raw.decode().rstrip("\n")
        if line.startswith("event:"): name = line[6:].strip()
        elif line.startswith("data:") and name:
            events[i].append((name, json.loads(line[5:]).get("current_price")))
            if name == "closed": break


threads = [threading.Thread(target=listen, args=(i,), daemon=True) for i in range(N)]
[t.start() for t in threads]
opened.wait()
time.sleep(4)                                     # at least one price step (3 s)
st, bb = call(GW, "POST", f"/api/auctions/{auction}/buy-dutch", token=buyer)
[t.join(timeout=15) for t in threads]
got_price = sum(1 for e in events if sum(1 for n, _ in e if n == "price") >= 2)
got_closed = sum(1 for e in events if any(n == "closed" for n, _ in e))
rejected = sum(1 for e in events if e and e[0][0] == "http")
print(f"clients={N} buy={st} streams_rejected={rejected} saw_price_change={got_price}/{N} saw_closed={got_closed}/{N}")
