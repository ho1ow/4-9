"""Kronyka Phase-1 regression/security suite.

Each case states the CORRECT (expected) behaviour; FAIL = current code deviates.
Run against a LOCAL stack only:  python3 -I suite.py [base_url]
"""
import base64, collections, hashlib, hmac, json, os, random, string, sys, threading, time
import urllib.error, urllib.request
from datetime import datetime, timedelta, timezone

B = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8888"
# Fixture users are created directly on the app (SETUP_URL) so the gateway rate limit on /api/auth
# does not break the test setup; every checked request still goes to B.
SETUP = os.environ.get("SETUP_URL", B)
DEFAULT_SECRET = b"kronyka-default-super-secret-hmac-sha256-key-32-chars-minimum!"
RESULTS = []


# ---------------------------------------------------------------- helpers
def req(method, path, body=None, token=None, headers=None, raw=None, base=None):
    h = {"Content-Type": "application/json"}
    if token:
        h["Authorization"] = f"Bearer {token}"
    h.update(headers or {})
    data = raw if raw is not None else (json.dumps(body).encode() if body is not None else None)
    r = urllib.request.Request((base or B) + path, data=data, method=method, headers=h)
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(r, timeout=60) as resp:
            out = resp.status, resp.read().decode(errors="replace")
    except urllib.error.HTTPError as e:
        out = e.code, e.read().decode(errors="replace")
    except Exception as e:  # noqa: BLE001
        out = -1, repr(e)
    return out[0], out[1], (time.perf_counter() - t0) * 1000


def js(body):
    try:
        return json.loads(body)
    except Exception:  # noqa: BLE001
        return {}


def res(body):
    return js(body).get("result") or {}


def check(group, name, ok, detail="", ref=""):
    RESULTS.append((group, name, bool(ok), detail, ref))
    print(f"  {'PASS' if ok else 'FAIL'}  {name}  {detail[:110]}")


def expect(group, name, r, statuses, ref="", extra=None):
    s, body, _ = r
    statuses = statuses if isinstance(statuses, (list, tuple, set)) else [statuses]
    ok = s in statuses and (extra is None or extra(body))
    check(group, name, ok, f"[{s}] {body[:100]}", ref)
    return r


def iso(dt):
    return dt.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


def now():
    return datetime.now(timezone.utc)


def rnd(k=8):
    return "".join(random.choices(string.ascii_lowercase, k=k))


def b64(x):
    return base64.urlsafe_b64encode(x).rstrip(b"=").decode()


def sign(header, payload, secret=DEFAULT_SECRET):
    h = b64(json.dumps(header, separators=(",", ":")).encode())
    p = b64(json.dumps(payload, separators=(",", ":")).encode())
    return f"{h}.{p}.{b64(hmac.new(secret, f'{h}.{p}'.encode(), hashlib.sha256).digest())}"


def user(prefix="u"):
    name = prefix + rnd()
    req("POST", "/api/auth/register", {"username": name, "password": "Passw0rd!", "full_name": name}, base=SETUP)
    tok = res(req("POST", "/api/auth/login", {"username": name, "password": "Passw0rd!"}, base=SETUP)[1])["access_token"]
    me = res(req("GET", "/api/auth/me", token=tok, base=SETUP)[1])
    return {"name": name, "tok": tok, "id": me["user_id"]}


def bh(bid, salt):
    return hashlib.sha256(f"{bid}_{salt}".encode()).hexdigest()


def vickrey(tok, commit_s=60, reveal_s=120, reserve=100, start_s=-2):
    n = now()
    return req("POST", "/api/auctions", {"title": "v-" + rnd(4), "reserve_price": reserve,
                                         "start_time": iso(n + timedelta(seconds=start_s)),
                                         "commit_end_time": iso(n + timedelta(seconds=commit_s)),
                                         "reveal_end_time": iso(n + timedelta(seconds=reveal_s))}, token=tok)


def dutch(tok, start=1000, floor=100, step=100, interval=2, start_s=-1, end_s=3600):
    n = now()
    return req("POST", "/api/auctions/dutch", {"title": "d-" + rnd(4), "start_price": start, "floor_price": floor,
                                               "step_decrement": step, "step_interval_seconds": interval,
                                               "start_time": iso(n + timedelta(seconds=start_s)),
                                               "end_time": iso(n + timedelta(seconds=end_s))}, token=tok)


def aid(r):
    return res(r[1]).get("auction_id")


def burst(fns):
    bar = threading.Barrier(len(fns))
    out = [None] * len(fns)

    def run(i, f):
        bar.wait()
        out[i] = f()

    ts = [threading.Thread(target=run, args=(i, f)) for i, f in enumerate(fns)]
    [t.start() for t in ts]
    [t.join() for t in ts]
    return out


SALT = "salt-" + "x" * 16
A, Bo, C, D_ = user("alice"), user("bob"), user("carol"), user("dave")

# ================================================================ 1. AUTH
G = "1. Auth"
print(f"\n== {G}")
nm = "eve" + rnd()
expect(G, "register hợp lệ -> 201", req("POST", "/api/auth/register", {"username": nm, "password": "Passw0rd!", "full_name": "Eve"}), 201)
expect(G, "register trùng username -> 409", req("POST", "/api/auth/register", {"username": nm, "password": "Passw0rd!", "full_name": "Eve"}), 409)
expect(G, "register username 2 ký tự -> 400", req("POST", "/api/auth/register", {"username": "ab", "password": "Passw0rd!", "full_name": "x"}), 400)
expect(G, "register password 5 ký tự -> 400", req("POST", "/api/auth/register", {"username": "p" + rnd(), "password": "12345", "full_name": "x"}), 400)
expect(G, "register thiếu full_name -> 400", req("POST", "/api/auth/register", {"username": "f" + rnd(), "password": "Passw0rd!"}), 400)
expect(G, "login đúng -> 200 + access_token", req("POST", "/api/auth/login", {"username": nm, "password": "Passw0rd!"}), 200,
       extra=lambda b: bool(res(b).get("access_token")))
expect(G, "login sai mật khẩu -> 401", req("POST", "/api/auth/login", {"username": nm, "password": "wrong!!"}), 401)
expect(G, "login user không tồn tại -> 401", req("POST", "/api/auth/login", {"username": "nobody" + rnd(), "password": "Passw0rd!"}), 401)
expect(G, "GET /me có token -> 200 đúng user", req("GET", "/api/auth/me", token=A["tok"]), 200, extra=lambda b: res(b).get("user_id") == A["id"])
expect(G, "GET /me không token -> 401", req("GET", "/api/auth/me"), 401)
expect(G, "username khác hoa/thường phải bị coi là trùng -> 409", req("POST", "/api/auth/register", {"username": nm.upper(), "password": "Passw0rd!", "full_name": "x"}), 409, ref="V18")
expect(G, "full_name 5000 ký tự -> 400 do validation (không lộ cột DB)", req("POST", "/api/auth/register", {"username": "l" + rnd(), "password": "Passw0rd!", "full_name": "F" * 5000}), 400,
       ref="V8", extra=lambda b: "column" not in b)
t_no = sorted(req("POST", "/api/auth/login", {"username": "nobody_" + rnd(), "password": "Passw0rd!"})[2] for _ in range(5))[2]
t_ex = sorted(req("POST", "/api/auth/login", {"username": nm, "password": "wrongpw"})[2] for _ in range(5))[2]
check(G, "thời gian login user có/không tồn tại tương đương (< 3x)", t_ex < 3 * t_no and t_no < 3 * t_ex,
      f"không tồn tại {t_no:.1f} ms vs có tồn tại {t_ex:.1f} ms", "V5")

# ================================================================ 2. JWT
G = "2. JWT"
print(f"\n== {G}")
claims = json.loads(base64.urlsafe_b64decode(A["tok"].split(".")[1] + "=="))
expect(G, "alg=none -> 401", req("GET", "/api/auth/me", token=b64(b'{"alg":"none"}') + "." + A["tok"].split(".")[1] + "."), 401)
expect(G, "token hết hạn -> 401", req("GET", "/api/auth/me", token=sign({"alg": "HS256"}, {**claims, "exp": int(time.time()) - 5})), 401)
expect(G, "chữ ký bị sửa -> 401", req("GET", "/api/auth/me", token=A["tok"][:-4] + ("AAAA" if not A["tok"].endswith("AAAA") else "BBBB")), 401)
expect(G, "token ký bằng secret mặc định trong repo phải bị từ chối -> 401",
       req("GET", "/api/auth/me", token=sign({"alg": "HS256", "typ": "JWT"}, {**claims, "sub": Bo["id"]})), 401, ref="V1")
ghost = sign({"alg": "HS256", "typ": "JWT"}, {**claims, "sub": "00000000-0000-7000-8000-000000000000"})
expect(G, "token của user không tồn tại khi tạo auction -> 401/404, không 500", vickrey(ghost), [401, 403, 404], ref="V6")
expect(G, "token sai gửi kèm endpoint public (login) vẫn login được", req("POST", "/api/auth/login", {"username": nm, "password": "Passw0rd!"}, headers={"Authorization": "Bearer expired.garbage.token"}), 200, ref="V29")

# ================================================================ 3. Vickrey flow
G = "3. Vickrey"
print(f"\n== {G}")
expect(G, "tạo Vickrey hợp lệ -> 201", vickrey(A["tok"]), 201)
expect(G, "tạo Vickrey không token -> 401", vickrey(None), 401)
n = now()
expect(G, "mốc thời gian ngược -> 400", req("POST", "/api/auctions", {"title": "bad", "reserve_price": 1, "start_time": iso(n + timedelta(hours=2)),
                                                                     "commit_end_time": iso(n + timedelta(hours=1)), "reveal_end_time": iso(n)}, token=A["tok"]), 400)
expect(G, "reserve âm -> 400", req("POST", "/api/auctions", {"title": "neg", "reserve_price": -1, "start_time": iso(n),
                                                            "commit_end_time": iso(n + timedelta(minutes=5)), "reveal_end_time": iso(n + timedelta(minutes=9))}, token=A["tok"]), 400)
expect(G, "title rỗng -> 400", req("POST", "/api/auctions", {"title": "", "reserve_price": 1, "start_time": iso(n),
                                                            "commit_end_time": iso(n + timedelta(minutes=5)), "reveal_end_time": iso(n + timedelta(minutes=9))}, token=A["tok"]), 400)
v = aid(vickrey(A["tok"]))
expect(G, "GET chi tiết (public) -> 200, status COMMIT", req("GET", f"/api/auctions/{v}"), 200, extra=lambda b: res(b).get("status") == "COMMIT")
expect(G, "commit hợp lệ -> 201", req("POST", f"/api/auctions/{v}/commit", {"blind_hash": bh(500, SALT), "lockup_deposit": 500}, token=Bo["tok"]), 201)
expect(G, "commit cọc < reserve -> 400", req("POST", f"/api/auctions/{v}/commit", {"blind_hash": bh(500, SALT), "lockup_deposit": 99}, token=C["tok"]), 400)
expect(G, "commit hash sai định dạng -> 400", req("POST", f"/api/auctions/{v}/commit", {"blind_hash": "xyz", "lockup_deposit": 500}, token=C["tok"]), 400)
expect(G, "seller commit trên phiên của mình -> bị chặn (400/403)", req("POST", f"/api/auctions/{v}/commit", {"blind_hash": bh(150, SALT), "lockup_deposit": 150}, token=A["tok"]), [400, 403], ref="V2")
expect(G, "reveal trong pha commit -> 400", req("POST", f"/api/auctions/{v}/reveal", {"actual_bid": 500, "secret_salt": SALT}, token=Bo["tok"]), 400)
expect(G, "huỷ khi đã có bid -> 409", req("DELETE", f"/api/auctions/{v}", token=A["tok"]), 409)
expect(G, "người khác huỷ -> 403", req("DELETE", f"/api/auctions/{v}", token=Bo["tok"]), 403)
v_nb = aid(vickrey(A["tok"]))
expect(G, "huỷ phiên chưa có bid -> 200", req("DELETE", f"/api/auctions/{v_nb}", token=A["tok"]), 200)
expect(G, "huỷ lần 2 -> 400/409", req("DELETE", f"/api/auctions/{v_nb}", token=A["tok"]), [400, 409])
expect(G, "commit vào phiên đã huỷ -> 400", req("POST", f"/api/auctions/{v_nb}/commit", {"blind_hash": bh(500, SALT), "lockup_deposit": 500}, token=Bo["tok"]), 400)
expect(G, "commit trước giờ bắt đầu -> 400", req("POST", f"/api/auctions/{aid(vickrey(A['tok'], start_s=600, commit_s=900, reveal_s=1200))}/commit",
                                                {"blind_hash": bh(500, SALT), "lockup_deposit": 500}, token=Bo["tok"]), 400)

# settlement scenarios (commit 6s, reveal ends at 14s)
print("  ... dựng 6 kịch bản settle (chờ ~30s)")
sc = {}
for key in ["one_bid", "two_bids", "below_reserve", "no_bid", "unrevealed", "tie", "commit_overwrite"]:
    sc[key] = aid(vickrey(A["tok"], commit_s=6, reveal_s=14))
P = lambda who, v_, bid, dep: req("POST", f"/api/auctions/{v_}/commit", {"blind_hash": bh(bid, SALT), "lockup_deposit": dep}, token=who["tok"])
P(Bo, sc["one_bid"], 500, 500)
P(Bo, sc["two_bids"], 500, 500); P(C, sc["two_bids"], 300, 300)
P(Bo, sc["below_reserve"], 500, 500); P(C, sc["below_reserve"], 50, 100)
P(Bo, sc["unrevealed"], 900, 900); P(C, sc["unrevealed"], 300, 300)
P(Bo, sc["tie"], 400, 400); time.sleep(0.05); P(C, sc["tie"], 400, 400)
P(Bo, sc["commit_overwrite"], 200, 600); P(Bo, sc["commit_overwrite"], 600, 600); P(C, sc["commit_overwrite"], 300, 300)
time.sleep(7)
expect(G, "chi tiết ở pha reveal -> status REVEAL", req("GET", f"/api/auctions/{sc['one_bid']}"), 200, extra=lambda b: res(b).get("status") == "REVEAL")
R = lambda who, v_, bid: req("POST", f"/api/auctions/{v_}/reveal", {"actual_bid": bid, "secret_salt": SALT}, token=who["tok"])
expect(G, "reveal sai salt -> 400", req("POST", f"/api/auctions/{sc['one_bid']}/reveal", {"actual_bid": 500, "secret_salt": "nope"}, token=Bo["tok"]), 400)
expect(G, "reveal đúng -> 200", R(Bo, sc["one_bid"], 500), 200)
expect(G, "reveal lại (replay) không đổi kết quả -> 200/400/409", R(Bo, sc["one_bid"], 500), [200, 400, 409])
expect(G, "reveal khi không có bid -> 404", R(D_, sc["one_bid"], 500), 404)
R(Bo, sc["two_bids"], 500); R(C, sc["two_bids"], 300)
R(Bo, sc["below_reserve"], 500); R(C, sc["below_reserve"], 50)
R(C, sc["unrevealed"], 300)
R(Bo, sc["tie"], 400); R(C, sc["tie"], 400)
expect(G, "reveal bằng giá cũ sau khi commit lại -> 400", R(Bo, sc["commit_overwrite"], 200), 400)
R(Bo, sc["commit_overwrite"], 600); R(C, sc["commit_overwrite"], 300)
expect(G, "commit trong pha reveal -> 400", P(D_, sc["no_bid"], 500, 500), 400)
time.sleep(16)
S = {k: res(req("GET", f"/api/auctions/{v_}")[1]) for k, v_ in sc.items()}
exp = {"one_bid": (Bo["id"], 100), "two_bids": (Bo["id"], 300), "below_reserve": (Bo["id"], 100), "no_bid": (None, None),
       "unrevealed": (C["id"], 100), "tie": (Bo["id"], 400), "commit_overwrite": (Bo["id"], 300)}
label = {"one_bid": "1 bid 500 -> trả reserve 100", "two_bids": "500 vs 300 -> trả 300", "below_reserve": "500 vs 50 (<reserve) -> trả 100",
         "no_bid": "không bid -> SETTLED, không winner", "unrevealed": "bid 900 không reveal bị loại -> carol thắng giá 100",
         "tie": "hoà 400/400 -> người commit trước thắng giá 400", "commit_overwrite": "commit lại 200->600 -> thắng, trả 300"}
for k in sc:
    w, p = exp[k]
    check(G, f"settle: {label[k]}", S[k].get("status") == "SETTLED" and S[k].get("winner_id") == w and S[k].get("final_price") == p,
          f"status={S[k].get('status')} winner={'bob' if S[k].get('winner_id') == Bo['id'] else 'carol' if S[k].get('winner_id') == C['id'] else S[k].get('winner_id')} price={S[k].get('final_price')}")
check(G, "response public không lộ second_bidder_id", "second_bidder_id" not in json.dumps(S["two_bids"]), ref="V14")

# ================================================================ 4. Dutch flow
G = "4. Dutch"
print(f"\n== {G}")
expect(G, "tạo Dutch hợp lệ -> 201", dutch(A["tok"]), 201)
expect(G, "floor > start -> 400", dutch(A["tok"], start=100, floor=500), 400)
expect(G, "step_interval = 0 -> 400", dutch(A["tok"], interval=0), 400)
expect(G, "end < start -> 400", dutch(A["tok"], start_s=10, end_s=5), 400)
expect(G, "floor = 0 (bán giá 0) phải bị chặn -> 400", dutch(A["tok"], start=100, floor=0), 400, ref="V27")
d = aid(dutch(A["tok"], start=1000, floor=100, step=100, interval=2, start_s=0))
p0 = res(req("GET", f"/api/auctions/{d}/price")[1]).get("current_price")
time.sleep(4.2)
p1 = res(req("GET", f"/api/auctions/{d}/price")[1]).get("current_price")
check(G, "giá giảm theo thời gian (t0=1000, sau ~4s giảm 200)", p0 in (1000, 900) and p1 is not None and p1 <= p0 - 200, f"p0={p0} p1={p1}")
expect(G, "seller tự mua -> 400", req("POST", f"/api/auctions/{d}/buy-dutch", token=A["tok"]), 400)
expect(G, "mua không token -> 401", req("POST", f"/api/auctions/{d}/buy-dutch"), 401)
r = expect(G, "mua -> 200, SOLD, final_price = giá hiện tại", req("POST", f"/api/auctions/{d}/buy-dutch", token=Bo["tok"]), 200,
           extra=lambda b: res(b).get("status") == "SOLD" and res(b).get("final_price") is not None)
expect(G, "mua lại phiên đã bán -> 409", req("POST", f"/api/auctions/{d}/buy-dutch", token=C["tok"]), 409)
expect(G, "seller huỷ phiên đã bán -> 400/409", req("DELETE", f"/api/auctions/{d}", token=A["tok"]), [400, 409])
d2 = aid(dutch(A["tok"], start_s=600, end_s=1200))
expect(G, "mua trước giờ bắt đầu -> 400", req("POST", f"/api/auctions/{d2}/buy-dutch", token=Bo["tok"]), 400)
expect(G, "seller huỷ Dutch chưa bán -> 200", req("DELETE", f"/api/auctions/{d2}", token=A["tok"]), 200)
expect(G, "mua Dutch đã huỷ -> 400/409", req("POST", f"/api/auctions/{d2}/buy-dutch", token=Bo["tok"]), [400, 409])
expect(G, "/price của Vickrey -> 400", req("GET", f"/api/auctions/{v}/price"), 400)
expect(G, "buy-dutch trên Vickrey -> 400", req("POST", f"/api/auctions/{v}/buy-dutch", token=Bo["tok"]), 400)
expect(G, "commit trên Dutch -> 400", req("POST", f"/api/auctions/{d2}/commit", {"blind_hash": bh(1, SALT), "lockup_deposit": 100}, token=Bo["tok"]), 400)

# ================================================================ 5. List / input
G = "5. List & input"
print(f"\n== {G}")
expect(G, "list mặc định -> 200", req("GET", "/api/auctions"), 200, extra=lambda b: "items" in res(b))
expect(G, "list type=DUTCH chỉ trả Dutch", req("GET", "/api/auctions?type=DUTCH&size=50"), 200,
       extra=lambda b: res(b)["items"] and all(i["type"] == "DUTCH" for i in res(b)["items"]))
expect(G, "list size=5 trả <= 5", req("GET", "/api/auctions?size=5"), 200, extra=lambda b: len(res(b)["items"]) <= 5)
expect(G, "list size=1000 -> 400", req("GET", "/api/auctions?size=1000"), 400)
expect(G, "list page=-1 -> 400", req("GET", "/api/auctions?page=-1"), 400)
expect(G, "list page rất lớn bị giới hạn -> 400", req("GET", "/api/auctions?page=99999999&size=100"), 400, ref="V13")
expect(G, "id không phải UUID -> 400", req("GET", "/api/auctions/abc"), 400)
expect(G, "id không tồn tại -> 404", req("GET", "/api/auctions/00000000-0000-7000-8000-000000000000"), 404)
expect(G, "JSON hỏng -> 400 không phản chiếu input", req("POST", "/api/auth/login", raw=b'{"username": "<script>'), 400, ref="V20",
       extra=lambda b: "<script>" not in b)
expect(G, "JSON không chuẩn (không ngoặc kép) bị từ chối -> 400",
       req("POST", "/api/auth/login", raw=f"{{username: {nm}, password: Passw0rd!}}".encode()), 400, ref="V19")
expect(G, "Content-Type text/plain -> 415", req("POST", "/api/auth/login", raw=b"x", headers={"Content-Type": "text/plain"}), 415, ref="V21")
expect(G, "path không tồn tại (có token) -> 404", req("GET", "/api/nothing-here", token=A["tok"]), 404, ref="V26")
expect(G, "body 5 MB bị chặn -> 413", req("POST", "/api/auth/login", raw=b'{"username":"' + b"a" * 5_000_000 + b'","password":"x"}'), 413, ref="V8")

# ================================================================ 6. Infra
G = "6. Infra"
print(f"\n== {G}")
expect(G, "/actuator/health public -> 200", req("GET", "/actuator/health"), 200)
expect(G, "/actuator/env -> 401/404", req("GET", "/actuator/env"), [401, 404])
expect(G, "/actuator/heapdump -> 401/404", req("GET", "/actuator/heapdump"), [401, 404])
expect(G, "health không lộ chi tiết cho user thường", req("GET", "/actuator/health", token=Bo["tok"]), 200, ref="V25",
       extra=lambda b: "diskSpace" not in b)
expect(G, "Scalar/OpenAPI tắt ở môi trường prod", req("GET", "/v3/api-docs"), [401, 404], ref="V16")

# ================================================================ 7. Race
G = "7. Race"
print(f"\n== {G}")
buyers = [user("buy") for _ in range(30)]
d = aid(dutch(A["tok"], start=1000, floor=10, step=1, interval=60))
out = burst([lambda t=t: req("POST", f"/api/auctions/{d}/buy-dutch", token=t["tok"]) for t in buyers])
cnt = collections.Counter(o[0] for o in out)
check(G, "30 người mua Dutch cùng lúc -> đúng 1×200, còn lại 409", cnt.get(200) == 1 and cnt.get(409) == 29, str(dict(cnt)))
name = "dup" + rnd()
out = burst([lambda: req("POST", "/api/auth/register", {"username": name, "password": "Passw0rd!", "full_name": "d"})] * 20)
cnt = collections.Counter(o[0] for o in out)
# Phase 2: the BCrypt bulkhead may shed part of a burst with 503 (load shedding, by design).
check(G, "20 register cùng username -> đúng 1×201, còn lại 409/503 (không 500)",
      cnt.get(201) == 1 and set(cnt) <= {201, 409, 503}, str(dict(cnt)), "C4")
lost = 0
for i in range(20):
    v_ = aid(vickrey(A["tok"]))
    o = burst([lambda v_=v_: req("DELETE", f"/api/auctions/{v_}", token=A["tok"])] +
              [lambda v_=v_, t=t: req("POST", f"/api/auctions/{v_}/commit", {"blind_hash": bh(500, SALT), "lockup_deposit": 500}, token=t["tok"]) for t in buyers[:5]])
    if o[0][0] == 200 and any(x[0] == 201 for x in o[1:]):
        lost += 1
check(G, "huỷ ‖ commit: không bao giờ vừa huỷ vừa nhận bid", lost == 0, f"{lost}/20 lần phiên CANCELLED vẫn có bid", "C2")
v_ = aid(vickrey(A["tok"]))
o = burst([lambda i=i: req("POST", f"/api/auctions/{v_}/commit", {"blind_hash": bh(500 + i, SALT), "lockup_deposit": 600}, token=Bo["tok"]) for i in range(10)])
ids = {res(x[1]).get("bid_id") for x in o if x[0] == 201}
check(G, "1 bidder commit 10 lần cùng lúc -> mọi response cùng 1 bid_id", len(ids) == 1, f"{len(ids)} bid_id khác nhau", "V28")

# ================================================================ summary
print("\n================ TỔNG KẾT")
by = collections.OrderedDict()
for g, n_, ok, d_, ref in RESULTS:
    by.setdefault(g, [0, 0])[0 if ok else 1] += 1
for g, (p, f) in by.items():
    print(f"  {g:18} PASS {p:3}  FAIL {f:3}")
tot_p = sum(p for p, _ in by.values()); tot_f = sum(f for _, f in by.values())
print(f"  {'TỔNG':18} PASS {tot_p:3}  FAIL {tot_f:3}")
print("\nFAIL:")
for g, n_, ok, d_, ref in RESULTS:
    if not ok:
        print(f"  - [{ref or '-'}] {g} | {n_} | {d_[:120]}")
json.dump([dict(group=g, name=n_, ok=ok, detail=d_, ref=ref) for g, n_, ok, d_, ref in RESULTS],
          open(sys.argv[2] if len(sys.argv) > 2 else "suite-result.json", "w"), ensure_ascii=False, indent=1)
