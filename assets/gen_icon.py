"""Membuat ikon app: lingkaran "mata/lensa" di tengah busur sinyal, gradien biru-ungu.
Melambangkan "pemantauan jarak jauh". Dirender langsung sebagai pixel, tanpa font/SVG,
supaya tidak bergantung pada aset luar.
"""
from PIL import Image, ImageDraw
import math

SIZE = 1024

def make_icon():
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))

    # Latar gradien diagonal biru -> ungu, dengan sudut membulat.
    bg = Image.new("RGB", (SIZE, SIZE))
    top = (37, 99, 235)     # biru
    bottom = (109, 40, 217) # ungu
    for y in range(SIZE):
        t = y / (SIZE - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        for x in range(0, SIZE, 1):
            pass
    # cara cepat: buat gradient per baris pakai ImageDraw.line
    draw_bg = ImageDraw.Draw(bg)
    for y in range(SIZE):
        t = y / (SIZE - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        draw_bg.line([(0, y), (SIZE, y)], fill=(r, g, b))

    # Masker sudut membulat (rounded square), rasio khas iOS ~22%.
    mask = Image.new("L", (SIZE, SIZE), 0)
    mdraw = ImageDraw.Draw(mask)
    radius = int(SIZE * 0.22)
    mdraw.rounded_rectangle([0, 0, SIZE - 1, SIZE - 1], radius=radius, fill=255)

    canvas = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    canvas.paste(bg, (0, 0), mask)
    draw = ImageDraw.Draw(canvas)

    cx, cy = SIZE // 2, int(SIZE * 0.52)

    # Mata/lensa: oval putih translusen + iris gelap + highlight.
    eye_w, eye_h = int(SIZE * 0.52), int(SIZE * 0.30)
    draw.ellipse(
        [cx - eye_w // 2, cy - eye_h // 2, cx + eye_w // 2, cy + eye_h // 2],
        fill=(255, 255, 255, 235),
    )
    iris_r = int(SIZE * 0.115)
    draw.ellipse([cx - iris_r, cy - iris_r, cx + iris_r, cy + iris_r], fill=(17, 24, 39, 255))
    pupil_r = int(SIZE * 0.05)
    draw.ellipse([cx - pupil_r, cy - pupil_r, cx + pupil_r, cy + pupil_r], fill=(37, 99, 235, 255))
    hl_r = int(SIZE * 0.022)
    hl_off = int(SIZE * 0.035)
    draw.ellipse(
        [cx - hl_off - hl_r, cy - hl_off - hl_r, cx - hl_off + hl_r, cy - hl_off + hl_r],
        fill=(255, 255, 255, 230),
    )

    # Busur sinyal nirkabel di atas mata, melambangkan "jarak jauh".
    arc_cx, arc_cy = cx, cy - int(SIZE * 0.015)
    for i, (rad, width) in enumerate([
        (int(SIZE * 0.30), int(SIZE * 0.028)),
        (int(SIZE * 0.23), int(SIZE * 0.028)),
        (int(SIZE * 0.16), int(SIZE * 0.028)),
    ]):
        bbox = [arc_cx - rad, arc_cy - rad, arc_cx + rad, arc_cy + rad]
        draw.arc(bbox, start=200, end=340, fill=(255, 255, 255, 235), width=width)

    return canvas

icon = make_icon()
icon.save("/home/claude/remote/assets/icon-1024.png")
print("ok", icon.size)

# Versi khusus iOS: persegi penuh, tanpa sudut membulat, tanpa alpha (wajib dari Apple).
def make_ios_icon():
    bg = Image.new("RGB", (SIZE, SIZE))
    draw_bg = ImageDraw.Draw(bg)
    top = (37, 99, 235)
    bottom = (109, 40, 217)
    for y in range(SIZE):
        t = y / (SIZE - 1)
        r = int(top[0] + (bottom[0] - top[0]) * t)
        g = int(top[1] + (bottom[1] - top[1]) * t)
        b = int(top[2] + (bottom[2] - top[2]) * t)
        draw_bg.line([(0, y), (SIZE, y)], fill=(r, g, b))
    draw = ImageDraw.Draw(bg)
    cx, cy = SIZE // 2, int(SIZE * 0.52)
    eye_w, eye_h = int(SIZE * 0.52), int(SIZE * 0.30)
    draw.ellipse([cx - eye_w // 2, cy - eye_h // 2, cx + eye_w // 2, cy + eye_h // 2], fill=(255, 255, 255))
    iris_r = int(SIZE * 0.115)
    draw.ellipse([cx - iris_r, cy - iris_r, cx + iris_r, cy + iris_r], fill=(17, 24, 39))
    pupil_r = int(SIZE * 0.05)
    draw.ellipse([cx - pupil_r, cy - pupil_r, cx + pupil_r, cy + pupil_r], fill=(37, 99, 235))
    hl_r = int(SIZE * 0.022)
    hl_off = int(SIZE * 0.035)
    draw.ellipse([cx - hl_off - hl_r, cy - hl_off - hl_r, cx - hl_off + hl_r, cy - hl_off + hl_r], fill=(255, 255, 255))
    arc_cx, arc_cy = cx, cy - int(SIZE * 0.015)
    for rad in (int(SIZE * 0.30), int(SIZE * 0.23), int(SIZE * 0.16)):
        bbox = [arc_cx - rad, arc_cy - rad, arc_cx + rad, arc_cy + rad]
        draw.arc(bbox, start=200, end=340, fill=(255, 255, 255), width=int(SIZE * 0.028))
    return bg

make_ios_icon().save("/home/claude/remote/assets/icon-ios-1024.png")

# Ukuran mipmap Android (legacy launcher icon dari versi dengan sudut membulat).
for name, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    icon.resize((px, px), Image.LANCZOS).save(f"/home/claude/remote/assets/ic_launcher_{name}.png")

print("selesai semua ukuran")
