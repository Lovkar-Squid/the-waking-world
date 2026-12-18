"""The Titan's Void Spear's textures - pixel art from code, seeded (random.Random(1217)).
python -P tools/textures/titan_spear.py  (Pillow is only in the user site-packages: -P, not -I)

Writes, under resources/assets/wakingworld/textures/item/:
  titan_spear_model.png   64x64 atlas for models/item/titan_spear_3d.json (regions below)
  titan_spear.png         32x32 GUI sprite (a diagonal spear, blade top right, like vanilla's trident icon)
  titan_spear_model_a2.png .. _a4.png   the same atlas with more of the vein lit, for Awakening II to IV (models/item/titan_spear_a2..a4.json
                          pick them by the item property wakingworld:awakening; Awakening I keeps titan_spear_model.png). Derived from
                          the finished atlas, cell by cell, with no random numbers: the base atlas is the same bytes as before.
and, next to the (git-ignored) previews in tools/out/:
  titan_spear_regions.json   the region map the atlas was painted with (the model's UVs must stay inside it)
  titan_spear_sheet.png      every texture at 8x, nearest-neighbour, on mid-grey and on black, for the reviewer

Edit this script, not the PNGs (BUILDING.md). The palette is Heart of the End's (items32.py) plus the spear's own
haft, wrap and band colours; nothing is shaded to a colour outside it, alpha is 0 or 255 and nothing is blurred.
The script asserts all of it and exits non-zero on a breach.

Model units: one model pixel is one texel, so a face of n model pixels is n texels, and a UV span is n * 16/64.
Looking at a face from outside the tile is upright and unmirrored (explicit UVs always read that way).
"""
from PIL import Image
import json, math, os, random, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(ROOT, "resources", "assets", "wakingworld", "textures", "item")
PREVIEW = os.path.join(ROOT, "tools", "out")

# ------------------------------------------------------------------ palette (plan 3.2: 13 colours)
RIM = (8, 4, 14)
OBS = (26, 16, 40)
GRAIN = (44, 28, 66)
VEIN = (150, 70, 230)
VIOLET = (178, 102, 255)      # Titan violet 0xB266FF
CORE = (230, 210, 255)
TEAR = (90, 200, 255)         # the one cyan accent
SHAFT_D = (34, 30, 40)
SHAFT_L = (52, 46, 60)
WRAP_D = (120, 80, 150)
WRAP_L = (150, 108, 178)
BAND_D = (200, 196, 150)
BAND_L = (230, 226, 178)
PALETTE = {RIM, OBS, GRAIN, VEIN, VIOLET, CORE, TEAR, SHAFT_D, SHAFT_L, WRAP_D, WRAP_L, BAND_D, BAND_L}
CLEAR = (0, 0, 0, 0)
LIGHT = (-0.6, -0.7)          # items32.lit(): light from the top left
GRAIN_SHARE = 0.20            # the mod's recipe: 18-22 % of the plain fill

rnd = random.Random(1217)


def rgba(c):
    return (c[0], c[1], c[2], 255)


class Tile:
    """A small painting surface: set() with a colour, None for clear; out of range is an error, not a silent skip."""

    def __init__(self, w, h):
        self.w, self.h = w, h
        self.im = Image.new("RGBA", (w, h), CLEAR)

    def set(self, x, y, c):
        if not (0 <= x < self.w and 0 <= y < self.h):
            raise SystemExit("paint outside the tile: %s,%s in %sx%s" % (x, y, self.w, self.h))
        self.im.putpixel((x, y), CLEAR if c is None else rgba(c))

    def fill(self, c):
        for y in range(self.h):
            for x in range(self.w):
                self.set(x, y, c)

    def get(self, x, y):
        return self.im.getpixel((x, y))


def lit_step(x, y, w, h):
    """items32.lit() quantised to the palette: +1 lit (towards the top left), -1 shaded, 0 plain."""
    nx = (x + 0.5 - w / 2.0) / (w / 2.0)
    ny = (y + 0.5 - h / 2.0) / (h / 2.0)
    d = nx * LIGHT[0] + ny * LIGHT[1]
    return 1 if d > 0.55 else -1 if d < -0.55 else 0


def grained(tile, cells, share=GRAIN_SHARE):
    """Plain obsidian over `cells`, exactly `share` of them grain (the mod's 18-22 % recipe). Returns the grain count."""
    cells = sorted(cells)
    for (x, y) in cells:
        tile.set(x, y, OBS)
    n = int(round(len(cells) * share))
    for (x, y) in rnd.sample(cells, n):
        tile.set(x, y, GRAIN)
    return n, len(cells)


# ------------------------------------------------------------------ the atlas (64x64)
# name -> (x, y, w, h) in texels. The model's UVs are these rectangles (or whole-texel slices of them) / 4.
REGIONS = {
    # blade: the front tile is also the back (a face seen from outside is upright)
    "blade_base": (0, 0, 5, 6), "blade_mid": (6, 0, 4, 5), "blade_tip": (11, 0, 2, 2), "point": (14, 0, 1, 1),
    "horn_l": (16, 0, 3, 3), "horn_r": (20, 0, 3, 3),
    "edge_w": (24, 0, 1, 6), "edge_e": (25, 0, 1, 6),          # the 1 px thick sides of every blade piece
    "cap_top": (26, 0, 5, 1), "cap_bottom": (26, 1, 5, 1),
    # the glowing vein: a proud rib down the middle of the blade, and the floating chips
    "vein_front": (32, 0, 1, 12), "vein_side": (33, 0, 2, 12), "vein_cap": (36, 0, 1, 2), "shard": (37, 0, 1, 1),
    # haft, wrap, band, pommel: four faces side by side (north, east, south, west)
    "shaft": (0, 16, 8, 19), "shaft_cap": (8, 16, 2, 2),
    "wrap": (12, 16, 12, 8), "wrap_cap": (24, 16, 3, 3),
    "collar": (12, 26, 12, 2), "collar_cap": (24, 26, 4, 2),
    "pommel": (12, 30, 12, 3), "pommel_cap": (24, 30, 3, 3),
}

# the forked lightning on the blade, hand-listed per tile: (column, row) from the tile's top left.
# The centre line itself is the rib (vein_front); these are the two side branches and their sparks.
BASE_VEINS = {  # blade_base 5x6: the left branch leaves the rib at row 1 and runs down-left, the right one at row 3
    (1, 1): VEIN, (0, 2): VEIN, (0, 3): VIOLET,
    (3, 3): VEIN, (4, 4): VIOLET,
}
MID_VEINS = {  # blade_mid 4x5: a short fork up-right, a longer one down-left
    (2, 1): VEIN, (3, 0): VIOLET,
    (1, 2): VEIN, (0, 3): VEIN, (0, 4): VIOLET,
}
TIP_VEINS = {(0, 1): VEIN}  # blade_tip 2x2
# the rib, tip to root (row 0 is y=31): lightning is never an even glow
RIB = [CORE, VIOLET, VEIN, VIOLET, CORE, VIOLET, VEIN, VIOLET, VEIN, VIOLET, VEIN, VIOLET]

# which tile cells a carved blade piece does NOT have: the leaf shape (widest at the root, then a long taper)
BASE_CARVE = {(0, 5), (4, 5)}   # 5 wide, narrowing to 3 at the collar
MID_CARVE = set()
TIP_CARVE = set()


def blade_tile(w, h, carve, veins, corners=None):
    t = Tile(w, h)
    cells = [(x, y) for y in range(h) for x in range(w) if (x, y) not in carve]
    counts = grained(t, cells)
    for (x, y) in cells:
        # bevel: lit on the top left, dark on the bottom right
        up_clear = (x, y - 1) in carve or y == 0
        left_clear = (x - 1, y) in carve or x == 0
        down_clear = (x, y + 1) in carve or y == h - 1
        right_clear = (x + 1, y) in carve or x == w - 1
        if (left_clear or up_clear) and not (down_clear or right_clear):
            t.set(x, y, GRAIN)
        elif down_clear or right_clear:
            t.set(x, y, RIM if (x, y) not in veins else veins[(x, y)])
    for (x, y), c in veins.items():
        assert (x, y) not in carve, "a vein on a carved cell"
        t.set(x, y, c)
    for (x, y) in carve:
        t.set(x, y, None)
    return t, counts


def paint_atlas():
    atlas = Image.new("RGBA", (64, 64), CLEAR)
    grain_counts = []

    def put(name, tile):
        x, y, w, h = REGIONS[name]
        assert (tile.w, tile.h) == (w, h), name
        atlas.paste(tile.im, (x, y))

    # --- blade
    t, c = blade_tile(5, 6, BASE_CARVE, BASE_VEINS)
    put("blade_base", t); grain_counts.append(c)
    t, c = blade_tile(4, 5, MID_CARVE, MID_VEINS)
    put("blade_mid", t); grain_counts.append(c)
    t, c = blade_tile(2, 2, TIP_CARVE, TIP_VEINS)
    put("blade_tip", t); grain_counts.append(c)
    t = Tile(1, 1); t.set(0, 0, TEAR)
    put("point", t)
    # the horns: a crescent each, the tip curling up and out (3x3, mirrored)
    horn = [(0, 0), (0, 1), (1, 1), (1, 2), (2, 2)]
    for name, mirror in (("horn_l", False), ("horn_r", True)):
        t = Tile(3, 3)
        cells = [((2 - x) if mirror else x, y) for (x, y) in horn]
        counts = grained(t, cells)
        for (x, y) in cells:
            t.set(x, y, GRAIN if (x, y) in {(cells[0][0], 0), (cells[1][0], 1)} else OBS)
        t.set(cells[0][0], 0, VIOLET)                                   # the glowing tip of the horn
        for x in range(3):
            for y in range(3):
                if (x, y) not in cells:
                    t.set(x, y, None)
        put(name, t)
    t = Tile(1, 6); [t.set(0, y, GRAIN if y % 3 else OBS) for y in range(6)]
    put("edge_w", t)
    t = Tile(1, 6); [t.set(0, y, RIM if y % 3 else OBS) for y in range(6)]
    put("edge_e", t)
    # the 1 px end caps of the blade pieces: lit on top, shaded below, never one flat colour
    t = Tile(5, 1); [t.set(x, 0, OBS if x % 2 else GRAIN) for x in range(5)]
    put("cap_top", t)
    t = Tile(5, 1); [t.set(x, 0, OBS if x == 2 else RIM) for x in range(5)]
    put("cap_bottom", t)

    # --- the vein: rib faces and floating chips
    t = Tile(1, 12)
    for y, c in enumerate(RIB):
        t.set(0, y, c)
    put("vein_front", t)
    t = Tile(2, 12)
    for y, c in enumerate(RIB):
        t.set(0, y, VEIN if c in (CORE, VIOLET) else c)
        t.set(1, y, VIOLET if c == VEIN else VEIN)
    put("vein_side", t)
    t = Tile(1, 2); t.set(0, 0, CORE); t.set(0, 1, VEIN)
    put("vein_cap", t)
    t = Tile(1, 1); t.set(0, 0, VIOLET)
    put("shard", t)

    # --- haft: a lit column and a shaded one on every face, and a groove that winds round it (a step of 1.5 rows a face)
    t = Tile(8, 19)
    for face in range(4):
        for y in range(19):
            groove = (y + (face * 3) // 2) % 6 == 0
            t.set(face * 2, y, SHAFT_D if groove else SHAFT_L)
            t.set(face * 2 + 1, y, SHAFT_D)
    put("shaft", t)
    t = Tile(2, 2); t.fill(SHAFT_D); t.set(0, 0, SHAFT_L)                # the lit corner, top left
    put("shaft_cap", t)

    # --- grip: a purpur wrap in diagonal rows that runs on round the four faces (12 columns, 4 | 12)
    t = Tile(12, 8)
    for y in range(8):
        for x in range(12):
            k = (x + y) % 4
            t.set(x, y, WRAP_L if k in (0, 1) else WRAP_D if k == 2 else SHAFT_D)
    put("wrap", t)
    t = Tile(3, 3); t.fill(WRAP_D); t.set(1, 1, SHAFT_D)
    put("wrap_cap", t)

    # --- collar band (north 4 | east 2 | south 4 | west 2 columns, 2 rows) and its caps
    t = Tile(12, 2)
    for x in range(12):
        t.set(x, 0, BAND_L); t.set(x, 1, BAND_D)
    for x in (1, 7):                            # rivets on the two wide faces
        t.set(x, 0, BAND_D)
    t.set(2, 1, RIM); t.set(8, 1, RIM)
    put("collar", t)
    t = Tile(4, 2); t.fill(BAND_D); t.set(1, 0, BAND_L)
    put("collar_cap", t)

    # --- pommel: four faces of 3x3, a violet gem set in the end-stone
    t = Tile(12, 3)
    for face in range(4):
        for y in range(3):
            for x in range(3):
                t.set(face * 3 + x, y, BAND_L if (x == 0 or y == 0) else BAND_D)
        t.set(face * 3 + 1, 1, VIOLET)
    put("pommel", t)
    t = Tile(3, 3); t.fill(BAND_D); t.set(1, 1, RIM)
    put("pommel_cap", t)
    return atlas, grain_counts


# ------------------------------------------------------------------ the GUI sprite (32x32)
# A spear on the anti-diagonal, blade top right, drawn by hand as a role map: o = obsidian blade and horns,
# s = haft, w = purpur wrap, b = end-stone collar, p = end-stone pommel. Light is from the top left, so the cells on
# the upper-left side of the axis (x + y < 31) are lit and the ones on the lower-right side are in shadow.
ART = [
    "................................",
    "................................",
    ".............................o..",
    "............................o...",
    "..........................oo....",
    "................o........ooo....",
    "...............o.......oooo.....",
    "..............o.......oooo......",
    ".............oo......ooooo......",
    "............oo.....oooooo.......",
    "............oo....oooooo........",
    "............ooo..oooooo.........",
    ".............oo.ooooooo.........",
    "...............bbooooo..........",
    "..............bbbbooo...........",
    "...............bbbbo......o.....",
    "..............ssbbb......o......",
    "............wsss.b.oo..oo.......",
    "...........wwws....ooooo........",
    "..........wwwww.....ooo.........",
    ".........wwwww..................",
    "........wwwww...................",
    "........swww....................",
    ".......sssw.....................",
    "......sss.......................",
    "....psss........................",
    "...ppps.........................",
    "...pppp.........................",
    "...ppp..........................",
    "................................",
    "................................",
    "................................",
]
POMMEL_GEM = (5, 27)
# hand-listed, in sprite pixels (x, y): the forked lightning down the blade, a centre line and side branches
SPRITE_VEINS = {
    (28, 3): CORE, (27, 4): VIOLET, (26, 5): VIOLET, (26, 6): VEIN, (25, 6): VIOLET, (24, 7): VIOLET, (24, 8): VEIN,
    (23, 8): CORE, (22, 9): VIOLET, (22, 10): VEIN, (21, 10): VIOLET, (20, 11): VEIN, (20, 12): VEIN, (19, 12): VIOLET,
    (18, 13): VEIN,                                       # the centre line, zig-zagging about the axis
    (23, 7): VEIN, (22, 7): VIOLET, (20, 9): VEIN, (19, 9): VIOLET,   # the two branches on the upper side
    (22, 11): VEIN, (25, 7): VEIN, (25, 8): VIOLET,       # and on the lower side
    (16, 5): VIOLET, (26, 15): VIOLET,                    # the glowing tips of the horns
}
SPRITE_TEAR = {(29, 2): TEAR, (22, 12): TEAR}             # the glint at the tip and one spark at the end of a fork


def sprite():
    S = 32
    assert len(ART) == S and all(len(r) == S for r in ART), "the sprite art must be 32 x 32"
    parts = {(x, y): ART[y][x] for y in range(S) for x in range(S) if ART[y][x] != "."}
    body = set(parts)
    im = Image.new("RGBA", (S, S), CLEAR)

    def put(x, y, c):
        im.putpixel((x, y), rgba(c))

    stone = sorted(c for c, p in parts.items() if p == "o")
    # plain obsidian fill, exactly 20 % grain; the lit edge (a clear neighbour above or to the left) is grain too
    for c in stone:
        put(c[0], c[1], OBS)
    n = int(round(len(stone) * GRAIN_SHARE))
    for c in rnd.sample(stone, n):
        put(c[0], c[1], GRAIN)
    for (x, y) in stone:
        if (x - 1, y) not in body or (x, y - 1) not in body:
            put(x, y, GRAIN)
    for (x, y), p in parts.items():
        k, m = x + y, x - y
        if p == "s":
            put(x, y, SHAFT_L if k <= 31 else OBS)
        elif p == "w":
            put(x, y, WRAP_L if ((m + 25) // 2) % 2 == 0 else WRAP_D)
        elif p in "bp":
            put(x, y, BAND_L if k <= 31 else BAND_D)
    put(*POMMEL_GEM, VIOLET)
    for c, col in list(SPRITE_VEINS.items()) + list(SPRITE_TEAR.items()):
        assert c in body and parts[c] == "o", "sprite vein off the blade: %s" % (c,)
        put(c[0], c[1], col)
    # the outline: a 1 px rim on every clear pixel 4-next to the spear
    for (x, y) in body:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            q = (x + dx, y + dy)
            if q not in body:
                assert 0 <= q[0] < S and 0 <= q[1] < S, "the spear touches the edge of the sprite"
                put(q[0], q[1], RIM)
    return im, len(stone), n


# ------------------------------------------------------------------ checks
def colours(im):
    return {im.getpixel((x, y))[:3] for y in range(im.height) for x in range(im.width) if im.getpixel((x, y))[3] == 255}


def check(atlas, sprite_im, grain_counts, sprite_grain):
    problems = []
    for name, im in (("atlas", atlas), ("sprite", sprite_im)):
        for y in range(im.height):
            for x in range(im.width):
                r, g, b, a = im.getpixel((x, y))
                if a not in (0, 255):
                    problems.append("%s: alpha %d at %d,%d" % (name, a, x, y))
                if a == 255 and (r, g, b) not in PALETTE:
                    problems.append("%s: colour %s at %d,%d is not in the palette" % (name, (r, g, b), x, y))
                if a == 0 and (r, g, b) != (0, 0, 0):
                    problems.append("%s: clear pixel with colour at %d,%d" % (name, x, y))
    used = colours(sprite_im)
    if len(used) > 12:
        problems.append("sprite uses %d colours (max 12)" % len(used))
    tear_s = sum(1 for y in range(32) for x in range(32) if sprite_im.getpixel((x, y))[:3] == TEAR and sprite_im.getpixel((x, y))[3] == 255)
    if tear_s != 2:
        problems.append("sprite has %d cyan tear pixels (exactly 2)" % tear_s)
    tear_a = sum(1 for y in range(64) for x in range(64) if atlas.getpixel((x, y))[:3] == TEAR and atlas.getpixel((x, y))[3] == 255)
    if tear_a != 1:
        problems.append("atlas has %d cyan tear pixels (exactly 1: the point)" % tear_a)
    # the outline: every opaque pixel next to clear space (or the image edge) is rim
    for y in range(32):
        for x in range(32):
            if sprite_im.getpixel((x, y))[3] == 255 and sprite_im.getpixel((x, y))[:3] != RIM:
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    q = (x + dx, y + dy)
                    if not (0 <= q[0] < 32 and 0 <= q[1] < 32) or sprite_im.getpixel(q)[3] == 0:
                        problems.append("sprite: no rim outline at %d,%d" % (x, y))
                        break
    # grain 18-22 % of the plain fill, wherever it was laid
    for (n, total) in grain_counts + [(sprite_grain[1], sprite_grain[0])]:
        # literal bounds, not GRAIN_SHARE: a tile too small to hit 18-22 % exactly may be half a cell off
        if not (0.18 <= n / total <= 0.22 or abs(n - total * 0.20) <= 0.5):
            problems.append("grain %d of %d is outside 18-22 %%" % (n, total))
    # every region: inside the atlas, no two overlap, and something is painted in it
    boxes = list(REGIONS.items())
    for i, (n1, (x1, y1, w1, h1)) in enumerate(boxes):
        if x1 < 0 or y1 < 0 or x1 + w1 > 64 or y1 + h1 > 64:
            problems.append("region %s leaves the atlas" % n1)
        if not any(atlas.getpixel((x, y))[3] for x in range(x1, x1 + w1) for y in range(y1, y1 + h1)):
            problems.append("region %s is empty" % n1)
        for (n2, (x2, y2, w2, h2)) in boxes[i + 1:]:
            if x1 < x2 + w2 and x2 < x1 + w1 and y1 < y2 + h2 and y2 < y1 + h1:
                problems.append("regions %s and %s overlap" % (n1, n2))
    return problems


# ------------------------------------------------------------------ the Awakening variants (plan 2 W9)
# Each level lights more of the lightning: a list of (region, (column, row), colour) laid on the finished atlas, cumulative (II adds to I,
# III to II, IV to III). A cell must be plain stone (obsidian, grain or rim) when it is lit, so no two levels ever touch the same cell.
LEVEL_CELLS = {
    2: [("blade_base", (1, 3), VEIN), ("blade_base", (3, 1), VEIN), ("blade_base", (3, 2), VIOLET),
        ("blade_mid", (1, 0), VEIN), ("blade_mid", (2, 3), VEIN), ("blade_mid", (3, 3), VIOLET),
        ("blade_tip", (1, 0), VEIN), ("horn_l", (1, 1), VEIN), ("horn_r", (1, 1), VEIN)],
    3: [("blade_base", (0, 4), VEIN), ("blade_base", (4, 2), VIOLET), ("blade_base", (1, 4), VIOLET),
        ("blade_mid", (0, 1), VEIN), ("blade_mid", (1, 4), VEIN), ("blade_mid", (3, 1), VEIN),
        ("blade_tip", (0, 0), VIOLET), ("horn_l", (1, 2), VIOLET), ("horn_r", (1, 2), VIOLET)],
    4: [("blade_base", (1, 2), VIOLET), ("blade_base", (3, 4), VEIN),
        ("blade_mid", (1, 1), VIOLET), ("blade_mid", (2, 2), VIOLET), ("blade_mid", (0, 2), VEIN),
        ("blade_tip", (1, 1), VEIN), ("horn_l", (0, 1), VEIN), ("horn_r", (2, 1), VEIN)],
}
# the rib and the gems brighten as well: (region, colour that is replaced, colour it becomes)
LEVEL_RECOLOUR = {
    3: [("vein_front", VEIN, VIOLET), ("vein_side", VEIN, VIOLET), ("shard", VIOLET, CORE)],
    4: [("vein_front", VIOLET, CORE), ("vein_side", VIOLET, CORE), ("pommel", VIOLET, CORE)],
}
STONE = {OBS, GRAIN, RIM}


def paint_variants(atlas):
    """{2: image, 3: image, 4: image}: the atlas with the vein lit more at each Awakening level."""
    out = {}
    current = atlas.copy()
    for level in (2, 3, 4):
        for region, (cx, cy), colour in LEVEL_CELLS[level]:
            x0, y0, w, h = REGIONS[region]
            assert 0 <= cx < w and 0 <= cy < h, "variant cell outside %s" % region
            px = current.getpixel((x0 + cx, y0 + cy))
            assert px[3] == 255 and px[:3] in STONE, "variant %d: %s %s is %s, not plain stone" % (level, region, (cx, cy), px)
            current.putpixel((x0 + cx, y0 + cy), rgba(colour))
        for region, old, new in LEVEL_RECOLOUR.get(level, []):
            x0, y0, w, h = REGIONS[region]
            changed = 0
            for y in range(y0, y0 + h):
                for x in range(x0, x0 + w):
                    px = current.getpixel((x, y))
                    if px[3] == 255 and px[:3] == old:
                        current.putpixel((x, y), rgba(new))
                        changed += 1
            assert changed > 0, "variant %d: %s has no %s to brighten" % (level, region, old)
        out[level] = current.copy()
    return out


def lit_count(im):
    """How many opaque pixels glow (vein, violet or core): the measure of how awake the spear looks."""
    return sum(1 for y in range(im.height) for x in range(im.width)
               if im.getpixel((x, y))[3] == 255 and im.getpixel((x, y))[:3] in (VEIN, VIOLET, CORE))


def check_variants(atlas, variants):
    problems = []
    last = lit_count(atlas)
    for level, im in sorted(variants.items()):
        for y in range(64):
            for x in range(64):
                a = atlas.getpixel((x, y))[3]
                r, g, b, al = im.getpixel((x, y))
                if al != a:
                    problems.append("variant %d: alpha differs from the atlas at %d,%d" % (level, x, y))
                if al == 255 and (r, g, b) not in PALETTE:
                    problems.append("variant %d: colour %s at %d,%d is not in the palette" % (level, (r, g, b), x, y))
        now = lit_count(im)
        if now <= last:
            problems.append("variant %d lights %d pixels, not more than the one before (%d)" % (level, now, last))
        last = now
        tear = sum(1 for y in range(64) for x in range(64) if im.getpixel((x, y))[:3] == TEAR and im.getpixel((x, y))[3] == 255)
        if tear != 1:
            problems.append("variant %d has %d cyan tear pixels (exactly 1: the point)" % (level, tear))
    return problems


def sheet(atlas, sprite_im):
    k = 8
    panels = []
    for bg in ((110, 110, 118, 255), (0, 0, 0, 255)):
        row = Image.new("RGBA", (64 * k + 4 + 32 * k, 64 * k), bg)
        a = atlas.resize((64 * k, 64 * k), Image.NEAREST)
        row.alpha_composite(a, (0, 0))
        row.alpha_composite(sprite_im.resize((32 * k, 32 * k), Image.NEAREST), (64 * k + 4, 0))
        panels.append(row)
    out = Image.new("RGBA", (panels[0].width, panels[0].height * 2 + 8), (40, 40, 44, 255))
    out.paste(panels[0], (0, 0))
    out.paste(panels[1], (0, panels[0].height + 8))
    return out


def variant_sheet(atlas, variants):
    """The four atlases side by side at 8x on black (Awakening I to IV), for the reviewer."""
    k = 8
    out = Image.new("RGBA", (4 * 64 * k + 3 * 8, 64 * k), (0, 0, 0, 255))
    for i, im in enumerate([atlas] + [variants[l] for l in (2, 3, 4)]):
        out.alpha_composite(im.resize((64 * k, 64 * k), Image.NEAREST), (i * (64 * k + 8), 0))
    return out


def main():
    atlas, grain_counts = paint_atlas()
    sprite_im, blade_n, grain_n = sprite()
    problems = check(atlas, sprite_im, grain_counts, (blade_n, grain_n))
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    variants = paint_variants(atlas)
    problems = check_variants(atlas, variants)
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    os.makedirs(OUT, exist_ok=True)
    os.makedirs(PREVIEW, exist_ok=True)
    for level, im in variants.items():
        im.save(os.path.join(OUT, "titan_spear_model_a%d.png" % level))
    variant_sheet(atlas, variants).save(os.path.join(PREVIEW, "titan_spear_variants.png"))
    atlas.save(os.path.join(OUT, "titan_spear_model.png"))
    sprite_im.save(os.path.join(OUT, "titan_spear.png"))
    with open(os.path.join(PREVIEW, "titan_spear_regions.json"), "w", encoding="utf-8") as f:
        json.dump({"size": [64, 64], "regions": {k: list(v) for k, v in REGIONS.items()}}, f, indent=1)
    sheet(atlas, sprite_im).save(os.path.join(PREVIEW, "titan_spear_sheet.png"))
    print("ok: titan_spear_model.png (+ Awakening variants a2-a4, lit %s), titan_spear.png, regions and contact sheet; sprite colours=%d"
          % ("/".join(str(lit_count(variants[l])) for l in (2, 3, 4)), len(colours(sprite_im))))
    return 0


if __name__ == "__main__":
    sys.exit(main())
