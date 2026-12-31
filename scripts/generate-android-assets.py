#!/usr/bin/env python3
"""Resize resources/icon.png into every Android launcher icon and splash image.

Only resizes, pads with white and crops the existing artwork. Draws nothing new.
Run from the repository root:  python3 scripts/generate-android-assets.py
Needs Pillow (`uv run --with pillow python scripts/generate-android-assets.py`).
"""
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "android" / "app" / "src" / "main" / "res"
WHITE = (255, 255, 255)

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}
# Portrait splash sizes used by the Capacitor template; landscape is the transpose.
SPLASH_PORT = {"mdpi": (320, 480), "hdpi": (480, 800), "xhdpi": (720, 1280), "xxhdpi": (960, 1600), "xxxhdpi": (1280, 1920)}

# The adaptive icon canvas is 108dp and launchers only promise to show the middle 66dp.
ADAPTIVE_ART_SCALE = 0.60
ROUND_ART_SCALE = 0.72
SPLASH_ART_SCALE = 0.42  # of the shorter screen edge


def on_white(art: Image.Image, canvas: tuple[int, int], art_px: int) -> Image.Image:
    out = Image.new("RGB", canvas, WHITE)
    scaled = art.resize((art_px, art_px), Image.LANCZOS)
    out.paste(scaled, ((canvas[0] - art_px) // 2, (canvas[1] - art_px) // 2))
    return out


def circle_crop(img: Image.Image) -> Image.Image:
    """Crop a square image to a circle (4x supersampled so the edge is smooth)."""
    size = img.size[0]
    big = size * 4
    mask = Image.new("L", (big, big), 0)
    cx = (big - 1) / 2
    mask.putdata([255 if (x - cx) ** 2 + (y - cx) ** 2 <= (big / 2) ** 2 else 0 for y in range(big) for x in range(big)])
    out = img.convert("RGBA")
    out.putalpha(ImageChops.multiply(mask.resize((size, size), Image.LANCZOS), Image.new("L", (size, size), 255)))
    return out


def save(img: Image.Image, rel: str) -> None:
    path = RES / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    img.save(path, optimize=True)
    print(f"{rel}  {img.size[0]}x{img.size[1]}")


def main() -> None:
    art = Image.open(ROOT / "resources" / "icon.png").convert("RGB")
    if art.size != (1024, 1024):
        raise SystemExit(f"resources/icon.png must be 1024x1024, got {art.size}")

    for name, scale in DENSITIES.items():
        legacy = round(48 * scale)
        adaptive = round(108 * scale)
        save(art.resize((legacy, legacy), Image.LANCZOS), f"mipmap-{name}/ic_launcher.png")
        save(circle_crop(on_white(art, (legacy, legacy), round(legacy * ROUND_ART_SCALE))), f"mipmap-{name}/ic_launcher_round.png")
        save(on_white(art, (adaptive, adaptive), round(adaptive * ADAPTIVE_ART_SCALE)), f"mipmap-{name}/ic_launcher_foreground.png")

        port = SPLASH_PORT[name]
        land = (port[1], port[0])
        art_px = round(min(port) * SPLASH_ART_SCALE)
        save(on_white(art, port, art_px), f"drawable-port-{name}/splash.png")
        save(on_white(art, land, art_px), f"drawable-land-{name}/splash.png")

    save(on_white(art, (480, 320), round(320 * SPLASH_ART_SCALE)), "drawable/splash.png")
    # Google Play store listing icon (512x512, uploaded in the Play Console, not packaged).
    # Google asks for a 32-bit PNG, so keep an alpha channel even though the artwork is opaque.
    art.resize((512, 512), Image.LANCZOS).convert("RGBA").save(ROOT / "resources" / "play-store-icon-512.png", optimize=True)
    print("resources/play-store-icon-512.png  512x512")


if __name__ == "__main__":
    main()
