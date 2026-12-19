"""Render the Core Service component diagram used in Chapter 5."""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont


ROOT = Path(__file__).resolve().parents[2]
OUTPUT = ROOT / "report" / "Images" / "Chuong5" / "component.png"
W, H = 1700, 850

INK = "#253442"
LINE = "#607585"
BLUE = "#EAF2F8"
GREEN = "#EDF5EE"
PALE = "#F8FAFB"
WHITE = "#FFFFFF"

image = Image.new("RGB", (W, H), WHITE)
draw = ImageDraw.Draw(image)
font_regular = ImageFont.truetype(r"C:\Windows\Fonts\arial.ttf", 25)
font_small = ImageFont.truetype(r"C:\Windows\Fonts\arial.ttf", 20)
font_bold = ImageFont.truetype(r"C:\Windows\Fonts\arialbd.ttf", 28)
font_title = ImageFont.truetype(r"C:\Windows\Fonts\arialbd.ttf", 32)


def text_center(text: str, x: int, y: int, font: ImageFont.FreeTypeFont, fill: str = INK) -> None:
    lines = text.split("\n")
    heights = [draw.textbbox((0, 0), line, font=font)[3] for line in lines]
    total = sum(heights) + (len(lines) - 1) * 5
    top = y - total / 2
    for line, height in zip(lines, heights):
        box = draw.textbbox((0, 0), line, font=font)
        draw.text((x - (box[2] - box[0]) / 2, top), line, font=font, fill=fill)
        top += height + 5


def component(box: tuple[int, int, int, int], label: str, fill: str = PALE) -> None:
    x1, y1, x2, y2 = box
    draw.rounded_rectangle(box, radius=10, fill=fill, outline=LINE, width=2)
    # Small UML component glyph; deliberately separate from the title.
    gx, gy = x2 - 31, y1 + 12
    draw.rectangle((gx, gy, gx + 17, gy + 15), outline=LINE, width=2)
    draw.rectangle((gx - 5, gy + 3, gx + 2, gy + 7), fill=fill, outline=LINE, width=1)
    draw.rectangle((gx - 5, gy + 10, gx + 2, gy + 14), fill=fill, outline=LINE, width=1)
    text_center(label, (x1 + x2) // 2, (y1 + y2) // 2 + 3, font_regular)


def arrow(points: list[tuple[int, int]], color: str = LINE, width: int = 3) -> None:
    draw.line(points, fill=color, width=width, joint="curve")
    x1, y1 = points[-2]
    x2, y2 = points[-1]
    if x2 > x1:
        head = [(x2, y2), (x2 - 11, y2 - 6), (x2 - 11, y2 + 6)]
    elif x2 < x1:
        head = [(x2, y2), (x2 + 11, y2 - 6), (x2 + 11, y2 + 6)]
    elif y2 > y1:
        head = [(x2, y2), (x2 - 6, y2 - 11), (x2 + 6, y2 - 11)]
    else:
        head = [(x2, y2), (x2 - 6, y2 + 11), (x2 + 6, y2 + 11)]
    draw.polygon(head, fill=color)


# External clients and the Core Service boundary.
component((145, 40, 470, 113), "Manager Web App", BLUE)
component((1230, 40, 1555, 113), "Worker Mobile App", BLUE)
draw.rounded_rectangle((65, 165, 1635, 710), radius=15, fill=WHITE, outline=INK, width=3)
draw.rectangle((82, 150, 315, 181), fill=WHITE)
draw.text((91, 149), "Core Service", font=font_title, fill=INK)

component((620, 205, 1080, 267), "REST API", BLUE)
arrow([(308, 113), (308, 145), (790, 145), (790, 205)])
arrow([(1392, 113), (1392, 145), (910, 145), (910, 205)])

# REST API exposes the main entry points. The horizontal line is an access bus,
# not a claim that every request invokes every component.
draw.line([(850, 267), (850, 290)], fill=LINE, width=3)
draw.line([(212, 290), (1487, 290)], fill=LINE, width=3)
for x in (212, 722, 1232, 1487):
    arrow([(x, 290), (x, 316)])

xs = (110, 365, 620, 875, 1130, 1385)
main_labels = (
    "Tiếp nhận\ndữ liệu",
    "Đánh giá\nrủi ro",
    "Luật và\nđề xuất",
    "Tính điểm\nưu tiên",
    "Lập lịch",
    "Công việc\nvà phê duyệt",
)
for x, label in zip(xs, main_labels):
    component((x, 335, x + 205, 435), label, GREEN)
for x in xs[:-1]:
    arrow([(x + 205, 385), (x + 255, 385)])

# Supporting capabilities sit beneath the component that uses or produces them.
support = (
    (365, "Trang trại\nvà vụ trồng"),
    (620, "Truy vết và\ngiải thích"),
    (875, "Phân tích\nWhat-if"),
    (1130, "Quản lý\nnguồn lực"),
    (1385, "Thông báo"),
)
for x, label in support:
    component((x, 545, x + 205, 635), label)

arrow([(467, 545), (467, 435)])
arrow([(722, 435), (722, 545)])
arrow([(977, 545), (977, 510), (1232, 510), (1232, 435)])
arrow([(1232, 545), (1232, 435)])
arrow([(1487, 435), (1487, 545)])

text_center("Các thành phần dùng chung dữ liệu nghiệp vụ trong PostgreSQL", 850, 680, font_small)
component((650, 754, 1050, 820), "PostgreSQL", BLUE)
arrow([(850, 710), (850, 754)])
text_center("JPA / SQL", 940, 733, font_small)

OUTPUT.parent.mkdir(parents=True, exist_ok=True)
image.save(OUTPUT, optimize=True)
print(OUTPUT)
