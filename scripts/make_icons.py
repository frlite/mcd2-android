#!/usr/bin/env python3
"""生成旧版 Android（API 24–25）用的 PNG 启动图标。

自适应图标（API 26+）由 res/drawable/ic_launcher_foreground.xml 提供，
这里只生成 mipmap-*dpi 下的方形/圆形兜底图。
"""

from __future__ import annotations

import pathlib

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
GOLD = (255, 215, 94, 255)
CYAN = (111, 211, 255, 255)
BG = (18, 16, 14, 255)
EDGE = (58, 52, 48, 255)

SIZES = {
    "mdpi": 48,
    "hdpi": 72,
    "xhdpi": 96,
    "xxhdpi": 144,
    "xxxhdpi": 192,
}

FONT_CANDIDATES = [
    "/usr/share/fonts/truetype/dejavu/DejaVuSerif-Bold.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
]


def load_font(px: int) -> ImageFont.FreeTypeFont:
    for path in FONT_CANDIDATES:
        if pathlib.Path(path).exists():
            return ImageFont.truetype(path, px)
    return ImageFont.load_default()


def draw_icon(size: int, circular: bool) -> Image.Image:
    scale = 4
    s = size * scale
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    margin = max(1, int(s * 0.02))
    radius = s // 2 if circular else int(s * 0.22)
    rect = (margin, margin, s - margin, s - margin)
    draw.rounded_rectangle(rect, radius=radius, fill=BG, outline=EDGE, width=max(1, s // 96))

    # 罗马数字 Ⅱ
    font = load_font(int(s * 0.56))
    text = "Ⅱ"
    bbox = draw.textbbox((0, 0), text, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    x = (s - tw) / 2 - bbox[0]
    y = (s - th) / 2 - bbox[1] - int(s * 0.05)
    draw.text((x, y), text, font=font, fill=GOLD)

    # 下方青色菱形
    cy = int(s * 0.78)
    r = max(2, int(s * 0.045))
    draw.polygon([(s / 2, cy - r), (s / 2 + r, cy), (s / 2, cy + r), (s / 2 - r, cy)], fill=CYAN)

    return img.resize((size, size), Image.LANCZOS)


def main() -> None:
    for density, size in SIZES.items():
        folder = RES / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        draw_icon(size, circular=False).save(folder / "ic_launcher.png")
        draw_icon(size, circular=True).save(folder / "ic_launcher_round.png")
        print(f"{density}: {size}x{size}")


if __name__ == "__main__":
    main()
