"""Layout preview of the power wheel with the Shard Volley's target chip (R3h): the real ring art, icons and the pure
geometry numbers of WheelMath, drawn on a 480 x 270 GUI screen (a 1920 x 1080 window at GUI scale 4), enlarged 3 times.
It is a layout sheet for review, not a capture of the game: the game's own font and text rendering are not used.

  python -P tools/textures/wheel_chip_preview.py <out.png>

Needs Pillow (so -P, not -I).
"""
import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
GUI = ROOT / "resources" / "assets" / "wakingworld" / "textures" / "gui" / "spear"
W, H, S = 480, 270, 3
RING_INNER, RING_OUTER = 38.9, 96.0
CHIP_H, CHIP_PAD, CHIP_GAP, MARGIN = 12, 6, 14, 4
ACCENTS = [0xA66BFF, 0x6BE0FF, 0xE6D4FF, 0xFFB86B, 0xFF6B8A]       # the powers' colours, as drawn here only (the game reads Ability#accent)
VOLLEY = 2


def font(px):
    for name in ("segoeui.ttf", "arial.ttf", "consola.ttf"):
        try:
            return ImageFont.truetype("C:/Windows/Fonts/" + name, px * S)
        except OSError:
            continue
    return ImageFont.load_default()


def point(deg, radius):
    r = math.radians(deg)
    return math.sin(r) * radius, -math.cos(r) * radius


def main(out):
    img = Image.new("RGBA", (W * S, H * S), (10, 6, 18, 255))
    vig = Image.open(GUI / "vignette_void.png").convert("RGBA").resize((W * S, H * S))
    img.alpha_composite(Image.blend(Image.new("RGBA", img.size, (10, 6, 18, 255)), vig, 0.55))
    cx, cy = W // 2, H // 2
    ring = Image.open(GUI / "wheel_ring.png").convert("RGBA")
    size = round(256 * RING_OUTER / 126 * S)
    img.alpha_composite(ring.resize((size, size)), (cx * S - size // 2, cy * S - size // 2))
    for i in range(5):
        icon = Image.open(GUI / f"icon_{i}.png").convert("RGBA").resize((32 * S, 32 * S), Image.NEAREST)
        x, y = point(72.0 * i, 62.0)
        img.alpha_composite(icon, (round((cx + x) * S) - 16 * S, round((cy + y) * S) - 16 * S))
    d = ImageDraw.Draw(img)
    f = font(8)
    small = font(7)

    def text(xy, s, rgb, fnt=f):
        d.text((xy[0] * S, xy[1] * S), s, fill=rgb, font=fnt, anchor="mm")

    text((cx, cy - 19), "Shard Volley", ACCENTS[VOLLEY], f)
    text((cx, cy - 7), "Fan of void shards", (230, 212, 255), small)
    text((cx, cy + 4), "5 x 4 per volley", (255, 255, 255), small)

    # the chip: centred above the ring (WheelMath.chip), sized once to the widest of the four labels (the game font's widths differ from
    # Pillow's, but the rule is the same); the mode shown is Monsters, so the rim is at full brightness and a dot sits at either end
    labels = ["Targets: All", "Targets: Monsters", "Targets: Players", "Targets: No players"]
    label = labels[1]
    tw = max(round(d.textlength(s, font=f) / S) for s in labels)
    w = tw + 2 * CHIP_PAD
    bottom = cy - math.ceil(RING_OUTER) - CHIP_GAP
    top = max(MARGIN, bottom - CHIP_H)
    x0 = cx - w // 2
    d.rectangle((x0 * S, top * S, (x0 + w) * S, (top + CHIP_H) * S), fill=(11, 7, 20, 190))
    rim = (*[(ACCENTS[VOLLEY] >> s) & 255 for s in (16, 8, 0)], 255)
    d.rectangle((x0 * S, top * S, (x0 + w) * S - 1, (top + CHIP_H) * S - 1), outline=rim, width=S)
    d.text(((x0 + w / 2) * S, (top + CHIP_H / 2) * S), label, fill=rim[:3], font=f, anchor="mm")
    dy = top + CHIP_H // 2 - 1
    for dx in (x0 + 3, x0 + w - 5):
        d.rectangle((dx * S, dy * S, (dx + 2) * S - 1, (dy + 2) * S - 1), fill=(255, 255, 255, 255))

    # the footer column right of the ring (WheelMath.footer: no room under it at this size), three lines for the Volley
    left = cx + math.ceil(RING_OUTER) + CHIP_GAP
    colx = (left + W - MARGIN) // 2
    lines = ["Reach 20-60 blocks", "1-4 volleys", "Shards aim at: Monsters"]
    block = (len(lines) - 1) * 10 + 8
    y = max(MARGIN, min(H - MARGIN - block, cy - block // 2))
    for line in lines:
        text((colx, y + 4), line, (230, 212, 255), small)
        y += 10
    img.convert("RGB").save(out)


if __name__ == "__main__":
    main(sys.argv[1])
