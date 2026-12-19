"""Render the use cases updated after the risk and rule design review."""

from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parents[1] / "Images" / "Chuong5"
FONT = Path("C:/Windows/Fonts/arial.ttf")
BOLD = Path("C:/Windows/Fonts/arialbd.ttf")
INK = "#111111"


def font(size, bold=False):
    return ImageFont.truetype(str(BOLD if bold else FONT), size)


def label(draw, value, x, y, size=23, bold=False):
    draw.multiline_text((x, y), value, font=font(size, bold), fill=INK,
                        anchor="mm", align="center", spacing=3)


def actor(draw, x, y, name):
    draw.ellipse((x - 14, y - 52, x + 14, y - 24), outline=INK, width=2)
    draw.line((x, y - 24, x, y + 30), fill=INK, width=2)
    draw.line((x - 28, y - 5, x + 28, y - 5), fill=INK, width=2)
    draw.line((x, y + 30, x - 28, y + 72), fill=INK, width=2)
    draw.line((x, y + 30, x + 28, y + 72), fill=INK, width=2)
    label(draw, name, x, y + 102, 21, True)


def oval(draw, x0, y, x1, text):
    draw.ellipse((x0, y - 34, x1, y + 34), outline=INK, width=2)
    label(draw, text, (x0 + x1) / 2, y, 21)


def dashed_arrow(draw, start, end):
    x0, y0 = start
    x1, y1 = end
    draw.line((x0, y0, x1, y1), fill=INK, width=2, joint="curve")
    # White dashes leave the line and arrowhead visually distinct.
    distance = ((x1 - x0) ** 2 + (y1 - y0) ** 2) ** 0.5
    for n in range(8, int(distance) - 18, 18):
        t0, t1 = n / distance, min(n + 9, distance - 18) / distance
        draw.line((x0 + (x1 - x0) * t0, y0 + (y1 - y0) * t0,
                   x0 + (x1 - x0) * t1, y0 + (y1 - y0) * t1),
                  fill="white", width=5)
    draw.polygon(((x1, y1), (x1 - 10, y1 + 13), (x1 + 10, y1 + 13)),
                 outline=INK, fill="white")


def data_and_risk():
    im = Image.new("RGB", (1450, 1410), "white")
    d = ImageDraw.Draw(im)
    d.rectangle((250, 30, 1180, 1370), outline=INK, width=2)
    label(d, "Hệ thống ViFarm — Tiếp nhận dữ liệu và đánh giá rủi ro",
          715, 65, 25, True)
    manager_x = 115
    actor(d, manager_x, 820, "Người quản lý")
    cases = [
        (160, "Tiếp nhận dữ liệu thời tiết"),
        (280, "Tiếp nhận dữ liệu quan trắc"),
        (400, "Tải ảnh lá cây"),
        (520, "Xem kết quả phân loại ảnh"),
        (640, "Cập nhật hồ sơ đất theo khu vực"),
        (760, "Cấu hình ma trận thiệt hại"),
        (880, "Xem dữ liệu thời tiết"),
        (1000, "Xem dữ liệu quan trắc"),
        (1120, "Xem kết quả đánh giá rủi ro"),
        (1270, "Đánh giá lại ngay"),
    ]
    for y, text in cases:
        oval(d, 520, y, 920, text)
    for y in (520, 640, 760, 880, 1000, 1120, 1270):
        d.line((manager_x + 28, 815, 520, y), fill=INK, width=2)
    dashed_arrow(d, (720, 1236), (720, 1154))
    label(d, "«extend»", 825, 1193, 18)
    actor(d, 1320, 155, "Dịch vụ thời tiết")
    actor(d, 1320, 395, "IoT Gateway Simulator")
    actor(d, 1320, 655, "Công nhân")
    d.line((920, 160, 1290, 150), fill=INK, width=2)
    d.line((920, 280, 1290, 390), fill=INK, width=2)
    d.line((920, 400, 1290, 650), fill=INK, width=2)
    d.line((920, 520, 1290, 650), fill=INK, width=2)
    im.save(OUT / "uc_03_du_lieu_rui_ro.png", optimize=True, dpi=(300, 300))


def work_and_rules():
    im = Image.new("RGB", (1250, 1190), "white")
    d = ImageDraw.Draw(im)
    d.rectangle((230, 30, 1200, 1160), outline=INK, width=2)
    label(d, "Hệ thống ViFarm — Cấu hình công việc và mức ưu tiên",
          715, 68, 26, True)
    actor(d, 105, 630, "Người quản lý")
    cases = [
        (155, "Thiết lập mẫu công việc"),
        (265, "Xóa mẫu chưa sử dụng"),
        (375, "Thiết lập việc định kỳ"),
        (485, "Kích hoạt hoặc vô hiệu hóa việc định kỳ"),
        (595, "Xóa việc định kỳ chưa sử dụng"),
        (705, "Thiết lập luật sinh việc"),
        (815, "Kích hoạt hoặc vô hiệu hóa luật"),
        (925, "Xóa luật chưa sử dụng"),
        (1035, "Thiết lập trọng số ưu tiên"),
    ]
    for y, text in cases:
        oval(d, 480, y, 1080, text)
        d.line((135, 625, 480, y), fill=INK, width=2)
    im.save(OUT / "uc_04_mau_viec_dinh_ky_luat.png", optimize=True, dpi=(300, 300))


if __name__ == "__main__":
    data_and_risk()
    work_and_rules()
