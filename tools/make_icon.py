# -*- coding: utf-8 -*-
import os

from PIL import Image, ImageDraw, ImageFilter

S = 1024
SS = 3
N = S * SS
BAR_COUNT = 10
HEIGHTS = [0.30, 0.52, 0.80, 0.62, 1.00, 0.86, 0.96, 0.58, 0.72, 0.42]
CYAN = (34, 211, 238)
VIOLET = (167, 139, 250)
DEEP_TOP = (8, 14, 38)
DEEP_BOT = (28, 22, 88)
SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def build():
    img = Image.new("RGB", (1, N))
    d = ImageDraw.Draw(img)
    for y in range(N):
        d.point((0, y), lerp(DEEP_TOP, DEEP_BOT, y / (N - 1)))
    base = img.resize((N, N), Image.BILINEAR)

    glow = Image.new("RGB", (N, N), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    r1 = int(N * 0.62)
    gd.ellipse([int(-N * 0.18), int(-N * 0.22), int(-N * 0.18) + r1, int(-N * 0.22) + r1], fill=(10, 60, 78))
    r2 = int(N * 0.70)
    gd.ellipse([N - r2 + int(N * 0.10), N - r2 + int(N * 0.12), N + int(N * 0.10), N + int(N * 0.12)], fill=(40, 24, 78))
    base = Image.blend(base, Image.eval(glow, lambda v: min(255, int(v * 1.6))), 0.35)

    total_w = 0.78 * N
    gap = total_w / (BAR_COUNT + (BAR_COUNT - 1) * 0.30)
    bw = gap * 0.80
    gap = (total_w - bw * BAR_COUNT) / (BAR_COUNT - 1)
    x0 = (N - total_w) / 2.0
    max_h = 0.52 * N
    cy = N / 2.0

    bars = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bars)
    for i in range(BAR_COUNT):
        h = max_h * HEIGHTS[i]
        left = x0 + i * (bw + gap)
        bd.rounded_rectangle([left, cy - h / 2.0, left + bw, cy + h / 2.0], radius=bw / 2.0, fill=(255, 255, 255, 255))

    halo = Image.new("RGB", (N, N), (0, 0, 0))
    hc = ImageDraw.Draw(halo)
    for i in range(BAR_COUNT):
        c = lerp(CYAN, VIOLET, i / (BAR_COUNT - 1))
        h = max_h * HEIGHTS[i]
        left = x0 + i * (bw + gap)
        hc.rounded_rectangle([left - bw, cy - h / 2.0 - bw, left + bw * 2, cy + h / 2.0 + bw], radius=bw, fill=c)
    halo = halo.filter(ImageFilter.GaussianBlur(int(N * 0.030)))
    mask = bars.filter(ImageFilter.GaussianBlur(int(N * 0.022))).split()[3].point(lambda v: int(v * 0.55))
    base = Image.composite(halo, base, mask)

    for i in range(BAR_COUNT):
        c = lerp(CYAN, VIOLET, i / (BAR_COUNT - 1))
        h = max_h * HEIGHTS[i]
        left = x0 + i * (bw + gap)
        top = cy - h / 2.0
        layer = Image.new("RGB", (N, N), (0, 0, 0))
        dl = ImageDraw.Draw(layer)
        for yy in range(int(top), int(top + h) + 1):
            t = (yy - top) / max(1.0, h)
            dl.line([(0, yy), (N, yy)], fill=lerp(tuple(min(255, int(v * 1.18)) for v in c), c, t))
        msk = Image.new("L", (N, N), 0)
        md = ImageDraw.Draw(msk)
        md.rounded_rectangle([left, top, left + bw, top + h], radius=bw / 2.0, fill=255)
        base = Image.composite(layer, base, msk)

    return base.resize((S, S), Image.LANCZOS)


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    res = os.path.join(os.path.dirname(here), "app", "src", "main", "res")
    big = build()
    for name, size in SIZES.items():
        d = os.path.join(res, "mipmap-" + name)
        os.makedirs(d, exist_ok=True)
        p = os.path.join(d, "ic_launcher.png")
        big.resize((size, size), Image.LANCZOS).save(p, "PNG", optimize=True)
        print("wrote", p)


if __name__ == "__main__":
    main()
