"""Render the two monochrome UML activity diagrams in section 5.1."""

from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

OUT = Path(__file__).resolve().parents[1] / "Images" / "Chuong5"
FONT = Path("C:/Windows/Fonts/arial.ttf")
BOLD = Path("C:/Windows/Fonts/arialbd.ttf")
INK = "#111111"


class Diagram:
    def __init__(self, w, h):
        self.w, self.h = w, h
        self.im = Image.new("RGB", (w, h), "white")
        self.d = ImageDraw.Draw(self.im)

    def text(self, value, x, y, size=20, bold=False, anchor="mm"):
        f = ImageFont.truetype(str(BOLD if bold else FONT), size)
        self.d.multiline_text((x, y), value, font=f, fill=INK, anchor=anchor,
                              align="center", spacing=4)

    def box(self, x0, y0, x1, y1, label, size=20):
        self.d.rounded_rectangle((x0, y0, x1, y1), radius=10,
                                 fill="white", outline=INK, width=2)
        self.text(label, (x0 + x1) / 2, (y0 + y1) / 2, size)

    def diamond(self, x, y, rx, ry, label="", size=18):
        self.d.polygon([(x, y-ry), (x+rx, y), (x, y+ry), (x-rx, y)],
                       fill="white", outline=INK, width=2)
        if label:
            self.text(label, x, y, size)

    def start(self, x, y):
        self.d.ellipse((x-12, y-12, x+12, y+12), fill=INK)

    def end(self, x, y):
        self.d.ellipse((x-13, y-13, x+13, y+13), fill="white", outline=INK, width=2)
        self.d.ellipse((x-7, y-7, x+7, y+7), fill=INK)

    def edge(self, *pts):
        self.d.line(pts, fill=INK, width=2)
        x0, y0 = pts[-2]
        x1, y1 = pts[-1]
        dx, dy = x1-x0, y1-y0
        n = (dx*dx+dy*dy)**0.5
        if n:
            ux, uy = dx/n, dy/n
            bx, by = x1-12*ux, y1-12*uy
            self.d.polygon([(x1, y1), (bx-5*uy, by+5*ux),
                            (bx+5*uy, by-5*ux)], fill=INK)

    def lanes(self, items):
        self.d.rectangle((20, 20, self.w-20, self.h-20), outline=INK, width=2)
        self.d.line((20, 75, self.w-20, 75), fill=INK, width=2)
        for x0, x1, name in items:
            if x0 != 20:
                self.d.line((x0, 20, x0, self.h-20), fill=INK, width=2)
            self.text(name, (x0+x1)/2, 47, 22, True)

    def save(self, filename):
        path = OUT / filename
        self.im.save(path, optimize=True, dpi=(300, 300))
        print(path)


def intake():
    d = Diagram(1100, 1100)
    d.lanes([(20, 310, "Nguồn dữ liệu"), (310, 1080, "Hệ thống ViFarm")])
    d.start(165, 130)
    d.box(55, 180, 275, 260, "Gửi số đo, thời tiết\nhoặc ảnh lá", 18)
    d.edge((165, 142), (165, 180))
    d.box(505, 180, 895, 260, "Tiếp nhận, xác định loại dữ liệu", 19)
    d.edge((275, 220), (505, 220))
    d.box(505, 315, 895, 385, "Kiểm tra theo loại dữ liệu", 19)
    d.edge((700, 260), (700, 315))
    d.diamond(700, 470, 65, 45)
    d.edge((700, 385), (700, 425))
    d.box(840, 545, 1040, 615, "Ghi lỗi tiếp nhận", 18)
    d.edge((765, 470), (940, 470), (940, 545))
    d.text("[Không hợp lệ]", 859, 445, 16)
    d.end(940, 650)
    d.edge((940, 615), (940, 637))
    d.diamond(700, 700, 65, 45)
    d.edge((700, 515), (700, 655))
    d.text("[Hợp lệ]", 770, 575, 16)
    d.box(330, 820, 530, 890, "Lưu quan trắc", 18)
    d.box(600, 820, 800, 890, "Lưu thời tiết", 18)
    d.box(870, 820, 1070, 890, "Lưu ảnh", 18)
    d.edge((635, 700), (430, 700), (430, 820))
    d.edge((700, 745), (700, 820))
    d.edge((765, 700), (970, 700), (970, 820))
    d.text("[Quan trắc]", 525, 676, 16)
    d.text("[Thời tiết]", 765, 783, 16)
    d.text("[Ảnh]", 845, 676, 16)
    d.end(430, 935)
    d.end(700, 935)
    d.edge((430, 890), (430, 922))
    d.edge((700, 890), (700, 922))
    d.box(870, 940, 1070, 1005, "AI phân tích, lưu\nkết quả hoặc lỗi", 18)
    d.edge((970, 890), (970, 940))
    d.end(970, 1040)
    d.edge((970, 1005), (970, 1027))
    d.save("hinh_5_1_tiep_nhan_va_danh_gia_rui_ro.png")


def assessment():
    d = Diagram(1100, 1100)
    d.lanes([(20, 310, "Người quản lý"), (310, 1080, "Hệ thống ViFarm")])
    d.start(700, 105)
    d.diamond(700, 165, 40, 30)
    d.edge((700, 117), (700, 135))
    d.box(55, 215, 275, 285, "Đánh giá lại ngay\nhoặc chuẩn bị lịch", 17)
    d.box(595, 215, 805, 285, "Đến 06:00 / 14:00", 18)
    d.edge((660, 165), (165, 165), (165, 215))
    d.edge((700, 195), (700, 215))
    d.text("[Theo yêu cầu]", 421, 141, 16)
    d.text("[Theo lịch]", 780, 200, 16)
    d.box(510, 410, 890, 480, "Lấy dữ liệu còn hiệu lực", 19)
    d.edge((165, 285), (165, 445), (510, 445))
    d.edge((700, 285), (700, 410))
    d.box(510, 530, 890, 600, "Xét đầu vào từng mối nguy", 19)
    d.edge((700, 480), (700, 530))
    d.diamond(700, 680, 65, 45)
    d.edge((700, 600), (700, 635))
    d.box(370, 760, 580, 830, "Xác định đầu vào thiếu", 18)
    d.box(805, 760, 1045, 830, "Tính H, I, R", 18)
    d.edge((635, 680), (475, 680), (475, 760))
    d.edge((765, 680), (925, 680), (925, 760))
    d.text("[Thiếu đầu vào]", 531, 657, 16)
    d.text("[Đủ đầu vào]", 864, 657, 16)
    d.box(510, 950, 890, 1020, "Lưu trạng thái, dữ kiện;\nchỉ tính H, I, R khi đủ đầu vào", 18)
    d.edge((475, 830), (475, 985), (510, 985))
    d.edge((925, 830), (925, 985), (890, 985))
    d.end(700, 1055)
    d.edge((700, 1020), (700, 1042))
    d.save("hinh_5_2_danh_gia_rui_ro.png")


if __name__ == "__main__":
    intake()
    assessment()
