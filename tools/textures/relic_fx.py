"""The relic textures of round 3 (plan 3.7, 3.12): the Sigil Altar's relic glyphs (chunk R3d: the Void Sigil and the Heart of the End, each in
three states) and the overcharged Void Dash's small rift disc (chunk R3e), painted from code with numpy + Pillow (no randomness at all, so two
runs are byte-identical).

    python -P tools/textures/relic_fx.py [--out DIR] [--no-write] [--shots DIR] [--date YYYY-MM-DD]

(-P, not -I: Pillow and numpy live in the user site-packages.) Writes gui/spear/relic_glyphs.png under
resources/assets/wakingworld/textures/ after asserting it, and always the review sheet tools/out/relic_fx_sheet.png (the strip at 1x and 8x,
and the two relic sockets over the screen's own socket frames, tinted as the client tints them) and tools/out/relic_fx_stage.png (the
altar screen's stage mocked from the textures with both relic sockets in place). --shots DIR also writes both there, with the date in
their names. Edit this script, not the PNG (BUILDING.md); the glyphs stay `draft` until the owner's look review.

rift_small (+ rift_small_smooth), 32x32 (R3e): the overcharged Void Dash's rift, a smaller twin of the Rift Throw's turning disc: three spiral arms
round a dark hollow, a lit rim, additive, in the spear's own ramp. The client draws it flat at the dash's start point for the rift's 40 ticks
(client/fx/effects/DashFx), turning, and picks the pixel or the smooth flavour by `spearSmoothGlow` like the other glows. Draft until the owner's look.

The R3f textures (plan 3.2, 3.8, 3.12):

charge_ring (500x20: 25 frames of 20x20) and charge_ring_over (364x26: 14 frames of 26x26): the HUD's charge rings, baked as axis-aligned
frames so that the client never rotates a sprite (a rotated sprite breaks the pixel grid). charge_ring frame k has k of 24 segments lit
(a ring of radius 8-9.5 round the crosshair, its pixels dealt out to the segments in order of their angle from the top, clockwise; odd
segments one step darker so the segments read), and the pips baked in: one pixel just inside the ring at the start of segments 0, 8
and 16, white, dim until the ring has reached them (the pip at 1 is the one at the top, lit with segment 24). charge_ring_over frame k
(0-12) has k of 12 segments lit on a ring of radius 11-12.6, and frame 13 is the "ready" frame: every segment lit, a second thin ring
inside. Both are greyscale: the client tints them (the ability's colour; the over ring violet, and white-violet when ready). The
unlit segments are dim at 35-40 % alpha.

soul_wisp / soul_kill (+ _smooth), 16x64 (4 frames of 16x16, one under the other): the head of a life-steal wisp (plan 3.8), additive: a
lilac orb with a white core and a violet rim, its edge wobbling a little from frame to frame (the client steps the frames); the kill's is
larger and carries a pale face-like smear, an oval with a tail trailing down, and two dark pixels for eyes (the void colour, opaque: the
client draws the kill head once translucent so that they are dark and once additive so that the face glows round them). soul_ribbon, 32x8
(U along the ribbon, tiles; V across): the wisp's tail, a bright lilac middle line, a violet haze either side and thin streaks along it.
Draft until the owner's look.

relic_glyphs, 48x24: six 16x12 cells. Rows: the Void Sigil (top), the Heart of the End (bottom). Columns: empty (the outline only, dark, at 35 %
alpha: the relic is not carried), filled (the whole glyph in the relic's 8-step ramp with its core: bound), carried (the outline lit, the inside
dim: carried, not bound). The client (client/spear/SigilScreen and SigilRiteFx) reads the cells by these numbers.

The look, in the sigil screen's language (sigil_fx.py): hard pixel art, nearest, light from the top left, each relic in its own 8-step ramp from
the void to near white (step 5 its colour exactly; sigil_fx.ramp's rule). The Void Sigil (#7A3CFF, a deep violet) is a slit eye: an almond rim
round a lit iris with the void's own black slit; the Heart of the End (#F0DCFF, a pale lilac) is a faceted heart with a near-white core.
"""
import argparse
import hashlib
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import spear_fx as fx  # noqa: E402  (the round-2 palette and helpers: one look)

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
TEX = os.path.join(ROOT, "resources", "assets", "wakingworld", "textures")
PREVIEW = os.path.join(ROOT, "tools", "out")

CELL_W, CELL_H = 16, 12
COLUMNS = ("empty", "filled", "carried")
RELICS = ("void", "heart")
COLOURS = {"void": fx.hexc("#7A3CFF"), "heart": fx.hexc("#F0DCFF")}
EMPTY_ALPHA = int(round(0.35 * 255))
VOID, WHITE = fx.VOID, fx.WHITE


# ------------------------------------------------------------------ the ramps (sigil_fx.ramp's rule, for a colour that is no land's)
def _scaled(c, t):
    """The colour at brightness t (0..1) on its way up from the void: hue kept, a breath of the void's own indigo in the dark."""
    return tuple(int(round(VOID[i] * (1.0 - t) * 0.5 + c[i] * t)) for i in range(3))


def ramp(c):
    """An 8-step ramp, void to near white: step 5 is the colour exactly."""
    return [VOID, _scaled(c, 0.16), _scaled(c, 0.32), _scaled(c, 0.50), _scaled(c, 0.72), c, fx.mix(c, WHITE, 0.45), fx.mix(c, WHITE, 0.86)]


RAMPS = {r: ramp(COLOURS[r]) for r in RELICS}


# ------------------------------------------------------------------ the shapes (masks and ramp steps, 16x12, -1 = clear)
def _cells():
    x, y = fx.grid(CELL_W, CELL_H)
    return x, y


def void_eye():
    """The Void Sigil: a slit eye. An almond rim (two circle arcs meeting in points at the ends), a lit iris round a black slit, a glint up
    left, light from the top left (the rim brighter on its upper half)."""
    x, y = _cells()
    cx, cy = 8.0, 6.0
    # the almond: inside two circles of radius R whose centres sit above and below the middle
    R, off = 8.6, 3.6
    upper = np.hypot(x - cx, y - (cy + off)) <= R          # the circle whose top arc is the upper lid
    lower = np.hypot(x - cx, y - (cy - off)) <= R          # the circle whose bottom arc is the lower lid
    almond = upper & lower & (np.abs(x - cx) <= 7.9)
    inner = (np.hypot(x - cx, y - (cy + off)) <= R - 1.15) & (np.hypot(x - cx, y - (cy - off)) <= R - 1.15) & (np.abs(x - cx) <= 6.8)
    rim = almond & ~inner
    iris = np.hypot((x - cx) / 1.0, (y - cy) / 1.0) <= 3.6
    slit = (np.abs(x - cx) <= 0.9) & (np.abs(y - cy) <= 3.0)
    idx = np.full((CELL_H, CELL_W), -1)
    idx[rim] = np.where(y[rim] < cy, 6, 4)                 # lit from above
    sclera = inner & ~iris
    idx[sclera] = 1                                         # the eye's white is the void's dark: a glyph of the void
    r = np.hypot(x - cx, y - cy)
    idx[iris] = np.where(r[iris] > 2.6, 4, 5)
    idx[iris & (x < cx) & (y < cy) & (r > 1.2)] = 6         # the lit upper left of the iris
    idx[slit & iris] = 0
    gx, gy = int(cx - 3), int(cy - 2)
    idx[gy, gx] = 7                                         # the glint
    return idx


def heart_faceted():
    """The Heart of the End: a faceted heart. Two round lobes over a point (the pixel heart's own outline), cut into facets by lines from its
    middle (light from the top left lights the upper-left facets), a darker rim and a near-white core of 2-3 px in the middle."""
    x, y = _cells()
    cx, cy = 8.0, 5.0
    lobes = (np.hypot(x - 4.5, y - 3.5) <= 3.6) | (np.hypot(x - 11.5, y - 3.5) <= 3.6)
    # the point: below the lobes' middle line, inside the two lines from the cell's sides down to (8, 11.6)
    left = (y - 3.5) <= (x - 0.8) * (11.6 - 3.5) / (8.0 - 0.8)
    right = (y - 3.5) <= (15.2 - x) * (11.6 - 3.5) / (15.2 - 8.0)
    point = (y >= 3.5) & left & right
    mask = lobes | point
    pad = np.pad(mask, 1, constant_values=False)
    edge = mask & ~(pad[:-2, 1:-1] & pad[2:, 1:-1] & pad[1:-1, :-2] & pad[1:-1, 2:])
    ang = np.degrees(np.arctan2(y - cy, x - cx)) % 360.0
    facet = ((ang + 30.0) % 360.0 // 60).astype(int)       # six facets round the middle, one centred straight up
    # y down: 270 degrees is up; the upper-left facets are the lit ones
    lit = {0: 3, 1: 3, 2: 4, 3: 5, 4: 5, 5: 4}
    idx = np.full((CELL_H, CELL_W), -1)
    for k, step in lit.items():
        idx[mask & (facet == k)] = step
    idx[edge] = np.where(x[edge] + y[edge] < 12.0, 5, 2)    # the rim: lit up left, dark down right
    r = np.hypot(x - cx, y - cy)
    idx[mask & (r <= 2.4)] = 6
    idx[mask & (np.abs(x - cx) <= 1.0) & (np.abs(y - cy) <= 1.0)] = 7      # the near-white core
    return idx


SHAPES = {"void": void_eye, "heart": heart_faceted}


# ------------------------------------------------------------------ the three columns
def outline_of(idx):
    """The glyph's outer outline: shape pixels with a clear 4-neighbour or on the cell's edge."""
    mask = idx >= 0
    pad = np.pad(mask, 1, constant_values=False)
    return mask & ~(pad[:-2, 1:-1] & pad[2:, 1:-1] & pad[1:-1, :-2] & pad[1:-1, 2:])


def column(relic, kind):
    """One 16x12 RGBA cell: empty (outline, step 2, 35 % alpha), filled (the glyph), carried (outline lit, inside dim)."""
    idx = SHAPES[relic]()
    cols = np.array(RAMPS[relic], dtype=np.uint8)
    mask = idx >= 0
    line = outline_of(idx)
    rgb = np.zeros((CELL_H, CELL_W, 3), dtype=np.uint8)
    alpha = np.zeros((CELL_H, CELL_W), dtype=np.uint8)
    if kind == "filled":
        rgb[mask] = cols[np.clip(idx[mask], 0, 7)]
        alpha[mask] = 255
    elif kind == "empty":
        rgb[line] = cols[2]
        alpha[line] = EMPTY_ALPHA
    else:
        inside = mask & ~line
        rgb[inside] = cols[np.clip(np.minimum(idx[inside], 2), 0, 7)]          # dim: no step above 2 inside
        alpha[inside] = 255
        rgb[line] = cols[6]
        alpha[line] = 255
    return Image.fromarray(np.dstack([rgb, alpha[..., None]]).astype(np.uint8), "RGBA")


def relic_glyphs():
    """48x24: rows Void, Heart; columns empty, filled, carried."""
    sheet = Image.new("RGBA", (CELL_W * 3, CELL_H * 2), (0, 0, 0, 0))
    for r, relic in enumerate(RELICS):
        for c, kind in enumerate(COLUMNS):
            sheet.paste(column(relic, kind), (c * CELL_W, r * CELL_H))
    return sheet


# ------------------------------------------------------------------ the overcharged Dash's small rift (32x32, both glow flavours)
RIFT_SIZE = 32


def rift_small(mode):
    """The small rift disc: a three-arm spiral round a dark hollow, a lit rim at r 13, fading to nothing at the edge so the quad's square never
    shows. `mode` is the glow switch: "pixel" quantises colour and alpha to the spear's ramp, "smooth" does not (spear_fx.glow)."""
    x, y = fx.grid(RIFT_SIZE, RIFT_SIZE)
    dx, dy = x - RIFT_SIZE / 2.0, y - RIFT_SIZE / 2.0
    r = np.hypot(dx, dy)
    th = np.arctan2(dy, dx)
    arms = (0.5 + 0.5 * np.cos(3.0 * th - 0.62 * r)) ** 2.0      # three arms, wound the way the Rift Throw's swirl turns
    body = fx.smoothstep(15.6, 11.2, r)                            # 1 inside, 0 at the edge
    hollow = fx.smoothstep(1.6, 4.8, r)                            # the dark middle the arms are drawn into
    rim = np.exp(-(((r - 13.2) / 1.25) ** 2))
    heat = np.clip(0.16 * body + 0.62 * arms * body * hollow + 0.58 * rim, 0.0, 1.0)
    heat = np.where(r < 3.0, 0.12 * body, heat)                    # a faint ember in the hollow: it reads as a hole in the glow
    a = np.clip(body * hollow * (0.30 + 0.70 * np.maximum(arms, rim)), 0.0, 1.0)
    a = np.where(r > 15.4, 0.0, a)
    return fx.glow(heat, a, mode, white_at=0.97)



# ------------------------------------------------------------------ the HUD charge rings (R3f, plan 3.2)
RING_SIZE, RING_SEGS = 20, 24                 # charge_ring: 25 frames of 20x20, 0-24 lit
OVER_SIZE, OVER_SEGS = 26, 12                 # charge_ring_over: 14 frames of 26x26, 0-12 lit, then ready
RING_BAND, OVER_BAND = (7.9, 9.5), (11.0, 12.6)
LIT_TONES = (255, 214)                         # even and odd segments, lit (greyscale; the client tints)
UNLIT_TONE, UNLIT_ALPHA = 150, (100, 80)       # even and odd segments, unlit
PIP_UNLIT_ALPHA = 150


def ring_segments(size, band, n):
    """The segment (0..n-1) of every ring pixel, -1 elsewhere. The ring is the pixels whose centre is within `band` of the middle; they are
    dealt out in order of their angle from the top, clockwise, as evenly as the pixel count allows (so every segment has the same number
    of pixels, give or take one, and no segment is a sliver)."""
    c = size / 2.0
    ys, xs = np.mgrid[0:size, 0:size]
    dx, dy = xs + 0.5 - c, ys + 0.5 - c
    r = np.hypot(dx, dy)
    th = np.degrees(np.arctan2(dx, -dy)) % 360.0
    ring = [(int(y), int(x)) for y, x in np.argwhere((r >= band[0]) & (r < band[1]))]
    ring.sort(key=lambda p: (th[p], r[p]))
    seg = np.full((size, size), -1, dtype=int)
    for rank, p in enumerate(ring):
        seg[p] = rank * n // len(ring)
    return seg


def ring_pips(size, seg, n):
    """The three pips of the charge ring, two pixels each (as (y, x) pixels, nearest the ring first): just inside the ring at the first pixel (by
    angle) of segments 0, n/3 and 2n/3, so pips 0-1 are the "full" pip at the top, 2-3 the one at a third and 4-5 the one at two thirds."""
    c = size / 2.0
    pips = []
    for k in range(3):
        cells = [tuple(int(v) for v in p) for p in np.argwhere(seg == k * n // 3)]
        first = min(cells, key=lambda p: (round(float(np.degrees(np.arctan2(p[1] + 0.5 - c, -(p[0] + 0.5 - c))) % 360.0), 4), p))
        dx, dy = first[1] + 0.5 - c, first[0] + 0.5 - c
        r = math.hypot(dx, dy)
        for back in (1.6, 2.6):
            pips.append((int(math.floor(c + dy * (r - back) / r)), int(math.floor(c + dx * (r - back) / r))))
    return pips


def ring_frame(size, seg, n, lit, pips=None, ready=False):
    """One ring frame (size x size RGBA): `lit` segments lit from the top, the rest dim. The pips are lit when the ring has reached them."""
    rgb = np.zeros((size, size, 3), dtype=np.uint8)
    a = np.zeros((size, size), dtype=np.uint8)
    for y, x in zip(*np.nonzero(seg >= 0)):
        k = seg[y, x]
        if k < lit:
            rgb[y, x] = LIT_TONES[k % 2]
            a[y, x] = 255
        else:
            rgb[y, x] = UNLIT_TONE
            a[y, x] = UNLIT_ALPHA[k % 2]
    if pips:
        for j, (y, x) in enumerate(pips):
            pip = j // 2
            reached = lit >= (n if pip == 0 else pip * n // 3)      # pip 0 is "full" (at the top), 1 and 2 a third and two thirds
            rgb[y, x] = 255
            a[y, x] = 255 if reached else PIP_UNLIT_ALPHA
    if ready:
        # the ready frame: a second thin ring inside, every segment at full tone
        c = size / 2.0
        ys, xs = np.mgrid[0:size, 0:size]
        r = np.hypot(xs + 0.5 - c, ys + 0.5 - c)
        inner = (r >= OVER_BAND[0] - 1.35) & (r < OVER_BAND[0] - 0.35) & (seg < 0)
        rgb[inner] = 255
        a[inner] = 150
        rgb[seg >= 0] = 255
    return Image.fromarray(np.dstack([rgb, a[..., None]]), "RGBA")


def charge_ring():
    seg = ring_segments(RING_SIZE, RING_BAND, RING_SEGS)
    pips = ring_pips(RING_SIZE, seg, RING_SEGS)
    sheet = Image.new("RGBA", (RING_SIZE * (RING_SEGS + 1), RING_SIZE), (0, 0, 0, 0))
    for k in range(RING_SEGS + 1):
        sheet.paste(ring_frame(RING_SIZE, seg, RING_SEGS, k, pips), (k * RING_SIZE, 0))
    return sheet


def charge_ring_over():
    seg = ring_segments(OVER_SIZE, OVER_BAND, OVER_SEGS)
    sheet = Image.new("RGBA", (OVER_SIZE * (OVER_SEGS + 2), OVER_SIZE), (0, 0, 0, 0))
    for k in range(OVER_SEGS + 1):
        sheet.paste(ring_frame(OVER_SIZE, seg, OVER_SEGS, k), (k * OVER_SIZE, 0))
    sheet.paste(ring_frame(OVER_SIZE, seg, OVER_SEGS, OVER_SEGS, ready=True), ((OVER_SEGS + 1) * OVER_SIZE, 0))
    return sheet


# ------------------------------------------------------------------ the soul wisp (R3f, plan 3.8)
SOUL_FRAME = 16
SOUL_FRAMES = 4


def _soul_orb(k, radius, kill):
    """One 16x16 heat field (0..1) and alpha (0..1) of the wisp head, frame k: a round body whose edge wobbles, a hot middle, a short
    flame trailing down (the ribbon comes in behind it); the kill's head is the same, larger, with a face's oval in it."""
    x, y = fx.grid(SOUL_FRAME, SOUL_FRAME)
    cx, cy = SOUL_FRAME / 2.0, SOUL_FRAME / 2.0 - (0.1 if kill else 0.4)
    dx, dy = x - cx, y - cy
    th = np.arctan2(dy, dx)
    ph = k * 1.3
    wob = 1.0 + 0.09 * np.sin(3 * th + ph) + 0.07 * np.sin(5 * th - 1.6 * ph) + 0.05 * np.sin(2 * th + 2.1 * ph)
    R = radius * wob
    d = np.hypot(dx, dy) / R
    # the flame: a narrow drop below the orb, longer on the odd frames
    tail_len = (0.4 + 0.4 * (k % 2)) if kill else (1.5 + 0.7 * (k % 2))
    below = (dy > 0) & (np.abs(dx) < (1.4 + 0.5 * kill) * np.clip(1 - dy / (radius + tail_len), 0, 1)) & (dy < radius + tail_len)
    tail = np.where(below, np.clip(1 - dy / (radius + tail_len), 0, 1) * 0.75, 0.0)
    h = np.clip(1.0 - d ** 1.3, 0, 1)
    h = np.maximum(h, tail * np.clip(1.0 - (np.abs(dx) / (1.6 + 0.5 * kill)), 0, 1))
    core = np.exp(-(np.hypot(dx, dy) / (radius * (0.30 if kill else 0.36))) ** 2)
    h = np.clip(np.maximum(h, 0.0) * 0.82 + core * (0.14 if kill else 0.36), 0, 1)
    a = np.clip(h * 1.5, 0, 1)
    return h, a, dx, dy


def soul_orb(kill, mode):
    """The 16x64 strip of a wisp head (4 frames), `mode` the glow switch. The kill's has the face."""
    frames = []
    for k in range(SOUL_FRAMES):
        radius = (6.2 if kill else 5.4) + (0.35 if k in (1, 3) else 0.0) * (1 if k == 1 else -1)
        h, a, dx, dy = _soul_orb(k, radius, kill)
        if kill:
            # the face: a pale oval (the smear), 4.4 wide and 6.6 tall, lighter than the body round it; two dark pixels for eyes
            fx_, fy_ = 0.0, -0.5
            oval = ((dx - fx_) / 2.2) ** 2 + ((dy - fy_) / 3.3) ** 2 <= 1.0
            h = np.where(oval, np.maximum(h, 0.90 + 0.03 * (k % 2)), h)
            a = np.where(oval, 1.0, a)
        img = fx.glow(h, a, mode, white_at=0.985 if kill else 0.95)
        if kill:
            px = np.array(img)
            ex = SOUL_FRAME // 2
            ey = SOUL_FRAME // 2 - 2
            for ox in (-2, 1):
                px[ey, ex + ox] = list(fx.VOID) + [255]                 # a dark eye: opaque void colour (nothing when added, black when blended)
            img = Image.fromarray(px, "RGBA")
        frames.append(img)
    sheet = Image.new("RGBA", (SOUL_FRAME, SOUL_FRAME * SOUL_FRAMES), (0, 0, 0, 0))
    for k, im in enumerate(frames):
        sheet.paste(im, (0, k * SOUL_FRAME))
    return sheet


def soul_ribbon():
    """32x8, tiles in U: the wisp's tail. A bright lilac line down the middle two rows, a violet haze either side, faint streaks along it."""
    w, h = 32, 8
    x, y = fx.grid(w, h)
    d = np.abs(y - 4.0) / 4.0
    n = fx.fbm(x / w * 4, y / h * 2, 4, 2, 77, 3)
    streak = fx.fbm(x / w * 8 + 1.5, y / h * 1, 8, 1, 78, 2)
    heat = np.where(d < 0.30, 0.78 + 0.18 * streak, 0.22 + 0.34 * (1 - d) * (0.5 + n))
    heat = np.where(d < 0.12, 0.90, heat)
    a = 1.0 - fx.smoothstep(0.55, 1.0, d) * 0.97
    a = a * (0.62 + 0.38 * streak)
    heat = np.clip(heat, 0, 0.98)
    return fx.to_img(fx.quant(heat), fx.levels(a))


def build():
    return {"gui/spear/relic_glyphs": relic_glyphs(), "fx/spear/rift_small": rift_small("pixel"), "fx/spear/rift_small_smooth": rift_small("smooth"),
            "gui/spear/charge_ring": charge_ring(), "gui/spear/charge_ring_over": charge_ring_over(),
            "fx/spear/soul_wisp": soul_orb(False, "pixel"), "fx/spear/soul_wisp_smooth": soul_orb(False, "smooth"),
            "fx/spear/soul_kill": soul_orb(True, "pixel"), "fx/spear/soul_kill_smooth": soul_orb(True, "smooth"),
            "fx/spear/soul_ribbon": soul_ribbon()}


# ------------------------------------------------------------------ checks
def check(out):
    problems = []
    im = out["gui/spear/relic_glyphs"]
    if im.size != (48, 24) or im.mode != "RGBA":
        problems.append("relic_glyphs is %s %s, not 48x24 RGBA" % (im.size, im.mode))
        return problems
    a = np.asarray(im)
    cells = {}
    for r, relic in enumerate(RELICS):
        for c, kind in enumerate(COLUMNS):
            cell = a[r * CELL_H:(r + 1) * CELL_H, c * CELL_W:(c + 1) * CELL_W]
            cells[(relic, kind)] = cell
            if not (cell[..., 3] > 0).any():
                problems.append("%s/%s is empty" % (relic, kind))
            if ((cell[..., 3] == 0) & (cell[..., :3].sum(axis=2) > 0)).any():
                problems.append("%s/%s has colour under clear pixels" % (relic, kind))
            alphas = set(np.unique(cell[..., 3]).tolist())
            allowed = {0, EMPTY_ALPHA} if kind == "empty" else {0, 255}
            if not alphas <= allowed:
                problems.append("%s/%s has alpha levels %s (allowed %s)" % (relic, kind, sorted(alphas), sorted(allowed)))
            # every colour is a step of the relic's own ramp
            ramp_set = {tuple(c_) for c_ in RAMPS[relic]}
            for px in cell[cell[..., 3] > 0][:, :3].tolist():
                if tuple(px) not in ramp_set:
                    problems.append("%s/%s has a colour off its ramp: %s" % (relic, kind, px))
                    break
    problems += check_rift(out)
    problems += check_r3f(out)
    keys = list(cells)
    for i in range(len(keys)):
        for j in range(i + 1, len(keys)):
            if np.array_equal(cells[keys[i]], cells[keys[j]]):
                problems.append("cells %s and %s are the same" % (keys[i], keys[j]))
    # the filled cell keeps the whole shape; the empty and carried cells keep its outline
    for relic in RELICS:
        filled = cells[(relic, "filled")][..., 3] > 0
        for kind in ("empty", "carried"):
            if ((cells[(relic, kind)][..., 3] > 0) & ~filled).any():
                problems.append("%s/%s reaches outside the glyph" % (relic, kind))
    # the colours: step 5 of each ramp is the client's colour (ElementFx.VOID_RELIC_COLOUR, HEART_RELIC_COLOUR)
    if RAMPS["void"][5] != (0x7A, 0x3C, 0xFF) or RAMPS["heart"][5] != (0xF0, 0xDC, 0xFF):
        problems.append("the ramps' step 5 is not the relic colours")
    # the Heart's core: 2 to 3 px across of the near-white step in the filled cell
    heart = cells[("heart", "filled")]
    core = np.all(heart[..., :3] == np.array(RAMPS["heart"][7], dtype=np.uint8), axis=2) & (heart[..., 3] > 0)
    ys, xs = np.nonzero(core)
    if len(xs) == 0 or not (2 <= xs.max() - xs.min() + 1 <= 3):
        problems.append("the Heart's core is not 2-3 px across")
    # the Void's slit: void-black pixels in the filled cell's middle column pair
    eye = cells[("void", "filled")]
    slit = np.all(eye[..., :3] == np.array(VOID, dtype=np.uint8), axis=2) & (eye[..., 3] > 0)
    if slit[:, 7:9].sum() < 4:
        problems.append("the Void Sigil has no slit")
    return problems


def check_rift(out):
    problems = []
    pixel, smooth = out["fx/spear/rift_small"], out["fx/spear/rift_small_smooth"]
    for name, im in (("rift_small", pixel), ("rift_small_smooth", smooth)):
        if im.size != (RIFT_SIZE, RIFT_SIZE) or im.mode != "RGBA":
            problems.append("%s is %s %s, not 32x32 RGBA" % (name, im.size, im.mode))
            return problems
        a = np.asarray(im)
        if not (a[..., 3] > 0).any():
            problems.append("%s is empty" % name)
        if ((a[..., 3] == 0) & (a[..., :3].sum(axis=2) > 0)).any():
            problems.append("%s has colour under clear pixels" % name)
        border = np.concatenate([a[0, :, 3], a[-1, :, 3], a[:, 0, 3], a[:, -1, 3]])
        if (border > 0).any():
            problems.append("%s touches the edge of its quad" % name)
    # the pixel flavour is on the spear's own palette and on its 8 alpha levels
    a = np.asarray(pixel)
    pal = {tuple(c) for c in fx.PAL}
    for px in a[a[..., 3] > 0][:, :3].tolist():
        if tuple(px) not in pal:
            problems.append("rift_small has a colour off the palette: %s" % px)
            break
    if not set(np.unique(a[..., 3]).tolist()) <= set([0] + fx.A8):
        problems.append("rift_small has alpha levels off the 8 steps: %s" % sorted(set(np.unique(a[..., 3]).tolist())))
    if len(np.unique(np.asarray(smooth)[..., 3])) < 12:
        problems.append("rift_small_smooth has too few alpha values to be smooth")
    # the hollow: the middle of the disc is dimmer than the rim
    lum = lambda im_: np.asarray(im_)[..., :3].astype(float).sum(axis=2) * (np.asarray(im_)[..., 3] / 255.0)
    c = lum(pixel)
    yy, xx = np.mgrid[0:RIFT_SIZE, 0:RIFT_SIZE]
    rr = np.hypot(xx + 0.5 - 16.0, yy + 0.5 - 16.0)
    if not c[rr < 3.0].mean() < c[(rr > 12.0) & (rr < 14.5)].mean() * 0.5:
        problems.append("rift_small has no hollow: its middle is not dimmer than its rim")
    return problems


def check_r3f(out):
    """The R3f textures: the rings' frames (sizes, lit counts, pips, nothing off the ring), the wisp strips (sizes, palette, the kill's two eyes,
    the borders clear) and the ribbon (size, palette, tiling edges)."""
    problems = []
    ring, over = out["gui/spear/charge_ring"], out["gui/spear/charge_ring_over"]
    if ring.size != (RING_SIZE * (RING_SEGS + 1), RING_SIZE) or ring.size != (500, 20):
        problems.append("charge_ring is %s, not 500x20" % (ring.size,))
        return problems
    if over.size != (OVER_SIZE * (OVER_SEGS + 2), OVER_SIZE) or over.size != (364, 26):
        problems.append("charge_ring_over is %s, not 364x26" % (over.size,))
        return problems
    seg = ring_segments(RING_SIZE, RING_BAND, RING_SEGS)
    pips = ring_pips(RING_SIZE, seg, RING_SEGS)
    counts = [int((seg == k).sum()) for k in range(RING_SEGS)]
    if min(counts) < 2 or max(counts) - min(counts) > 1:
        problems.append("the ring's segments are uneven: %s" % counts)
    if any(seg[y, x] >= 0 for y, x in pips):
        problems.append("a pip sits on the ring")
    a = np.asarray(ring)
    for k in range(RING_SEGS + 1):
        f = a[:, k * RING_SIZE:(k + 1) * RING_SIZE]
        lit = (f[..., 3] == 255) & (seg >= 0)
        want = int(((seg >= 0) & (seg < k)).sum())
        if int(lit.sum()) != want:
            problems.append("charge_ring frame %d has %d lit ring pixels, wanted %d" % (k, int(lit.sum()), want))
        if ((f[..., 3] > 0) & (seg < 0)).sum() != len(pips):
            problems.append("charge_ring frame %d has pixels off the ring and the pips" % k)
        for j, (y, x) in enumerate(pips):
            reached = k >= (RING_SEGS if j // 2 == 0 else (j // 2) * RING_SEGS // 3)
            if (f[y, x, 3] == 255) != reached:
                problems.append("charge_ring frame %d: pip %d is %s, wanted %s" % (k, j, "lit" if f[y, x, 3] == 255 else "dim", "lit" if reached else "dim"))
    oseg = ring_segments(OVER_SIZE, OVER_BAND, OVER_SEGS)
    ocounts = [int((oseg == k).sum()) for k in range(OVER_SEGS)]
    if min(ocounts) < 4 or max(ocounts) - min(ocounts) > 1:
        problems.append("the over ring's segments are uneven: %s" % ocounts)
    b = np.asarray(over)
    frames = [b[:, k * OVER_SIZE:(k + 1) * OVER_SIZE] for k in range(OVER_SEGS + 2)]
    for k in range(OVER_SEGS + 1):
        lit = (frames[k][..., 3] == 255) & (oseg >= 0)
        want = int(((oseg >= 0) & (oseg < k)).sum())
        if int(lit.sum()) != want:
            problems.append("charge_ring_over frame %d has %d lit ring pixels, wanted %d" % (k, int(lit.sum()), want))
        if k < OVER_SEGS and ((frames[k][..., 3] > 0) & (oseg < 0)).any():
            problems.append("charge_ring_over frame %d has pixels off the ring" % k)
    if np.array_equal(frames[OVER_SEGS], frames[OVER_SEGS + 1]) or not ((frames[OVER_SEGS + 1][..., 3] > 0) & (oseg < 0)).any():
        problems.append("the ready frame is no different from the full one")
    # a frame is nothing but greyscale (the client tints it)
    for name, arr in (("charge_ring", a), ("charge_ring_over", b)):
        vis = arr[arr[..., 3] > 0][:, :3]
        if (vis.max(axis=1) != vis.min(axis=1)).any():
            problems.append("%s is not greyscale" % name)
    # the wisps
    pal = {tuple(c) for c in fx.PAL}
    for name in ("soul_wisp", "soul_kill"):
        pix, smooth = out["fx/spear/" + name], out["fx/spear/" + name + "_smooth"]
        for n_, im in ((name, pix), (name + "_smooth", smooth)):
            if im.size != (16, 64) or im.mode != "RGBA":
                problems.append("%s is %s %s, not 16x64 RGBA" % (n_, im.size, im.mode))
                return problems
            arr = np.asarray(im)
            for k in range(SOUL_FRAMES):
                fr = arr[k * 16:(k + 1) * 16]
                if not (fr[..., 3] > 0).any():
                    problems.append("%s frame %d is empty" % (n_, k))
                border = np.concatenate([fr[0, :, 3], fr[-1, :, 3], fr[:, 0, 3], fr[:, -1, 3]])
                if (border > 0).any():
                    problems.append("%s frame %d touches the edge of its cell" % (n_, k))
            if ((arr[..., 3] == 0) & (arr[..., :3].sum(axis=2) > 0)).any():
                problems.append("%s has colour under clear pixels" % n_)
        arr = np.asarray(pix)
        for px in arr[arr[..., 3] > 0][:, :3].tolist():
            if tuple(px) not in pal:
                problems.append("%s has a colour off the palette: %s" % (name, px))
                break
        if not set(np.unique(arr[..., 3]).tolist()) <= set([0] + fx.A8):
            problems.append("%s has alpha levels off the 8 steps" % name)
        if len(np.unique(np.asarray(smooth)[..., 3])) < 12:
            problems.append("%s_smooth has too few alpha values to be smooth" % name)
        # the dark pixels: the kill head has exactly two per frame (opaque, the void colour, inside the face), the plain wisp none
        for n_, im in ((name, pix), (name + "_smooth", smooth)):
            arr2 = np.asarray(im)
            for k in range(SOUL_FRAMES):
                fr = arr2[k * 16:(k + 1) * 16]
                dark = np.all(fr[..., :3] == np.array(fx.VOID, dtype=np.uint8), axis=2) & (fr[..., 3] == 255)
                want = 2 if name == "soul_kill" else 0
                if int(dark.sum()) != want:
                    problems.append("%s frame %d has %d dark pixels, wanted %d" % (n_, k, int(dark.sum()), want))
    if not (np.asarray(out["fx/spear/soul_kill"])[..., 3] > 0).sum() > (np.asarray(out["fx/spear/soul_wisp"])[..., 3] > 0).sum():
        problems.append("the kill head is not larger than the plain wisp")
    # the ribbon
    rib = out["fx/spear/soul_ribbon"]
    if rib.size != (32, 8) or rib.mode != "RGBA":
        problems.append("soul_ribbon is %s %s, not 32x8 RGBA" % (rib.size, rib.mode))
        return problems
    ra = np.asarray(rib)
    for px in ra[ra[..., 3] > 0][:, :3].tolist():
        if tuple(px) not in pal:
            problems.append("soul_ribbon has a colour off the palette: %s" % px)
            break
    if (ra[0, :, 3] > 40).any() or (ra[-1, :, 3] > 40).any():
        problems.append("soul_ribbon's outer rows are not nearly clear")
    # tiles in U: the step across the seam is no bigger than the largest step inside
    lum = ra[..., :3].astype(float).sum(axis=2) * (ra[..., 3] / 255.0)
    inside = np.abs(np.diff(lum, axis=1)).max()
    if np.abs(lum[:, 0] - lum[:, -1]).max() > inside:
        problems.append("soul_ribbon does not tile in U")
    return problems


def digest(out):
    h = hashlib.sha256()
    for name in sorted(out):
        h.update(name.encode())
        h.update(np.asarray(out[name]).tobytes())
    return h.hexdigest()


# ------------------------------------------------------------------ the review sheet
def _socket_cells():
    """The screen's own socket frames (gui/sigil/socket.png, 96x24: empty, carried, bound, focused), if they are there."""
    p = os.path.join(TEX, "gui", "sigil", "socket.png")
    if not os.path.exists(p):
        return None
    im = Image.open(p).convert("RGBA")
    return [im.crop((24 * k, 0, 24 * k + 24, 24)) for k in range(4)]


def _tint(im, rgb, scale=1.0):
    a = np.asarray(im).astype(float)
    for i in range(3):
        a[..., i] = a[..., i] * rgb[i] / 255.0 * scale
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), "RGBA")


def _add(bg, im, x, y):
    """Additive over an RGB ground, as the client draws the lit socket frames."""
    base = np.asarray(bg).astype(float)
    top = np.asarray(im).astype(float)
    h, w = top.shape[:2]
    a = top[..., 3:4] / 255.0
    base[y:y + h, x:x + w] = np.clip(base[y:y + h, x:x + w] + top[..., :3] * a, 0, 255)
    bg.paste(Image.fromarray(base.astype(np.uint8), "RGB"))


def review_sheet(out):
    """The strip at 1x and 8x (nearest), then each relic socket in its three states over the screen's frames, at 4x."""
    strip = out["gui/spear/relic_glyphs"]
    k = 8
    big = strip.resize((48 * k, 24 * k), Image.NEAREST)
    sockets = _socket_cells()
    w = max(48 * k + 48 + 40, (6 * 104 + 40) if sockets else 0)
    h = 24 * k + 40 + (24 * 4 + 40 if sockets else 0) + 20
    bg = Image.new("RGB", (w, h), (24, 20, 32))
    d = ImageDraw.Draw(bg)
    d.text((10, 4), "relic_glyphs 48x24 (rows Void, Heart; columns empty, filled, carried) - 1x and 8x", fill=(230, 212, 255))
    bg.paste(strip, (10, 20), strip)
    bg.paste(big, (10 + 48 + 10, 20), big)
    for c in range(1, 3):
        d.line([(68 + c * CELL_W * k, 20), (68 + c * CELL_W * k, 20 + 24 * k)], fill=(70, 60, 90))
    d.line([(68, 20 + CELL_H * k), (68 + 48 * k, 20 + CELL_H * k)], fill=(70, 60, 90))
    if sockets:
        y0 = 24 * k + 40
        d.text((10, y0 - 14), "in the screen's socket frames, 4x: empty, carried, bound", fill=(230, 212, 255))
        x = 10
        for r, relic in enumerate(RELICS):
            for state, (frame_cell, glyph_col) in enumerate(((0, 0), (1, 2), (2, 1))):
                tile = Image.new("RGB", (24, 24), (11, 6, 18))
                tile.paste(sockets[0], (0, 0), sockets[0])
                if frame_cell:
                    _add(tile, _tint(sockets[frame_cell], COLOURS[relic], 0.8), 0, 0)
                glyph = strip.crop((glyph_col * CELL_W, r * CELL_H, (glyph_col + 1) * CELL_W, (r + 1) * CELL_H))
                tile.paste(glyph, (4, 6), glyph)
                tile = tile.resize((96, 96), Image.NEAREST)
                bg.paste(tile, (x, y0))
                x += 104
            x += 20
    return bg


def rift_sheet(out):
    """rift_small, pixel and smooth, at 1x and 8x, added over the void ground as the client draws it (additive)."""
    k = 8
    w, h = 2 * (RIFT_SIZE * k + 20) + 20, RIFT_SIZE * k + 70
    bg = Image.new("RGB", (w, h), (11, 6, 18))
    d = ImageDraw.Draw(bg)
    d.text((10, 4), "rift_small 32x32, pixel (left) and smooth (right): 1x, then 8x added over the void as the client draws it", fill=(230, 212, 255))
    x = 10
    for name in ("fx/spear/rift_small", "fx/spear/rift_small_smooth"):
        im = out[name]
        tile = Image.new("RGB", (RIFT_SIZE, RIFT_SIZE), (11, 6, 18))
        _add(tile, im, 0, 0)
        bg.paste(tile, (x, 24))
        big = Image.new("RGB", (RIFT_SIZE * k, RIFT_SIZE * k), (11, 6, 18))
        _add(big, im.resize((RIFT_SIZE * k, RIFT_SIZE * k), Image.NEAREST), 0, 0)
        bg.paste(big, (x, 60))
        x += RIFT_SIZE * k + 20
    return bg


def stage_mock(out):
    """The altar screen's stage drawn from the textures as SigilScreen lays it out (frame, plinth, the six element sockets on their hexagon,
    the two relic sockets in the stage's top corners: the Void Sigil bound, the Heart carried), at 3x. Not a game capture: no spear, no
    text, no animation."""
    sig = os.path.join(TEX, "gui", "sigil")
    need = ("frame.png", "spear_plinth.png", "socket.png")
    if not all(os.path.exists(os.path.join(sig, n)) for n in need):
        return None
    frame = Image.open(os.path.join(sig, "frame.png")).convert("RGBA")
    plinth = Image.open(os.path.join(sig, "spear_plinth.png")).convert("RGBA")
    cells = _socket_cells()
    strip = out["gui/spear/relic_glyphs"]
    w, h = 150, 180                                                   # the stage's corner of the 352x224 panel
    bg = Image.new("RGB", (w, h), (11, 6, 18))
    bg.paste(frame.crop((0, 0, w, h)), (0, 0), frame.crop((0, 0, w, h)))
    cx, cy, rad, size = 72, 92, 52, 24
    bg.paste(plinth, (cx - 32, cy - 32), plinth)
    for e in range(6):
        a = math.radians(30 + 60 * e)
        x = int(round(cx + rad * math.cos(a))) - size // 2
        y = int(round(cy + rad * math.sin(a))) - size // 2
        bg.paste(cells[0], (x, y), cells[0])
    for relic, (sx, frame_cell, glyph_col) in (("void", (26, 2, 1)), ("heart", (118, 1, 2))):
        x, y = sx - size // 2, 26 - size // 2
        bg.paste(cells[0], (x, y), cells[0])
        _add(bg, _tint(cells[frame_cell], COLOURS[relic], 0.8), x, y)
        r = RELICS.index(relic)
        glyph = strip.crop((glyph_col * CELL_W, r * CELL_H, (glyph_col + 1) * CELL_W, (r + 1) * CELL_H))
        bg.paste(glyph, (x + (size - CELL_W) // 2, y + (size - CELL_H) // 2), glyph)
    big = bg.resize((w * 3, h * 3), Image.NEAREST)
    sheet = Image.new("RGB", (w * 3 + 20, h * 3 + 34), (24, 20, 32))
    d = ImageDraw.Draw(sheet)
    d.text((10, 6), "Sigil Altar stage mock from the textures, 3x: Void Sigil bound (left), Heart of the End carried (right)", fill=(230, 212, 255))
    sheet.paste(big, (10, 24))
    return sheet


def ring_sheet(out):
    """The two rings as the client draws them (tinted, over a dark ground, at 6x): charge_ring at 0, 8, 12, 16, 20 and 24 lit in each ability's
    colour, charge_ring_over at 0, 4, 8, 12 lit in violet and the ready frame in white-violet, with a 15x15 stand-in for the crosshair."""
    abilities = (("Rift Throw", 0xB266FF), ("Void Dash", 0x5CE1E6), ("Shard Volley", 0xE6D4FF), ("Void Chain", 0x6B2FD8), ("Sky Slam", 0xB266FF))
    k = 6
    ring, over = out["gui/spear/charge_ring"], out["gui/spear/charge_ring_over"]
    stops = (0, 8, 12, 16, 20, 24)
    w = len(stops) * (RING_SIZE * k + 14) + 10 + 100                    # the tiles, then the ability's name beside its row
    h = len(abilities) * (RING_SIZE * k + 14) + 40 + OVER_SIZE * k + 40
    bg = Image.new("RGB", (max(w, 5 * (OVER_SIZE * k + 14) + 10), h), (24, 20, 32))
    d = ImageDraw.Draw(bg)
    d.text((10, 4), "charge_ring: 0, 8 (1/3), 12, 16 (2/3), 20 and 24 (full) of 24 lit, one row per ability colour; 6x, nearest, the crosshair a 15x15 stand-in", fill=(230, 212, 255))
    y = 20
    for name, col in abilities:
        for i, lit in enumerate(stops):
            x = 10 + i * (RING_SIZE * k + 14)
            tile = Image.new("RGB", (RING_SIZE, RING_SIZE), (40, 38, 44))
            dd = ImageDraw.Draw(tile)
            dd.line([(3, 10), (17, 10)], fill=(200, 200, 200))
            dd.line([(10, 3), (10, 17)], fill=(200, 200, 200))
            fr = _tint(ring.crop((lit * RING_SIZE, 0, (lit + 1) * RING_SIZE, RING_SIZE)), ((col >> 16) & 255, (col >> 8) & 255, col & 255))
            tile.paste(fr, (0, 0), fr)
            bg.paste(tile.resize((RING_SIZE * k, RING_SIZE * k), Image.NEAREST), (x, y))
        d.text((10 + len(stops) * (RING_SIZE * k + 14), y + RING_SIZE * k // 2 - 6), name, fill=(230, 212, 255))
        y += RING_SIZE * k + 14
    d.text((10, y + 2), "charge_ring_over: 0, 4, 8, 12 of 12 lit (violet), then the ready frame (white-violet)", fill=(230, 212, 255))
    y += 20
    for i, lit in enumerate((0, 4, 8, 12, 13)):
        x = 10 + i * (OVER_SIZE * k + 14)
        tile = Image.new("RGB", (OVER_SIZE, OVER_SIZE), (40, 38, 44))
        dd = ImageDraw.Draw(tile)
        dd.line([(5, 13), (21, 13)], fill=(200, 200, 200))
        dd.line([(13, 5), (13, 21)], fill=(200, 200, 200))
        col = (0xE6, 0xD4, 0xFF) if lit == 13 else (0xB2, 0x66, 0xFF)
        fr = _tint(over.crop((lit * OVER_SIZE, 0, (lit + 1) * OVER_SIZE, OVER_SIZE)), col)
        tile.paste(fr, (0, 0), fr)
        bg.paste(tile.resize((OVER_SIZE * k, OVER_SIZE * k), Image.NEAREST), (x, y))
    return bg


def soul_sheet(out):
    """The wisp heads (pixel and smooth, 4 frames each) added over the void at 8x, the kill head also blended (as the client draws its dark
    pass) and then added at 35 %, and the ribbon texture at 8x."""
    k = 8
    bg = Image.new("RGB", (4 * (16 * k + 8) + 10 + 32 * k + 20, 6 * (16 * k + 8) + 30), (11, 6, 18))
    d = ImageDraw.Draw(bg)
    d.text((10, 4), "soul_wisp, soul_wisp_smooth, soul_kill (blended, then added), soul_kill_smooth (blended, then added): 4 frames each, 8x; soul_ribbon right", fill=(230, 212, 255))
    y = 20
    for name, kill in (("fx/spear/soul_wisp", False), ("fx/spear/soul_wisp_smooth", False), ("fx/spear/soul_kill", True), ("fx/spear/soul_kill_smooth", True)):
        for j in range(4):
            fr = out[name].crop((0, j * 16, 16, j * 16 + 16)).resize((16 * k, 16 * k), Image.NEAREST)
            tile = Image.new("RGB", fr.size, (11, 6, 18))
            if kill:
                tile.paste(fr, (0, 0), fr)                       # the dark pass: ordinary alpha blending, the eyes are black
                faint = np.asarray(fr).copy()
                faint[..., 3] = (faint[..., 3] * 0.35).astype(np.uint8)       # the additive pass on top, at 35 % (SoulWispFx)
                fr = Image.fromarray(faint, "RGBA")
            _add(tile, fr, 0, 0)
            bg.paste(tile, (10 + j * (16 * k + 8), y))
        y += 16 * k + 8
    rib = out["fx/spear/soul_ribbon"].resize((32 * k, 8 * k), Image.NEAREST)
    tile = Image.new("RGB", rib.size, (11, 6, 18))
    _add(tile, rib, 0, 0)
    bg.paste(tile, (10 + 4 * (16 * k + 8) + 10, 20))
    return bg


def ascii_art(out):
    a = np.asarray(out["gui/spear/relic_glyphs"])
    lines = []
    for y in range(a.shape[0]):
        row = ""
        for xx in range(a.shape[1]):
            row += "." if a[y, xx, 3] == 0 else "#" if a[y, xx, 3] == 255 else "+"
            if xx % CELL_W == CELL_W - 1:
                row += " "
        lines.append(row)
        if y % CELL_H == CELL_H - 1:
            lines.append("")
    return "\n".join(lines)


# ------------------------------------------------------------------ main
def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--out", default=TEX, help="textures folder to write into (default: the mod's resources)")
    ap.add_argument("--no-write", action="store_true", help="only build, assert and draw the review sheet")
    ap.add_argument("--shots", default="", help="also write the review sheet into this folder")
    ap.add_argument("--date", default="", help="a date (YYYY-MM-DD) appended to the review sheet's name in --shots")
    ap.add_argument("--ascii", action="store_true", help="print the strip as text (# opaque, + the empty cells' 35 %%)")
    args = ap.parse_args(argv)
    out = build()
    problems = check(out)
    if digest(out) != digest(build()):
        problems.append("the build is not deterministic (two runs differ)")
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    if args.ascii:
        print(ascii_art(out))
    os.makedirs(PREVIEW, exist_ok=True)
    sheet = review_sheet(out)
    sheet.save(os.path.join(PREVIEW, "relic_fx_sheet.png"), optimize=True)
    rift = rift_sheet(out)
    rift.save(os.path.join(PREVIEW, "relic_fx_rift_small.png"), optimize=True)
    if not args.no_write:
        for name, im in out.items():
            path = os.path.join(args.out, name + ".png")
            os.makedirs(os.path.dirname(path), exist_ok=True)
            im.save(path, optimize=True)
    ring_img = ring_sheet(out)
    ring_img.save(os.path.join(PREVIEW, "relic_fx_charge_ring.png"), optimize=True)
    soul_img = soul_sheet(out)
    soul_img.save(os.path.join(PREVIEW, "relic_fx_soul.png"), optimize=True)
    mock = stage_mock(out)
    if mock is not None:
        mock.save(os.path.join(PREVIEW, "relic_fx_stage.png"), optimize=True)
    if args.shots:
        os.makedirs(args.shots, exist_ok=True)
        stamp = ("-" + args.date) if args.date else ""
        sheet.save(os.path.join(args.shots, "relic-glyphs%s.png" % stamp), optimize=True)
        if mock is not None:
            mock.save(os.path.join(args.shots, "relic-sockets-stage%s.png" % stamp), optimize=True)
        rift.save(os.path.join(args.shots, "rift-small%s.png" % stamp), optimize=True)
        ring_img.save(os.path.join(args.shots, "charge-ring%s.png" % stamp), optimize=True)
        soul_img.save(os.path.join(args.shots, "soul-wisp%s.png" % stamp), optimize=True)
    print("ok: %d textures, sha256 %s; sheet tools/out/relic_fx_sheet.png%s"
          % (len(out), digest(out)[:12], "" if not args.no_write else " (not written)"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
