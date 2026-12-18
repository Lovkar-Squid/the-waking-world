"""The sigil screen's and the sigil ritual's textures (sigil plan 5.3, 5.4 and 7, chunk W11): the screen, its sockets and slots, the
element glyph sheets, the ritual circle, the motes and ground decals of the six elements, the Sand sheet and the shatter ring, all
painted from code with numpy + Pillow and fixed seeds.

    python -P tools/textures/sigil_fx.py [--out DIR] [--no-write] [--shots DIR]

(-P, not -I: Pillow and numpy live in the user site-packages.) Writes 21 PNGs (and six smooth twins) under
resources/assets/wakingworld/textures/{gui/sigil,fx/spear/sigil,item}/ after asserting every one of them, and always the review sheet
tools/out/sigil_fx_sheet.png (every asset, pixel and smooth side by side where there are two). --shots DIR also writes the look sheets
that stand in for a look at the game (the screen's three states laid out from the same numbers the client uses, the rite's frames,
the elements' motes and decals as GIFs, and the bind panel for all six elements in the game's own font, read from libs/mc-extra.jar
when it is there); the committed copies live in docs/screenshots/sigils/. Edit this script, not the PNGs
(BUILDING.md); every asset stays `draft` until the owner's look review.

The six glyphs are not drawn here: tools/textures/sigil_glyphs.py is their one source (the altar's carved band and the screen's glyph
sheets are the same shapes). The sheets glyphs_8 / glyphs_16 / glyphs_32 are the glyphs' raster at 8, 16 and 32 px, painted in the
element's 8-step ramp, so what a texture shows is asserted to be what sigil_glyphs.raster says.

The look (owner answer of 18 Dec 2026): the glows are PIXEL, hard 16-px-style art like the round-2 set. Everything here is binary alpha
and ramp-quantised; the two soft things (spiral_ribbon and dust_sheet) and the four element rims (rim_ribbon, rim_tear, rim_ring, rim_hook:
the outer rims of round 2's violet cores, W11R) also ship a `_smooth` twin that the client picks when `spearSmoothGlow` is on, the way the
round-2 glows do (default off). World effects are greyscale (r = g = b), tinted additively by the
renderer with the element's colour; the screen's glyphs and sockets carry the element's own ramp.

Layout of the screen (352x224, read by client/spear/SigilScreen and by the look sheet): frame 4 px; the stage (12, 12) 120x160 holds the
plinth (64x64, centred at (72, 92)) and the six sockets (24x24) on a hexagon of radius 52 round it in the altar's cup order (30, 90, ...
degrees, y down); the five ability rows are (140, 14 + 32 i) 200x28, each with the icon at +4, the name at +34 and two slots (18x18) at
+150 and +172; the status line is (12, 180) 328x32.
"""
import argparse
import colorsys
import hashlib
import io
import json
import math
import os
import sys
import zipfile

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import sigil_glyphs as glyphs  # noqa: E402  (one source for the six shapes, with the IoU rule)
import sigilaltar as altar  # noqa: E402  (the altar's own top: the plinth is drawn from the same cups)
import spear_fx as fx  # noqa: E402  (the round-2 palette and helpers: one look)

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
TEX = os.path.join(ROOT, "resources", "assets", "wakingworld", "textures")
PREVIEW = os.path.join(ROOT, "tools", "out")

LANDS = glyphs.LANDS
NAMES = [glyphs.ELEMENTS[l] for l in LANDS]
VOID, INDIGO, VIOLET, TITAN, LILAC, WHITE = fx.VOID, fx.INDIGO, fx.VIOLET, fx.TITAN, fx.LILAC, fx.WHITE
GRID = fx.grid
DASH_TEAL = fx.TEAL


# ------------------------------------------------------------------ the palettes
def _scaled(c, t):
    """The colour at brightness t (0..1) on its way up from the void: hue kept, a breath of the void's own indigo in the dark."""
    return tuple(int(round(VOID[i] * (1.0 - t) * 0.5 + c[i] * t)) for i in range(3))


def ramp(land):
    """The element's 8-step ramp, void to near white: step 5 is its Rites colour exactly."""
    c = glyphs.rgb(land)
    return [VOID, _scaled(c, 0.16), _scaled(c, 0.32), _scaled(c, 0.50), _scaled(c, 0.72), c, fx.mix(c, WHITE, 0.45), fx.mix(c, WHITE, 0.86)]


RAMPS = {l: ramp(l) for l in LANDS}
# greyscale for the world's effects (tinted by the renderer): eight steps, hot at the top
GREY = [28, 62, 96, 130, 164, 198, 228, 255]


def hue_deg(rgb):
    h, s, v = colorsys.rgb_to_hsv(*[x / 255.0 for x in rgb])
    return h * 360.0, s, v


def lab(rgb):
    r, g, b = [x / 255.0 for x in rgb]
    f = lambda u: ((u + 0.055) / 1.055) ** 2.4 if u > 0.04045 else u / 12.92
    r, g, b = f(r), f(g), f(b)
    x = (0.4124 * r + 0.3576 * g + 0.1805 * b) / 0.95047
    y = 0.2126 * r + 0.7152 * g + 0.0722 * b
    z = (0.0193 * r + 0.1192 * g + 0.9505 * b) / 1.08883
    h = lambda t: t ** (1 / 3) if t > 0.008856 else 7.787 * t + 16 / 116
    return (116 * h(y) - 16, 500 * (h(x) - h(y)), 200 * (h(y) - h(z)))


def delta_e(a, b):
    return math.dist(lab(a), lab(b))


# ------------------------------------------------------------------ painting helpers
class Out:
    def __init__(self):
        self.img = {}
        self.spec = {}

    def add(self, name, im, **spec):
        self.img[name] = im
        self.spec[name] = spec


def rgba_from(idx_rgb, alpha):
    """An (h, w, 3) uint8 array and an (h, w) alpha (0/255) -> RGBA with no colour under the transparent pixels."""
    rgb = np.array(idx_rgb, dtype=np.uint8)
    a = np.asarray(alpha).astype(np.uint8)
    rgb[a == 0] = 0
    return Image.fromarray(np.dstack([rgb, a[..., None]]).astype(np.uint8), "RGBA")


def grey_img(idx, alpha):
    """Greyscale pixel art: idx 0..7 into GREY (r = g = b), alpha 0 or 255."""
    g = np.array(GREY, dtype=np.uint8)[np.clip(np.asarray(idx), 0, 7)]
    return rgba_from(np.dstack([g, g, g]), alpha)


def grey_smooth(h, a):
    """The smooth flavour of a grey effect: continuous grey and continuous alpha."""
    h = np.clip(np.asarray(h, dtype=float), 0, 1)
    g = np.round(np.interp(h, np.linspace(0, 1, 8), GREY)).astype(np.uint8)
    al = np.round(np.clip(a, 0, 1) * 255).astype(np.uint8)
    return rgba_from(np.dstack([g, g, g]), al)


def poly_mask(size, polys, ss=8, rot=0.0, centre=None):
    """A boolean size x size mask of polygons (pixel coordinates), painted at ss x and pooled at half; later polygons given as
    ('cut', pts) are taken out again."""
    big = size * ss
    im = Image.new("L", (big, big), 0)
    d = ImageDraw.Draw(im)
    cx, cy = centre if centre else (size / 2.0, size / 2.0)
    c, s = math.cos(rot), math.sin(rot)
    for p in polys:
        value = 255
        if p and p[0] == "cut":
            value, p = 0, p[1]
        pts = []
        for x, y in p:
            x, y = x - cx, y - cy
            pts.append(((x * c - y * s + cx) * ss, (y * c + x * s + cy) * ss))
        d.polygon(pts, fill=value)
    a = np.asarray(im, dtype=np.float32).reshape(size, ss, size, ss).mean(axis=(1, 3)) / 255.0
    return a >= 0.5


def shade(mask, lo, mid, hi, reach=2.2):
    """Index per pixel of a shape lit from the top left: the body `mid`, the lit edge `hi`, the shaded edge `lo` (-1 outside)."""
    lit, d = fx.edge_light(mask, reach)
    idx = np.full(mask.shape, mid)
    idx = np.where(lit > 0.35, hi, idx)
    idx = np.where(lit < -0.30, lo, idx)
    return np.where(mask, idx, -1)


def seg_mask(x, y, p, q, half):
    d, _ = fx.seg_field(x, y, p, q)
    return d <= half


# ------------------------------------------------------------------ the glyph sheets
def glyph_sheet(size):
    """The six glyphs in a row, each as sigil_glyphs.raster(land, size), in its element's ramp: the body one step below the
    colour's lit edge, a shaded underside, the whole glyph readable on the dark screen."""
    out = np.zeros((size, size * 6, 3), dtype=np.uint8)
    alpha = np.zeros((size, size * 6), dtype=np.uint8)
    for i, land in enumerate(LANDS):
        mask = glyphs.raster(land, size)
        reach = 1.0 if size <= 8 else 2.0 if size <= 16 else 3.2
        idx = shade(mask, 4, 5, 7 if size >= 16 else 6, reach)
        cols = np.array(RAMPS[land], dtype=np.uint8)
        block = cols[np.clip(idx, 0, 7)]
        out[:, i * size:(i + 1) * size] = block
        alpha[:, i * size:(i + 1) * size] = np.where(mask, 255, 0)
    return rgba_from(out, alpha)


# ------------------------------------------------------------------ the screen
FRAME_W, FRAME_H = 352, 224
STAGE = (12, 12, 120, 160)
STAGE_CENTRE = (72, 92)
SOCKET_RADIUS = 52
ROWS = [(140, 14 + 32 * i, 200, 28) for i in range(5)]
STATUS = (12, 180, 328, 32)


def socket_centres():
    """The six sockets' centres in the altar's cup order (30, 90, ... degrees, y down), relative to the screen."""
    out = []
    for i in range(6):
        a = math.radians(30 + 60 * i)
        out.append((STAGE_CENTRE[0] + SOCKET_RADIUS * math.cos(a), STAGE_CENTRE[1] + SOCKET_RADIUS * math.sin(a)))
    return out


def _well(idx, rect, depth=1, fill=1, rim=3):
    """A sunken panel: a dark fill, a lit lower and right rim and a shaded upper and left one (light from the top left), ramp steps."""
    x, y, w, h = rect
    idx[y:y + h, x:x + w] = fill
    idx[y:y + h, x] = 0
    idx[y, x:x + w] = 0
    idx[y + h - 1, x:x + w] = rim
    idx[y:y + h, x + w - 1] = rim
    if depth > 1:
        idx[y + 1:y + h - 1, x + 1] = 0
        idx[y + 1, x + 1:x + w - 1] = 0


def frame_image():
    """352x224: the dark void glass of the round-2 palette with a violet rim, the stage, five rows and the status line as wells."""
    x, y = GRID(FRAME_W, FRAME_H)
    n = fx.warped(x / FRAME_W * 22, y / FRAME_H * 14, 22, 14, 211, warp=0.5, octaves=3)
    idx = np.where(n > 0.52, 1, 0)                                      # 0 (void) and 1 (the first step): a fine void glass
    idx = np.where((fx.bayer(FRAME_W, FRAME_H) < 0.22) & (n > 0.60), 2, idx)
    # the rim: a 1 px lilac line at the very edge, then violet, indigo and the grain
    idx[0, :] = 5
    idx[-1, :] = 5
    idx[:, 0] = 5
    idx[:, -1] = 5
    idx[1, 1:-1] = 4
    idx[-2, 1:-1] = 3
    idx[1:-1, 1] = 4
    idx[1:-1, -2] = 3
    idx[2, 2:-2] = 2
    idx[-3, 2:-2] = 2
    idx[2:-2, 2] = 2
    idx[2:-2, -3] = 2
    for cx, cy in ((3, 3), (FRAME_W - 4, 3), (3, FRAME_H - 4), (FRAME_W - 4, FRAME_H - 4)):      # corner studs
        idx[cy - 1:cy + 2, cx - 1:cx + 2] = 6
        idx[cy, cx] = 7
    # the stage, the rows, the status line
    _well(idx, STAGE, depth=2, fill=0, rim=3)
    for r in ROWS:
        _well(idx, r, depth=2, fill=1, rim=3)
    _well(idx, STATUS, depth=2, fill=0, rim=3)
    # the stage's own floor: a faint ring on the ground the plinth stands on, a hexagon through the six sockets (the altar's ring)
    sx, sy = STAGE_CENTRE
    yy, xx = np.mgrid[0:FRAME_H, 0:FRAME_W]
    r = np.hypot(xx + 0.5 - sx, yy + 0.5 - sy)
    inside = np.zeros((FRAME_H, FRAME_W), dtype=bool)
    sx0, sy0, sw, sh = STAGE
    inside[sy0 + 2:sy0 + sh - 2, sx0 + 2:sx0 + sw - 2] = True
    ring = (np.abs(r - SOCKET_RADIUS) <= 0.5) & inside
    idx = np.where(ring, 2, idx)
    ring2 = (np.abs(r - 40) <= 0.5) & inside & (fx.bayer(FRAME_W, FRAME_H) < 0.5)
    idx = np.where(ring2, 2, idx)
    pts = socket_centres()
    for i in range(6):                                    # the hexagon's sides between neighbouring sockets
        d, _ = fx.seg_field(xx + 0.5, yy + 0.5, pts[i], pts[(i + 1) % 6])
        idx = np.where((d <= 0.5) & inside, 2, idx)
    rgb = np.array(fx.RAMP, dtype=np.uint8)[np.clip(idx, 0, 7)]
    return rgba_from(rgb, np.full((FRAME_H, FRAME_W), 255))


def confirm_image():
    """160x64: the bind panel, a raised plate with the violet rim and a recess for the hold bar's track."""
    w, h = 160, 64
    x, y = GRID(w, h)
    n = fx.warped(x / w * 12, y / h * 5, 12, 5, 17, warp=0.5, octaves=3)
    idx = np.where(n > 0.52, 1, 0)
    idx[:2, :] = 5
    idx[-2:, :] = 3
    idx[:, :2] = 5
    idx[:, -2:] = 3
    idx[0, :] = 6
    idx[:, 0] = 6
    idx[2, 2:-2] = 4
    idx[2:-2, 2] = 4
    idx[-3, 2:-2] = 2
    idx[2:-2, -3] = 2
    for cx, cy in ((4, 4), (w - 5, 4), (4, h - 5), (w - 5, h - 5)):
        idx[cy - 1:cy + 1, cx - 1:cx + 1] = 6
    # the hold bar's seat: a dark slot 84x10 below the middle
    _well(idx, (38, 49, 84, 10), depth=1, fill=0, rim=3)
    rgb = np.array(fx.RAMP, dtype=np.uint8)[np.clip(idx, 0, 7)]
    return rgba_from(rgb, np.full((h, w), 255))


GREY_TINTABLE = [28, 62, 96, 130, 164, 198, 228, 255]


def _grey_rgb(idx):
    g = np.array(GREY, dtype=np.uint8)[np.clip(np.asarray(idx).astype(int), 0, 7)]
    return np.dstack([g, g, g])


def socket_image():
    """96x24: four 24x24 cells in a row: empty (dark, in the screen's own palette), carried (a half-lit ring, grey, tinted by the
    client), bound (a full ring and a lit floor, grey, tinted), focused (a white-lilac frame round it, for the keyboard and the
    mouse)."""
    cells = []
    for k in range(4):
        x, y = GRID(24, 24)
        r = np.hypot(x - 12, y - 12)
        d = np.maximum(np.abs(x - 12), np.abs(y - 12))          # a square-ish octagon: cut corners
        octo = (d <= 11.5) & ((np.abs(x - 12) + np.abs(y - 12)) <= 16.5)
        rim = octo & ((d > 10.5) | ((np.abs(x - 12) + np.abs(y - 12)) > 15.5))
        inner = octo & ~rim
        if k == 0:
            idx = np.full((24, 24), 1)
            idx = np.where(inner & (r < 9.5) & (fx.bayer(24, 24) < 0.18), 0, idx)
            idx = np.where(rim, 3, idx)
            idx = np.where(rim & (x + y < 22), 4, idx)
            rgb = np.array(fx.RAMP, dtype=np.uint8)[idx]
        elif k == 1:
            lit = (np.abs(r - 8.6) <= 0.9) & (fx.bayer(24, 24) < 0.62)
            idx = np.full((24, 24), 1)
            idx = np.where(inner, 1, idx)
            idx = np.where(lit, 4, idx)
            idx = np.where(rim, 3, idx)
            rgb = _grey_rgb(np.where(octo, np.maximum(idx - 0, 0), 0))
            rgb = np.where(octo[..., None], rgb, 0)
        elif k == 2:
            idx = np.where(inner, np.clip(np.floor(5 - r / 3.2), 1, 4), 1)
            idx = np.where(np.abs(r - 8.6) <= 0.9, 6, idx)
            idx = np.where(rim, 5, idx)
            idx = np.where(rim & (x + y < 22), 7, idx)
            rgb = _grey_rgb(np.where(octo, idx, 0))
            rgb = np.where(octo[..., None], rgb, 0)
        else:
            outer = (np.maximum(np.abs(x - 12), np.abs(y - 12)) <= 11.5) & ((np.abs(x - 12) + np.abs(y - 12)) <= 16.5)
            innerm = (np.maximum(np.abs(x - 12), np.abs(y - 12)) <= 9.5) & ((np.abs(x - 12) + np.abs(y - 12)) <= 14.0)
            frame = outer & ~innerm
            rgb = np.zeros((24, 24, 3), dtype=np.uint8)
            rgb[frame] = np.array(LILAC, dtype=np.uint8)
            rgb[frame & ((x + y) % 2 == 0)] = np.array(WHITE, dtype=np.uint8)
            octo = frame
        cells.append(rgba_from(rgb.astype(np.uint8), np.where(octo, 255, 0)))
    sheet = Image.new("RGBA", (96, 24), (0, 0, 0, 0))
    for k, c in enumerate(cells):
        sheet.paste(c, (24 * k, 0))
    return sheet


def slot_image():
    """72x18: four 18x18 cells: empty well, the well under the pointer (violet rim), filled (a lit floor, grey, tinted), locked."""
    cells = []
    for k in range(4):
        x, y = GRID(18, 18)
        edge = np.maximum(np.abs(x - 9), np.abs(y - 9))
        box = edge <= 8.5
        rim = box & (edge > 7.5)
        idx = np.full((18, 18), 1)
        idx = np.where(rim, 3, idx)
        idx = np.where(rim & ((x < 9) | (y < 9)), 0, idx)
        if k == 0:
            rgb = np.array(fx.RAMP, dtype=np.uint8)[idx]
        elif k == 1:
            idx = np.where(rim, 6, np.where(box, 1, 0))
            idx = np.where(box & ~rim & (edge > 6.5), 4, idx)
            rgb = np.array(fx.RAMP, dtype=np.uint8)[idx]
        elif k == 2:
            r = np.hypot(x - 9, y - 9)
            idx2 = np.where(box, np.clip(np.floor(5 - r / 2.1), 1, 4), 0)
            idx2 = np.where(rim, 5, idx2)
            rgb = _grey_rgb(idx2)
            rgb = np.where(box[..., None], rgb, 0)
        else:
            hatch = box & ~rim & (((x + y) % 4) == 0)
            idx = np.where(hatch, 2, idx)
            rgb = np.array(fx.RAMP, dtype=np.uint8)[idx]
        cells.append(rgba_from(rgb.astype(np.uint8), np.where(box, 255, 0)))
    sheet = Image.new("RGBA", (72, 18), (0, 0, 0, 0))
    for k, c in enumerate(cells):
        sheet.paste(c, (18 * k, 0))
    return sheet


def spear_plinth():
    """64x64: the altar's top seen from above at 4x: a chamfered slab, the six cup seats on the altar's ring (the same cups as the
    block's top), the cradle's two prongs and the chest-sigil diamond between them. It turns slowly on the screen."""
    s = 64
    idx = np.full((s, s), -1)
    x, y = GRID(s, s)
    slab = (np.abs(x - 32) <= 28) & (np.abs(y - 32) <= 28) & ((np.abs(x - 32) + np.abs(y - 32)) <= 49)
    n = fx.warped(x / s * 6, y / s * 6, 6, 6, 29, warp=0.7, octaves=3)
    body = np.clip(np.floor(1 + n * 2.4), 1, 2).astype(int)
    idx = np.where(slab, body, -1)
    edge = slab & ((np.abs(x - 32) > 26) | (np.abs(y - 32) > 26) | ((np.abs(x - 32) + np.abs(y - 32)) > 47))
    idx = np.where(edge, 0, idx)
    lit = edge & ((x + y) < 64)
    idx = np.where(lit, 4, idx)
    inset = slab & ~edge & ((np.abs(x - 32) > 24) | (np.abs(y - 32) > 24))
    idx = np.where(inset & ((x + y) < 64), 3, np.where(inset, 0, idx))
    # the cups: 2x2 model pixels at 4x, a seat round each; the model's centre is (8, 8), the plinth's (32, 32)
    seats = np.zeros((s, s), dtype=bool)
    cups = np.zeros((s, s), dtype=bool)
    for land, cx, cz in altar.cup_positions():
        x0, y0 = int((cx - 8) * 4 + 32), int((cz - 8) * 4 + 32)
        seats[max(0, y0 - 4):y0 + 12, max(0, x0 - 4):x0 + 12] = True
        cups[y0:y0 + 8, x0:x0 + 8] = True
    idx = np.where(seats, 0, idx)
    idx = np.where(cups, 1, idx)
    for land, cx, cz in altar.cup_positions():             # a tick of the element's colour at each cup's outer edge, for the eye
        x0, y0 = int((cx - 8) * 4 + 32), int((cz - 8) * 4 + 32)
        idx[y0 + 3:y0 + 5, x0 + 3:x0 + 5] = 2
    for px, pz in altar.PRONGS:
        x0, y0 = int((px - 8) * 4 + 32), int((pz - 8) * 4 + 32)
        idx[y0:y0 + 8, x0:x0 + 8] = 1
        idx[y0:y0 + 2, x0:x0 + 8] = 4
        idx[y0:y0 + 8, x0:x0 + 2] = 4
    # the chest-sigil diamond between the prongs, with its falling line
    d = np.abs(x - 32) + np.abs(y - 30)
    idx = np.where(slab & (d <= 11.6), 0, idx)
    idx = np.where(slab & (d <= 9.6), 4, idx)
    idx = np.where(slab & (d <= 7.0), 2, idx)
    idx[28:32, 30:34] = 5
    idx[41:52, 30:34] = 4
    rgb = np.array(fx.RAMP, dtype=np.uint8)[np.clip(idx, 0, 7)]
    return rgba_from(rgb, np.where(idx >= 0, 255, 0))


def thread_image():
    """4x16, tiles in V: a spark thread, a bright spine two pixels wide that swells and dims along its length, an odd mote beside it
    (grey, tinted by the element's colour at draw time). The pattern repeats exactly every 16 rows."""
    w, h = 4, 16
    idx = np.zeros((h, w), dtype=int)
    alpha = np.zeros((h, w), dtype=int)
    for yy in range(h):
        swell = 0.5 + 0.5 * math.sin(2 * math.pi * yy / h)
        k = int(round(3 + 4 * swell))
        for xx in (1, 2):
            idx[yy, xx] = k - (1 if xx == 2 else 0)
            alpha[yy, xx] = 255
    for yy, xx, k in ((3, 0, 3), (9, 3, 4), (13, 0, 2), (6, 3, 2)):
        idx[yy, xx] = k
        alpha[yy, xx] = 255
    return grey_img(idx, alpha)


def hold_bar():
    """80x6: the bar of the bind panel's hold, bright lilac with a lit top row and a dark underside; the client draws the track dim
    and the filled part at full."""
    w, h = 80, 6
    idx = np.full((h, w), 5)
    idx[0, :] = 0
    idx[-1, :] = 0
    idx[:, 0] = 0
    idx[:, -1] = 0
    idx[1, 1:-1] = 7
    idx[2, 1:-1] = 6
    idx[3, 1:-1] = 5
    idx[4, 1:-1] = 4
    xs = np.arange(w)
    idx[2:4, :] = np.where((xs % 8 == 7)[None, :], idx[2:4, :] - 1, idx[2:4, :])      # a soft tick every 8 px
    rgb = np.array(fx.RAMP, dtype=np.uint8)[np.clip(idx, 0, 7)]
    rgb[0, :] = np.array(fx.RAMP[0])
    return rgba_from(rgb, np.full((h, w), 255))


# ------------------------------------------------------------------ the ritual circle
RING_SIZE = 256
RING_STATION_R = 92.0
STATION_RADIUS = 17.0


def station_points():
    """The six glyph stations of the ring decal in texture pixels (u, v), in the altar's cup order, at the cup's angle."""
    out = []
    for i in range(6):
        a = math.radians(30 + 60 * i)
        out.append((128.0 + RING_STATION_R * math.cos(a), 128.0 + RING_STATION_R * math.sin(a)))
    return out


def sigil_ring():
    """256x256 (a 5-block decal): an outer double ring with tick marks, an inner ring, the hexagram that joins alternate stations, six
    empty stations (a rim and a dark seat for the glyph) at the cups' angles, and a small hub. Greyscale, additive."""
    s = RING_SIZE
    x, y = GRID(s, s)
    cx = cy = 128.0
    r = np.hypot(x - cx, y - cy)
    th = np.arctan2(y - cy, x - cx)
    idx = np.full((s, s), -1)

    def paint(mask, k):
        nonlocal idx
        idx = np.where(mask, k, idx)

    paint(np.abs(r - 125) <= 1.2, 5)
    paint(np.abs(r - 122) <= 0.6, 3)
    paint(np.abs(r - 66) <= 0.9, 3)
    paint(np.abs(r - 62) <= 0.6, 2)
    for i in range(96):                                                       # tick marks on the outer band
        a = i / 96 * 2 * math.pi
        L = 4.0 if i % 8 == 0 else 2.0
        d, _ = fx.seg_field(x, y, (cx + math.cos(a) * 116, cy + math.sin(a) * 116), (cx + math.cos(a) * (116 + L), cy + math.sin(a) * (116 + L)))
        paint(d <= 0.6, 4 if i % 8 == 0 else 2)
    pts = station_points()
    for i in range(6):                                                        # the hexagram: two triangles through every other station
        d, _ = fx.seg_field(x, y, pts[i], pts[(i + 2) % 6])
        paint(d <= 0.75, 3)
    for i in range(6):                                                        # spokes from the hub to the stations
        d, _ = fx.seg_field(x, y, (cx + math.cos(math.radians(30 + 60 * i)) * 10, cy + math.sin(math.radians(30 + 60 * i)) * 10),
                            (pts[i][0] + (cx - pts[i][0]) * 0.20, pts[i][1] + (cy - pts[i][1]) * 0.20))
        paint(d <= 0.55, 2)
    for px, py in pts:                                                        # a station: a lit rim, a dark seat inside (the glyph lies on it)
        rr = np.hypot(x - px, y - py)
        paint(rr <= STATION_RADIUS + 3.0, 2)
        paint(np.abs(rr - STATION_RADIUS) <= 1.3, 6)
        paint(np.abs(rr - (STATION_RADIUS - 3.2)) <= 0.5, 3)
        paint(rr < STATION_RADIUS - 1.3, 0)
        for k in range(4):                                                    # four studs on the rim's diagonals
            a = math.radians(45 + 90 * k)
            paint(np.hypot(x - (px + math.cos(a) * (STATION_RADIUS + 3.4)), y - (py + math.sin(a) * (STATION_RADIUS + 3.4))) <= 1.3, 5)
    paint(r <= 8.5, 1)
    paint(np.abs(r - 8.5) <= 0.8, 5)
    paint(r <= 3.0, 6)
    paint(r <= 1.2, 7)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


# ------------------------------------------------------------------ spiral ribbon, dust, shatter ring
def spiral_ribbon(mode):
    """64x16, tiles in U: a twisted ribbon: two strands that cross twice along the tile, a dark gap between them and a hot edge.
    The draw path and Sea's arcs use it, scrolled."""
    w, h = 64, 16
    x, y = GRID(w, h)
    t = x / w * 2 * math.pi * 2
    c1 = 8.0 + 4.6 * np.sin(t)
    c2 = 8.0 - 4.6 * np.sin(t)
    d1 = np.abs(y - c1)
    d2 = np.abs(y - c2)
    front1 = np.cos(t) >= 0
    heat = np.zeros((h, w))
    a = np.zeros((h, w))
    # strand brightness: the front strand is the hotter one, each fades towards its own edge; later strands win where they overlap
    for d, front in ((d2, ~front1), (d1, front1)):
        body = np.clip(1.0 - d / 2.2, 0, 1)
        k = np.where(front, 0.60 + 0.40 * body, 0.28 + 0.34 * body)
        heat = np.where(body > 0, k, heat)
        a = np.maximum(a, np.clip(1.25 * np.clip(1.0 - d / 2.6, 0, 1) + (0.0 if mode == "smooth" else 1.0) * (body > 0), 0, 1))
    heat = np.clip(heat + (fx.bayer(w, h) - 0.5) * 0.12, 0, 1)
    if mode == "pixel":
        return grey_img(np.clip(np.floor(heat * 8), 0, 7).astype(int), np.where(a > 0.5, 255, 0))
    return grey_smooth(heat, a)


def dust_frame(k, mode):
    """One 32x32 frame of Sand's low dust sheet: a dithered cloud that spreads (frame 0) and thins out (frame 1), grey."""
    x, y = GRID(32, 32)
    r = np.hypot(x - 16, (y - 17) * 1.35)
    n = fx.warped(x / 32 * 4 + k * 1.3, y / 32 * 4, 4, 4, 70 + k, warp=0.9, octaves=3)
    R = [11.5, 14.5][k]
    body = np.clip(1.0 - r / R, 0, 1) * (0.55 + 0.9 * n)
    thin = [1.0, 0.72][k]
    heat = np.clip(body * thin * 1.35, 0, 1)
    heat = np.clip(heat + (fx.bayer(32, 32) - 0.5) * 0.18, 0, 1)
    if mode == "pixel":
        idx = np.clip(np.floor(heat * 8), 0, 7).astype(int)
        return grey_img(idx, np.where(heat >= 1 / 8, 255, 0))
    return grey_smooth(heat, np.clip(heat * 1.6, 0, 1))


def dust_sheet(mode):
    sheet = Image.new("RGBA", (64, 32), (0, 0, 0, 0))
    for k in range(2):
        sheet.paste(dust_frame(k, mode), (32 * k, 0))
    return sheet


def shatter_ring():
    """64x64: Ice's shatter: a ring of twelve glass shards flying outwards from the middle, each a thin triangle with a lit side
    (grey, additive)."""
    s = 64
    x, y = GRID(s, s)
    idx = np.full((s, s), -1)
    rng = np.random.default_rng(404)
    for i in range(12):
        a = i / 12 * 2 * math.pi + 0.13 * math.sin(i * 2.1)
        r0 = 14 + 5 * rng.random()
        L = 9 + 7 * rng.random()
        wd = 2.6 + 1.6 * rng.random()
        tip = (32 + math.cos(a) * (r0 + L), 32 + math.sin(a) * (r0 + L))
        b1 = (32 + math.cos(a) * r0 - math.sin(a) * wd, 32 + math.sin(a) * r0 + math.cos(a) * wd)
        b2 = (32 + math.cos(a) * r0 + math.sin(a) * wd, 32 + math.sin(a) * r0 - math.cos(a) * wd)
        m = poly_mask(s, [[tip, b1, b2]], ss=6)
        lit, _ = fx.edge_light(m, 2.0)
        col = np.where(lit > 0.2, 7, np.where(lit < -0.2, 3, 5))
        idx = np.where(m, col, idx)
    r = np.hypot(x - 32, y - 32)
    idx = np.where((np.abs(r - 9.5) <= 0.6) & (fx.bayer(s, s) < 0.55), 2, idx)     # the dust of the burst
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


# ------------------------------------------------------------------ motes (rows: the six elements, four frames each)
def mote_frame(row, k):
    """One 16x16 frame of one element's mote: chip, crumb, grain/glint, flake, droplet/bubble, leaf; greyscale."""
    s = 16
    x, y = GRID(s, s)
    idx = np.full((s, s), -1)
    if row == 0:                                         # a chip of rock: an angular fragment tumbling, smaller as it ages
        sc = [1.0, 0.86, 0.7, 0.5][k]
        rot = [0.3, 0.9, 1.5, 2.2][k]
        base = [(8 - 5 * sc, 6.5 - 2 * sc), (8 - 1 * sc, 8 - 5.5 * sc), (8 + 5 * sc, 7 - 1 * sc), (8 + 3 * sc, 8 + 4.5 * sc), (8 - 3.5 * sc, 8 + 4 * sc)]
        m = poly_mask(s, [base], rot=rot, ss=8)
        idx = shade(m, 3, 5, 7)
        if k < 3:
            idx = np.where(m & (np.abs((x - 8) * math.cos(rot) + (y - 8) * math.sin(rot)) < 0.5), 2, idx)   # a hairline crack
    elif row == 1:                                       # a crumb of earth: a clod made of blobs, with a dark speck
        sc = [1.0, 0.85, 0.68, 0.5][k]
        m = np.zeros((s, s), dtype=bool)
        for bx, by, br in ((8, 8, 4.2), (5.6, 9.4, 2.6), (10.6, 6.6, 2.4)):
            m |= np.hypot(x - (8 + (bx - 8) * sc), y - (8 + (by - 8) * sc)) <= br * sc
        idx = shade(m, 3, 4, 6)
        idx = np.where(m & (fx.bayer(s, s) < 0.18), 2, idx)
        idx = np.where(m & (np.hypot(x - 7, y - 9) < 0.8 * sc), 1, idx)
    elif row == 2:                                       # sand: two frames of grains, two of a glint
        if k < 2:
            pts = [(5, 6), (9, 5), (7, 9), (11, 10), (4, 11)] if k == 0 else [(6, 7), (10, 6), (8, 10), (5, 4)]
            for px, py in pts:
                idx[py:py + 2, px:px + 2] = 5
                idx[py, px] = 7
                idx[py + 1, px + 1] = 3
        else:
            L, w = [6.4, 4.0][k - 2], [0.55, 0.45][k - 2]
            for ax, cr in ((np.abs(x - 8), np.abs(y - 8)), (np.abs(y - 8), np.abs(x - 8))):
                arm = (cr <= w * np.clip(1 - ax / L, 0.2, 1) + 0.45) & (ax <= L)
                idx = np.where(arm, np.maximum(idx, np.clip(np.round(7 - ax / L * 4), 3, 7).astype(int)), idx)
            idx = np.where(np.hypot(x - 8, y - 8) < 1.1, 7, idx)
    elif row == 3:                                       # a snowflake: six arms with side branches, turning and thinning
        sc = [1.0, 0.92, 0.84, 0.7][k]
        rot = k * math.radians(15)
        m = np.zeros((s, s), dtype=bool)
        for j in range(6):
            a = rot + j * math.pi / 3
            ex, ey = 8 + math.cos(a) * 6.6 * sc, 8 + math.sin(a) * 6.6 * sc
            m |= seg_mask(x, y, (8, 8), (ex, ey), 0.55)
            bx, by = 8 + math.cos(a) * 3.8 * sc, 8 + math.sin(a) * 3.8 * sc
            for sgn in (-1, 1):
                aa = a + sgn * math.radians(55)
                m |= seg_mask(x, y, (bx, by), (bx + math.cos(aa) * 2.4 * sc, by + math.sin(aa) * 2.4 * sc), 0.5)
        idx = np.where(m, 6, -1)
        idx = np.where(np.hypot(x - 8, y - 8) < 1.3, 7, idx)
    elif row == 4:                                       # sea: two droplets, then two bubbles
        if k < 2:
            sc = [1.0, 0.72][k]
            pts = [(8, 8 - 6 * sc), (8 + 3.6 * sc, 8 + 1.5 * sc), (8, 8 + 5 * sc), (8 - 3.6 * sc, 8 + 1.5 * sc)]
            m = poly_mask(s, [pts], ss=8) | (np.hypot(x - 8, y - (8 + 1.6 * sc)) <= 3.7 * sc)
            idx = shade(m, 3, 5, 6)
            idx = np.where(m & (np.hypot(x - (6.8), y - (8 + 0.2 * sc)) < 0.9 * sc + 0.3), 7, idx)
        else:
            R = [5.4, 3.6][k - 2]
            r = np.hypot(x - 8, y - 8)
            ring = (np.abs(r - R) <= 0.85)
            idx = np.where(ring, 5, -1)
            idx = np.where(ring & (x + y < 16), 6, idx)
            idx = np.where(np.hypot(x - (8 - R * 0.45), y - (8 - R * 0.45)) < 1.0, 7, idx)
    else:                                                # a leaf, tipping over as it falls
        tilt = [-0.5, 0.0, 0.5, 1.05][k]
        sq = [1.0, 0.95, 0.8, 0.55][k]
        pts = [(2.2, 8), (5, 8 - 3.3 * sq), (9.5, 8 - 3.3 * sq), (13.8, 8), (9.5, 8 + 3.3 * sq), (5, 8 + 3.3 * sq)]
        m = poly_mask(s, [pts], rot=tilt, ss=8)
        idx = shade(m, 3, 5, 6)
        rib = seg_mask(x, y, (8 + (2.2 - 8) * math.cos(tilt), 8 + (2.2 - 8) * math.sin(tilt)), (8 + 5.6 * math.cos(tilt), 8 + 5.6 * math.sin(tilt)), 0.45)
        idx = np.where(m & rib, 7, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


def motes():
    sheet = Image.new("RGBA", (64, 96), (0, 0, 0, 0))
    for row in range(6):
        for k in range(4):
            sheet.paste(mote_frame(row, k), (16 * k, 16 * row))
    return sheet


# ------------------------------------------------------------------ decals (six 32x32 cells: root, frost, crack, ripple, dust, vine)
def _walk(rng, p, ang, length, step=1.6, wob=0.3):
    pts = [p]
    for _ in range(int(length / step)):
        ang += (rng.random() - 0.5) * 2 * wob
        p = (p[0] + math.cos(ang) * step, p[1] + math.sin(ang) * step)
        pts.append(p)
    return pts


def decal_root():
    s = 32
    x, y = GRID(s, s)
    rng = np.random.default_rng(501)
    m = np.zeros((s, s), dtype=bool)
    tip = np.zeros((s, s), dtype=bool)
    for j in range(6):
        a0 = j * math.pi / 3 + 0.25
        pts = _walk(rng, (16 + math.cos(a0) * 3, 16 + math.sin(a0) * 3), a0, 12.5, wob=0.35)
        for p, q in zip(pts, pts[1:]):
            m |= seg_mask(x, y, p, q, 0.62)
        mid = pts[len(pts) // 2]
        for sgn in (-1, 1):
            br = _walk(rng, mid, a0 + sgn * 0.8, 5.0, wob=0.4)
            for p, q in zip(br, br[1:]):
                m |= seg_mask(x, y, p, q, 0.5)
        tip |= np.hypot(x - pts[-1][0], y - pts[-1][1]) <= 1.2
    m |= np.hypot(x - 16, y - 16) <= 2.6
    idx = np.where(m, 4, -1)
    idx = np.where(m & (x + y < 32), 5, idx)
    idx = np.where(tip & m, 7, idx)
    idx = np.where(np.hypot(x - 16, y - 16) <= 1.4, 7, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


def decal_frost():
    s = 32
    x, y = GRID(s, s)
    m = np.zeros((s, s), dtype=bool)
    for j in range(6):
        a = j * math.pi / 3
        ex, ey = 16 + math.cos(a) * 14.5, 16 + math.sin(a) * 14.5
        m |= seg_mask(x, y, (16, 16), (ex, ey), 0.6)
        for frac, ln in ((0.35, 4.6), (0.62, 3.4), (0.84, 2.2)):
            bx, by = 16 + math.cos(a) * 14.5 * frac, 16 + math.sin(a) * 14.5 * frac
            for sgn in (-1, 1):
                aa = a + sgn * math.radians(58)
                m |= seg_mask(x, y, (bx, by), (bx + math.cos(aa) * ln, by + math.sin(aa) * ln), 0.5)
    r = np.hypot(x - 16, y - 16)
    ring = (np.abs(r - 8.2) <= 0.5) & (fx.bayer(s, s) < 0.7)
    idx = np.where(m, 5, -1)
    idx = np.where(ring, 3, idx)
    idx = np.where(m & (r < 6), 6, idx)
    idx = np.where(r <= 1.6, 7, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


def decal_crack():
    s = 32
    x, y = GRID(s, s)
    rng = np.random.default_rng(503)
    m = np.zeros((s, s), dtype=bool)
    hot = np.zeros((s, s), dtype=bool)
    for j in range(7):
        a0 = j * 2 * math.pi / 7 + 0.2
        pts = _walk(rng, (16 + math.cos(a0) * 2.5, 16 + math.sin(a0) * 2.5), a0, 13.5, step=1.9, wob=0.55)
        for p, q in zip(pts, pts[1:]):
            m |= seg_mask(x, y, p, q, 0.55)
        hot |= np.hypot(x - pts[1][0], y - pts[1][1]) <= 1.2
        if j % 2 == 0:
            mid = pts[len(pts) // 2]
            br = _walk(rng, mid, a0 + 0.9, 4.5, step=1.7, wob=0.5)
            for p, q in zip(br, br[1:]):
                m |= seg_mask(x, y, p, q, 0.5)
    r = np.hypot(x - 16, y - 16)
    ang = np.arctan2(y - 16, x - 16)
    m |= (np.abs(r - 4.2) <= 0.6) & (np.sin(ang * 5 + 0.7) > -0.15)           # the broken ring round the impact
    idx = np.where(m, 4, -1)
    idx = np.where(m & (r < 9), 6, idx)
    idx = np.where(hot & m, 7, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


def decal_ripple():
    s = 32
    x, y = GRID(s, s)
    r = np.hypot(x - 16, y - 16)
    ang = np.arctan2(y - 16, x - 16)
    idx = np.full((s, s), -1)
    for R, k, gap in ((14.2, 3, 0.6), (10.2, 5, 0.1), (6.2, 6, -0.4), (2.6, 7, -2.0)):
        ring = (np.abs(r - R) <= 0.62) & (np.sin(ang * 3 + R) > gap)
        idx = np.where(ring, k, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


def decal_dust():
    s = 32
    x, y = GRID(s, s)
    r = np.hypot(x - 16, y - 16)
    n = fx.warped(x / s * 5, y / s * 5, 5, 5, 505, warp=0.9, octaves=3)
    band = np.clip(1.0 - np.abs(r - 9.5) / 6.5, 0, 1)
    heat = np.clip(band * (0.5 + 1.0 * n) + (fx.bayer(s, s) - 0.5) * 0.25, 0, 1)
    idx = np.clip(np.floor(heat * 7), 0, 7).astype(int)
    on = (heat >= 0.30) & (r < 15.5)
    return grey_img(np.where(on, idx, 0), np.where(on, 255, 0))


def decal_vine():
    """A vine winding in from the rim to the middle in two turns, five leaves along it and two tendril curls."""
    s = 32
    x, y = GRID(s, s)
    m = np.zeros((s, s), dtype=bool)
    leaf = np.zeros((s, s), dtype=bool)
    prev = None
    pts = []
    for i in range(121):
        t = i / 120
        a = -0.6 + t * 4.0 * math.pi
        R = 14.2 - t * 11.0 + 0.5 * math.sin(t * 20.0)
        pts.append((16 + math.cos(a) * R, 16 + math.sin(a) * R, a))
    for p, q in zip(pts, pts[1:]):
        m |= seg_mask(x, y, p[:2], q[:2], 0.6)
    for j, i in enumerate((14, 36, 58, 80, 102)):
        px, py, a = pts[i]
        side = 1 if j % 2 == 0 else -1
        la = a + side * (math.pi / 2 + 0.3)
        lm = poly_mask(s, [[(px, py), (px + math.cos(la - 0.5) * 3.2, py + math.sin(la - 0.5) * 3.2), (px + math.cos(la) * 5.4, py + math.sin(la) * 5.4),
                            (px + math.cos(la + 0.5) * 3.2, py + math.sin(la + 0.5) * 3.2)]], ss=8)
        leaf |= lm
    r = np.hypot(x - 16, y - 16)
    idx = np.where(m, 4, -1)
    idx = np.where(leaf, 6, idx)
    idx = np.where(leaf & (x + y < 32), 7, idx)
    idx = np.where(r <= 1.5, 7, idx)
    return grey_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


# which decal cell each element lays, in Rites.LANDS order: Stone crack, Earth root, Sand dust, Ice frost, Sea ripple, Grove vine
# (client/spear/ElementFx.DECAL_CELL holds the same table)
DECAL_CELL = (2, 0, 4, 1, 3, 5)


def decals():
    sheet = Image.new("RGBA", (192, 32), (0, 0, 0, 0))
    for k, f in enumerate((decal_root, decal_frost, decal_crack, decal_ripple, decal_dust, decal_vine)):
        sheet.paste(f(), (32 * k, 0))
    return sheet


# ------------------------------------------------------------------ the element rims on round 2's violet cores (W11R)
# The rim of a core is a greyscale outline the client tints with the element's colour and adds on top of the violet (two elements: the
# rim is split in halves, one colour each). Four textures: the ribbon's edge (a U-tiling band drawn a little wider than the violet
# ribbon), and the outlines of the tear, the shock ring and the hook, each cut from the round-2 texture's own silhouette on a larger
# canvas so that the client draws it with the core's own numbers times RIM_PAD (client/spear/ElementRim holds the same table).
RIM_RIBBON = (32, 16)
RIM_TEAR_PAD, RIM_TEAR_REACH = 8, 4          # the tear's frame 64x128 gets 8 px all round: 80x144
RIM_RING_PAD, RIM_RING_REACH = 12, 4         # the shock ring's frame 128x128: 152x152
RIM_HOOK_PAD, RIM_HOOK_REACH = 4, 3          # the hook 32x32: 40x40


def _dist_to(mask, reach):
    """Euclidean distance in px from each pixel to the nearest True pixel of `mask`, inf farther than `reach`."""
    h, w = mask.shape
    pad = int(math.ceil(reach)) + 1
    m = np.pad(mask, pad)
    d = np.full((h, w), np.inf)
    for dy in range(-pad, pad + 1):
        for dx in range(-pad, pad + 1):
            r = math.hypot(dx, dy)
            if r > reach + 1e-6:
                continue
            d = np.where(m[pad + dy:pad + dy + h, pad + dx:pad + dx + w] & (r < d), r, d)
    return d


def _blur(a, sigma):
    """A gaussian blur by two 1-D convolutions (the smooth flavour's soft edge)."""
    r = int(math.ceil(sigma * 3))
    k = np.exp(-0.5 * (np.arange(-r, r + 1) / sigma) ** 2)
    k /= k.sum()
    a = np.apply_along_axis(lambda v: np.convolve(np.pad(v, r), k, "valid"), 0, a.astype(float))
    return np.apply_along_axis(lambda v: np.convolve(np.pad(v, r), k, "valid"), 1, a)


def _rim_of(mask, reach, mode):
    """The rim round a silhouette: (index into the grey ramp or heat, alpha) for every pixel outside it. Pixel: bands by distance (hot
    next to the core, dimmer outwards, hard edges). Smooth: the silhouette's blur, continuous."""
    if mode == "pixel":
        d = _dist_to(mask, reach)
        idx = np.where(d <= 1.0, 5, np.where(d <= 2.0, 7, np.where(d <= 3.0, 6, 4)))
        on = ~mask & (d <= reach)
        return np.where(on, idx, 0), on
    s = _blur(mask, 1.0 + reach * 0.45)
    on = ~mask & (s > 0.02)
    heat = np.clip(0.42 + 0.58 * np.clip(s * 2.0, 0, 1), 0, 1)
    return heat, np.where(on, np.clip(s * 2.0, 0, 1) ** 1.1, 0.0)


def _rim_sheet(cells, pad, reach, mode, fill=None):
    """Every cell (a round-2 frame, RGBA) on a canvas `pad` px larger on each side, replaced by its rim; side by side."""
    w, h = cells[0].size
    cw, ch = w + 2 * pad, h + 2 * pad
    sheet = Image.new("RGBA", (cw * len(cells), ch), (0, 0, 0, 0))
    for k, cell in enumerate(cells):
        mask = np.zeros((ch, cw), dtype=bool)
        mask[pad:pad + h, pad:pad + w] = np.asarray(cell)[..., 3] > 0
        if fill:
            mask = fill(mask, k)
        heat, a = _rim_of(mask, reach, mode)
        im = grey_img(heat, np.where(a, 255, 0)) if mode == "pixel" else grey_smooth(heat, a)
        sheet.paste(im, (k * cw, 0))
    return sheet


RING_EDGE = (41.0, 47.0, 53.0, 58.0)          # the shock ring's leading edge by frame (spear_fx.shock_ring_frame's R)


def _ring_filled(mask, k):
    """The shock ring with its hole filled up to its body's farthest lit pixel at each angle (the debris beyond the leading edge is left
    out): only the outside of the ring gets a rim."""
    h, w = mask.shape
    yy, xx = np.mgrid[0:h, 0:w]
    r = np.hypot(xx + 0.5 - w / 2.0, yy + 0.5 - h / 2.0)
    bins = (((np.arctan2(yy + 0.5 - h / 2.0, xx + 0.5 - w / 2.0) + math.pi) / (2 * math.pi)) * 360).astype(int) % 360
    body = mask & (r <= RING_EDGE[k] + 1.5)
    far = np.zeros(360)
    for b in range(360):
        sel = body & (bins == b)
        if sel.any():
            far[b] = r[sel].max()
    far = np.max([np.roll(far, j) for j in range(-4, 5)], axis=0)
    return r <= far[bins]


def _frames(sheet, n):
    w = sheet.width // n
    return [sheet.crop((k * w, 0, (k + 1) * w, sheet.height)) for k in range(n)]


def rim_tear(mode):
    """The outline of rift_tear's eight frames (64x128 on 80x144 canvases)."""
    return _rim_sheet(_frames(fx.rift_tear(), 8), RIM_TEAR_PAD, RIM_TEAR_REACH, mode)


def rim_ring(mode):
    """The outer outline of shock_ring's four frames (128x128 on 152x152 canvases)."""
    return _rim_sheet(_frames(fx.shock_ring(), 4), RIM_RING_PAD, RIM_RING_REACH, mode, _ring_filled)


def rim_hook(mode):
    return _rim_sheet([fx.hook()], RIM_HOOK_PAD, RIM_HOOK_REACH, mode)


def rim_ribbon(mode):
    """32x16, tiles in U: the edge band of a ribbon seen across: a dim line on the outside and a hot one inside it on each side, a few
    sparks of the band reaching one pixel further along the tile; the middle clear so that the violet under it shows."""
    w, h = RIM_RIBBON
    x, y = GRID(w, h)
    e = np.minimum(y - 0.5, h - (y - 0.5) - 1.0)                 # rows from the edge: 0 outermost
    n = fx.vnoise(x / 4.0, np.zeros_like(x), 8, 1, 612)
    if mode == "pixel":
        idx = np.where(e < 0.5, 5, np.where(e < 1.5, np.where(n > 0.35, 7, 6), 4))
        on = (e < 1.5) | ((e < 2.5) & (n > 0.5))
        return grey_img(idx, np.where(on, 255, 0))
    s = np.clip(1.0 - (e + 0.5) / (2.0 + 1.4 * n), 0, 1)
    return grey_smooth(0.45 + 0.55 * s, np.clip(s * 1.5, 0, 1) ** 1.1)


# ------------------------------------------------------------------ the item's inlay
def inlay_texture():
    """8x8, the small plate the six inlays of the spear's model are made of: a bevelled grey chip the item's tint index colours
    (greyscale on purpose: the client multiplies it by the element's colour, dim when the element is not bound)."""
    s = 8
    x, y = GRID(s, s)
    edge = np.maximum(np.abs(x - 4), np.abs(y - 4))
    idx = np.where(edge > 3.0, 3, 5)
    idx = np.where((edge > 3.0) & ((x + y) < 8), 6, idx)
    idx = np.where(np.hypot(x - 3.0, y - 3.0) < 0.8, 7, idx)
    return grey_img(idx, np.full((s, s), 255))


# ------------------------------------------------------------------ the set
SIZES = {
    "gui/sigil/frame": (352, 224), "gui/sigil/confirm": (160, 64), "gui/sigil/socket": (96, 24), "gui/sigil/slot": (72, 18),
    "gui/sigil/spear_plinth": (64, 64), "gui/sigil/thread": (4, 16), "gui/sigil/hold_bar": (80, 6),
    "gui/sigil/glyphs_8": (48, 8), "gui/sigil/glyphs_16": (96, 16), "gui/sigil/glyphs_32": (192, 32),
    "fx/spear/sigil/sigil_ring": (256, 256), "fx/spear/sigil/spiral_ribbon": (64, 16), "fx/spear/sigil/motes": (64, 96),
    "fx/spear/sigil/decals": (192, 32), "fx/spear/sigil/dust_sheet": (64, 32), "fx/spear/sigil/shatter_ring": (64, 64),
    "fx/spear/sigil/rim_ribbon": RIM_RIBBON, "fx/spear/sigil/rim_tear": (8 * (64 + 2 * RIM_TEAR_PAD), 128 + 2 * RIM_TEAR_PAD),
    "fx/spear/sigil/rim_ring": (4 * (128 + 2 * RIM_RING_PAD), 128 + 2 * RIM_RING_PAD),
    "fx/spear/sigil/rim_hook": (32 + 2 * RIM_HOOK_PAD, 32 + 2 * RIM_HOOK_PAD),
    "item/titan_spear_inlay": (8, 8),
}
EXPECTED = len(SIZES)


def build(mode="pixel"):
    out = Out()
    # gui: the dark screen's own palette (the round-2 ramp) and the six element ramps
    out.add("gui/sigil/frame", frame_image(), world=False, ramp="main", cover=(0.95, 1.0))
    out.add("gui/sigil/confirm", confirm_image(), world=False, ramp="main", cover=(0.95, 1.0))
    out.add("gui/sigil/socket", socket_image(), world=False, ramp="main+grey", cover=(0.40, 0.75), frames=(24, 24, 4, "x"))
    out.add("gui/sigil/slot", slot_image(), world=False, ramp="main+grey", cover=(0.95, 1.0), frames=(18, 18, 4, "x"))
    out.add("gui/sigil/spear_plinth", spear_plinth(), world=False, ramp="main", cover=(0.55, 0.85))
    out.add("gui/sigil/thread", thread_image(), world=False, ramp="grey", tile="v", cover=(0.40, 0.80))
    out.add("gui/sigil/hold_bar", hold_bar(), world=False, ramp="main", cover=(0.99, 1.0))
    for size in (8, 16, 32):
        out.add("gui/sigil/glyphs_%d" % size, glyph_sheet(size), world=False, ramp="elements", cover=(0.12, 0.60), glyphs=size)
    # world: greyscale, tinted additively by the renderer
    out.add("fx/spear/sigil/sigil_ring", sigil_ring(), world=True, ramp="grey", cover=(0.03, 0.30))
    out.add("fx/spear/sigil/spiral_ribbon", spiral_ribbon(mode), world=True, ramp="grey", tile="u", glow=True, cover=(0.30, 0.95))
    out.add("fx/spear/sigil/motes", motes(), world=True, ramp="grey", frames=(16, 16, 4, "rows6"), cover=(0.05, 0.45))
    out.add("fx/spear/sigil/decals", decals(), world=True, ramp="grey", frames=(32, 32, 6, "x"), cover=(0.08, 0.45))
    out.add("fx/spear/sigil/dust_sheet", dust_sheet(mode), world=True, ramp="grey", frames=(32, 32, 2, "x"), glow=True, cover=(0.15, 0.70))
    out.add("fx/spear/sigil/shatter_ring", shatter_ring(), world=True, ramp="grey", cover=(0.08, 0.40))
    # the element rims on round 2's violet cores (W11R): greyscale outlines, tinted additively with the element's colour
    out.add("fx/spear/sigil/rim_ribbon", rim_ribbon(mode), world=True, ramp="grey", tile="u", glow=True, cover=(0.20, 0.45))
    out.add("fx/spear/sigil/rim_tear", rim_tear(mode), world=True, ramp="grey", glow=True, cover=(0.05, 0.45),
            frames=(64 + 2 * RIM_TEAR_PAD, 128 + 2 * RIM_TEAR_PAD, 8, "x"))
    out.add("fx/spear/sigil/rim_ring", rim_ring(mode), world=True, ramp="grey", glow=True, cover=(0.02, 0.30),
            frames=(128 + 2 * RIM_RING_PAD, 128 + 2 * RIM_RING_PAD, 4, "x"))
    out.add("fx/spear/sigil/rim_hook", rim_hook(mode), world=True, ramp="grey", glow=True, cover=(0.10, 0.60))
    out.add("item/titan_spear_inlay", inlay_texture(), world=True, ramp="grey", cover=(0.99, 1.0))
    return out


# ------------------------------------------------------------------ the asserts
def check_palettes():
    """The element ramps: each Rites colour exactly at step 5, the hue within 8 degrees of it from step 3 up, the six colours at least
    25 delta E apart, Sea greener than the Dash's teal."""
    bad = []
    for land in LANDS:
        c = glyphs.rgb(land)
        r = RAMPS[land]
        if r[5] != c:
            bad.append("%s: step 5 of the ramp is %s, not the Rites colour %s" % (land, r[5], c))
        if r[0] != VOID:
            bad.append("%s: the ramp does not start at the void" % land)
        h0, s0, _ = hue_deg(c)
        for k in range(3, 7):
            h, s, v = hue_deg(r[k])
            dh = abs((h - h0 + 180) % 360 - 180)
            if s0 >= 0.25 and dh > 8.0:
                bad.append("%s: step %d is %.1f degrees off the colour's hue (limit 8)" % (land, k, dh))
            if s0 < 0.25 and dh > 20.0 and s > 0.08:       # Stone is nearly grey: its hue only has to stay on the warm side
                bad.append("%s: step %d turned %.1f degrees away" % (land, k, dh))
        lum = [sum(x) for x in r]
        if lum != sorted(lum):
            bad.append("%s: the ramp does not rise" % land)
    for i, a in enumerate(LANDS):
        for b in LANDS[i + 1:]:
            de = delta_e(glyphs.rgb(a), glyphs.rgb(b))
            if de < 25.0:
                bad.append("%s and %s are only %.1f delta E apart (limit 25)" % (a, b, de))
    sea, teal = hue_deg(glyphs.rgb("prismarine"))[0], hue_deg(DASH_TEAL)[0]
    if not (sea <= teal - 6.0):
        bad.append("Sea (hue %.1f) is not greener than the Dash's teal (hue %.1f)" % (sea, teal))
    return bad


def _colours(a, op):
    rgb = a[..., :3][op]
    return {tuple(int(v) for v in c) for c in np.unique(rgb, axis=0)} if len(rgb) else set()


def check(out, mode):
    bad = check_palettes()
    main_set = set(fx.RAMP) | {WHITE}
    elements = {c for l in LANDS for c in RAMPS[l]}
    grey = {(g, g, g) for g in GREY}
    for name, im in out.img.items():
        sp = out.spec[name]
        a = np.asarray(im)
        want = SIZES.get(name)
        if want is None or im.size != want:
            bad.append("%s: size %s, wanted %s" % (name, im.size, want))
            continue
        if im.mode != "RGBA":
            bad.append("%s: mode %s" % (name, im.mode))
        op = a[..., 3] > 0
        lo, hi = sp["cover"]
        frac = float(op.mean())
        if not (lo <= frac <= hi):
            bad.append("%s: alpha coverage %.3f outside %.3f-%.3f" % (name, frac, lo, hi))
        if (a[..., :3][~op] != 0).any():
            bad.append("%s: transparent pixels carry colour" % name)
        al = set(np.unique(a[..., 3]).tolist())
        smooth = mode == "smooth" and sp.get("glow")
        if not smooth and not al <= {0, 255}:
            bad.append("%s: alpha is not 0/255: %s" % (name, sorted(al)[:6]))
        if smooth and len(al) < 12:
            bad.append("%s: smooth alpha has only %d values" % (name, len(al)))
        cols = _colours(a, op)
        ramp_kind = sp["ramp"]
        if sp["world"] or ramp_kind == "grey":
            if smooth:
                if any(not (c[0] == c[1] == c[2]) for c in cols):
                    bad.append("%s: not greyscale" % name)
            elif not cols <= grey:
                bad.append("%s: colours outside the grey ramp: %s" % (name, sorted(cols - grey)[:4]))
        elif ramp_kind == "main":
            if not cols <= main_set:
                bad.append("%s: colours outside the round-2 ramp: %s" % (name, sorted(cols - main_set)[:4]))
        elif ramp_kind == "main+grey":
            if not cols <= (main_set | grey):
                bad.append("%s: colours outside the ramp and the greys: %s" % (name, sorted(cols - main_set - grey)[:4]))
        elif ramp_kind == "elements":
            if not cols <= elements:
                bad.append("%s: colours outside the six element ramps: %s" % (name, sorted(cols - elements)[:4]))
        # frames: no empty frame, no two alike
        fr = sp.get("frames")
        if fr:
            fw, fh, n, d = fr
            cells = []
            if d == "rows6":
                for row in range(6):
                    for k in range(n):
                        cells.append(a[row * fh:(row + 1) * fh, k * fw:(k + 1) * fw])
            else:
                for k in range(n):
                    cells.append(a[:, k * fw:(k + 1) * fw] if d == "x" else a[k * fh:(k + 1) * fh])
            for i, c in enumerate(cells):
                if not (c[..., 3] > 0).any():
                    bad.append("%s: frame %d is empty" % (name, i))
            for i in range(len(cells)):
                for j in range(i + 1, len(cells)):
                    if (cells[i] == cells[j]).all():
                        bad.append("%s: frames %d and %d are identical" % (name, i, j))
            if d != "rows6" and im.size != ((fw * n, fh) if d == "x" else (fw, fh * n)):
                bad.append("%s: %d frames of %dx%d do not fill the sheet" % (name, n, fw, fh))
            if name.endswith("motes"):                      # a mote keeps off its cell's edge, so frames never bleed into each other
                for i, c in enumerate(cells):
                    if (c[0, :, 3] > 0).any() or (c[-1, :, 3] > 0).any() or (c[:, 0, 3] > 0).any() or (c[:, -1, 3] > 0).any():
                        bad.append("%s: cell %d touches its edge" % (name, i))
        # tiling
        tile = sp.get("tile")
        if tile:
            f = a.astype(float)
            if tile == "u":
                seam, inner = np.abs(f[:, 0] - f[:, -1]).mean(), np.abs(f[:, 1:] - f[:, :-1]).mean()
            else:
                seam, inner = np.abs(f[0] - f[-1]).mean(), np.abs(f[1:] - f[:-1]).mean()
            if seam > inner * 1.25 + 1.0:
                bad.append("%s: tiling edge mismatch (seam %.1f vs inner %.1f)" % (name, seam, inner))
        # the glyph sheets are the glyph source's raster
        size = sp.get("glyphs")
        if size:
            for i, land in enumerate(LANDS):
                cell = a[:, i * size:(i + 1) * size, 3] > 0
                if not (cell == glyphs.raster(land, size)).all():
                    bad.append("%s: the %s glyph differs from sigil_glyphs.raster(%s, %d)" % (name, land, land, size))
                ramp_cols = _colours(a[:, i * size:(i + 1) * size], cell)
                if not ramp_cols <= set(RAMPS[land]):
                    bad.append("%s: the %s glyph uses colours outside its element's ramp" % (name, land))
    if len(out.img) != EXPECTED:
        bad.append("expected %d files, built %d" % (EXPECTED, len(out.img)))
    # the ring's stations: six, at the cups' angles, clear of one another and of the rim
    pts = station_points()
    for i, (px, py) in enumerate(pts):
        ang = (math.degrees(math.atan2(py - 128.0, px - 128.0)) + 360.0) % 360.0
        if abs(ang - (30 + 60 * i) % 360) > 0.5:
            bad.append("ring station %d sits at %.1f degrees, not %d" % (i, ang, 30 + 60 * i))
    if min(math.dist(pts[i], pts[(i + 1) % 6]) for i in range(6)) < 2 * STATION_RADIUS + 8:
        bad.append("ring stations crowd each other")
    ring = np.asarray(out.img["fx/spear/sigil/sigil_ring"])
    for i, (px, py) in enumerate(pts):                      # an empty station: a dark seat the glyph lies on, but not clear glass
        seat = ring[int(py) - 6:int(py) + 6, int(px) - 6:int(px) + 6, 3]
        if not (seat > 0).all():
            bad.append("ring station %d has no seat under its glyph" % i)
    # the screen's layout stays inside the frame and the sockets clear of each other
    for r in [STAGE, STATUS] + ROWS:
        if r[0] < 4 or r[1] < 4 or r[0] + r[2] > FRAME_W - 4 or r[1] + r[3] > FRAME_H - 4:
            bad.append("a panel %s leaves the frame" % (r,))
    sc = socket_centres()
    for i, (cx, cy) in enumerate(sc):
        if cx - 12 < STAGE[0] + 2 or cx + 12 > STAGE[0] + STAGE[2] - 2 or cy - 12 < STAGE[1] + 2 or cy + 12 > STAGE[1] + STAGE[3] - 2:
            bad.append("socket %d leaves the stage" % i)
    if min(math.dist(sc[i], sc[(i + 1) % 6]) for i in range(6)) < 26:
        bad.append("sockets overlap")
    return bad


def digest(out):
    h = hashlib.sha256()
    for name in sorted(out.img):
        h.update(name.encode())
        h.update(np.asarray(out.img[name]).tobytes())
    return h.hexdigest()


def smooth_name(name):
    return name + "_smooth"


# ------------------------------------------------------------------ the review sheet and the look sheets
def _font(size=12):
    try:
        return ImageFont.load_default(size=size)
    except TypeError:
        return ImageFont.load_default()


# ---- the game's own font, for text whose fit matters: Pillow's font is not Minecraft's, which hid a cut-off bind question once
MC_EXTRA = os.path.join(ROOT, "libs", "mc-extra.jar")


class McFont:
    """Minecraft's default font as the game measures, wraps and draws it, read from the vanilla font files in libs/mc-extra.jar (a local
    library, not in the repo): a glyph's advance is BitmapProvider's (the rightmost column with alpha, + 1, scaled and rounded, + 1), a
    space is the space provider's 4, and split() is StringSplitter's wrap (a line breaks at its last space once it passes the width)."""

    def __init__(self, jar=MC_EXTRA):
        with zipfile.ZipFile(jar) as z:
            d = json.loads(z.read("assets/minecraft/font/include/default.json"))
            sheet = Image.open(io.BytesIO(z.read("assets/minecraft/textures/font/ascii.png"))).convert("RGBA")
        p = [p for p in d["providers"] if p.get("file") == "minecraft:font/ascii.png"][0]
        rows = p["chars"]
        gw, gh = sheet.width // len(rows[0]), sheet.height // len(rows)
        scale = p.get("height", 8) / gh
        alpha = np.asarray(sheet)[..., 3]
        self.glyphs, self.adv = {}, {" ": 4}
        for r, line in enumerate(rows):
            for c, ch in enumerate(line):
                if ch == "\u0000" or ch in self.glyphs:
                    continue
                cell = alpha[r * gh:(r + 1) * gh, c * gw:(c + 1) * gw]
                cols = np.nonzero(cell.any(axis=0))[0]
                width = int(cols[-1]) + 1 if len(cols) else 0
                self.glyphs[ch] = cell > 0
                self.adv.setdefault(ch, int(0.5 + width * scale) + 1)

    def width(self, s):
        return sum(self.adv.get(ch, 6) for ch in s)

    def split(self, s, maxw):
        lines, start, w, space, i = [], 0, 0, -1, 0
        while i < len(s):
            w += self.adv.get(s[i], 6)
            if s[i] == " ":
                space = i
            if w > maxw:
                if space >= start:
                    lines.append(s[start:space])
                    start = space + 1
                else:
                    lines.append(s[start:i])
                    start = i
                i, w, space = start, 0, -1
                continue
            i += 1
        lines.append(s[start:])
        return lines

    def draw(self, img, x, y, s, rgb, scale=1.0):
        """Draws `s` on the RGB image the way GuiGraphics.drawString(..., false) does (no shadow), at `scale` (rounded to pixels)."""
        a = np.asarray(img).copy()
        for ch in s:
            g = self.glyphs.get(ch)
            if g is not None and ch != " ":
                ys, xs = np.nonzero(g)
                for gy, gx in zip(ys, xs):
                    x0, y0 = int(x + gx * scale), int(y + gy * scale)
                    x1, y1 = max(x0 + 1, int(x + (gx + 1) * scale)), max(y0 + 1, int(y + (gy + 1) * scale))
                    a[max(0, y0):max(0, y1), max(0, x0):max(0, x1)] = rgb
            x += self.adv.get(ch, 6) * scale
        img.paste(Image.fromarray(a, "RGB"))


def mc_font():
    """The game's font when libs/mc-extra.jar is there, else None (the look sheets that need it are then skipped, loudly)."""
    try:
        return McFont()
    except (OSError, KeyError, IndexError):
        return None


def lang():
    with open(os.path.join(ROOT, "resources", "assets", "wakingworld", "lang", "en_us.json"), encoding="utf-8") as f:
        return json.load(f)


# the bind panel, as client/spear/SigilScreen lays it out (CONFIRM_TEXT_X / _W / _LINES, BAR_X / _Y / _W / _H)
CONFIRM_W, CONFIRM_H = 160, 64
CONFIRM_TEXT_X, CONFIRM_TEXT_W, CONFIRM_LINES = 6, 160 - 2 * 6, 3
BAR_X, BAR_Y, BAR_W, BAR_H = 40, 51, 80, 6
TEXT_RGB, DIM_RGB = (0xE6, 0xD4, 0xFF), (0x9A, 0x8F, 0xB5)
SIGIL_ITEMS = ["item.wakingworld.sigil_stone", "item.wakingworld.sigil_earth", "item.wakingworld.sigil_sandstone", "item.wakingworld.sigil_ice",
               "item.wakingworld.sigil_prismarine", "item.wakingworld.sigil_moss"]


def confirm_mock(out, font, element, progress=0.0, scale=3):
    """The bind panel for one element at 1x as drawConfirm draws it, in the game's font: the question wrapped at the screen's text width
    (all of it: a line the client would not draw is drawn here in red, so a cut shows), the label, the hold bar at `progress`. Returns the
    image and the line count."""
    words = lang()
    ask = words["gui.wakingworld.titan_spear.sigil.confirm"].replace("%1$s", words[SIGIL_ITEMS[element]])
    pad = 6
    bg = Image.new("RGB", (CONFIRM_W + 2 * pad, CONFIRM_H + 2 * pad), (11, 8, 18))
    over(bg, out.img["gui/sigil/confirm"], False, pad, pad)
    lines = font.split(ask, CONFIRM_TEXT_W)
    step, top = (8, 5) if len(lines) > CONFIRM_LINES else (10, 8)
    for i, line in enumerate(lines):
        font.draw(bg, pad + CONFIRM_TEXT_X, pad + top + i * step, line, TEXT_RGB if i <= CONFIRM_LINES else (255, 60, 60))
    label = words["gui.wakingworld.titan_spear.sigil.confirm.begin"]
    holding = progress > 0.0
    font.draw(bg, pad + (CONFIRM_W - font.width(label)) // 2, pad + 39, label, (255, 255, 255) if holding else DIM_RGB)
    bar = out.img["gui/sigil/hold_bar"]
    track = np.asarray(bar).astype(float)
    track[..., 0] *= 0.35
    track[..., 1] *= 0.35
    track[..., 2] *= 0.4
    over(bg, Image.fromarray(track.astype(np.uint8), "RGBA"), False, pad + BAR_X, pad + BAR_Y)
    filled = int(round(BAR_W * progress))
    if filled > 0:
        over(bg, bar.crop((0, 0, filled, BAR_H)), False, pad + BAR_X, pad + BAR_Y)
    return big(bg, scale), len(lines)


def confirm_sheet(out, font):
    """The bind panel for all six elements (the Grove, the longest name, half held), at 3x, in the game's font."""
    cells = []
    for e in range(6):
        im, n = confirm_mock(out, font, e, progress=0.5 if e == 5 else 0.0)
        cells.append((im, n))
    w, h = cells[0][0].size
    sheet = Image.new("RGB", (2 * w + 12, 3 * (h + 22) + 4), (12, 10, 18))
    d = ImageDraw.Draw(sheet)
    for i, (im, n) in enumerate(cells):
        x, y = (i % 2) * (w + 12), (i // 2) * (h + 22)
        d.text((x + 4, y + 4), "%s: %d lines (the panel draws %d)%s" % (NAMES[i], n, CONFIRM_LINES, "  held 50 %" if i == 5 else ""),
               fill=(230, 212, 255) if n <= CONFIRM_LINES else (255, 80, 80), font=_font(12))
        sheet.paste(im, (x, y + 20))
    return sheet, max(n for _, n in cells)


def over(bg, im, additive, x, y):
    """Draws `im` (RGBA) on the RGB image `bg` at (x, y) the way the client does: additive world effects add, the rest blend."""
    a = np.asarray(im).astype(float)
    sub = np.asarray(bg.crop((x, y, x + im.width, y + im.height))).astype(float)
    al = a[..., 3:4] / 255.0
    res = sub + a[..., :3] * al if additive else sub * (1 - al) + a[..., :3] * al
    bg.paste(Image.fromarray(np.clip(res, 0, 255).astype(np.uint8), "RGB"), (x, y))


def tint(im, rgb, scale=1.0):
    a = np.asarray(im).astype(float)
    a[..., 0] *= rgb[0] / 255.0 * scale
    a[..., 1] *= rgb[1] / 255.0 * scale
    a[..., 2] *= rgb[2] / 255.0 * scale
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), "RGBA")


def big(im, k):
    return im.resize((im.width * k, im.height * k), Image.NEAREST)


def wrap_title(title, width, font):
    """The title in lines no wider than `width - 20` px, broken between words (the caller widens the card to its longest word)."""
    room = max(40, width - 20)
    lines, cur = [], ""
    for word in title.split(" "):
        trial = word if not cur else cur + " " + word
        if font.getlength(trial) <= room or not cur:
            cur = trial
        else:
            lines.append(cur)
            cur = word
    lines.append(cur)
    return lines


def review_sheet(px, sm):
    """Every asset on a dark ground, the world effects added over night grass; the two soft ones pixel | smooth."""
    cols = []
    pad = 10
    items = []

    def card(title, w, h, painter):
        """A card: its title above, wrapped to the card's width (never cut off: a narrow card gets a taller title, not a clipped one)."""
        font = _font(12)
        w = max(w, int(math.ceil(max(font.getlength(word) for word in title.split(" ")))))      # the longest word always fits
        lines = wrap_title(title, w + 2 * pad, font)
        head = 4 + 15 * len(lines)
        im = Image.new("RGB", (w + 2 * pad, h + 2 * pad + head), (24, 20, 32))
        d = ImageDraw.Draw(im)
        for i, line in enumerate(lines):
            d.text((pad, 2 + 15 * i), line, fill=(230, 212, 255), font=font)
        painter(im, pad, pad + head)
        items.append(im)

    def simple(name, k, additive):
        im0 = px.img[name]

        def paint(c, x, y):
            c.paste(Image.new("RGB", (im0.width * k, im0.height * k), (6, 8, 12) if additive else (40, 34, 52)), (x, y))
            over(c, big(im0, k), additive, x, y)
        card("%s  %dx%d" % (name, im0.width, im0.height), im0.width * k, im0.height * k, paint)

    simple("gui/sigil/frame", 2, False)
    simple("gui/sigil/confirm", 3, False)
    simple("gui/sigil/spear_plinth", 4, False)
    for name, k in (("gui/sigil/socket", 4), ("gui/sigil/slot", 5), ("gui/sigil/hold_bar", 4)):
        simple(name, k, False)
    for name, k in (("gui/sigil/glyphs_8", 8), ("gui/sigil/glyphs_16", 4), ("gui/sigil/glyphs_32", 2)):
        simple(name, k, False)

    def thread(c, x, y):
        t = px.img["gui/sigil/thread"]
        c.paste(Image.new("RGB", (4 * 6 * 5, 16 * 6), (6, 8, 12)), (x, y))
        for i in range(5):
            over(c, big(tint(t, glyphs.rgb(LANDS[i + 1])), 6), True, x + i * 24, y)
    card("gui/sigil/thread  4x16, V-tiling, tinted per element", 120, 96, thread)
    simple("fx/spear/sigil/sigil_ring", 2, True)

    def ribbon(c, x, y):
        for j, o in enumerate((px, sm)):
            r = o.img["fx/spear/sigil/spiral_ribbon"]
            t = Image.new("RGBA", (r.width * 3, r.height), (0, 0, 0, 0))
            for i in range(3):
                t.paste(r, (i * r.width, 0))
            c.paste(Image.new("RGB", (t.width * 3, 48), (6, 8, 12)), (x, y + j * 52))
            over(c, big(tint(t, glyphs.rgb("prismarine")), 3), True, x, y + j * 52)
    card("fx/spear/sigil/spiral_ribbon  64x16 x3  pixel / smooth (Sea)", 576, 100, ribbon)

    def dust(c, x, y):
        for j, o in enumerate((px, sm)):
            d0 = o.img["fx/spear/sigil/dust_sheet"]
            c.paste(Image.new("RGB", (d0.width * 4, d0.height * 4), (18, 38, 22)), (x + j * 280, y))
            over(c, big(tint(d0, glyphs.rgb("sandstone")), 4), True, x + j * 280, y)
    card("fx/spear/sigil/dust_sheet  2x 32x32  pixel | smooth (Sand)", 560, 128, dust)

    def mote(c, x, y):
        m = px.img["fx/spear/sigil/motes"]
        c.paste(Image.new("RGB", (m.width * 5 + 100, m.height * 5), (6, 8, 12)), (x, y))
        for row, land in enumerate(LANDS):
            sub = m.crop((0, row * 16, 64, row * 16 + 16))
            over(c, big(tint(sub, glyphs.rgb(land)), 5), True, x + 100, y + row * 80)
            ImageDraw.Draw(c).text((x + 4, y + row * 80 + 30), NAMES[row], fill=(230, 212, 255), font=_font(14))
    card("fx/spear/sigil/motes  64x96: chip, crumb, grain + glint, flake, droplet + bubble, leaf", 420, 480, mote)

    def decal(c, x, y):
        d0 = px.img["fx/spear/sigil/decals"]
        c.paste(Image.new("RGB", (d0.width * 4, d0.height * 4 * 6), (18, 38, 22)), (x, y))
        for k, land in enumerate(("stone", "ice", "sandstone", "prismarine", "stone", "moss")):
            sub = d0.crop((32 * k, 0, 32 * k + 32, 32))
            c.paste(Image.new("RGB", (128, 128), (18, 38, 22)), (x + (k % 3) * 134, y + (k // 3) * 134))
            over(c, big(tint(sub, glyphs.rgb(("earth", "ice", "stone", "prismarine", "sandstone", "moss")[k])), 4), True, x + (k % 3) * 134, y + (k // 3) * 134)
    card("fx/spear/sigil/decals  192x32: root, frost, crack, ripple, dust, vine (tinted)", 410, 270, decal)
    simple("fx/spear/sigil/shatter_ring", 4, True)

    def rims(c, x, y):
        """The four rim textures over round 2's cores: a ribbon in two halves (Ice, then Grove), a tear, a ring and a hook, each pixel | smooth."""
        ice, grove = glyphs.rgb("ice"), glyphs.rgb("moss")
        row = 0
        ribbon_core = fx.ribbon_void("pixel")
        for o in (px, sm):
            band = o.img["fx/spear/sigil/rim_ribbon"]
            c.paste(Image.new("RGB", (128 * 3, 26 * 3), (6, 8, 12)), (x, y + row))
            core = Image.new("RGBA", (128, 26), (0, 0, 0, 0))
            for i in range(2):
                core.paste(ribbon_core, (64 * i, 5))
            over(c, big(core, 3), False, x, y + row)
            over(c, big(tint(core, (0x6B, 0x2F, 0xD8)), 3), True, x, y + row)
            # the rim is 1.3 x as wide as the violet ribbon (ElementRim.RIBBON_REACH): the band stretched to 21 px, its tiles one per 32 px here
            wide = band.resize((32, 21), Image.NEAREST)
            for i in range(4):
                full = Image.new("RGBA", (32, 26), (0, 0, 0, 0))
                full.paste(wide, (0, 2))
                over(c, big(tint(full, ice if i < 2 else grove), 3), True, x + 96 * i, y + row)
            row += 26 * 3 + 6
        tear_core = fx.rift_tear().crop((64 * 3, 0, 64 * 4, 128))
        ring_core = fx.shock_ring().crop((128 * 2, 0, 128 * 3, 128))
        hook_core = fx.hook()
        for j, o in enumerate((px, sm)):
            rim_t, rim_r, rim_h = (o.img["fx/spear/sigil/rim_tear"], o.img["fx/spear/sigil/rim_ring"], o.img["fx/spear/sigil/rim_hook"])
            ox, oy = x + j * 296, y + row
            c.paste(Image.new("RGB", (290, 150), (6, 8, 12)), (ox, oy))
            pad_t = Image.new("RGBA", (80, 144), (0, 0, 0, 0))
            pad_t.paste(tear_core, (8, 8))
            over(c, pad_t, False, ox + 2, oy + 3)
            over(c, tint(rim_t.crop((80 * 3, 0, 80 * 4, 144)), ice), True, ox + 2, oy + 3)
            pad_r = Image.new("RGBA", (152, 152), (0, 0, 0, 0))
            pad_r.paste(ring_core, (12, 12))
            small = lambda im: im.resize((im.width * 5 // 8, im.height * 5 // 8), Image.NEAREST)
            over(c, small(tint(pad_r, (0xB2, 0x66, 0xFF))), True, ox + 90, oy + 4)
            over(c, small(tint(rim_r.crop((152 * 2, 0, 152 * 3, 152)), grove)), True, ox + 90, oy + 4)
            pad_h = Image.new("RGBA", (40, 40), (0, 0, 0, 0))
            pad_h.paste(hook_core, (4, 4))
            over(c, big(pad_h, 2), False, ox + 200, oy + 4)
            over(c, big(tint(rim_h, ice), 2), True, ox + 200, oy + 4)
    card("fx/spear/sigil/rim_ribbon 32x16 (pixel, then smooth; two-tone changes colour half way), rim_tear 8x 80x144, rim_ring 4x 152x152, rim_hook 40x40 (pixel | smooth) over round 2's cores", 592, 2 * (26 * 3 + 6) + 150, rims)
    simple("item/titan_spear_inlay", 12, True)
    # lay the cards out in two columns, each card under the shorter column
    heights = [0, 0]
    pos = []
    for im in items:
        c = 0 if heights[0] <= heights[1] else 1
        pos.append((c, heights[c]))
        heights[c] += im.height + 8
    widths = [max([im.width for im, (c, _) in zip(items, pos) if c == k] or [0]) for k in (0, 1)]
    sheet = Image.new("RGB", (widths[0] + 12 + widths[1], max(heights)), (12, 10, 18))
    for im, (c, y) in zip(items, pos):
        sheet.paste(im, (0 if c == 0 else widths[0] + 12, y))
    return sheet


# ---- the three states of the screen, laid out from the same numbers as the client (stand-in for a look in the game)
def screen_mock(out, state, scale=2):
    """The screen at 1x as the client lays it out; state: 'empty' (nothing bound), 'two' (Ice and Grove bound, both on the Void Dash,
    Stone carried), 'refused' (the same, and a third land refused for that power: the grey line)."""
    img = out.img
    bg = Image.new("RGB", (FRAME_W + 40, FRAME_H + 40), (4, 3, 8))
    d = ImageDraw.Draw(bg)
    ox, oy = 20, 20
    over(bg, img["gui/sigil/frame"], False, ox, oy)
    # the plinth and the spear (a stand-in sprite: the real one is the item at 4x)
    over(bg, img["gui/sigil/spear_plinth"], False, ox + STAGE_CENTRE[0] - 32, oy + STAGE_CENTRE[1] - 32)
    spear = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    sd = ImageDraw.Draw(spear)
    sd.line([(10, 54), (52, 12)], fill=(52, 46, 60, 255), width=5)
    sd.polygon([(52, 6), (60, 4), (58, 14), (50, 18)], fill=(178, 102, 255, 255))
    sd.line([(14, 50), (48, 16)], fill=(150, 70, 230, 255), width=1)
    over(bg, spear, False, ox + STAGE_CENTRE[0] - 32, oy + STAGE_CENTRE[1] - 40)
    bound = {"empty": set(), "two": {3, 5}, "refused": {3, 5}}[state]
    carried = {"empty": set(), "two": {0}, "refused": {0}}[state]
    cells = [px_cell(img["gui/sigil/socket"], k) for k in range(4)]
    sheet16 = img["gui/sigil/glyphs_16"]
    for i, (cx, cy) in enumerate(socket_centres()):
        x0, y0 = int(round(cx - 12)) + ox, int(round(cy - 12)) + oy
        col = glyphs.rgb(LANDS[i])
        if i in bound:
            over(bg, tint(cells[2], col), True, x0, y0)
            over(bg, cells[0], False, x0, y0) if False else None
        elif i in carried:
            over(bg, cells[0], False, x0, y0)
            over(bg, tint(cells[1], col), True, x0, y0)
        else:
            over(bg, cells[0], False, x0, y0)
        g = sheet16.crop((16 * i, 0, 16 * i + 16, 16))
        if i in bound:
            over(bg, g, False, x0 + 4, y0 + 4)
        elif i in carried:
            over(bg, tint(g, (255, 255, 255), 0.55), False, x0 + 4, y0 + 4)
        else:
            over(bg, tint(g, (255, 255, 255), 0.22), False, x0 + 4, y0 + 4)
    # the five rows as drawRows and drawSlot draw them: the ability's icon (24 px, filtered; grey and half-clear when locked, with the
    # padlock), its name in its accent (grey when locked), under it at 0.75 the lands it carries or "Awakening N", and two slots (the
    # hatched cell 3 when locked; an element's slot is cell 2 added in its colour with its glyph). Text in the game's font when
    # libs/mc-extra.jar is there (else Pillow's, which is not Minecraft's: spacing and widths differ).
    words = lang()
    font = mc_font()
    keys = ["item.wakingworld.titan_spear.ability.rift_throw", "item.wakingworld.titan_spear.ability.void_dash",
            "item.wakingworld.titan_spear.ability.shard_volley", "item.wakingworld.titan_spear.ability.void_chain",
            "item.wakingworld.titan_spear.ability.sky_slam"]
    accents = [0xB266FF, 0x5CE1E6, 0xE6D4FF, 0x6B2FD8, 0xB266FF]
    element_keys = ["stone", "earth", "sand", "ice", "sea", "grove"]
    locked_rgb, dim_rgb = (0x9A, 0x9A, 0xA6), DIM_RGB
    spear_gui = os.path.join(TEX, "gui", "spear")
    lock = Image.open(os.path.join(spear_gui, "lock.png")).convert("RGBA").resize((8, 8), Image.NEAREST)

    def text(x, y, line, rgb, size=1.0):
        if font is not None:
            font.draw(bg, x, y, line, rgb, size)
        else:
            d.text((x, y - 1), line, fill=rgb, font=_font(int(round(10 * size))))

    assign = {"empty": {}, "two": {3: 1, 5: 1}, "refused": {3: 1, 5: 1}}[state]
    locked = {3, 4}
    for r, (rx, ry, rw, rh) in enumerate(ROWS):
        x, y = ox + rx, oy + ry
        icon = Image.open(os.path.join(spear_gui, "icon_%d.png" % r)).convert("RGBA").resize((24, 24), Image.BILINEAR)
        if r in locked:
            a = np.asarray(icon).astype(float)
            a[..., 0] *= 0.55
            a[..., 1] *= 0.55
            a[..., 2] *= 0.6
            a[..., 3] *= 0.5
            icon = Image.fromarray(a.astype(np.uint8), "RGBA")
        over(bg, icon, False, x + 3, y + 2)
        if r in locked:
            over(bg, lock, False, x + 11, y + 10)
        open_ = r not in locked
        acc = accents[r]
        text(x + 34, y + 5, words[keys[r]], ((acc >> 16) & 255, (acc >> 8) & 255, acc & 255) if open_ else locked_rgb)
        if open_:
            sub = ", ".join(words["gui.wakingworld.titan_spear.sigil.element." + element_keys[e]] for e, ab in sorted(assign.items()) if ab == r)
        else:
            sub = words["title.wakingworld.titan_spear.awaken"].replace("%1$s", "III" if r == 3 else "IV")
        text(x + 34, y + 17, sub, dim_rgb if open_ else locked_rgb, 0.75)
        on_row = [e for e, ab in sorted(assign.items()) if ab == r]
        for slot in range(2):
            sx, sy = x + 150 + 22 * slot, y + 5
            over(bg, px_cell(img["gui/sigil/slot"], 3 if not open_ else 0, 18), False, sx, sy)
            if open_ and slot < len(on_row):
                e = on_row[slot]
                over(bg, tint(px_cell(img["gui/sigil/slot"], 2, 18), glyphs.rgb(LANDS[e]), 0.8), True, sx, sy)
                over(bg, img["gui/sigil/glyphs_16"].crop((16 * e, 0, 16 * e + 16, 16)), False, sx + 1, sy + 1)
    # the status line as drawStatus draws it: the screen's own lang line, word-wrapped at 312 px from (20, 186), grey for a refusal
    if state == "empty":
        status = words["gui.wakingworld.titan_spear.sigil.hint.none"]
    elif state == "two":
        status = words["gui.wakingworld.titan_spear.sigil.hint.bound"].replace("%1$s", "2")
    else:
        status = words["chat.wakingworld.titan_spear.sigil.element_full"]
    rgb = (0xA0, 0xA0, 0xAE) if state == "refused" else TEXT_RGB
    lines = font.split(status, STATUS[2] - 16) if font is not None else [status]
    for i, line in enumerate(lines):
        text(ox + STATUS[0] + 8, oy + STATUS[1] + 6 + 9 * i, line, rgb)
    return big(bg, scale)


def px_cell(sheet, k, w=24):
    return sheet.crop((k * w, 0, k * w + w, sheet.height))


def rite_sheet(out):
    """The rite at the altar, seen from the south at six moments: ring on the ground, ghost spear lifting, the draw, the commit, the
    settle; Ice and Sea as the two bound colours with Stone coming in. A flat stand-in of the renderer's shapes, from the same textures
    (the altar is a plain block here)."""
    W, H = 400, 300
    frames = []
    ring = out.img["fx/spear/sigil/sigil_ring"]
    g32 = out.img["gui/sigil/glyphs_32"]
    motes_ = out.img["fx/spear/sigil/motes"]
    incoming = 0
    bound_now = {3, 4}
    ticks = [0, 10, 25, 60, 80, 90]
    for t in ticks:
        bg = Image.new("RGB", (W, H), (10, 14, 12))
        d = ImageDraw.Draw(bg)
        rng = np.random.default_rng(900 + t)
        for _ in range(180):                                # night grass flecks
            xx, yy = int(rng.integers(0, W)), int(rng.integers(H // 2 - 30, H))
            d.point((xx, yy), fill=(20 + int(rng.integers(0, 14)), 36 + int(rng.integers(0, 22)), 22))
        fade = min(1.0, t / 12.0)
        cx, cy = W // 2, 200
        k = 1.25
        flat = ring.resize((int(256 * k), int(256 * k * 0.38)), Image.NEAREST)
        colour = glyphs.rgb(LANDS[incoming])
        layer = tint(flat, colour, 0.9 * fade)
        over(bg, layer, True, cx - layer.width // 2, cy - layer.height // 2)
        # the glyph stations, flattened with the ring
        for i, (px_, py_) in enumerate(station_points()):
            on = i in bound_now or (i == incoming and t >= 0)
            if not on:
                continue
            pulse = 0.55 + 0.45 * math.sin(t * 0.7) if i == incoming and t < 80 else 1.0
            glyph = g32.crop((32 * i, 0, 32 * i + 32, 32))
            gl = glyph.resize((int(32 * k * 0.9), int(32 * k * 0.9 * 0.38)), Image.NEAREST)
            gx = cx + int((px_ - 128) * k) - gl.width // 2
            gy = cy + int((py_ - 128) * k * 0.38) - gl.height // 2
            over(bg, tint(gl, (255, 255, 255), pulse * fade), True, gx, gy)
        # the altar: a plain slab and the cups
        d.rectangle([cx - 26, cy - 14, cx + 26, cy + 4], fill=(38, 36, 46))
        d.rectangle([cx - 18, cy - 28, cx + 18, cy - 14], fill=(46, 44, 56))
        d.rectangle([cx - 24, cy - 32, cx + 24, cy - 26], fill=(58, 55, 70))
        for i, ang in enumerate(range(30, 360, 60)):
            ccx = cx + int(math.cos(math.radians(ang)) * 17)
            ccy = cy - 29 + int(math.sin(math.radians(ang)) * 4)
            lit = i in bound_now or (i == incoming and t >= 80)
            d.rectangle([ccx - 2, ccy - 1, ccx + 2, ccy + 1], fill=tuple(int(c * 0.9) for c in glyphs.rgb(LANDS[i])) if lit else (18, 16, 24))
        # the ghost spear: lying, then lifting to 1.8 blocks, spinning; lowered again from t80
        if t < 12:
            lift = 0.0
        elif t < 80:
            lift = min(1.0, (t - 12) / 28.0)
        else:
            lift = max(0.0, 1.0 - (t - 80) / 18.0)
        sy = cy - 36 - int(lift * 70)
        spin = math.radians(4 * max(0, t - 12))
        half = 26
        sx0, sx1 = cx - int(half * abs(math.cos(spin)) + 4), cx + int(half * abs(math.cos(spin)) + 4)
        glow = Image.new("RGBA", (96, 96), (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        for rr in range(44, 0, -4):
            gd.ellipse([48 - rr, 48 - rr, 48 + rr, 48 + rr], fill=colour + (int(7 + (44 - rr) * 0.8),))
        if lift > 0:
            over(bg, glow, True, cx - 48, sy - 48)
        d.line([(sx0, sy), (sx1, sy)], fill=(52, 46, 60), width=4)
        d.polygon([(sx1, sy - 4), (sx1 + 12, sy), (sx1, sy + 4)], fill=(178, 102, 255))
        d.line([(sx0 + 4, sy), (sx1 - 2, sy)], fill=(150, 70, 230), width=1)
        # the sigil sprite from the holder's chest during the draw (t 40..80)
        if 40 <= t < 80:
            u = (t - 40) / 40.0
            hx, hy = cx - 130, cy - 40
            px2 = hx + (cx - hx) * u + 20 * math.sin(u * 6.0)
            py2 = hy + (sy - hy) * u - 30 * math.sin(u * 3.14)
            for j in range(12):
                uu = max(0.0, u - j * 0.03)
                qx = hx + (cx - hx) * uu + 20 * math.sin(uu * 6.0)
                qy = hy + (sy - hy) * uu - 30 * math.sin(uu * 3.14)
                d.rectangle([qx - 1, qy - 1, qx + 1, qy + 1], fill=tuple(int(c * (1 - j / 14)) for c in colour))
            over(bg, tint(g32.crop((32 * incoming, 0, 32 * incoming + 32, 32)).resize((int(24 * (1 - 0.5 * u)),) * 2, Image.NEAREST), (255, 255, 255), 1.0),
                 False, int(px2) - 8, int(py2) - 8)
        # motes orbiting the ghost, and the flash at the commit
        if 12 <= t < 80:
            m = motes_.crop((0, 16 * incoming, 16, 16 * incoming + 16))
            for j in range(5):
                a = spin * 1.5 + j * 1.25
                over(bg, tint(m, colour), True, int(cx + math.cos(a) * 28) - 8, int(sy + math.sin(a) * 9) - 8)
        if 80 <= t < 92:
            u = (t - 80) / 12.0
            fl = Image.new("RGBA", (120, 120), (0, 0, 0, 0))
            fd = ImageDraw.Draw(fl)
            for rr in range(int(10 + 50 * u), 0, -3):
                fd.ellipse([60 - rr, 60 - rr, 60 + rr, 60 + rr], fill=(255, 255, 255, int(40 * (1 - u) + 6)) if rr < 14 else colour + (int(18 * (1 - u)),))
            over(bg, fl, True, cx - 60, sy - 60)
            rg = out.img["fx/spear/sigil/shatter_ring"]
        if t >= 80:
            sp = out.img["fx/spear/sigil/motes"]
            for j in range(8):
                a = j * 0.8 + t
                over(bg, tint(sp.crop((0, 16 * incoming, 16, 16 * incoming + 16)), colour), True, int(cx + math.cos(a) * 24) - 8, int(cy - 36 - ((t - 80) * 2 + j * 4) % 36))
        d.text((6, 4), "t = %d  (%s)" % (t, ["call", "call", "rise", "draw", "commit", "settle"][ticks.index(t)]), fill=(230, 212, 255), font=_font(12))
        frames.append(bg)
    cols = 3
    sheet = Image.new("RGB", (W * cols + 8 * (cols - 1), H * 2 + 8), (12, 10, 18))
    for i, f in enumerate(frames):
        sheet.paste(f, ((i % cols) * (W + 8), (i // cols) * (H + 8)))
    return sheet, frames


# ---- the element rims on the five round-2 effects, drawn flat from the same textures and the client's numbers (stand-in for the game)
SCENE_W, SCENE_H, SCENE_K = 210, 176, 40               # a tile, and pixels to the block
RIM_REACH = 1.3                                        # client/spear/ElementRim.RIBBON_REACH
RIM_SCALE = {"tear": (80 / 64.0, 144 / 128.0), "ring": 152 / 128.0, "hook": 40 / 32.0}    # ElementRim.TEAR_SCALE_W/H, RING_SCALE, HOOK_SCALE
SCENE_GROUND = 134
SCENE_ONE, SCENE_TWO = (5,), (2, 5)                    # Grove; Sand then Grove (the lower element first: the first colour is the first half)
SCENE_COLUMNS = (("no element", (), True), ("one element, halos on", SCENE_ONE, True), ("one element, halos off", SCENE_ONE, False),
                 ("two elements, halos on", SCENE_TWO, True), ("two elements, halos off", SCENE_TWO, False))
SCENE_ROWS = ("Rift Throw", "Void Dash", "Shard Volley", "Void Chain", "Sky Slam")
SCENE_FRAMES = 8


def _px(im, w, h):
    return im.resize((max(1, int(round(w))), max(1, int(round(h)))), Image.NEAREST)


def _put(tile, im, additive, cx, cy):
    over(tile, im, additive, int(round(cx - im.width / 2.0)), int(round(cy - im.height / 2.0)))


def _two_tone(im, cols, first_left=True):
    """A greyscale RGBA image in the rim's colours: one colour whole, two as halves (the first colour on the left half unless
    first_left is False): ElementRim's one rule for all five effects."""
    if len(cols) == 1:
        return tint(im, cols[0])
    h = im.width // 2
    out = Image.new("RGBA", im.size, (0, 0, 0, 0))
    a, b = (cols[0], cols[1]) if first_left else (cols[1], cols[0])
    out.paste(tint(im.crop((0, 0, h, im.height)), a), (0, 0))
    out.paste(tint(im.crop((h, 0, im.width, im.height)), b), (h, 0))
    return out


def _strip(tex, length, width, tile):
    """A ribbon texture tiled along `length` px at `width` px wide, one tile per `tile` px."""
    one = _px(tex, tile, width)
    out = Image.new("RGBA", (int(length), int(width)), (0, 0, 0, 0))
    x = 0
    while x < length:
        out.paste(one, (x, 0))
        x += one.width
    return out


def _lay(tile, strip, additive, x0, y0, angle):
    """Puts a horizontal strip with its left end at (x0, y0), turned `angle` degrees upwards."""
    rot = strip.rotate(angle, expand=True, resample=Image.NEAREST)
    cx = x0 + strip.width / 2.0 * math.cos(math.radians(angle))
    cy = y0 - strip.width / 2.0 * math.sin(math.radians(angle))
    _put(tile, rot, additive, cx, cy)


def _element_cast(tile, px, els, halos, f, points, ground, ring=None):
    """What W11's Cast layer leaves, as built: a halo at each point (halos switch), the ring in the element colour (halos switch, only where
    the cast has one: the Rift's burst, the Slam's impact), the element's decal on the ground (Sand's dust cloud with the halos switch, its
    dust decal without), and its motes. Not drawn for no element."""
    if not els:
        return
    cols = [glyphs.rgb(LANDS[e]) for e in els]
    soft = fx.glow_soft("pixel")
    decal_, motes_, dust = px.img["fx/spear/sigil/decals"], px.img["fx/spear/sigil/motes"], px.img["fx/spear/sigil/dust_sheet"]
    rng = np.random.default_rng(4100 + f)
    for gx, gy, r in ground:
        for j, e in enumerate(els):
            if e == 2 and halos:                       # Sand's cloud is one of the extra glows; off, Sand lays its dust decal
                sheet = dust.crop((32 * (f // 3 % 2), 0, 32 * (f // 3 % 2) + 32, 32))
                _put(tile, tint(_px(sheet, r * 2.2, r * 0.9), cols[j], 0.8), True, gx, gy)
            else:
                cell = decal_.crop((32 * DECAL_CELL[e], 0, 32 * DECAL_CELL[e] + 32, 32))
                _put(tile, tint(_px(cell, r * 2.0, r * 0.8), cols[j], 0.8), True, gx, gy + j)
    if halos:
        for i, (hx, hy) in enumerate(points):
            col = cols[i % len(cols)]
            _put(tile, tint(_px(soft, 0.9 * SCENE_K * 2, 0.9 * SCENE_K * 2), col, 0.45), True, hx, hy)
        if ring:
            cx, cy, r = ring
            ring_frame = fx.shock_ring().crop((128 * 2, 0, 128 * 3, 128))
            _put(tile, tint(_px(ring_frame, r * 2, r * 2 * 0.4), cols[min(1, len(cols) - 1)], 0.9), True, cx, cy)
    for k in range(6):
        e = els[k % len(els)]
        px_, py_, pr = ground[k % len(ground)] if ground else points[k % len(points)] + (20,)
        a = rng.random() * 6.28
        x = px_ + math.cos(a) * pr * (0.4 + 0.6 * rng.random())
        y = py_ - (3 + 4 * f) * (0.5 + rng.random())
        m = motes_.crop((16 * min(3, f // 2), 16 * e, 16 * min(3, f // 2) + 16, 16 * e + 16))
        _put(tile, tint(_px(m, 10, 10), cols[k % len(cols)]), True, x, y)


def _tear_core(tile, px, frame, cx, cy, half_w, half_h, glow, els, k=SCENE_K, glow_colour=TITAN):
    """A tear as the client draws it: the dark core, the lit copy 12 % wider (the glow), and the rim round that copy."""
    core = fx.rift_tear().crop((64 * frame, 0, 64 * frame + 64, 128))
    w, h = 2 * half_w * k, 2 * half_h * k
    _put(tile, _px(core, w, h), False, cx, cy)
    gw, gh = w * 1.12, h * 1.04
    _put(tile, tint(_px(core, gw, gh), glow_colour, 0.7), True, cx, cy)
    if els:
        rim = px.img["fx/spear/sigil/rim_tear"].crop((80 * frame, 0, 80 * frame + 80, 144))
        _put(tile, _two_tone(_px(rim, gw * RIM_SCALE["tear"][0], gh * RIM_SCALE["tear"][1]), [glyphs.rgb(LANDS[e]) for e in els[:2]]), True, cx, cy)


def _rim_strip(px, els, length, width, head_left, tile=56):
    band = px.img["fx/spear/sigil/rim_ribbon"]
    return _two_tone(_strip(band, length, width * RIM_REACH, tile), [glyphs.rgb(LANDS[e]) for e in els[:2]], first_left=head_left)


def _ring_core(tile, px, frame, cx, cy, radius, els, squash=0.4, colour=TITAN, white=0.0):
    ring = fx.shock_ring().crop((128 * frame, 0, 128 * frame + 128, 128))
    d = radius * 2
    _put(tile, tint(_px(ring, d, d * squash), colour), True, cx, cy)
    if white:
        _put(tile, tint(_px(ring, d * 0.8, d * 0.8 * squash), (255, 255, 255), white), True, cx, cy)
    if els:
        rim = px.img["fx/spear/sigil/rim_ring"].crop((152 * frame, 0, 152 * frame + 152, 152))
        s = d * RIM_SCALE["ring"]
        _put(tile, _two_tone(_px(rim, s, s * squash), [glyphs.rgb(LANDS[e]) for e in els[:2]]), True, cx, cy)


def scene_tile(px, row, els, halos, f):
    """One tile of the look sheet: effect `row` (0 Rift .. 4 Slam) at animation step f, with the element list `els` (empty = none)."""
    tile = Image.new("RGB", (SCENE_W, SCENE_H), (9, 11, 16))
    ImageDraw.Draw(tile).rectangle([0, SCENE_GROUND, SCENE_W, SCENE_H], fill=(13, 19, 17))
    K = SCENE_K
    violet, titan, lilac = fx.VIOLET, fx.TITAN, fx.LILAC
    rv = fx.ribbon_void("pixel")
    if row == 0:                                           # Rift Throw: the ribbon of the flying spear, the tear, the burst ring
        head_x = 66
        length = 62
        core = _strip(rv, length, 0.35 * K, 56)
        _lay(tile, core, False, head_x - length, 74, 0)
        _lay(tile, tint(_strip(rv, length, 0.35 * 1.6 * K, 56), violet), True, head_x - length, 74, 0)
        if els:
            _lay(tile, _rim_strip(px, els, length, 0.35 * 1.6 * K, head_left=False), True, head_x - length, 74, 0)
        _tear_core(tile, px, [0, 1, 2, 3, 4, 5, 6, 7][f], 118, 82, 0.625, 1.25, True, els)
        rr = 1.0 * K * min(1.0, (f + 1) / 3.0)
        _element_cast(tile, px, els, halos, f, [(170, 118)], [(170, SCENE_GROUND - 4, 34)], ring=(170, SCENE_GROUND - 4, 36))
        _ring_core(tile, px, [0, 0, 1, 1, 2, 2, 3, 3][f], 170, SCENE_GROUND - 4, max(8.0, rr * 1.15), els)
    elif row == 1:                                         # Void Dash: the tear at the start, the bolt, both teal
        sx, ex, by = 26, 196, 94
        _element_cast(tile, px, els, halos, f, [(sx, by), (ex, by)], [(110, SCENE_GROUND - 6, 30)])
        _tear_core(tile, px, 3, sx, by + 2, 0.5, 1.0, True, els, glow_colour=fx.TEAL)
        bolt = fx.beam_bolt().crop((0, 32 * (f % 4), 256, 32 * (f % 4) + 32))
        length = ex - sx - 8
        _lay(tile, tint(_px(bolt, length, 0.5 * K), (255, 255, 255)), True, sx + 8, by, 0)
        _lay(tile, tint(_px(bolt, length, 1.2 * K), fx.TEAL, 0.45), True, sx + 8, by, 0)
        if els:
            # the rim edges the bolt's core (0.5 wide): the beam texture's visible lightning is far narrower than its 1.2 glow quad
            rim = px.img["fx/spear/sigil/rim_ribbon"]
            tiles = max(1, int(length / (0.5 * K * 4)))
            strip = _strip(rim, length, 0.5 * K * RIM_REACH, length / tiles)
            _lay(tile, _two_tone(strip, [glyphs.rgb(LANDS[e]) for e in els[:2]], first_left=True), True, sx + 8, by, 0)
    elif row == 2:                                         # Shard Volley: three trails from the tip
        tipx, tipy = 22, 88
        ends = [(176, 52), (192, 90), (176, 128)]
        _element_cast(tile, px, els, halos, f, [(tipx, tipy)] + ends, [(tipx, SCENE_GROUND - 4, 22)] if False else [])
        for (ex, ey) in ends:
            dx, dy = ex - tipx, ey - tipy
            length = int(math.hypot(dx, dy))
            ang = math.degrees(math.atan2(-dy, dx))
            tw = 0.15 * 80 * 0.55
            tw = 0.15 * K * 2.0
            _lay(tile, tint(_strip(rv, length, tw, 36), lilac), True, tipx, tipy, ang)
            if els:
                _lay(tile, _rim_strip(px, els, length, tw, head_left=False, tile=36), True, tipx, tipy, ang)
            _put(tile, Image.new("RGBA", (6, 6), (255, 255, 255, 255)), True, ex, ey)
    elif row == 3:                                         # Void Chain: links, the hook, the contact tear
        K2 = 70
        link = Image.open(os.path.join(TEX, "fx", "spear", "chain_link.png")).convert("RGBA").rotate(90, expand=True)
        edge = Image.open(os.path.join(TEX, "fx", "spear", "chain_link_e.png")).convert("RGBA").rotate(90, expand=True)
        hook_x, hook_y = 150, 88
        n = 5
        for i in range(n):
            x = 16 + i * 22
            _put(tile, _px(link, 24, 8), False, x, hook_y)
            _put(tile, tint(_px(edge, 24, 8), (255, 255, 255), 0.85), True, x, hook_y)
        hook = fx.hook().rotate(90, expand=True)
        hw, hl = 0.25 * K2, 0.3 * K2
        _put(tile, _px(hook, hl * 2, hw * 2), False, hook_x, hook_y)
        if els:
            rim = px.img["fx/spear/sigil/rim_hook"].rotate(90, expand=True)
            s = RIM_SCALE["hook"]
            _put(tile, _two_tone(_px(rim, hl * 2 * s, hw * 2 * s), [glyphs.rgb(LANDS[e]) for e in els[:2]]), True, hook_x, hook_y)
        _tear_core(tile, px, [0, 0, 1, 2, 3, 3, 4, 5, 6, 7][f + 1 if f < 9 else 9], hook_x + 20, hook_y, 0.22, 0.45, True, els, k=K2, glow_colour=fx.TEAL)
        _element_cast(tile, px, els, halos, f, [(hook_x + 8, hook_y)], [(hook_x + 8, SCENE_GROUND - 6, 20)])
    else:                                                  # Sky Slam: the impact ring
        r = 2.0 * K * min(1.0, (f + 1) / 4.0)
        _element_cast(tile, px, els, halos, f, [(SCENE_W // 2, SCENE_GROUND - 20)], [(SCENE_W // 2, SCENE_GROUND - 8, 30)], ring=(SCENE_W // 2, SCENE_GROUND - 8, max(10.0, r * 0.55)))
        _ring_core(tile, px, [0, 0, 1, 1, 2, 2, 3, 3][f], SCENE_W // 2, SCENE_GROUND - 8, max(10.0, r), els, colour=titan, white=0.6)
    return tile


def element_scene_frames(px, font=None):
    """The five effects (rows) in no element, one, and two (columns; with the extra halos on and off), at SCENE_FRAMES steps: returns the
    frames, each the whole sheet."""
    font = font or _font(12)
    left, top = 96, 22
    frames = []
    for f in range(SCENE_FRAMES):
        sheet = Image.new("RGB", (left + 5 * SCENE_W + 4 * 4, top + 5 * SCENE_H + 4 * 4), (12, 10, 18))
        d = ImageDraw.Draw(sheet)
        for c, (title, els, halos) in enumerate(SCENE_COLUMNS):
            x = left + c * (SCENE_W + 4)
            d.text((x + 4, 4), title, fill=(230, 212, 255), font=font)
            for r in range(5):
                y = top + r * (SCENE_H + 4)
                sheet.paste(scene_tile(px, r, list(els), halos, f), (x, y))
                if c == 0:
                    d.text((6, y + 6), SCENE_ROWS[r], fill=(230, 212, 255), font=font)
        frames.append(sheet)
    return frames


def gif(path, frames, durations):
    pal = [f.convert("P", palette=Image.ADAPTIVE, colors=160) for f in frames]
    pal[0].save(path, save_all=True, append_images=pal[1:], duration=durations, loop=0, disposal=2, optimize=False)


def element_gifs(out, outdir, stamp=""):
    """One GIF (sigil-motes): the six elements' mote frames and decals together (tinted, additive)."""
    made = []
    motes_ = out.img["fx/spear/sigil/motes"]
    decal_ = out.img["fx/spear/sigil/decals"]
    frames = []
    for k in range(4):
        bg = Image.new("RGB", (6 * 96 + 8, 96 * 2 + 16), (8, 12, 10))
        for i, land in enumerate(LANDS):
            c = glyphs.rgb(land)
            over(bg, big(tint(motes_.crop((16 * k, 16 * i, 16 * k + 16, 16 * i + 16)), c), 5), True, 4 + i * 96, 4)
            cell = DECAL_CELL[i]
            over(bg, big(tint(decal_.crop((32 * cell, 0, 32 * cell + 32, 32)), c), 3), True, 4 + i * 96, 96 + 12)
        frames.append(bg)
    p = os.path.join(outdir, "sigil-motes%s.gif" % stamp)
    gif(p, frames, 140)
    made.append(p)
    return made


def rim_gifs(out, outdir, stamp=""):
    """The element GIF (W11R): the five round-2 effects, each with no element, one and two elements, with the extra halos on and off
    (rims on in every element column), animated over eight steps; and its still (the sheet at the fourth step)."""
    frames = element_scene_frames(out)
    p = os.path.join(outdir, "sigil-elements%s.gif" % stamp)
    gif(p, frames, 140)
    still = os.path.join(outdir, "sigil-elements-frames%s.png" % stamp)
    frames[3].save(still, optimize=True)
    return [p, still]


# ------------------------------------------------------------------ main
def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--out", default=TEX, help="textures folder to write into (default: the mod's resources)")
    ap.add_argument("--no-write", action="store_true", help="only build, assert and draw the review sheet")
    ap.add_argument("--shots", default="", help="also write the look sheets and GIFs into this folder")
    ap.add_argument("--date", default="", help="a date (YYYY-MM-DD) appended to the look sheets' file names")
    args = ap.parse_args(argv)
    built = {}
    problems = []
    for mode in ("pixel", "smooth"):
        out = build(mode)
        problems += ["%s (glow=%s)" % (p, mode) for p in check(out, mode)]
        if digest(out) != digest(build(mode)):
            problems.append("the build is not deterministic (two runs differ, glow=%s)" % mode)
        built[mode] = out
    g = glyphs.check()
    problems += ["sigil_glyphs: " + p for p in g]
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    px, sm = built["pixel"], built["smooth"]
    os.makedirs(PREVIEW, exist_ok=True)
    sheet = review_sheet(px, sm)
    sheet.save(os.path.join(PREVIEW, "sigil_fx_sheet.png"), optimize=True)
    files = [(name, im) for name, im in px.img.items()]
    for name, im in sm.img.items():
        if sm.spec[name].get("glow"):
            if im.size != px.img[name].size:
                print("FAIL %s: the smooth twin is %s, the pixel one %s" % (name, im.size, px.img[name].size))
                return 1
            files.append((smooth_name(name), im))
    if not args.no_write:
        for name, im in files:
            path = os.path.join(args.out, name + ".png")
            os.makedirs(os.path.dirname(path), exist_ok=True)
            im.save(path, optimize=True)
    if args.shots:
        os.makedirs(args.shots, exist_ok=True)
        stamp = ("-" + args.date) if args.date else ""
        for state in ("empty", "two", "refused"):
            screen_mock(px, state).save(os.path.join(args.shots, "sigil-screen-%s%s.png" % (state, stamp)), optimize=True)
        font = mc_font()
        if font is None:
            print("skip: the bind panel sheet and the screen's text want the game's font (libs/mc-extra.jar is not there)")
        else:
            cs, most = confirm_sheet(px, font)
            cs.save(os.path.join(args.shots, "sigil-confirm%s.png" % stamp), optimize=True)
            if most > CONFIRM_LINES:
                print("FAIL the bind panel's question wraps to %d lines in the game's font; the panel draws %d" % (most, CONFIRM_LINES))
                return 1
        rs, frames = rite_sheet(px)
        rs.save(os.path.join(args.shots, "sigil-rite-frames%s.png" % stamp), optimize=True)
        gif(os.path.join(args.shots, "sigil-rite%s.gif" % stamp), frames, 600)
        for p in element_gifs(px, args.shots, stamp) + rim_gifs(px, args.shots, stamp):
            print("gif:", p)
        sheet.save(os.path.join(args.shots, "sigil-fx-sheet%s.png" % stamp), optimize=True)
    print("ok: %d textures (%d with a smooth twin), sha256 %s; sheet tools/out/sigil_fx_sheet.png%s"
          % (len(files), len(files) - len(px.img), digest(px)[:12], "" if not args.no_write else " (not written)"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
