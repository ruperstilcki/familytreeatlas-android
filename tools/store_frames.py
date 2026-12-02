#!/usr/bin/env python3
"""Play Store screenshots with a caption and a phone frame, from the plain ones.

Reads  store/screenshots/<lang>/NN-name.png   (tools/store_screenshots.py)
Writes store/play/<lang>/NN-name.png          1080 x 1920 (9:16), 24-bit PNG, ready for Play Console
Run: python3 tools/store_frames.py
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "store/screenshots"
OUT = ROOT / "store/play"
FONTS = Path("/usr/share/fonts/truetype/noto")

W, H = 1080, 1920
GREEN = (46, 94, 58)
GREEN_LIGHT = (62, 120, 76)
GOLD = (242, 191, 72)
WHITE = (255, 255, 255)
BEZEL = (24, 28, 25)

CAPTIONS = {
    "en": {
        "01-tree": ("Your family tree,", "on your phone"),
        "02-profile": ("Dates, places and relatives", "for every person"),
        "03-search": ("Search that understands", "č, ć and Cyrillic"),
        "04-merge": ("Merge trees", "with your relatives"),
        "05-export": ("GEDCOM, PDF posters", "and family books"),
    },
    "sr-Latn": {
        "01-tree": ("Porodično stablo", "na vašem telefonu"),
        "02-profile": ("Datumi, mesta i rodbina", "za svaku osobu"),
        "03-search": ("Pretraga razume", "č, ć i ćirilicu"),
        "04-merge": ("Spojite stablo", "sa rođacima"),
        "05-export": ("GEDCOM, PDF poster", "i porodična knjiga"),
    },
}


def font(name: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(str(FONTS / name), size)


def background() -> Image.Image:
    """Deep green with a soft lighter glow behind the phone."""
    img = Image.new("RGB", (W, H), GREEN)
    glow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(glow).ellipse([-200, 700, W + 200, H + 600], fill=255)
    glow = glow.filter(ImageFilter.GaussianBlur(220))
    img.paste(Image.new("RGB", (W, H), GREEN_LIGHT), (0, 0), glow)
    return img


def caption(img: Image.Image, first: str, second: str) -> None:
    d = ImageDraw.Draw(img)
    size = 76
    while size > 48:
        f = font("NotoSans-Bold.ttf", size)
        if max(d.textlength(first, font=f), d.textlength(second, font=f)) <= W - 140:
            break
        size -= 2
    y = 120
    d.text((W / 2, y), first, font=f, fill=WHITE, anchor="mt")
    d.text((W / 2, y + size * 1.18), second, font=f, fill=GOLD, anchor="mt")


def phone(img: Image.Image, shot: Image.Image) -> None:
    """The screenshot in a dark rounded frame, bleeding off the bottom edge."""
    screen_w = 780
    screen_h = round(shot.height * screen_w / shot.width)
    bezel = 22
    x = (W - screen_w) // 2
    y = 420
    s = 2  # supersampling for smooth corners
    frame = Image.new("RGBA", ((screen_w + 2 * bezel) * s, (screen_h + 2 * bezel) * s), (0, 0, 0, 0))
    fd = ImageDraw.Draw(frame)
    fd.rounded_rectangle([0, 0, frame.width - 1, frame.height - 1], radius=86 * s, fill=BEZEL)
    frame = frame.resize((screen_w + 2 * bezel, screen_h + 2 * bezel), Image.LANCZOS)
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle(
        [x - bezel + 10, y - bezel + 24, x + screen_w + bezel + 10, y + screen_h + bezel + 24], radius=86, fill=(0, 0, 0, 90))
    img.paste(shadow.filter(ImageFilter.GaussianBlur(28)), (0, 0), shadow.filter(ImageFilter.GaussianBlur(28)))
    img.paste(frame, (x - bezel, y - bezel), frame)
    screen = shot.convert("RGB").resize((screen_w, screen_h), Image.LANCZOS)
    mask = Image.new("L", (screen_w * s, screen_h * s), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, screen_w * s - 1, screen_h * s - 1], radius=66 * s, fill=255)
    img.paste(screen, (x, y), mask.resize((screen_w, screen_h), Image.LANCZOS))


def main() -> None:
    for lang, captions in CAPTIONS.items():
        folder = OUT / lang
        folder.mkdir(parents=True, exist_ok=True)
        for name, (first, second) in captions.items():
            img = background()
            caption(img, first, second)
            phone(img, Image.open(SRC / lang / f"{name}.png"))
            img.save(folder / f"{name}.png", optimize=True)
            print(folder / f"{name}.png")


if __name__ == "__main__":
    main()
