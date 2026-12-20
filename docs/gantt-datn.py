"""Vẽ biểu đồ Gantt kế hoạch ĐATN ViFarm.

Chạy:  python docs/gantt-datn.py docs/gantt-datn.png

- Công việc khai báo theo TUẦN LÀM VIỆC T1..T17 (danh sách `tasks`).
- Trục ngang là tuần lịch thật bắt đầu từ START; các tuần trong TET_WEEKS
  bị bỏ qua (không tính vào T1..T17), nên việc nào vắt qua Tết sẽ tự tách đôi.
- Đổi START / TET_WEEKS khi Khoa công bố lịch chính thức rồi chạy lại.
"""
import sys
from datetime import date, timedelta

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.lines import Line2D
from matplotlib.patches import FancyBboxPatch, Patch, Rectangle

# ---------------------------------------------------------------- cấu hình
START = date(2027, 1, 11)                       # thứ Hai của T1 (giả định)
TET_WEEKS = [date(2027, 2, 1), date(2027, 2, 8)]  # theo lịch Khoa: nghỉ Tết NĐ 2027
N_WORK = 17
TITLE = "Kế hoạch thực hiện Đồ án tốt nghiệp ViFarm"

plt.rcParams["font.family"] = "Segoe UI"
OUT = sys.argv[1] if len(sys.argv) > 1 else "gantt-datn.png"

C = {"Vân": "#2E7DB5", "Hiền": "#8E5BB5", "Khánh": "#3C9A5F", "Cả nhóm": "#8A8F98"}
CRIT = "#D62828"
TET_COLOR = "#FDE2E2"

# ------------------------------------------------- lịch: tuần làm việc → cột
cols = []          # mỗi cột: (ngày thứ Hai, nhãn, là_tết)
work_col = {}      # T(w) -> chỉ số cột
d, w = START, 1
while w <= N_WORK:
    if d in TET_WEEKS:
        cols.append((d, "Tết", True))
    else:
        work_col[w] = len(cols)
        cols.append((d, f"T{w}", False))
        w += 1
    d += timedelta(days=7)
NC = len(cols)


def segments(s, e):
    """Các đoạn cột liên tiếp của tuần làm việc s..e (tách khi gặp Tết)."""
    cs = [work_col[w] for w in range(s, e + 1)]
    segs, a = [], cs[0]
    for p, q in zip(cs, cs[1:]):
        if q != p + 1:
            segs.append((a, p)); a = q
    segs.append((a, cs[-1]))
    return segs


# ------------------------------------------------------------- công việc
# (mã, tên, người, tuần bắt đầu, tuần kết thúc, đường găng?, tuần dự phòng)
tasks = [
    ("M0", "Chốt phạm vi, API", "Cả nhóm", 1, 1, True, []),
    # Hiền: backend core (giữ đường găng)
    ("A1", "Dữ liệu nền (API)", "Hiền", 2, 3, True, []),
    ("A2", "Rule Engine, phiên bản luật", "Hiền", 3, 5, True, []),
    ("A3", "Tổng hợp đề xuất", "Hiền", 5, 6, True, []),
    ("A6", "Phê duyệt, giữ chỗ, tự duyệt", "Hiền", 6, 7, True, [8]),
    ("A7", "Tái lập lịch", "Hiền", 9, 10, True, []),
    ("A8", "Truy vết quyết định", "Hiền", 10, 11, False, []),
    ("B6·API", "API tồn kho, lịch sử, thống kê", "Hiền", 9, 10, False, []),
    ("E1", "Unit / integration test", "Hiền", 11, 12, False, []),
    # Khánh: AI + thuật toán quyết định
    ("D1", "Thu ảnh lá tại ruộng", "Khánh", 2, 6, False, []),
    ("A4", "Điểm ưu tiên AHP / SAW", "Khánh", 3, 5, False, []),
    ("A5", "Lập lịch CP-SAT", "Khánh", 5, 7, True, [8]),
    ("D2·D3", "Huấn luyện bổ sung, ngưỡng từ chối", "Khánh", 7, 9, False, []),
    ("A9", "Phân tích What-if", "Khánh", 9, 11, False, []),
    ("D4", "Đo lại bảng LR", "Khánh", 10, 11, False, []),
    ("E2·E3", "Thực nghiệm lập lịch, mô hình ảnh", "Khánh", 11, 12, True, []),
    # Vân: toàn bộ frontend (Web + Mobile) + gom báo cáo
    ("B1", "Web: dữ liệu nền", "Vân", 2, 3, False, []),
    ("C1", "Mobile: đăng nhập, điểm danh", "Vân", 3, 4, False, []),
    ("B2", "Web: luật, trọng số, tự duyệt", "Vân", 4, 5, False, []),
    ("B3", "Web: đề xuất + giải thích", "Vân", 5, 6, False, []),
    ("C2", "Mobile: công việc", "Vân", 6, 7, False, []),
    ("B4", "Web: lập kế hoạch, theo dõi", "Vân", 6, 7, False, [8]),
    ("C3", "Mobile: ảnh lá", "Vân", 9, 10, False, []),
    ("B6", "Web: tồn kho, lịch sử, thống kê", "Vân", 9, 10, False, []),
    ("B5", "Web: What-if", "Vân", 10, 11, False, []),
    ("C4", "Mobile: offline, thông báo", "Vân", 11, 11, False, []),
    ("E4", "Kịch bản E2E, dữ liệu demo", "Vân", 11, 12, False, []),
    ("F·Vân", "Gom báo cáo, slide, video demo", "Vân", 13, 14, False, [15]),
    # Cả nhóm
    ("F", "Báo cáo giữa kỳ", "Cả nhóm", 8, 8, False, []),
    ("F", "Viết báo cáo (mỗi người phần mình)", "Cả nhóm", 12, 14, True, [15]),
    ("BV", "Nộp báo cáo, phản biện, bảo vệ", "Cả nhóm", 16, 17, True, []),
]

group_title = {
    "Cả nhóm": "CẢ NHÓM",
    "Hiền": "LÊ THÚY HIỀN · Backend core",
    "Khánh": "NGUYỄN ĐĂNG KHÁNH · AI + thuật toán quyết định",
    "Vân": "DƯƠNG KHẢ VÂN · Frontend Web + Mobile",
}
order = [("hdr", "Cả nhóm"), tasks[0]]
for g in ["Hiền", "Khánh", "Vân"]:
    order.append(("hdr", g))
    order += [t for t in tasks if t[2] == g]
order.append(("hdr", "Cả nhóm"))
order += [t for t in tasks[1:] if t[2] == "Cả nhóm"]
n = len(order)
Y = {i: n - i for i in range(n)}

# ------------------------------------------------------------------ vẽ
fig, ax = plt.subplots(figsize=(18.5, 0.36 * n + 2.8), dpi=170)
X0, X1 = -0.5, NC - 0.5

# nền giai đoạn (theo tuần làm việc)
phases = [(1, 1, "M0"), (2, 4, "M1 · Dữ liệu nền + luật"), (5, 7, "M2 · Ưu tiên + lập lịch"),
          (8, 8, "Dự phòng"), (9, 11, "M3 · Khép kín vận hành"),
          (12, 14, "M4–M5 · Thực nghiệm, báo cáo"), (15, 15, "Dự phòng"), (16, 17, "Nộp · Bảo vệ")]
for k, (a, b, lab) in enumerate(phases):
    for ca, cb in segments(a, b):
        ax.add_patch(Rectangle((ca - 0.5, 0.3), cb - ca + 1, n + 0.4,
                               color=["#F3F4F6", "#FFFFFF"][k % 2], zorder=0, lw=0))
    segs = segments(a, b)
    big = max(segs, key=lambda s: s[1] - s[0])
    ax.text((big[0] + big[1]) / 2, n + 1.75, lab, ha="center", va="bottom", fontsize=8.5,
            color="#374151", fontweight="bold")

# cột Tết
for i, (dd, lab, tet) in enumerate(cols):
    if tet:
        ax.add_patch(Rectangle((i - 0.5, 0.3), 1, n + 0.4, fc=TET_COLOR, ec="none", zorder=1))
for i, (dd, lab, tet) in enumerate(cols):
    if tet and (i == 0 or not cols[i - 1][2]):
        j = i
        while j + 1 < NC and cols[j + 1][2]:
            j += 1
        ax.text((i + j) / 2, n / 2, "NGHỈ TẾT NGUYÊN ĐÁN 2027", rotation=90, ha="center",
                va="center", fontsize=12, color="#C0392B", alpha=0.75, fontweight="bold", zorder=2)

for i in range(NC + 1):
    ax.axvline(i - 0.5, color="#E5E7EB", lw=0.6, zorder=1)

bar_h = 0.62
pos = {}
for i, item in enumerate(order):
    yy = Y[i]
    if item[0] == "hdr":
        g = item[1]
        ax.add_patch(Rectangle((X0, yy - 0.5), X1 - X0, 1.0, color=C[g], alpha=0.10, zorder=1, lw=0))
        ax.text(X0 + 0.08, yy, group_title[g], va="center", ha="left", fontsize=9,
                fontweight="bold", color=C[g], zorder=5)
        continue
    code, name, who, s, e, crit, buf = item
    col = C[who]
    segs = segments(s, e)
    for k, (ca, cb) in enumerate(segs):
        ax.add_patch(FancyBboxPatch((ca - 0.5 + 0.04, yy - bar_h / 2), cb - ca + 1 - 0.08, bar_h,
                                    boxstyle="round,pad=0,rounding_size=0.12", fc=col,
                                    ec=CRIT if crit else col, lw=2.6 if crit else 0.8, zorder=3))
        if k == 0:
            ax.text(ca - 0.5 + 0.14, yy, code, va="center", ha="left", fontsize=7.6,
                    color="white", fontweight="bold", zorder=4)
    for bw in buf:
        c = work_col[bw]
        ax.add_patch(Rectangle((c - 0.5 + 0.04, yy - bar_h / 2), 0.92, bar_h, fc="white",
                               ec=col, hatch="////", lw=0.9, zorder=3))
    pos[name] = (segs[0][0], segs[-1][1], yy)

ax.set_yticks([Y[i] for i in range(n)])
ax.set_yticklabels(["" if it[0] == "hdr" else it[1] for it in order], fontsize=8.6)
for tl, it in zip(ax.get_yticklabels(), order):
    if it[0] != "hdr" and it[5]:
        tl.set_color(CRIT); tl.set_fontweight("bold")

# mũi tên đường găng
chain = ["Chốt phạm vi, API", "Dữ liệu nền (API)", "Rule Engine, phiên bản luật",
         "Tổng hợp đề xuất", "Lập lịch CP-SAT", "Phê duyệt, giữ chỗ, tự duyệt", "Tái lập lịch",
         "Thực nghiệm lập lịch, mô hình ảnh", "Viết báo cáo (mỗi người phần mình)",
         "Nộp báo cáo, phản biện, bảo vệ"]
for a, b in zip(chain, chain[1:]):
    _, e1, y1 = pos[a]
    s2, _, y2 = pos[b]
    xa = e1 + 0.46
    xb = max(s2 - 0.5 + 0.06, xa)
    ax.annotate("", xy=(xb, y2 + (0.3 if y2 > y1 else -0.3)), xytext=(xa, y1),
                arrowprops=dict(arrowstyle="-|>", color=CRIT, lw=1.3,
                                connectionstyle="angle,angleA=0,angleB=90,rad=4",
                                shrinkA=0, shrinkB=0), zorder=6)

# mốc chính thức (theo tuần làm việc của lịch Khoa)
top = n + 0.7
official = [(1, "Giao\nnhiệm vụ"), (9, "Chấm\ngiữa kỳ"), (10, "Phân\nCBPB"),
            (15, "Hoàn thành\nnhiệm vụ"), (16, "Nộp BC\n+ phản biện"), (17, "Bảo vệ")]
for w, lab in official:
    x = work_col[w]
    ax.axvline(x, color="#111827", lw=1.0, ls=(0, (4, 3)), zorder=2, alpha=0.55)
    ax.scatter([x], [top - 0.05], marker="D", s=70, color="#111827", zorder=7)
    ax.text(x, -0.55, lab, ha="center", va="top", fontsize=7.6, color="#111827")

# mốc nội bộ (cuối tuần làm việc)
for w, lab in [(7, "Demo nội bộ"), (11, "Đóng băng code"), (13, "Nháp báo cáo")]:
    x = work_col[w] + 0.5
    ax.axvline(x, color="#F59E0B", lw=1.4, zorder=2)
    ax.scatter([x], [top - 0.05], marker="D", s=55, color="white", edgecolor="#F59E0B",
               linewidth=1.8, zorder=7)
    ax.text(x + 0.16, top - 0.05, lab, ha="left", va="center", fontsize=7.6, color="#B45309",
            fontweight="bold")

ax.set_xlim(X0, X1)
ax.set_ylim(-0.3, n + 2.4)
ax.set_xticks(range(NC))
ax.set_xticklabels([f"{lab}\n{dd:%d/%m}" for dd, lab, _ in cols], fontsize=8.2)
for tl, (_, _, tet) in zip(ax.get_xticklabels(), cols):
    if tet:
        tl.set_color("#C0392B"); tl.set_fontweight("bold")
ax.xaxis.tick_top()
ax.tick_params(axis="x", length=0, pad=4)
ax.tick_params(axis="y", length=0)
for sp in ax.spines.values():
    sp.set_visible(False)

fig.suptitle(TITLE, fontsize=15, fontweight="bold", color="#111827", x=0.5, y=0.995)

legend = [
    Patch(fc=C["Hiền"], label="Lê Thúy Hiền"),
    Patch(fc=C["Khánh"], label="Nguyễn Đăng Khánh"),
    Patch(fc=C["Vân"], label="Dương Khả Vân"),
    Patch(fc=C["Cả nhóm"], label="Cả nhóm"),
    Patch(fc="#BBBBBB", ec=CRIT, lw=2.4, label="Việc trên đường găng"),
    Line2D([0], [0], color=CRIT, lw=1.3, marker=">", markersize=5, label="Phụ thuộc trên đường găng"),
    Patch(fc="white", ec="#555", hatch="////", label="Tuần dự phòng"),
    Patch(fc=TET_COLOR, ec="none", label="Nghỉ Tết (không tính tuần)"),
    Line2D([0], [0], marker="D", color="#111827", ls=(0, (4, 3)), markersize=6, label="Mốc chính thức của Khoa"),
    Line2D([0], [0], marker="D", color="#F59E0B", mfc="white", markersize=6, label="Mốc nội bộ của nhóm"),
]
fig.legend(handles=legend, loc="lower center", ncol=5, fontsize=8.6, frameon=False,
           bbox_to_anchor=(0.5, 0.0))
plt.tight_layout(rect=(0, 0.06, 1, 0.975))
plt.savefig(OUT, bbox_inches="tight", facecolor="white")
print("saved", OUT)
