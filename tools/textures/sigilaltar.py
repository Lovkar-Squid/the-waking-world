"""The Sigil Altar's block textures (sigil plan 5.1 and 7): seven 16x16 PNGs painted from code with Pillow and fixed seeds.

    python -P tools/textures/sigilaltar.py

(-P, not -I: Pillow and numpy live in the user site-packages.) Writes resources/assets/wakingworld/textures/block/
sigil_altar_{top,side_n,side_e,side_s,side_w,base,cup}.png after asserting them, plus tools/out/sigil_altar_sheet.png (the contact
sheet and an oblique picture of the block, for the reviewer) and tools/out/sigil_altar_layout.txt (which glyph sits on which face and
where the cups and prongs stand). Edit this script, not the PNGs (BUILDING.md); the textures stay `draft` until the owner's look review.

The model (resources/assets/wakingworld/models/block/sigil_altar.json): a 16x3 base, a 10x7 waist, a 14x3 top slab, six socket cups
(2x1x2) on a ring of radius 5.5 in Rites.LANDS order at 30, 90, ... 330 degrees (the TitanArenaPiece.lesserOffset convention: x east,
z south), and a cradle of two prongs for the spear. The altar is laid out in model space facing north; the blockstate turns it.
  * top: the model's top slab maps pixels 1..15 of the texture onto x/z 1..15, so a pixel is a block-pixel (x, z).
  * sides: the waist's four faces map pixels x 3..13, y 6..13 (10x7); every face carries a carved band, and the six unlit element
    glyphs sit in it at 4x4 px, each exactly once: a land's glyph is on the face its angle points at, 2+2+1+1 (east and west two,
    south and north one), left to right as seen from outside.
  * cup: a plain dark cup with no glyph (a cup is 2x1x2 px, too small to carry one); lit glyphs are drawn by the renderer.
Palette: the Asking Stone's stone ramp and brass, the spear's RIM / OBS / VEIN / VIOLET, and the six Rites colours at 35 % value.
"""
import json
import math
import os
import random
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import sigil_glyphs as glyphs  # noqa: E402  (shared with the screen's textures: one source for the six shapes)

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "resources", "assets", "wakingworld", "textures", "block")
MODEL = os.path.join(ROOT, "resources", "assets", "wakingworld", "models", "block", "sigil_altar.json")
PREVIEW = os.path.join(ROOT, "tools", "out")

# ------------------------------------------------------------------ palette
STONE = (38, 36, 46)          # the Asking Stone's ramp
STONE_D = (24, 22, 30)
STONE_L = (58, 55, 70)
RAMP = [(18, 16, 24), STONE_D, (31, 29, 38), STONE, (47, 44, 57), STONE_L]   # dark to light, the grain steps
BRASS_D = (88, 66, 30)
BRASS = (128, 96, 44)
RIM = (8, 4, 14)              # the spear's colours
OBS = (26, 16, 40)
VEIN = (150, 70, 230)
VIOLET = (178, 102, 255)
UNLIT = {land: tuple(int(round(c * 0.35)) for c in glyphs.rgb(land)) for land in glyphs.LANDS}   # the lands' colours at 35 % value
BASE_PALETTE = set(RAMP) | {BRASS_D, BRASS, RIM, OBS, VEIN, VIOLET}
PALETTE = BASE_PALETTE | set(UNLIT.values())

SIZE = 16
RING = 5.5                    # cup ring radius in model pixels (the arena's lesser altars stand on a ring in the same order)
CUP = 2                       # a cup is 2x1x2
GLYPH = 4
# the waist's four faces, as the model's uv window: x 3..13, y 6..13
WINDOW = (3, 6, 13, 13)
BAND_Y = 8                    # the glyph band: rows 8..11
FACES = ("n", "e", "s", "w")
# what a viewer standing outside a face sees as "right", as (dx, dz) in model space (x east, z south)
RIGHT = {"n": (-1, 0), "e": (0, -1), "s": (1, 0), "w": (0, 1)}
NORMAL = {"n": (0, -1), "e": (1, 0), "s": (0, 1), "w": (-1, 0)}


def cup_positions():
    """The six cups as (land, x, z), their lower corner in model pixels: centred on the ring, snapped to whole pixels."""
    out = []
    for i, land in enumerate(glyphs.LANDS):
        a = math.radians(30 + 60 * i)
        cx, cz = 8 + RING * math.cos(a), 8 + RING * math.sin(a)
        out.append((land, int(math.floor(cx - CUP / 2 + 0.5)), int(math.floor(cz - CUP / 2 + 0.5))))
    return out


PRONGS = ((3, 7), (11, 7))    # the cradle: two 2x2 prongs, x/z lower corner; the spear lies along x between and over them


def face_of(land):
    """The face a land's angle points at (ties would be a design error)."""
    i = glyphs.LANDS.index(land)
    a = math.radians(30 + 60 * i)
    d = (math.cos(a), math.sin(a))
    score = {f: d[0] * NORMAL[f][0] + d[1] * NORMAL[f][1] for f in FACES}
    best = max(score.values())
    winners = [f for f in FACES if abs(score[f] - best) < 1e-9]
    if len(winners) != 1:
        raise SystemExit("land %s points between faces %s" % (land, winners))
    return winners[0]


def face_layout():
    """face -> [(land, x, y)] left to right as seen from outside; x, y the glyph's top-left pixel in the texture."""
    by_face = {f: [] for f in FACES}
    for i, land in enumerate(glyphs.LANDS):
        a = math.radians(30 + 60 * i)
        f = face_of(land)
        key = math.cos(a) * RIGHT[f][0] + math.sin(a) * RIGHT[f][1]
        by_face[f].append((key, land))
    out = {}
    for f, items in by_face.items():
        items.sort()
        lands = [l for _, l in items]
        xs = {1: [6], 2: [3, 9]}[len(lands)]
        out[f] = [(l, x, BAND_Y) for l, x in zip(lands, xs)]
    return out


# ------------------------------------------------------------------ painting
def rgba(c):
    return (c[0], c[1], c[2], 255)


def grain(rnd, base_index, spread=1):
    """One grain of cut deepslate: the ramp step of the base, or one step off it."""
    i = base_index
    r = rnd.random()
    if r < 0.12:
        i -= spread
    elif r < 0.24:
        i += spread
    return RAMP[max(0, min(len(RAMP) - 1, i))]


def new_tile(seed, base_index):
    rnd = random.Random(seed)
    im = Image.new("RGBA", (SIZE, SIZE))
    for y in range(SIZE):
        for x in range(SIZE):
            im.putpixel((x, y), rgba(grain(rnd, base_index)))
    return im


def put(im, x, y, c):
    if not (0 <= x < SIZE and 0 <= y < SIZE):
        raise SystemExit("paint outside the tile: %s,%s" % (x, y))
    im.putpixel((x, y), rgba(c))


def paint_base():
    im = new_tile(31, 1)
    for i in range(SIZE):                         # a chamfered edge all round
        for k in (0, SIZE - 1):
            put(im, i, k, RAMP[0])
            put(im, k, i, RAMP[0])
    for i in range(1, SIZE - 1):
        put(im, i, 1, RAMP[2])
    return im


def paint_cup():
    """A plain dark cup: obsidian with a few dark grains, a worn edge; nothing carved, no glyph."""
    rnd = random.Random(37)
    im = Image.new("RGBA", (SIZE, SIZE))
    for y in range(SIZE):
        for x in range(SIZE):
            c = RIM if rnd.random() < 0.22 else OBS
            if x in (0, SIZE - 1) or y in (0, SIZE - 1):
                c = RAMP[1]
            put(im, x, y, c)
    return im


def diamond(im, cx, cy, r, edge, fill):
    """The chest-sigil diamond (half-pixel centre cx, cy)."""
    for y in range(SIZE):
        for x in range(SIZE):
            d = abs(x + 0.5 - cx) + abs(y + 0.5 - cy)
            if d <= r:
                put(im, x, y, edge if d > r - 1.0 else fill)


def paint_top():
    im = new_tile(41, 3)
    for i in range(SIZE):                         # the lip: the outer pixel dark, the next one light (the model shows 1..14)
        for k, c in ((1, RAMP[1]), (14, RAMP[1]), (0, RAMP[0]), (15, RAMP[0])):
            put(im, i, k, c)
            put(im, k, i, c)
    for i in range(2, 14):
        put(im, i, 2, STONE_L)
        put(im, 2, i, STONE_L)
    # each cup sits in a seat: a darker square one pixel wider than the cup, its corners cut
    for land, x, z in cup_positions():
        for yy in range(z - 1, z + CUP + 1):
            for xx in range(x - 1, x + CUP + 1):
                corner = xx in (x - 1, x + CUP) and yy in (z - 1, z + CUP)
                if not corner:
                    put(im, xx, yy, RAMP[0])
    # the cradle's two prongs stand on a plain footing; between them the chest-sigil diamond with its falling line
    for px, pz in PRONGS:
        for yy in range(pz, pz + 2):
            for xx in range(px, px + 2):
                put(im, xx, yy, RAMP[1])
    diamond(im, 8.0, 7.5, 2.9, VEIN, OBS)
    put(im, 7, 7, VIOLET)
    put(im, 8, 7, VIOLET)
    for yy in (10, 11):                            # the line falls from the diamond's foot, south
        put(im, 7, yy, VEIN)
        put(im, 8, yy, VEIN)
    return im


def paint_side(face, placed, seed):
    """One waist face: the cut stone, a lip, and the carved band (brass lines above and below, the unlit glyphs inside)."""
    im = new_tile(seed, 3)
    x0, y0, x1, y1 = WINDOW
    for x in range(x0, x1):
        put(im, x, y0, STONE_L)                    # the chamfered lip at the top of the face
        put(im, x, BAND_Y - 1, BRASS if (x - x0) % 2 == 0 else BRASS_D)      # brass inlay above the band
        put(im, x, BAND_Y + GLYPH, BRASS_D if (x - x0) % 2 == 0 else BRASS)  # and below it
        for y in range(BAND_Y, BAND_Y + GLYPH):
            put(im, x, y, RAMP[1])                 # the carved recess
    for land, gx, gy in placed:
        g = glyphs.raster(land, GLYPH)
        for yy in range(GLYPH):
            for xx in range(GLYPH):
                if g[yy, xx]:
                    put(im, gx + xx, gy + yy, UNLIT[land])
    return im


# ------------------------------------------------------------------ asserts
def colours(im):
    return {tuple(int(v) for v in p[:3]) for p in np.asarray(im).reshape(-1, 4)}


def count_glyph(im, land):
    """How many places in a face hold the land's 4x4 glyph exactly (the ink in its colour, every other cell not in it)."""
    g = glyphs.raster(land, GLYPH)
    a = np.asarray(im)
    ink = np.all(a[:, :, :3] == np.array(UNLIT[land]), axis=2)
    n = 0
    for y in range(SIZE - GLYPH + 1):
        for x in range(SIZE - GLYPH + 1):
            if np.array_equal(ink[y:y + GLYPH, x:x + GLYPH], g):
                n += 1
    return n


def model_check(problems):
    """The model's cups, prongs and uvs agree with this script's table (the model is hand-written; this is what keeps the two together)."""
    with open(MODEL, encoding="utf-8") as f:
        m = json.load(f)
    cups = {(int(e["from"][0]), int(e["from"][2])) for e in m["elements"] if e["from"][1] == 13 and e["to"][1] == 14}
    want = {(x, z) for _, x, z in cup_positions()}
    if cups != want:
        problems.append("the model's cups %s differ from the table %s" % (sorted(cups), sorted(want)))
    prongs = {(int(e["from"][0]), int(e["from"][2])) for e in m["elements"] if e["from"][1] == 13 and e["to"][1] == 15}
    if prongs != set(PRONGS):
        problems.append("the model's prongs %s differ from %s" % (sorted(prongs), sorted(PRONGS)))
    for e in m["elements"]:
        for fname, face in e["faces"].items():
            uv = face.get("uv")
            if face["texture"] == "#cup":
                if uv is None or not all(0 <= v <= 16 for v in uv):
                    problems.append("a cup face %s has uv %s outside the 16x16 cup texture" % (fname, uv))
            if face["texture"].startswith("#side_"):
                if list(uv) != list(WINDOW):
                    problems.append("waist face %s has uv %s, the texture is painted for %s" % (fname, uv, list(WINDOW)))
    tex = m["textures"]
    for name in ("top", "side_n", "side_e", "side_s", "side_w", "base", "cup"):
        if tex.get(name) != "wakingworld:block/sigil_altar_" + name:
            problems.append("model texture %s is %s" % (name, tex.get(name)))
    # the cups lie on the top slab and inside it; the prongs stand clear of the cups
    for _, x, z in cup_positions():
        if not (1 <= x and x + CUP <= 15 and 1 <= z and z + CUP <= 15):
            problems.append("a cup at %d,%d leaves the top slab" % (x, z))
        for px, pz in PRONGS:
            if x < px + 2 and px < x + CUP and z < pz + 2 and pz < z + CUP:
                problems.append("a cup at %d,%d overlaps the prong at %d,%d" % (x, z, px, pz))


def check(tiles, layout):
    problems = []
    for name, im in tiles.items():
        if im.size != (SIZE, SIZE):
            problems.append("%s is %s, not %dx%d" % (name, im.size, SIZE, SIZE))
        alpha = {int(v) for v in np.asarray(im)[:, :, 3].reshape(-1)}
        if not alpha <= {0, 255}:
            problems.append("%s has partial alpha %s" % (name, sorted(alpha)))
        stray = colours(im) - PALETTE
        if stray:
            problems.append("%s uses colours outside the palette: %s" % (name, sorted(stray)))
    # the cup and the base carry no glyph colour, the top and the sides only their own
    for name in ("cup", "base", "top"):
        glyph_colours = colours(tiles[name]) & set(UNLIT.values())
        if glyph_colours:
            problems.append("%s carries glyph colours %s" % (name, sorted(glyph_colours)))
    # each glyph exactly once across the four side faces, and nowhere else on them
    for land in glyphs.LANDS:
        total = sum(count_glyph(tiles["side_" + f], land) for f in FACES)
        if total != 1:
            problems.append("glyph %s appears %d times across the four side faces, not once" % (land, total))
        want_face = face_of(land)
        for f in FACES:
            n = count_glyph(tiles["side_" + f], land)
            if n != (1 if f == want_face else 0):
                problems.append("glyph %s is %d times on face %s (it belongs on %s)" % (land, n, f, want_face))
    # 2+2+1+1: east and west two, south and north one
    counts = {f: len(layout[f]) for f in FACES}
    if sorted(counts.values()) != [1, 1, 2, 2] or counts["s"] != 1 or counts["n"] != 1:
        problems.append("the glyph counts per face are %s, not 2+2+1+1 (one each on north and south)" % counts)
    # the glyph pixels stay inside the band and the model's window
    for f in FACES:
        for land, gx, gy in layout[f]:
            if not (WINDOW[0] <= gx and gx + GLYPH <= WINDOW[2] and gy >= WINDOW[1] and gy + GLYPH <= WINDOW[3]):
                problems.append("%s on %s sticks out of the window" % (land, f))
    model_check(problems)
    return problems


def layout_text(layout):
    lines = ["Sigil Altar layout (model space, facing north before the blockstate turn; x east, z south; texture pixels)", ""]
    lines.append("land angle element  face  glyph box (x, y .. x+3, y+3)  colour at 35 %")
    for i, land in enumerate(glyphs.LANDS):
        f = face_of(land)
        gx, gy = next((x, y) for l, x, y in layout[f] if l == land)
        pos = [l for l, _, _ in layout[f]].index(land)
        lines.append("%-10s %3d  %-7s %s (%s)  %2d,%2d .. %2d,%2d  %s" % (
            land, 30 + 60 * i, glyphs.ELEMENTS[land], f, ("left", "right", "middle")[pos if len(layout[f]) == 2 else 2], gx, gy, gx + 3, gy + 3,
            "#%02X%02X%02X" % UNLIT[land]))
    lines += ["", "faces (left to right as seen from outside): " + "; ".join(
        "%s = %s" % (f, " + ".join(glyphs.ELEMENTS[l] for l, _, _ in layout[f])) for f in FACES)]
    lines += ["", "cups (2x1x2, lower corner x, z; y 13..14):"]
    for land, x, z in cup_positions():
        lines.append("  %-10s %2d, %2d" % (land, x, z))
    lines += ["", "prongs (2x2x2, lower corner x, z; y 13..15): " + ", ".join("%d, %d" % p for p in PRONGS)]
    lines += ["", "waist uv window (x0, y0, x1, y1): %s; glyph band rows %d..%d" % (list(WINDOW), BAND_Y, BAND_Y + GLYPH - 1)]
    return "\n".join(lines) + "\n"


# ------------------------------------------------------------------ the contact sheet
def sheet(tiles, layout):
    k = 12
    names = ["top", "side_n", "side_e", "side_s", "side_w", "base", "cup"]
    pad = 10
    cols = 4
    rows = 2
    w = max(cols * (SIZE * k + pad) + pad, 6 * 150 + 2 * pad)
    ob = oblique(tiles)
    h = rows * (SIZE * k + pad + 14) + pad + 150 + ob.height + pad
    out = Image.new("RGBA", (w, h), (14, 12, 18, 255))
    d = ImageDraw.Draw(out)
    for i, n in enumerate(names):
        x = pad + (i % cols) * (SIZE * k + pad)
        y = pad + (i // cols) * (SIZE * k + pad + 14) + 14
        d.text((x, y - 12), "sigil_altar_" + n, fill=(200, 196, 210, 255))
        out.alpha_composite(tiles[n].resize((SIZE * k, SIZE * k), Image.NEAREST), (x, y))
    # the glyph key: the six at 16 px in their colour, under the contact sheet
    y = pad + rows * (SIZE * k + pad + 14) + 10
    d.text((pad, y - 6), "the six glyphs at 16 px (lit colour) and at 4 px (as carved, 35 % value)", fill=(200, 196, 210, 255))
    for i, land in enumerate(glyphs.LANDS):
        x = pad + i * 150
        g16 = glyphs.raster(land, 16)
        for yy in range(16):
            for xx in range(16):
                if g16[yy, xx]:
                    d.rectangle([x + xx * 5, y + 10 + yy * 5, x + xx * 5 + 4, y + 10 + yy * 5 + 4], fill=glyphs.rgb(land))
        g4 = glyphs.raster(land, 4)
        for yy in range(4):
            for xx in range(4):
                if g4[yy, xx]:
                    d.rectangle([x + 86 + xx * 10, y + 10 + yy * 10, x + 86 + xx * 10 + 9, y + 10 + yy * 10 + 9], fill=UNLIT[land])
    d.text((pad, h - ob.height - pad - 14), "the block from the south-east, painted from the model's boxes and these tiles (cups, prongs and glyph band as built)", fill=(200, 196, 210, 255))
    out.alpha_composite(ob, ((w - ob.width) // 2, h - ob.height - pad))
    return out


def oblique(tiles):
    """A small oblique picture of the whole block from the south-east, painted from the model's boxes and these tiles (nearest pixels)."""
    S = 9                                          # screen pixels per model pixel
    W, H = 16 * S * 2 + 20, 31 * S + 14
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    px = img.load()

    def project(x, y, z):                          # model pixels -> screen; x east, z south, y up; viewed from the south-east
        sx = (x - z) * 0.866 * S + W / 2
        sy = (x + z) * 0.5 * S - y * S + 15 * S + 6
        return sx, sy

    def box(x0, y0, z0, x1, y1, z1, faces):
        """faces: {'up'|'south'|'east': (tile, uv)}: three visible faces drawn by sampling the texture per screen pixel."""
        for name, (tile, uv) in faces.items():
            u0, v0, u1, v1 = uv
            n = 36
            for a in range(n * 2):
                for b in range(n * 2):
                    fa, fb = (a + 0.5) / (n * 2), (b + 0.5) / (n * 2)
                    if name == "up":
                        x, y, z = x0 + (x1 - x0) * fa, y1, z0 + (z1 - z0) * fb
                        u, v = u0 + (u1 - u0) * fa, v0 + (v1 - v0) * fb
                    elif name == "south":
                        x, y, z = x0 + (x1 - x0) * fa, y1 - (y1 - y0) * fb, z1
                        u, v = u0 + (u1 - u0) * fa, v0 + (v1 - v0) * fb
                    else:
                        x, y, z = x1, y1 - (y1 - y0) * fb, z1 - (z1 - z0) * fa
                        u, v = u0 + (u1 - u0) * fa, v0 + (v1 - v0) * fb
                    sx, sy = project(x, y, z)
                    c = tile.getpixel((min(15, int(u)), min(15, int(v))))
                    shade = 1.0 if name == "up" else 0.8 if name == "south" else 0.62
                    c = (int(c[0] * shade), int(c[1] * shade), int(c[2] * shade), 255)
                    for dx in range(3):
                        for dy in range(3):
                            ix, iy = int(sx) + dx, int(sy) + dy
                            if 0 <= ix < W and 0 <= iy < H:
                                px[ix, iy] = c

    base = tiles["base"]
    box(0, 0, 0, 16, 3, 16, {"up": (base, (0, 0, 16, 16)), "south": (base, (0, 13, 16, 16)), "east": (base, (0, 13, 16, 16))})
    box(3, 3, 3, 13, 10, 13, {"up": (base, (3, 3, 13, 13)), "south": (tiles["side_s"], (3, 6, 13, 13)), "east": (tiles["side_e"], (3, 6, 13, 13))})
    box(1, 10, 1, 15, 13, 15, {"up": (tiles["top"], (1, 1, 15, 15)), "south": (base, (1, 13, 15, 16)), "east": (base, (1, 13, 15, 16))})
    for _, x, z in cup_positions():
        box(x, 13, z, x + 2, 14, z + 2, {"up": (tiles["cup"], (0, 0, 2, 2)), "south": (tiles["cup"], (0, 0, 2, 1)), "east": (tiles["cup"], (0, 0, 2, 1))})
    for x, z in PRONGS:
        box(x, 13, z, x + 2, 15, z + 2, {"up": (base, (0, 0, 2, 2)), "south": (base, (0, 0, 2, 2)), "east": (base, (0, 0, 2, 2))})
    return img


def main():
    layout = face_layout()
    tiles = {
        "top": paint_top(),
        "base": paint_base(),
        "cup": paint_cup(),
    }
    for i, f in enumerate(FACES):
        tiles["side_" + f] = paint_side(f, layout[f], 51 + i)
    problems = check(tiles, layout)
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    os.makedirs(OUT, exist_ok=True)
    os.makedirs(PREVIEW, exist_ok=True)
    for name, im in tiles.items():
        im.save(os.path.join(OUT, "sigil_altar_%s.png" % name))
    sheet(tiles, layout).save(os.path.join(PREVIEW, "sigil_altar_sheet.png"))
    with open(os.path.join(PREVIEW, "sigil_altar_layout.txt"), "w", encoding="utf-8") as f:
        f.write(layout_text(layout))
    print("ok: 7 textures (%s), each glyph once across the four sides (%s), none on the cup; sheet and layout in tools/out"
          % (", ".join("%d colours" % len(colours(t)) for t in tiles.values()), " ".join("%s=%d" % (f, len(layout[f])) for f in FACES)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
