"""Charts for the Phase 2 report, from the measured numbers (Kaggle = K, VM).
usage: python3 -I bench/scripts/make_charts.py  ->  docs/phase2/charts/*.png
"""
import os
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.ticker import FuncFormatter

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "docs", "phase2", "charts")
os.makedirs(OUT, exist_ok=True)

V0, P2 = "#f47230", "#257de0"          # categorical slots 2, 1 (validated pair)
TEXT, MUTED, GRID = "#191919", "#666666", "#e6e6e6"
plt.rcParams.update({
    "font.family": "DejaVu Sans", "font.size": 10, "text.color": TEXT,
    "axes.edgecolor": GRID, "axes.labelcolor": MUTED, "xtick.color": MUTED, "ytick.color": MUTED,
    "axes.spines.top": False, "axes.spines.right": False, "axes.grid": True, "grid.color": GRID,
    "grid.linewidth": 0.8, "axes.axisbelow": True, "figure.dpi": 150, "savefig.bbox": "tight",
})
num = FuncFormatter(lambda v, _: f"{v:,.0f}".replace(",", "."))


def save(fig, name, source):
    fig.canvas.draw()
    bottom = min(a.get_tightbbox(fig.canvas.get_renderer()).y0 for a in fig.axes)          # lowest drawn pixel (ticks, xlabel)
    y = (bottom - 14) / fig.bbox.height
    fig.text(0.0, y, source, color=MUTED, fontsize=8, ha="left", va="top", transform=fig.transFigure)
    fig.savefig(os.path.join(OUT, name), facecolor="white")
    plt.close(fig)


def label_bars(ax, bars, fmt):
    for b in bars:
        v = b.get_width() if b.get_width() > b.get_height() and ax.get_xscale() else b.get_height()
        ax.annotate(fmt(b.get_height()), (b.get_x() + b.get_width() / 2, b.get_height()),
                    xytext=(0, 3), textcoords="offset points", ha="center", va="bottom", fontsize=9, color=TEXT)


def grouped(ax, cats, a, b, fmt, log=False):
    import numpy as np
    x = np.arange(len(cats)); w = 0.36
    b1 = ax.bar(x - w / 2 - 0.01, a, w, color=V0, label="V0 (bản gốc)")
    b2 = ax.bar(x + w / 2 + 0.01, b, w, color=P2, label="Phase 2")
    if log:
        ax.set_yscale("log")
    ax.set_xticks(x, cats)
    ax.grid(axis="x", visible=False)
    label_bars(ax, b1, fmt); label_bars(ax, b2, fmt)
    ax.legend(frameon=False, loc="upper left")


# 1. Read throughput vs offered rate (K)
fig, ax = plt.subplots(figsize=(7, 4))
offered = [200, 400, 600, 1000]
v0 = [193, 356, 434, 553]; p2 = [190, 379, 568, 947]
ax.plot(offered, offered, color=GRID, lw=2, ls="--", zorder=1)
ax.text(1000, 1000, " tải gửi vào", color=MUTED, fontsize=8, va="center")
for ys, c, name in [(v0, V0, "V0 (bản gốc)"), (p2, P2, "Phase 2")]:
    ax.plot(offered, ys, color=c, lw=2, marker="o", ms=6, mec="white", mew=2, zorder=3)
    ax.annotate(f"{name}: {ys[-1]} req/s", (offered[-1], ys[-1]), xytext=(8, 0), textcoords="offset points",
                va="center", color=TEXT, fontsize=9)
ax.set_xlabel("Tải gửi vào (req/s)"); ax.set_ylabel("Throughput đạt được (req/s)")
ax.set_xticks(offered); ax.set_xlim(150, 1250); ax.set_ylim(0, 1100)
ax.set_title("Đọc: throughput theo mức tải", loc="left", fontsize=12, color=TEXT)
save(fig, "01_read_throughput.png", "Nguồn: Kaggle 4 vCPU, seed 50.000, trung vị 3 lượt")

# 2. Read p95 vs offered rate (K), log scale
fig, ax = plt.subplots(figsize=(7, 4))
grouped(ax, ["200", "400", "600", "1000"], [13, 1918, 3059, 3107], [9, 4, 5, 9],
        lambda v: f"{v:,.0f} ms".replace(",", "."), log=True)
ax.set_xlabel("Tải đọc (req/s)"); ax.set_ylabel("p95 (ms, thang log)")
ax.set_ylim(1, 20000)
ax.set_title("Đọc: độ trễ p95 theo mức tải", loc="left", fontsize=12, color=TEXT)
save(fig, "02_read_p95.png", "Nguồn: Kaggle 4 vCPU, trung vị 3 lượt. Thang log.")

# 3. Read under login spike (K)
fig, axes = plt.subplots(1, 2, figsize=(8, 3.6))
for ax, (title, a, b, fmt, log) in zip(axes, [
    ("Đọc p95 (ms, thang log)", 3258, 38, lambda v: f"{v:,.0f} ms".replace(",", "."), True),
    ("Tỉ lệ lỗi (%)", 47.48, 4.48, lambda v: f"{v:.1f}%".replace(".", ","), False)]):
    bars = ax.bar(["V0", "Phase 2"], [a, b], width=0.5, color=[V0, P2])
    if log:
        ax.set_yscale("log"); ax.set_ylim(1, 20000)
    else:
        ax.set_ylim(0, 60)
    ax.grid(axis="x", visible=False); ax.set_title(title, fontsize=10, color=MUTED, loc="left")
    label_bars(ax, bars, fmt)
fig.suptitle("Đọc 300 req/s khi có 40 lượt đăng nhập/s", x=0.02, ha="left", fontsize=12, color=TEXT)
fig.tight_layout()
save(fig, "03_read_under_login.png", "Nguồn: Kaggle 4 vCPU, trung vị 3 lượt")

# 4. Settlement of 2,000 auctions (VM)
fig, ax = plt.subplots(figsize=(7, 2.6))
bars = ax.barh(["Phase 2", "V0"], [4.6, 201.8], height=0.5, color=[P2, V0])
for b, txt in zip(bars, ["4,6 s (0 lần chốt trùng)", "201,8 s"]):
    ax.annotate(txt, (b.get_width(), b.get_y() + b.get_height() / 2), xytext=(4, 0), textcoords="offset points",
                va="center", fontsize=9, color=TEXT)
ax.set_xlim(0, 240); ax.set_xlabel("Thời gian chốt hết (giây)"); ax.grid(axis="y", visible=False)
ax.set_title("Chốt 2.000 phiên Vickrey cùng hết hạn", loc="left", fontsize=12, color=TEXT)
save(fig, "04_settlement.png", "Nguồn: VM, app 4 lõi, PostgreSQL 2 lõi")

# 5. Dutch flash: UPDATE statements per sale, per run (VM)
fig, ax = plt.subplots(figsize=(7, 3))
paths = ["Mua trực tiếp", "Cổng Redis SET NX", "Hàng đợi Redis Streams"]
runs = [[53, 10], [109, 21], [1, 1]]
for i, rs in enumerate(runs):
    ax.scatter(rs, [i] * len(rs), s=70, color=P2 if i == 2 else MUTED, edgecolor="white", linewidth=2, zorder=3)
    ax.annotate(f"{min(rs)}–{max(rs)}" if min(rs) != max(rs) else f"{rs[0]}", (max(rs), i), xytext=(10, 0),
                textcoords="offset points", va="center", fontsize=9, color=TEXT)
ax.set_yticks(range(3), paths); ax.set_xlim(0, 130); ax.set_ylim(-0.6, 2.6)
ax.set_xlabel("Số câu UPDATE auction trong 1 lượt flash (500 người mua)"); ax.grid(axis="y", visible=False)
ax.set_title("Flash sale Dutch: tải ghi vào DB theo cách mua", loc="left", fontsize=12, color=TEXT)
save(fig, "05_dutch_updates.png", "Nguồn: VM, pg_stat_statements reset trước mỗi lượt; mỗi chấm là một lượt đo")

# 6. Price polling: requests reaching the app (VM), log
fig, ax = plt.subplots(figsize=(6, 3))
bars = ax.bar(["V0", "Phase 2"], [30000, 3], width=0.5, color=[V0, P2])
ax.set_yscale("log"); ax.set_ylim(1, 300000); ax.grid(axis="x", visible=False)
label_bars(ax, bars, lambda v: f"{v:,.0f}".replace(",", "."))
ax.set_ylabel("Request tới app (thang log)")
ax.set_title("Hỏi giá Dutch 1000 req/s trong 30 s", loc="left", fontsize=12, color=TEXT)
save(fig, "06_price_requests.png", "Nguồn: VM; Phase 2 = cache Nginx + proxy_cache_lock")

# 7. WAF tuning steps (VM, 400 req/s)
fig, ax = plt.subplots(figsize=(7.5, 3.4))
steps = ["WAF ban đầu", "+ keepalive", "+ bỏ CRS cho\nGET an toàn", "+ 2 lõi riêng", "Không WAF\n(gateway)"]
vals = [11974, 1288, 26, 11, 7]
bars = ax.bar(steps, vals, width=0.55, color=[P2] * 4 + [MUTED])
ax.set_yscale("log"); ax.set_ylim(1, 100000); ax.grid(axis="x", visible=False)
label_bars(ax, bars, lambda v: f"{v:,.0f} ms".replace(",", "."))
ax.set_ylabel("p95 (ms, thang log)")
ax.set_title("WAF: độ trễ p95 qua các bước tối ưu (đọc 400 req/s)", loc="left", fontsize=12, color=TEXT)
save(fig, "07_waf_tuning.png", "Nguồn: VM, 2 lượt mỗi bước")

# 8. Reveal burst trade-off (VM)
fig, ax = plt.subplots(figsize=(6, 3))
bars = ax.bar(["V0", "Phase 2"], [289, 338], width=0.5, color=[V0, P2])
ax.set_ylim(0, 400); ax.grid(axis="x", visible=False)
label_bars(ax, bars, lambda v: f"{v:.0f} ms")
ax.set_ylabel("p95 (ms)")
ax.set_title("Reveal dồn 500 bidder: chi phí của khoá dòng", loc="left", fontsize=12, color=TEXT)
save(fig, "08_reveal_tradeoff.png", "Nguồn: VM, trung vị 2 lượt")
print("charts ->", os.path.abspath(OUT))
