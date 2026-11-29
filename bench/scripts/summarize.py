import json, sys, glob, os
def g(m, k, f):
    v = m.get(k, {}); return v.get(f)
rows = []
for p in sorted(glob.glob(os.path.join(os.path.dirname(__file__), "..", "results", "*.json"))):
    m = json.load(open(p))["metrics"]; lab = os.path.basename(p)[:-5]
    trend = next((t for t in ["read_rt","login_rt","buy_rt","commit_rt"] if t in m and g(m,t,"avg") is not None), None)
    def fmt(t):
        if t not in m or g(m,t,"avg") is None: return ""
        return f"{t[:-3]}: med {g(m,t,'med'):.0f} / p95 {g(m,t,'p(95)'):.0f} / p99 {g(m,t,'p(99)'):.0f} ms"
    extra = " | ".join(x for x in [fmt("read_rt"), fmt("list_rt"), fmt("detail_rt"), fmt("price_rt"), fmt("login_rt"), fmt("buy_rt"), fmt("commit_rt")] if x)
    fail = g(m,"http_req_failed","value")
    rps = g(m,"http_reqs","rate"); drop = g(m,"dropped_iterations","count") or 0
    buys = " ".join(f"{k}={int(g(m,k,'count') or 0)}" for k in ["buy_200","buy_409","buy_other"] if k in m)
    print(f"{lab:16} rps={rps:7.1f} fail={fail*100:5.2f}% dropped={int(drop):6} | {extra} {buys}")
