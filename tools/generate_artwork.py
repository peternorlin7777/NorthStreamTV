"""Generates the Android TV banner and launcher icons for NorthStream TV.

Run from the repository root:  python3 tools/generate_artwork.py
Requires Pillow (pip install pillow). The generated PNGs are committed so that
normal builds (and CI) never need Python.
"""

from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"

BG_TOP = (11, 15, 20)
BG_BOTTOM = (18, 34, 46)
ACCENT = (79, 195, 247)
TEXT = (230, 237, 243)


def font(size: int) -> ImageFont.FreeTypeFont:
    try:
        return ImageFont.load_default(size=size)
    except TypeError:  # Pillow < 10.1
        return ImageFont.load_default()


def gradient(width: int, height: int) -> Image.Image:
    image = Image.new("RGB", (width, height), BG_TOP)
    draw = ImageDraw.Draw(image)
    for y in range(height):
        t = y / max(height - 1, 1)
        color = tuple(round(a + (b - a) * t) for a, b in zip(BG_TOP, BG_BOTTOM))
        draw.line([(0, y), (width, y)], fill=color)
    return image


def play_triangle(draw: ImageDraw.ImageDraw, cx: int, cy: int, size: int, color) -> None:
    half = size / 2
    draw.polygon(
        [(cx - half * 0.55, cy - half), (cx - half * 0.55, cy + half), (cx + half * 0.85, cy)],
        fill=color,
    )


def make_banner() -> None:
    width, height = 320, 180
    image = gradient(width, height)
    draw = ImageDraw.Draw(image)

    # Accent bar on the left edge
    draw.rectangle([0, 0, 6, height], fill=ACCENT)

    # Play badge
    draw.rounded_rectangle([30, 58, 94, 122], radius=18, fill=(20, 30, 40), outline=ACCENT, width=2)
    play_triangle(draw, 64, 90, 30, ACCENT)

    title_font = font(23)
    sub_font = font(14)
    draw.text((110, 64), "NORTHSTREAM", font=title_font, fill=TEXT)
    draw.text((110, 90), "TV", font=title_font, fill=ACCENT)
    draw.text((110, 128), "Android TV · IPTV", font=sub_font, fill=(150, 168, 182))

    out = RES / "drawable-nodpi" / "tv_banner.png"
    out.parent.mkdir(parents=True, exist_ok=True)
    image.save(out)
    print(f"wrote {out.relative_to(ROOT)} ({width}x{height})")


def make_launcher(size: int) -> Image.Image:
    image = gradient(size, size).convert("RGBA")
    draw = ImageDraw.Draw(image)
    margin = round(size * 0.1)
    draw.rounded_rectangle(
        [margin, margin, size - margin, size - margin],
        radius=round(size * 0.22),
        outline=ACCENT,
        width=max(2, round(size * 0.02)),
    )
    play_triangle(draw, size // 2, size // 2, round(size * 0.42), ACCENT)
    return image


def make_icons() -> None:
    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for density, size in densities.items():
        out = RES / f"mipmap-{density}" / "ic_launcher.png"
        out.parent.mkdir(parents=True, exist_ok=True)
        make_launcher(size).save(out)
        print(f"wrote {out.relative_to(ROOT)} ({size}x{size})")


if __name__ == "__main__":
    make_banner()
    make_icons()
