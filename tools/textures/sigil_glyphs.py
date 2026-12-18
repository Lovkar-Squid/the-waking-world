"""The six element glyphs of the Titan's Void Spear sigils (sigil plan 5.1 and 7): one shared source.

    python -P tools/textures/sigil_glyphs.py

Each glyph is a short list of vector shapes in a unit square (x right, y down, 0..1), painted in order: a polygon is filled (value 1)
or cut out again (value 0). They grow from the chest-tattoo diamond: Stone a cut hexagon, Earth a rooted circle, Sand a crowned
diamond, Ice a six-point shard, Sea a spiral shell, Grove an antler. `raster(name, size)` turns one into a boolean grid of any size;
tools/textures/sigilaltar.py (the altar's carved glyphs, 4 px) and tools/textures/sigil_fx.py (the screen's glyphs, 16 px and more) both
import it, so the altar and the screen show the same six.

Running this file asserts the rules (the glyph IoU between any two is below 0.6 at 4, 8 and 16 px, every glyph fills its box edge to edge
so a 4 px copy has one place only, no glyph is empty) and writes tools/out/sigil_glyphs_sheet.png for the reviewer.
Edit this script, not the PNGs (BUILDING.md). (-P, not -I: Pillow and numpy live in the user site-packages.)
"""
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
PREVIEW = os.path.join(ROOT, "tools", "out")

# the land order of Rites.LANDS and the element each land gives (stone, earth, sandstone -> Sand, ice, prismarine -> Sea, moss -> Grove)
LANDS = ("stone", "earth", "sandstone", "ice", "prismarine", "moss")
ELEMENTS = {"stone": "Stone", "earth": "Earth", "sandstone": "Sand", "ice": "Ice", "prismarine": "Sea", "moss": "Grove"}
# Rites.color(kind), 0xRRGGBB
COLORS = {"stone": 0xD8CFC0, "earth": 0xB8843C, "sandstone": 0xF2D27A, "ice": 0xA6E6FF, "prismarine": 0x62D8C8, "moss": 0x8CE664}
IOU_LIMIT = 0.6


def rgb(land):
    c = COLORS[land]
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def _hex(cx, cy, r):
    return [(cx + r * math.cos(math.radians(a)), cy + r * math.sin(math.radians(a))) for a in (-90, -30, 30, 90, 150, 210)]


def _blade(angle, half_len, half_w):
    """A thin diamond through the middle of the square, its long axis turned `angle` degrees."""
    c, s = math.cos(math.radians(angle)), math.sin(math.radians(angle))
    return [(0.5 + half_len * c, 0.5 + half_len * s), (0.5 - half_w * s, 0.5 + half_w * c),
            (0.5 - half_len * c, 0.5 - half_len * s), (0.5 + half_w * s, 0.5 - half_w * c)]


def _spiral():
    """A shell: an arm that winds in from the rim to the middle, as one polygon (the outer edge out, the inner edge back)."""
    out, back = [], []
    turns = 1.45
    n = 90
    for i in range(n + 1):
        t = i / n
        a = math.radians(160) + t * turns * 2 * math.pi
        r = 0.40 * (1 - 0.82 * t) + 0.04
        w = 0.075
        out.append((0.5 + (r + w) * math.cos(a), 0.5 + (r + w) * math.sin(a)))
        back.append((0.5 + max(r - w, 0.0) * math.cos(a), 0.5 + max(r - w, 0.0) * math.sin(a)))
    return out + back[::-1]


def _circle(cx, cy, r, n=28):
    return [(cx + r * math.cos(2 * math.pi * i / n), cy + r * math.sin(2 * math.pi * i / n)) for i in range(n)]


# value 1 paints, 0 cuts out; every shape is a polygon of (x, y) in the unit square
SHAPES = {
    # Stone: the cut hexagon, a small hexagon taken out of its middle
    "stone": [(1, _hex(0.5, 0.5, 0.5)), (0, _hex(0.5, 0.5, 0.27))],
    # Earth: a ring (the world) with three roots reaching down out of it
    "earth": [(1, _circle(0.5, 0.36, 0.34)), (0, _circle(0.5, 0.36, 0.17)),
              (1, [(0.44, 0.66), (0.56, 0.66), (0.56, 1.0), (0.44, 1.0)]),
              (1, [(0.3, 0.6), (0.4, 0.6), (0.12, 1.0), (0.02, 1.0)]),
              (1, [(0.6, 0.6), (0.7, 0.6), (0.98, 1.0), (0.88, 1.0)])],
    # Sand: a diamond with a crown of three points over it
    "sandstone": [(1, [(0.5, 0.42), (1.0, 0.72), (0.5, 1.0), (0.0, 0.72)]),
                  (1, [(0.04, 0.58), (0.04, 0.0), (0.27, 0.3), (0.5, 0.0), (0.73, 0.3), (0.96, 0.0), (0.96, 0.58), (0.5, 0.38)]),
                  (0, [(0.5, 0.56), (0.66, 0.72), (0.5, 0.88), (0.34, 0.72)])],
    # Ice: a six-point shard: three thin blades crossing in the middle
    "ice": [(1, _blade(a, 0.5, 0.14)) for a in (90, 30, 150)],
    # Sea: the spiral shell
    "prismarine": [(1, _spiral())],
    # Grove: an antler - a stem that forks into two tines, each tine reaching straight up
    "moss": [(1, [(0.38, 0.5), (0.62, 0.5), (0.62, 1.0), (0.38, 1.0)]),
             (1, [(0.38, 0.5), (0.62, 0.5), (0.94, 0.1), (0.94, 0.0), (0.78, 0.0), (0.78, 0.12), (0.5, 0.4), (0.22, 0.12), (0.22, 0.0), (0.06, 0.0), (0.06, 0.1)]),
             (1, [(0.44, 0.02), (0.56, 0.02), (0.56, 0.5), (0.44, 0.5)])],
}

# At 4 px (the altar's carved band) a cell is a quarter of the glyph, so thresholding the vectors gives blobs that look alike. The six
# 4 px glyphs are therefore set by hand, as the pixel art they have to be; check() holds them to the vectors (they must be what the
# 16 px glyph pools to, give or take a few cells) and to the same IoU rule. Every one touches all four edges of its 4 x 4 box, so a
# 4 px glyph found in a texture has exactly one place.
SMALL = {
    "stone": ".##./####/####/.##.",
    "earth": ".##./#..#/.##./#..#",
    "sandstone": "#..#/####/#..#/.##.",
    "ice": "#..#/.##./.##./#..#",
    "prismarine": "####/#..#/##.#/..#.",
    "moss": "#..#/#..#/.##./.##.",
}
SMALL_POOL_TOLERANCE = 6

def _fit(shapes):
    """Scale and centre a glyph so its ink spans the unit square (the longer side exactly), whatever the author's margins were."""
    xs = [x for _, pts in shapes if _ == 1 for x, _y in pts]
    ys = [y for _, pts in shapes if _ == 1 for _x, y in pts]
    lo_x, hi_x, lo_y, hi_y = min(xs), max(xs), min(ys), max(ys)
    k = 1.0 / max(hi_x - lo_x, hi_y - lo_y)
    ox, oy = 0.5 - (lo_x + hi_x) / 2 * k, 0.5 - (lo_y + hi_y) / 2 * k
    return [(v, [(x * k + ox, y * k + oy) for x, y in pts]) for v, pts in shapes]


SHAPES = {land: _fit(shapes) for land, shapes in SHAPES.items()}

SUPER = 16


def raster(land, size):
    """The glyph of a land as a size x size boolean grid (True = ink). From 8 px up it is painted from the vectors at 16x and a cell is
    ink when half of it is; at 4 px it is the hand-set SMALL grid."""
    if size == 4:
        return np.array([[c == "#" for c in row] for row in SMALL[land].split("/")])
    if size < 8 or size % 4:
        raise ValueError("glyphs come in 4 px (the altar) or any multiple of 4 from 8 px up, not %d" % size)
    big = size * SUPER
    im = Image.new("L", (big, big), 0)
    d = ImageDraw.Draw(im)
    for value, pts in SHAPES[land]:
        d.polygon([(x * (big - 1), y * (big - 1)) for x, y in pts], fill=255 if value else 0)
    small = np.asarray(im, dtype=np.float32).reshape(size, SUPER, size, SUPER).mean(axis=(1, 3)) / 255.0
    return small >= 0.5


def iou(a, b):
    union = np.logical_or(a, b).sum()
    return 1.0 if union == 0 else float(np.logical_and(a, b).sum()) / float(union)


def ascii_of(land, size):
    return "\n".join("".join("#" if v else "." for v in row) for row in raster(land, size))


def check():
    problems = []
    for size in (4, 8, 16):
        grids = {l: raster(l, size) for l in LANDS}
        for l, g in grids.items():
            if not g.any():
                problems.append("%s is empty at %d px" % (l, size))
            if size == 4 and not (g[0].any() and g[-1].any() and g[:, 0].any() and g[:, -1].any()):
                problems.append("%s at 4 px does not touch all four edges of its box:\n%s" % (l, ascii_of(l, 4)))
        for i, a in enumerate(LANDS):
            for b in LANDS[i + 1:]:
                v = iou(grids[a], grids[b])
                if v >= IOU_LIMIT:
                    problems.append("glyph IoU %s/%s at %d px is %.2f (limit %.1f)" % (a, b, size, v, IOU_LIMIT))
    # the hand-set 4 px glyph must still be the vector glyph, only smaller: the 16 px grid pooled down agrees on most cells
    for l in LANDS:
        g4, g16 = raster(l, 4), raster(l, 16)
        pooled = g16.reshape(4, 4, 4, 4).mean(axis=(1, 3)) >= 0.5
        if (g4 != pooled).sum() > SMALL_POOL_TOLERANCE:
            problems.append("%s: the 4 px glyph differs from the 16 px one in %d of 16 cells (limit %d)" % (l, int((g4 != pooled).sum()), SMALL_POOL_TOLERANCE))
    return problems


def main():
    problems = check()
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    os.makedirs(PREVIEW, exist_ok=True)
    # contact sheet: every glyph at 4, 8 and 16 px, drawn 64 px high
    out = Image.new("RGBA", (6 * (64 * 3 + 40) + 8, 64 + 16), (14, 12, 18, 255))
    d = ImageDraw.Draw(out)
    x = 8
    for l in LANDS:
        for s in (4, 8, 16):
            g = raster(l, s)
            c = 64 // s
            for yy in range(s):
                for xx in range(s):
                    if g[yy, xx]:
                        d.rectangle([x + xx * c, 8 + yy * c, x + xx * c + c - 1, 8 + yy * c + c - 1], fill=rgb(l))
            x += 64 + 12
        x += 4
    out.save(os.path.join(PREVIEW, "sigil_glyphs_sheet.png"))
    worst = max(iou(raster(a, 16), raster(b, 16)) for i, a in enumerate(LANDS) for b in LANDS[i + 1:])
    print("ok: six glyphs, worst IoU at 16 px %.2f (limit %.1f); sheet in tools/out/sigil_glyphs_sheet.png" % (worst, IOU_LIMIT))
    return 0


if __name__ == "__main__":
    sys.exit(main())
