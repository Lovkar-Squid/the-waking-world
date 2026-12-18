"""The Titan's Void Spear's effect textures (round 2, plan 6.3-6.4): particles, ribbons, bolts, tears, rings, fissures,
chain, wheel and screen overlays, all painted from code with numpy + Pillow and fixed seeds.

    python -P tools/textures/spear_fx.py [--glow both|pixel|smooth] [--out DIR]

(-P, not -I: Pillow and numpy live in the user site-packages.) Writes ~50 PNGs under
resources/assets/wakingworld/textures/{particle,fx/spear,gui/spear}/, after asserting every one of them (section CHECKS).
Edit this script, not the PNGs (BUILDING.md); the owner reviews the look through tools/spear_fx_preview.py (gate R1).

Palette (plan 6.1), the only colours there are:
  void #0B0612, indigo #2A1060, violet #6B2FD8, Titan violet #B266FF, lilac #E6D4FF (an 8-step ramp, the halves between
  neighbours included), white for cores and impacts only, teal #5CE1E6 (Dash and chain only, a 4-step ramp of its own).
Every asset is either quantised to those steps with hard pixel edges (the mod's 16 pixels per block), or, for the three
glows the owner has not decided on yet (flash, glow_soft, ribbon_void; plan Q16), written in two flavours:
  pixel   colour and alpha both ramp-quantised, banded like the rest of the mod's art
  smooth  the same ramp, but continuous colour along it and continuous alpha
--glow both (the default) writes the pixel set under the plain names and the smooth one beside it under `_smooth` names
(particle/flash_smooth_0..5, fx/spear/ribbon_void_smooth, fx/spear/glow_soft_smooth), so the client can switch between them
at run time (client config `spearSmoothGlow`); --glow pixel or --glow smooth writes only that flavour under the plain names.

Sheets (frames are fixed in LAYOUT; the preview and the client read the same numbers):
  rift_tear 512x128   8 frames of 64x128 in a row: open 0-2, hold 3-5 (loops), close 6-7
  shock_ring 512x128  4 frames of 128x128 in a row
  beam_bolt 256x128   4 frames of 256x32 stacked top to bottom (the bolt runs along U, both ends on the middle row)
  particle sprites    one file per frame: void_mote_0..7, spark_0..3, flash_0..5, shard_0..2 (like rune_0..7)
"""
import argparse
import hashlib
import json
import math
import os
import sys

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
TEX = os.path.join(ROOT, "resources", "assets", "wakingworld", "textures")


# ------------------------------------------------------------------ palette
def hexc(s):
    return tuple(int(s[i:i + 2], 16) for i in (1, 3, 5))


def mix(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


VOID = hexc("#0B0612")
INDIGO = hexc("#2A1060")
VIOLET = hexc("#6B2FD8")
TITAN = hexc("#B266FF")
LILAC = hexc("#E6D4FF")
WHITE = (255, 255, 255)
TEAL = hexc("#5CE1E6")

# the 8-step main ramp, void to lilac (index 0..7), then white (8): cores and impacts only
RAMP = [VOID, mix(VOID, INDIGO, .5), INDIGO, mix(INDIGO, VIOLET, .5), VIOLET, mix(VIOLET, TITAN, .5), TITAN, LILAC]
# the teal ramp, dark to pale (Dash and chain only)
TEALS = [mix(INDIGO, TEAL, .35), mix(INDIGO, TEAL, .7), TEAL, mix(TEAL, WHITE, .55)]
PAL = RAMP + [WHITE] + TEALS            # index into this everywhere
WHITE_I = 8
T0, T1, T2, T3 = 9, 10, 11, 12
PALARR = np.array(PAL, dtype=np.uint8)
MAIN_SET = set(RAMP)
TEAL_SET = set(TEALS)

LIGHT = np.array([-0.6, -0.7]) / math.hypot(0.6, 0.7)    # light from the top left (items32.lit)
A8 = sorted({int(round(k / 7 * 255)) for k in range(8)})  # the 8 alpha levels of a quantised glow


# ------------------------------------------------------------------ noise (periodic value noise, fixed seeds)
def grid(w, h):
    ys, xs = np.mgrid[0:h, 0:w]
    return xs + 0.5, ys + 0.5


_TABLES = {}


def _table(seed, py, px):
    k = (seed, py, px)
    if k not in _TABLES:
        _TABLES[k] = np.random.default_rng(seed).random((py, px))
    return _TABLES[k]


def vnoise(x, y, px, py, seed):
    """Value noise on a px x py lattice that wraps: vnoise(x + px, y) == vnoise(x, y). x, y in lattice cells."""
    t = _table(seed, int(py), int(px))
    x0 = np.floor(x).astype(int)
    y0 = np.floor(y).astype(int)
    fx = x - x0
    fy = y - y0
    fx = fx * fx * fx * (fx * (fx * 6 - 15) + 10)
    fy = fy * fy * fy * (fy * (fy * 6 - 15) + 10)
    xa, xb = x0 % px, (x0 + 1) % px
    ya, yb = y0 % py, (y0 + 1) % py
    a, b, c, d = t[ya, xa], t[ya, xb], t[yb, xa], t[yb, xb]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def fbm(x, y, px, py, seed, octaves=4, gain=0.5):
    tot = np.zeros_like(x, dtype=float)
    amp, norm = 1.0, 0.0
    for o in range(octaves):
        tot += amp * vnoise(x * 2 ** o, y * 2 ** o, px * 2 ** o, py * 2 ** o, seed * 131 + o)
        norm += amp
        amp *= gain
    return tot / norm


def warped(x, y, px, py, seed, warp=0.8, octaves=4):
    """Domain-warped fBm: the lookup point is pushed by two more (periodic) noises, so it stays tileable."""
    wx = fbm(x + 3.1, y + 7.7, px, py, seed + 1, 3) - 0.5
    wy = fbm(x + 9.2, y + 1.3, px, py, seed + 2, 3) - 0.5
    return fbm(x + wx * warp * 4, y + wy * warp * 4, px, py, seed, octaves)


def smoothstep(a, b, x):
    t = np.clip((x - a) / (b - a), 0, 1)
    return t * t * (3 - 2 * t)


def bayer(w, h):
    b = (np.array([[0, 8, 2, 10], [12, 4, 14, 6], [3, 11, 1, 9], [15, 7, 13, 5]]) + 0.5) / 16.0
    return np.tile(b, (h // 4 + 1, w // 4 + 1))[:h, :w]


# ------------------------------------------------------------------ pixel painting helpers
def quant(h, white_at=None):
    """Heat 0..1 -> ramp index 0..7 (white = 8 where h >= white_at)."""
    idx = np.clip(np.floor(np.asarray(h) * 8).astype(int), 0, 7)
    if white_at is not None:
        idx = np.where(np.asarray(h) >= white_at, WHITE_I, idx)
    return idx


def to_img(idx, alpha):
    """idx: palette index array, alpha: uint8 array. Fully transparent pixels get rgb 0."""
    idx = np.asarray(idx)
    a = np.asarray(alpha).astype(np.uint8)
    rgb = PALARR[np.clip(idx, 0, len(PAL) - 1)].copy()
    rgb[a == 0] = 0
    return Image.fromarray(np.dstack([rgb, a[..., None]]).astype(np.uint8), "RGBA")


def levels(a):
    """Alpha 0..1 -> one of the 8 alpha levels."""
    return np.round(np.round(np.clip(a, 0, 1) * 7) / 7 * 255).astype(np.uint8)


def smooth_rgb(h, white_at=0.92):
    """Continuous colour along the main ramp (h 0..1 over its 8 steps), then lerped to white above white_at."""
    h = np.clip(np.asarray(h, dtype=float), 0, 1)
    p = np.clip(h / white_at, 0, 1) * 7
    i = np.minimum(np.floor(p).astype(int), 6)
    f = (p - i)[..., None]
    base = np.array(RAMP, dtype=float)
    col = base[i] * (1 - f) + base[i + 1] * f
    wf = smoothstep(white_at, 1.0, h)[..., None] if white_at < 1 else 0
    col = col * (1 - wf) + np.array(WHITE, dtype=float) * wf
    return col


def glow(h, a, mode, white_at=0.96):
    """The decided-by-the-owner switch (Q16): `pixel` quantises colour and alpha to the ramp, `smooth` does not."""
    h = np.clip(h, 0, 1)
    if mode == "pixel":
        idx = quant(h, white_at)
        return to_img(idx, levels(a))
    col = smooth_rgb(h, white_at=min(white_at, 0.96))
    al = np.round(np.clip(a, 0, 1) * 255).astype(np.uint8)
    col[al == 0] = 0
    return Image.fromarray(np.dstack([np.round(col).astype(np.uint8), al[..., None]]), "RGBA")


def chamfer(mask):
    """Distance (px) from each inside pixel to the nearest outside one (outside the image counts as outside)."""
    m = np.pad(np.asarray(mask, dtype=bool), 1)
    d = np.where(m, 1e9, 0.0)
    H, W = d.shape
    for y in range(1, H - 1):
        for x in range(1, W - 1):
            if d[y, x]:
                d[y, x] = min(d[y, x], d[y - 1, x] + 1, d[y, x - 1] + 1, d[y - 1, x - 1] + 1.414, d[y - 1, x + 1] + 1.414)
    for y in range(H - 2, 0, -1):
        for x in range(W - 2, 0, -1):
            if d[y, x]:
                d[y, x] = min(d[y, x], d[y + 1, x] + 1, d[y, x + 1] + 1, d[y + 1, x + 1] + 1.414, d[y + 1, x - 1] + 1.414)
    return d[1:-1, 1:-1]


def edge_light(mask, reach=3.0):
    """-1..1 per pixel: how much the pixel's edge faces the light (top left), fading over `reach` px into the body."""
    d = chamfer(mask)
    dp = np.pad(d, 1)
    gx = (dp[1:-1, 2:] - dp[1:-1, :-2]) / 2.0
    gy = (dp[2:, 1:-1] - dp[:-2, 1:-1]) / 2.0
    n = np.hypot(gx, gy) + 1e-6
    lit = (-gx / n) * LIGHT[0] + (-gy / n) * LIGHT[1]
    w = np.clip(1 - (d - 1) / reach, 0, 1)
    return np.where(mask, lit * w, 0.0), d


def seg_field(xs, ys, p, q, r0=0.0, r1=0.0):
    """Distance from every pixel to the segment p-q, and the half-width interpolated along it (r0 -> r1)."""
    px, py = p
    qx, qy = q
    dx, dy = qx - px, qy - py
    L2 = dx * dx + dy * dy + 1e-9
    t = np.clip(((xs - px) * dx + (ys - py) * dy) / L2, 0, 1)
    d = np.hypot(xs - (px + t * dx), ys - (py + t * dy))
    return d, r0 + (r1 - r0) * t


def clamp_pt(p, w, h):
    return (min(max(p[0], 0), w - 1), min(max(p[1], 0), h - 1))


# ------------------------------------------------------------------ the builder
class Out:
    def __init__(self):
        self.img = {}
        self.spec = {}

    def add(self, name, im, **spec):
        self.img[name] = im
        self.spec[name] = spec


# layout of the sheets, read by the preview and (later) the client renderer
LAYOUT = {
    "fx/spear/rift_tear": {"frame": [64, 128], "frames": 8, "dir": "x", "open": [0, 2], "hold": [3, 5], "close": [6, 7]},
    "fx/spear/shock_ring": {"frame": [128, 128], "frames": 4, "dir": "x"},
    "fx/spear/beam_bolt": {"frame": [256, 32], "frames": 4, "dir": "y"},
    "fx/spear/ribbon_void": {"tile": "u", "scroll": True},
    "fx/spear/column": {"tile": "v", "scroll": True},
}
GROUPS = {   # file groups, one sprite per frame (particle sprite lists, like rune_0..7)
    "particle/void_mote": 8, "particle/spark": 4, "particle/flash": 6, "particle/shard": 3,
    "fx/spear/fissure": 4, "fx/spear/fissure_glow": 4, "gui/spear/icon": 5,
}
ADDITIVE = {   # drawn additively (everything else is drawn translucent, dark)
    "particle/void_mote", "particle/spark", "particle/flash", "particle/shard", "fx/spear/beam_bolt", "fx/spear/shock_ring",
    "fx/spear/fissure_glow", "fx/spear/column", "fx/spear/glow_soft", "fx/spear/rite_circle", "fx/spear/chain_link_e",
    "gui/spear/slice_glow", "gui/spear/speedlines",
}


# ------------------------------------------------------------------ particles
def void_mote(k):
    """A dark-bodied orb with a hot core that swells and dissolves over the particle's life (frame 0 = born)."""
    r_k = [1.9, 3.4, 4.9, 5.8, 6.1, 5.5, 4.3, 2.7][k]
    b_k = [0.70, 0.88, 1.0, 1.0, 0.96, 0.86, 0.70, 0.52][k]
    x, y = grid(16, 16)
    dx, dy = x - 8, y - 8
    th = np.arctan2(dy, dx)
    ph = k * 0.9
    R = r_k * (1 + 0.07 * np.sin(3 * th + ph) + 0.06 * np.sin(5 * th - 1.7 * ph) + 0.05 * np.sin(8 * th + 2 * ph))
    d = np.hypot(dx, dy) / R
    h = np.clip(1 - d ** 1.25, 0, 1) * b_k * 1.05
    h = np.clip(h + (bayer(16, 16) - 0.5) * 0.10, 0, 0.96)
    idx = quant(h)
    alpha = np.where((d < 1.0) & (h >= 1 / 8), 255, 0)
    return to_img(idx, alpha)


def spark(k):
    """A four-pointed twinkle: small, full, brightest with diagonals, fading."""
    L = [3.2, 6.6, 7.6, 4.6][k]
    dl = [0.0, 3.0, 4.6, 2.0][k]
    wd = [0.55, 0.62, 1.1, 0.55][k]
    x, y = grid(16, 16)
    dx, dy = np.abs(x - 8), np.abs(y - 8)
    h = np.zeros((16, 16))
    for ax, cr in ((dx, dy), (dy, dx)):
        arm = np.clip(1 - ax / L, 0, 1) ** 0.9 * (cr <= wd * np.clip(1 - ax / L, 0.25, 1) + 0.45)
        h = np.maximum(h, arm)
    if dl > 0:
        for sx in (1, -1):
            u = (np.abs((x - 8) + sx * (y - 8)) / math.sqrt(2))      # distance to the diagonal
            v = np.abs((x - 8) - sx * (y - 8)) / math.sqrt(2)         # distance along it
            arm = np.clip(1 - v / dl, 0, 1) ** 1.2 * (u <= 0.65) * 0.8
            h = np.maximum(h, arm)
    core = np.clip(1 - np.hypot(x - 8, y - 8) / (1.6 + 0.4 * (k == 2)), 0, 1)
    h = np.maximum(h, core * [0.8, 1.0, 1.0, 0.8][k])
    idx = quant(np.clip(h, 0, 1), white_at=0.97)
    alpha = np.where(h >= 1 / 8, 255, 0)
    return to_img(idx, alpha)


def flash(k, mode):
    """The hot burst: a white core with thin rays and a shock ring that opens out and dies (additive)."""
    c_k = [5.0, 8.5, 11.0, 10.0, 8.0, 5.5][k]
    b_k = [1.0, 1.0, 0.92, 0.72, 0.46, 0.24][k]
    L_k = [14, 24, 30, 31, 28, 22][k]
    R_k = [0.0, 8.0, 15.0, 21.0, 26.0, 30.0][k]
    x, y = grid(64, 64)
    dx, dy = x - 32, y - 32
    r = np.hypot(dx, dy)
    th = np.arctan2(dy, dx)
    jag = vnoise(th / (2 * math.pi) * 16 + 7, r * 0.0 + k * 1.7, 16, 8, 41) - 0.5   # periodic around the circle
    core = np.exp(-(r / (c_k * 0.8)) ** 1.9) * 1.12
    rays = (np.abs(np.cos(4 * th + 0.4 * jag)) ** 22 * 0.9 + np.abs(np.cos(6 * th + 1.1 + 3 * jag)) ** 40 * 0.55) \
        * np.exp(-r / (L_k * 0.45)) * (r < L_k)
    ring = np.exp(-((r - R_k) / (1.7 + 0.08 * R_k)) ** 2) * (R_k > 0) * (0.85 + 0.35 * jag)
    hh = (core + rays * 0.9) * b_k + ring * b_k * 0.8
    hh = np.clip(hh, 0, 1)
    return glow(hh, hh, mode, white_at=0.985)


SHARD_PROFILES = [   # (y, half width) left, right; tip at the top
    ([(1, 0.0), (4, 2.0), (10, 3.6), (19, 2.5), (29, 0.4)], [(1, 0.0), (4, 2.0), (10, 3.6), (19, 2.5), (29, 0.4)], 0.0),
    ([(1, 0.0), (5, 1.5), (12, 2.7), (22, 1.6), (30, 0.3)], [(1, 0.0), (5, 1.5), (12, 2.7), (22, 1.6), (30, 0.3)], 0.045),
    ([(1, 0.0), (4, 1.6), (9, 3.9), (16, 2.8), (28, 0.5)], [(1, 0.0), (4, 2.4), (10, 3.2), (13, 1.2), (23, 1.9), (29, 0.4)], -0.03),
]


def shard(v):
    """A glass shard pointing up (the particle stretches it along its velocity): lit left facet, dark right, a hot tip."""
    pl, pr, lean = SHARD_PROFILES[v]
    x, y = grid(16, 32)
    ys = np.arange(32) + 0.5
    hwl = np.interp(ys, [p[0] for p in pl], [p[1] for p in pl], right=0)[:, None]
    hwr = np.interp(ys, [p[0] for p in pr], [p[1] for p in pr], right=0)[:, None]
    cx = 8 + lean * (ys[:, None] - 16)
    inside = ((x - cx) >= -hwl) & ((x - cx) <= hwr) & (ys[:, None] > 0.9) & (ys[:, None] < 30)
    rel = x - cx
    ridge = np.abs(rel) < 0.75
    h = np.where(rel < 0, 0.76 - 0.20 * np.clip(-rel / np.maximum(hwl, 0.5), 0, 1), 0.36 - 0.10 * np.clip(rel / np.maximum(hwr, 0.5), 0, 1))
    h = np.where(ridge, 0.90, h)
    lit, _ = edge_light(inside, 2.0)
    h = h + lit * 0.08
    tail = np.clip((29.5 - ys[:, None]) / 11.0, 0, 1)
    h = h * (0.35 + 0.65 * np.clip(tail * 1.4, 0, 1)) * np.ones_like(x)
    tip = (ys[:, None] < 4.2) & ridge
    idx = quant(np.clip(h, 0, 0.93))
    idx = np.where((ys[:, None] < 3.2) & ridge & inside, WHITE_I, idx)
    alpha = np.where(inside & (quant(h) >= 1), 255, 0)
    return to_img(idx, alpha)


# ------------------------------------------------------------------ ribbons, bolts, tears, rings
def ribbon_void(mode):
    """64x16, tiles in U: a dark core with violet energy streaks and a bright edge. Drawn twice by the client, once
    translucent (the dark core shows) and once additive (only the violet edge adds light)."""
    w, h = 64, 16
    x, y = grid(w, h)
    d = np.abs(y - 8) / 8.0
    n = fbm(x / w * 4, y / h * 6, 4, 6, 5, 3)
    n2 = fbm(x / w * 8 + 2.5, y / h * 3, 8, 3, 6, 2)
    edge = smoothstep(0.28, 0.82, d)
    heat = 0.10 + 0.66 * edge * (0.40 + 1.25 * n) + 0.42 * smoothstep(0.70, 0.90, d) * (0.5 + n2)
    heat = np.where(d < 0.30, 0.06 + 0.16 * n2, heat)
    a = 1.0 - smoothstep(0.55, 1.0, d) * 0.97
    heat = np.clip(heat, 0, 0.95)
    if mode == "pixel":
        return to_img(quant(heat), levels(a))
    col = smooth_rgb(heat, 0.99)
    al = np.round(a * 255).astype(np.uint8)
    col[al == 0] = 0
    return Image.fromarray(np.dstack([np.round(col).astype(np.uint8), al[..., None]]), "RGBA")


def _midpoint(p, q, rng, amp, levels_, decay=0.56):
    pts = [p, q]
    for _ in range(levels_):
        new = [pts[0]]
        for a, b in zip(pts, pts[1:]):
            mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
            L = math.hypot(b[0] - a[0], b[1] - a[1]) + 1e-9
            nx, ny = -(b[1] - a[1]) / L, (b[0] - a[0]) / L
            o = (rng.random() - 0.5) * 2 * amp
            new += [(mx + nx * o, my + ny * o), b]
        pts = new
        amp *= decay
    return pts


def beam_bolt_frame(k):
    """One 256x32 lightning bolt, teal with a white core, running along U with both ends on the middle row."""
    rng = np.random.default_rng(700 + k)
    w, h = 256, 32
    x, y = grid(w, h)
    main = _midpoint((0.0, 15.5), (255.5, 15.5), rng, 9.0, 7, 0.72)
    main = [(px, 15.5 + 10.5 * math.tanh((py - 15.5) / 10.5)) for px, py in main]
    mind = np.full((h, w), 1e9)
    segs = [(a, b, 1.0) for a, b in zip(main, main[1:])]
    for _ in range(3):                                            # side branches
        i = int(rng.integers(len(main) // 6, len(main) * 5 // 6))
        a = main[i]
        ang = (1 if rng.random() < 0.5 else -1) * (0.45 + rng.random() * 0.5)
        ln = 40 + rng.random() * 40
        b = (a[0] + math.cos(ang) * ln, a[1] + math.sin(ang) * ln * 0.5)
        br = _midpoint(a, b, rng, 7.0, 5, 0.7)
        br = [(min(max(px, 0), 255.5), 15.5 + 12.5 * math.tanh((py - 15.5) / 12.5)) for px, py in br]
        segs += [(p, q, 0.55) for p, q in zip(br, br[1:])]
    idx = np.full((h, w), -1)
    for p, q, s in segs:
        d, _ = seg_field(x, y, p, q)
        d = d / s
        step = np.where(d <= 0.62, 4, np.where(d <= 1.25, 3, np.where(d <= 1.95, 2, np.where(d <= 2.7, 1, np.where(d <= 3.4, 0, -1)))))
        idx = np.maximum(idx, step)
    pal = np.array([T0, T1, T2, T3, WHITE_I])
    out = np.where(idx >= 0, pal[np.clip(idx, 0, 4)], 0)
    return to_img(out, np.where(idx >= 0, 255, 0))


def beam_bolt():
    sheet = Image.new("RGBA", (256, 128), (0, 0, 0, 0))
    for k in range(4):
        sheet.paste(beam_bolt_frame(k), (0, k * 32))
    return sheet


def _crackle(mask, rng, rim_rows, x, y, scale=1.0):
    """Thin jagged spikes outside a body (returns a heat field 0..1 for pixels outside the mask)."""
    h = np.zeros(mask.shape)
    pts = np.argwhere(rim_rows)
    if len(pts) == 0:
        return h
    n = int(rng.integers(5, 9))
    for _ in range(n):
        py, px = pts[int(rng.integers(len(pts)))]
        sx = 1 if px >= 32 else -1
        ang = (rng.random() - 0.5) * 1.3
        ln = (3 + rng.random() * 5) * scale
        cx, cy = float(px), float(py)
        for s in range(int(ln)):
            cx += sx * math.cos(ang) + (rng.random() - 0.5) * 0.9
            cy += math.sin(ang) + (rng.random() - 0.5) * 0.9
            ix, iy = int(round(cx)), int(round(cy))
            if 1 <= ix < mask.shape[1] - 1 and 0 <= iy < mask.shape[0] and not mask[iy, ix]:
                h[iy, ix] = max(h[iy, ix], 0.78 - 0.45 * s / max(ln, 1))
    return h


def tear_frame(k):
    """A jagged lens in the air, 64x128: dark void inside, a violet rim, lilac tips (opaque, hard edges)."""
    hwmax = [6, 14, 20, 22, 22, 22, 13, 4][k]
    hot = [0.55, 0.28, 0.10, 0.0, 0.0, 0.0, 0.30, 0.85][k]
    rng = np.random.default_rng(300 + k)
    x, y = grid(64, 128)
    ys = np.arange(128) + 0.5
    u = ys / 128.0
    ang = 2 * math.pi * ((k - 3) % 3) / 3.0 if 3 <= k <= 5 else 0.7 * k             # hold frames loop on a circle
    R = 1.4
    sample = lambda f, s: vnoise(ys * f + R * math.cos(ang), np.full_like(ys, R * math.sin(ang) + s), 64, 64, 900 + int(s * 7)) - 0.5
    body = np.sin(np.pi * u) ** 0.72
    jl = 1 + 0.55 * sample(0.22, 0.0) + 0.22 * sample(0.6, 3.0)
    jr = 1 + 0.55 * sample(0.22, 5.0) + 0.22 * sample(0.6, 8.0)
    wave = 3.0 * sample(0.07, 11.0)
    hwl = np.clip(hwmax * body * jl, 0, 28)[:, None]
    hwr = np.clip(hwmax * body * jr, 0, 28)[:, None]
    cx = 32 + wave[:, None]
    inside = ((x - cx) >= -hwl) & ((x - cx) <= hwr) & (hwl > 0.3) & (hwr > 0.3)
    if hwmax <= 4:                                                                   # the last sliver
        inside = inside | ((np.abs(x - 32) <= 1.0) & (ys[:, None] > 22) & (ys[:, None] < 106))
    d = chamfer(inside)
    e = d - 1.0                                                                      # px in from the rim
    star = vnoise(x * 0.5, y * 0.5, 40, 80, 77)
    swirl = warped(x / 64 * 3, y / 128 * 6, 3, 6, 55 + (k % 3), warp=1.0, octaves=3)
    heat = 0.04 + 0.34 * np.clip(swirl - 0.3, 0, 1) * smoothstep(1.5, 8, e)
    heat = np.where((star > 0.93) & (e > 3), 0.60 + 0.2 * (star - 0.93) / 0.07, heat)          # a few stars inside
    heat = heat + hot * np.clip(1 - e / (hwmax * 0.9 + 1), 0, 1) ** 1.3 * 0.9
    rim = np.where(e < 0.5, 0.82, np.where(e < 1.6, 0.66, np.where(e < 3.0, 0.38, 0.0)))
    heat = np.maximum(heat, rim)
    lit, _ = edge_light(inside, 2.5)
    heat = np.where(e < 3.0, np.clip(heat + lit * 0.22, 0, 1), heat)
    tipw = ((ys[:, None] < 18) | (ys[:, None] > 110)) & (e < 2.2)
    heat = np.where(tipw, np.maximum(heat, 0.93), heat)
    idx = quant(np.clip(heat, 0, 0.99), white_at=1.01)
    idx = np.where(inside & (e < 2.0) & (k in (2, 3, 4, 5, 6)) & (np.abs(ys[:, None] - 64) > 54) & (np.abs(x - 32) < 3), WHITE_I, idx)
    if k == 7:
        idx = np.where(inside & (np.abs(x - 32) < 1.6), WHITE_I, idx)
    alpha = np.where(inside, 255, 0)
    # crackles outside the rim on the hold and close frames
    if 2 <= k <= 6:
        rimrows = inside & (e < 1.5) & (np.abs(ys[:, None] - 64) < 50)
        ch = _crackle(inside, rng, rimrows, x, y)
        ci = quant(ch)
        cm = (ch >= 1 / 8) & ~inside
        idx = np.where(cm, np.maximum(ci, 3), idx)
        alpha = np.where(cm, 255, alpha)
    return to_img(idx, alpha)


def rift_tear():
    sheet = Image.new("RGBA", (512, 128), (0, 0, 0, 0))
    for k in range(8):
        sheet.paste(tear_frame(k), (k * 64, 0))
    return sheet


def _polar_noise(r, th, scale_r, P, seed, octaves=3):
    """Noise around a circle: periodic in the angle (P cells all the way round), `scale_r` cells per px outwards."""
    xx = th / (2 * math.pi) * P + 17.0
    return fbm(xx, r * scale_r, P, 64, seed, octaves)


def shock_ring_frame(k):
    R = [41.0, 47.0, 53.0, 58.0][k]
    thick = [12.0, 9.5, 7.0, 5.0][k]
    b = [1.0, 0.92, 0.78, 0.60][k]
    x, y = grid(128, 128)
    dx, dy = x - 64, y - 64
    r = np.hypot(dx, dy)
    th = np.arctan2(dy, dx)
    wob = _polar_noise(r, th, 0.05, 14, 31 + k) - 0.5
    spokes = _polar_noise(r, th, 0.012, 36, 47 + k, 2)
    rr = r + wob * 2.6
    u = (rr - (R - thick)) / thick                    # 0 on the inner side, 1 at the leading edge
    inring = (u >= 0) & (u <= 1.0)
    heat = np.where(inring, np.clip(u, 0, 1) ** 1.3 * np.clip(0.15 + 1.9 * (spokes - 0.2), 0.15, 1.4) * b, 0.0)
    heat = np.where(inring & (u > 0.86), np.maximum(heat, 0.78 * b + 0.2 * spokes * b), heat)
    debris = (vnoise(x * 0.9, y * 0.9, 64, 64, 123 + k) > 0.90) & (rr > R) & (rr < R + 6 + 4 * k) & (spokes > 0.45)
    heat = np.where(debris, 0.62 * b, heat)
    heat = np.clip(heat, 0, 1)
    idx = quant(heat, white_at=0.995)
    idx = np.where((u > 0.93) & inring & (spokes > 0.62) & (k < 2), WHITE_I, idx)
    alpha = np.where(heat >= 1 / 8, 255, 0)
    return to_img(idx, alpha)


def shock_ring():
    sheet = Image.new("RGBA", (512, 128), (0, 0, 0, 0))
    for k in range(4):
        sheet.paste(shock_ring_frame(k), (k * 128, 0))
    return sheet


# ------------------------------------------------------------------ fissures (3-level branching walk + distance glow)
def _walk(rng, p, ang, length, step=3.0, wob=0.28, pull=0.0):
    pts = [p]
    a = ang
    drift = 0.0
    for _ in range(max(1, int(length / step))):
        drift = drift * 0.7 + (rng.random() - 0.5) * wob
        a += drift - pull * (a - ang)
        p = (p[0] + math.cos(a) * step, p[1] + math.sin(a) * step)
        pts.append(p)
    return pts


def crack_geometry(seed):
    """List of (points, half-width at start, half-width at end, level) for one 128x128 fissure."""
    rng = np.random.default_rng(seed)
    out = []
    start = (3.0, 64.0 + (rng.random() - 0.5) * 12)
    trunk = _walk(rng, start, (rng.random() - 0.5) * 0.10, 117, 3.2, 0.30, 0.22)
    out.append((trunk, 2.3, 0.6, 0))

    def ang_at(pts, i):
        a, b = pts[max(0, i - 1)], pts[min(len(pts) - 1, i + 1)]
        return math.atan2(b[1] - a[1], b[0] - a[0])

    def grow(pts, level, hw0, count, lmin, lmax, spread):
        children = []
        for _ in range(count):
            i = int(rng.integers(max(2, len(pts) // 8), max(3, len(pts) * 7 // 8)))
            side = 1 if rng.random() < 0.5 else -1
            a = ang_at(pts, i) + side * (spread[0] + rng.random() * (spread[1] - spread[0]))
            ln = lmin + rng.random() * (lmax - lmin)
            child = _walk(rng, pts[i], a, ln, 2.6, 0.45, 0.10)
            children.append((child, hw0, 0.35, level))
        return children

    l1 = grow(trunk, 1, 1.25, 6, 24, 44, (0.4, 0.95))
    out += l1
    l2 = []
    for c, *_ in l1:
        l2 += grow(c, 2, 0.8, 2, 9, 20, (0.45, 1.0))
    out += l2
    l3 = []
    for c, *_ in l2:
        if rng.random() < 0.6:
            l3 += grow(c, 3, 0.55, 1, 5, 10, (0.5, 1.1))
    out += l3
    return out


def _crack_fields(seed):
    x, y = grid(128, 128)
    margin = np.full((128, 128), -1e9)
    near = np.full((128, 128), 1e9)
    level = np.full((128, 128), 9)
    for pts, h0, h1, lv in crack_geometry(seed):
        n = len(pts) - 1
        for i, (p, q) in enumerate(zip(pts, pts[1:])):
            a = h0 + (h1 - h0) * i / max(n, 1)
            b = h0 + (h1 - h0) * (i + 1) / max(n, 1)
            p, q = clamp_pt(p, 128, 128), clamp_pt(q, 128, 128)
            d, hw = seg_field(x, y, p, q, a, b)
            m = hw - d
            better = m > margin
            margin = np.where(better, m, margin)
            level = np.where(better, lv, level)
            near = np.minimum(near, d)
    return margin, near, level


def fissure(n):
    """The dark crack: a void-black gap with an indigo lip and a few violet lit crumbs (translucent, hard edges)."""
    margin, _, _ = _crack_fields(2000 + n)
    x, y = grid(128, 128)
    gap = margin >= 0
    lip_noise = vnoise(x * 0.35, y * 0.35, 44, 44, 61 + n)
    lip = (~gap) & (margin > -1.15 - 0.9 * lip_noise)
    mask = gap | lip
    lit, _ = edge_light(mask, 2.0)
    idx = np.where(gap, 0, np.where(lip, 2, 0))
    idx = np.where(lip & (lit > 0.35), 3, idx)
    idx = np.where(gap & (margin < 0.9) & (lit > 0.3), 1, idx)
    alpha = np.where(mask, 255, 0)
    return to_img(idx, alpha)


def fissure_glow(n):
    """The same crack, glowing: a lilac seam with white in the trunk, falling off through violet (additive)."""
    margin, near, level = _crack_fields(2000 + n)
    x, y = grid(128, 128)
    spread = np.clip(1 - near / 5.5, 0, 1) ** 1.6
    heat = np.where(margin >= 0, 0.62 + 0.30 * np.clip(margin / 1.4, 0, 1), spread * 0.55)
    heat = heat * np.where(level == 0, 1.0, np.where(level == 1, 0.92, 0.84))
    seam = (margin >= 0) & (near < 0.75) & (level == 0)
    idx = quant(np.clip(heat, 0, 0.99))
    idx = np.where(seam, WHITE_I, idx)
    alpha = np.where(heat >= 1 / 8, 255, 0)
    return to_img(idx, alpha)


# ------------------------------------------------------------------ column, chain, hook, glows, rite circle
def column():
    """32x128, tiles in V: a pillar of void energy, brightest on its axis, streaming upwards (additive, hard pixels)."""
    w, h = 32, 128
    x, y = grid(w, h)
    c = 1 - np.abs(x - 16) / 16.0
    n = warped(x / w * 5, y / h * 3, 5, 3, 91, warp=0.9, octaves=3)
    bands = np.clip(np.sin(2 * math.pi * (y / h * 4 + 0.6 * (n - 0.5))), 0, 1) * 0.22
    heat = (c ** 0.85) * (0.30 + 0.95 * n) + bands * c
    heat = np.clip(heat + (bayer(w, h) - 0.5) * 0.09, 0, 0.97)
    idx = quant(heat)
    alpha = np.where(heat >= 1 / 8, 255, 0)
    return to_img(idx, alpha)


def _link_mask(w=16, h=32):
    x, y = grid(w, h)
    d, _ = seg_field(x, y, (8.0, 9.5), (8.0, 22.5))
    return d, x, y


def chain_link():
    """One link, face on, 16x32: dark iron-like loop, lit from the top left, a void outline."""
    d, x, y = _link_mask()
    mask = (d <= 6.2) & (d > 2.9)
    tube = (d - 4.55) / 1.65
    ndir = np.stack([x - 8, np.where(y < 9.5, y - 9.5, np.where(y > 22.5, y - 22.5, 0.0))], -1)
    nrm = np.linalg.norm(ndir, axis=-1, keepdims=True) + 1e-6
    ndir = ndir / nrm
    lit = (ndir[..., 0] * LIGHT[0] + ndir[..., 1] * LIGHT[1]) * tube
    heat = 0.22 + 0.34 * lit + 0.10 * (1 - np.abs(tube))
    ed, _ = edge_light(mask, 1.5)
    idx = quant(np.clip(heat, 0, 0.99))
    dist = chamfer(mask)
    idx = np.where(mask & (dist <= 1.0), np.where(ed > 0.4, 3, 0), idx)
    idx = np.where(mask & (lit > 0.75) & (dist > 1.0), 6, idx)
    return to_img(idx, np.where(mask, 255, 0)), mask, lit


def chain_link_e(mask, lit):
    """Emissive layer of the link, same silhouette: the whole outer rim glows (lilac where it faces the light, Titan violet,
    then violet on the far side), the inner rim faintly (violet, lit side only), plus a teal glint."""
    d, x, y = _link_mask()
    rim = mask & (chamfer(mask) <= 1.0)
    outer = rim & (d > 4.55)
    inner = rim & (d <= 4.55)
    side = (x - 8) * LIGHT[0] + 0.5 * (y - 16) * LIGHT[1]       # > 0 faces the light, fading down the long sides
    em = outer | (inner & (side < 0))
    idx = np.where(outer, np.where(side > 2.0, 7, np.where(side > -2.0, 6, 4)), 4)
    glint = mask & (np.abs(x - 8) < 1.2) & (np.abs(y - 25.5) < 1.2)
    idx = np.where(glint, T2, idx)
    em = em | glint
    return to_img(idx, np.where(em, 255, 0))


def _capsules(shape, parts):
    h, w = shape
    x, y = grid(w, h)
    mask = np.zeros(shape, dtype=bool)
    for p, q, r0, r1 in parts:
        d, rr = seg_field(x, y, p, q, r0, r1)
        mask |= d <= rr
    return mask


def hook():
    """32x32 grapple head: a ring to hang the chain on, a shank and two curved barbs around a central prong."""
    parts = [((16, 5.0), (16, 5.0), 4.3, 4.3), ((16, 9.0), (16, 21.0), 2.0, 2.2),
             ((16, 21.0), (16, 29.2), 2.2, 0.5),
             ((16, 20.0), (10.5, 24.0), 2.0, 1.7), ((10.5, 24.0), (6.5, 22.0), 1.7, 1.3), ((6.5, 22.0), (4.8, 15.5), 1.3, 0.5),
             ((16, 20.0), (21.5, 24.0), 2.0, 1.7), ((21.5, 24.0), (25.5, 22.0), 1.7, 1.3), ((25.5, 22.0), (27.2, 15.5), 1.3, 0.5)]
    mask = _capsules((32, 32), parts)
    x, y = grid(32, 32)
    mask &= ~(np.hypot(x - 16, y - 5.0) < 1.9)                                    # the ring's hole
    lit, depth = edge_light(mask, 3.0)
    heat = 0.26 + 0.40 * lit + 0.05 * np.clip(depth, 0, 3)
    idx = quant(np.clip(heat, 0, 0.99))
    idx = np.where(mask & (depth <= 1.0), np.where(lit > 0.3, 3, 0), idx)
    idx = np.where(mask & (lit > 0.7) & (depth > 1.0), 6, idx)
    idx = np.where(mask & (np.hypot(x - 5.2, y - 15.5) < 1.3), T3, idx)           # teal glints on the barb tips
    idx = np.where(mask & (np.hypot(x - 26.8, y - 15.5) < 1.3), T3, idx)
    idx = np.where(mask & (np.hypot(x - 16, y - 28.2) < 1.0), T2, idx)
    return to_img(idx, np.where(mask, 255, 0))


def glow_soft(mode):
    x, y = grid(64, 64)
    r = np.hypot(x - 32, y - 32) / 31.0
    h = np.clip(np.exp(-(r / 0.46) ** 2.0) * 0.92, 0, 0.93)
    h = np.where(r > 1, 0, h * np.clip((1 - r) / 0.2, 0, 1))
    return glow(h, h, mode, white_at=0.99)


GLYPHS = None


def _glyph(rng):
    pts = [(i, j) for i in range(3) for j in range(4)]
    segs = []
    cur = pts[int(rng.integers(len(pts)))]
    for _ in range(int(rng.integers(3, 5))):
        nxt = pts[int(rng.integers(len(pts)))]
        if nxt != cur:
            segs.append((cur, nxt))
        cur = nxt
    return segs


def rite_circle():
    """128x128 ritual circle for the ground: two rings, 16 runes between them, an 8-pointed star and a hub."""
    x, y = grid(128, 128)
    cx = cy = 64.0
    r = np.hypot(x - cx, y - cy)
    th = np.arctan2(y - cy, x - cx)
    idx = np.full((128, 128), -1)

    def paint(mask, colour):
        nonlocal idx
        idx = np.where(mask, colour, idx)

    paint((np.abs(r - 62) <= 1.0), 6)
    paint((np.abs(r - 63.2) <= 0.5), 7)
    paint((np.abs(r - 47.5) <= 0.8), 4)
    paint((np.abs(r - 44.0) <= 0.6), 3)
    paint((np.abs(r - 22) <= 0.9), 6)
    for i in range(72):                                                         # tick marks on the inner ring
        a = i / 72 * 2 * math.pi
        L = 2.6 if i % 9 == 0 else 1.4
        d, _ = seg_field(x, y, (cx + math.cos(a) * 44.6, cy + math.sin(a) * 44.6), (cx + math.cos(a) * (44.6 + L), cy + math.sin(a) * (44.6 + L)))
        paint(d <= 0.55, 5)
    rng = np.random.default_rng(88)
    for i in range(16):                                                         # runes in the band
        a = i / 16 * 2 * math.pi
        gx, gy = cx + math.cos(a) * 54.8, cy + math.sin(a) * 54.8
        ca, sa = math.cos(a + math.pi / 2), math.sin(a + math.pi / 2)
        for (p0, p1) in _glyph(rng):
            def tf(p):
                u, v = (p[0] - 1) * 1.7, (p[1] - 1.5) * 1.7
                return (gx + u * ca - v * sa, gy + u * sa + v * ca)
            d, _ = seg_field(x, y, tf(p0), tf(p1))
            paint(d <= 0.6, 4 if i % 2 else 5)
    pts = [(cx + math.cos(j * math.pi / 4 + math.pi / 8) * 44.0, cy + math.sin(j * math.pi / 4 + math.pi / 8) * 44.0) for j in range(8)]
    for j in range(8):                                                          # the {8/3} star
        d, _ = seg_field(x, y, pts[j], pts[(j + 3) % 8])
        paint(d <= 0.6, 5)
    for p in pts:
        paint(np.hypot(x - p[0], y - p[1]) <= 1.8, 7)
    for j in range(8):                                                          # spokes to the hub
        a = j * math.pi / 4
        d, _ = seg_field(x, y, (cx + math.cos(a) * 6, cy + math.sin(a) * 6), (cx + math.cos(a) * 21, cy + math.sin(a) * 21))
        paint(d <= 0.5, 3)
    paint(r <= 4.2, 6)
    paint(r <= 2.2, 7)
    paint(r <= 0.9, WHITE_I)
    return to_img(np.where(idx >= 0, idx, 0), np.where(idx >= 0, 255, 0))


# ------------------------------------------------------------------ GUI
def wheel_ring():
    """256x256: the ring the wheel's slices are cut from (inner radius 51, outer 126): void glass, runes, a violet rim."""
    x, y = grid(256, 256)
    r = np.hypot(x - 128, y - 128)
    th = np.arctan2(y - 128, x - 128)
    ring = (r >= 51) & (r <= 126.5)
    glassn = warped(x / 256 * 6, y / 256 * 6, 6, 6, 131, warp=1.1, octaves=4)
    heat = 0.04 + 0.26 * np.clip((glassn - 0.35) / 0.5, 0, 1) * np.where((r > 111) | (r < 56), 0.4, 1.0)
    heat = heat + (bayer(256, 256) - 0.5) * 0.06
    idx = quant(np.clip(heat, 0, 0.5))
    band = (r > 112.5) & (r < 124)                                               # the rune band
    idx = np.where(band, np.minimum(idx, 1), idx)
    idx = np.where(ring & (np.abs(r - 126) < 1.0), 6, idx)                        # outer rim
    idx = np.where(ring & (np.abs(r - 125.2) < 0.45) & (th < 0), 7, idx)
    idx = np.where(ring & (np.abs(r - 111.5) < 0.8), 4, idx)
    idx = np.where(ring & (np.abs(r - 52.2) < 1.1), 6, idx)                       # inner rim
    idx = np.where(ring & (np.abs(r - 55.2) < 0.55), 3, idx)
    rng = np.random.default_rng(135)
    for i in range(24):                                                          # runes in the band, 15 degrees apart
        a = (i + 0.5) / 24 * 2 * math.pi
        gx, gy = 128 + math.cos(a) * 118.0, 128 + math.sin(a) * 118.0
        ca, sa = math.cos(a + math.pi / 2), math.sin(a + math.pi / 2)
        for (p0, p1) in _glyph(rng):
            def tf(p):
                u, v = (p[0] - 1) * 2.1, (p[1] - 1.5) * 2.1
                return (gx + u * ca - v * sa, gy + u * sa + v * ca)
            d, _ = seg_field(x, y, tf(p0), tf(p1))
            idx = np.where(ring & (d <= 0.75), 4 if i % 3 else 5, idx)
    for i in range(72):                                                          # tick marks on the inner side
        a = i / 72 * 2 * math.pi
        L = 5.0 if i % 3 == 0 else 2.6
        d, _ = seg_field(x, y, (128 + math.cos(a) * 58, 128 + math.sin(a) * 58), (128 + math.cos(a) * (58 + L), 128 + math.sin(a) * (58 + L)))
        idx = np.where(ring & (d <= 0.65), 5 if i % 3 == 0 else 3, idx)
    return to_img(idx, np.where(ring, 255, 0))


def slice_glow():
    """128x128: a pale glow, one colour (lilac) with ramped alpha, so the client can tint it to a slice's accent."""
    x, y = grid(128, 128)
    r = np.hypot(x - 64, y - 64) / 63.0
    a = np.clip(1 - r, 0, 1) ** 1.35
    al = levels(a)
    idx = np.full((128, 128), 7)
    return to_img(idx, al)


# the five ability icons, 32x32, drawn with the same edge-lit pixel painting
class Paint:
    def __init__(self, w=32, h=32):
        self.w, self.h = w, h
        self.idx = np.full((h, w), -1)

    def shape(self, mask, base, amp=2.0, lit_reach=2.5):
        lit, d = edge_light(mask, lit_reach)
        v = np.clip(np.round(base + lit * amp), 0, 7).astype(int)
        self.idx = np.where(mask, v, self.idx)
        return mask

    def flat(self, mask, colour):
        self.idx = np.where(mask, colour, self.idx)

    def out(self):
        filled = self.idx >= 0
        p = np.pad(filled, 1)
        nb = p[:-2, 1:-1] | p[2:, 1:-1] | p[1:-1, :-2] | p[1:-1, 2:]
        outline = nb & ~filled
        idx = np.where(outline, 0, self.idx)
        a = np.where(filled | outline, 255, 0)
        return to_img(np.where(a > 0, idx, 0), a)


def _spear(P, tail, tip, scale=1.0, shaft=2, blade=4):
    x, y = grid(P.w, P.h)
    tx, ty = tip
    ax, ay = tail
    L = math.hypot(tx - ax, ty - ay)
    ux, uy = (tx - ax) / L, (ty - ay) / L
    base = (tx - ux * 9 * scale, ty - uy * 9 * scale)
    d, _ = seg_field(x, y, (ax, ay), base)
    P.shape(d <= 1.0 * scale, shaft, 1.5, 1.5)
    nx, ny = -uy, ux
    b0 = (base[0] + ux * 2, base[1] + uy * 2)
    pts = [(tx, ty), (base[0] + nx * 3.4 * scale, base[1] + ny * 3.4 * scale), (b0[0], b0[1]), (base[0] - nx * 3.4 * scale, base[1] - ny * 3.4 * scale)]
    blade_mask = np.zeros((P.h, P.w), dtype=bool)
    for a, b in ((0, 1), (1, 2), (2, 3), (3, 0)):
        pass
    # blade as a kite: tip, two shoulders, tail notch (fill by half-plane tests)
    def inside_poly(poly):
        m = np.ones((P.h, P.w), dtype=bool)
        sgn = None
        res = np.zeros((P.h, P.w), dtype=bool)
        cross = []
        for i in range(len(poly)):
            p0, p1 = poly[i], poly[(i + 1) % len(poly)]
            cross.append((p1[0] - p0[0]) * (y - p0[1]) - (p1[1] - p0[1]) * (x - p0[0]))
        pos = np.all([c >= 0 for c in cross], axis=0)
        neg = np.all([c <= 0 for c in cross], axis=0)
        return pos | neg
    P.shape(inside_poly(pts), blade, 2.0, 2.5)


def _bolt(P, p, q, colour_idx, rng, amp=2.0, n=3):
    x, y = grid(P.w, P.h)
    pts = _midpoint(p, q, rng, amp, n, 0.6)
    m = np.zeros((P.h, P.w), dtype=bool)
    for a, b in zip(pts, pts[1:]):
        d, _ = seg_field(x, y, a, b)
        m |= d <= 0.62
    P.flat(m, colour_idx)


def icon(n):
    P = Paint()
    x, y = grid(32, 32)
    rng = np.random.default_rng(500 + n)
    if n == 0:                                    # Rift Throw: a spear driving into a tear
        tear = (np.abs(x - 22.5) <= 5.0 * np.sin(np.pi * np.clip((y - 4) / 24, 0, 1)) ** 0.7) & (y > 4) & (y < 28)
        P.shape(tear, 1, 1.5, 2.0)
        inner = (np.abs(x - 22.5) <= 3.0 * np.sin(np.pi * np.clip((y - 4) / 24, 0, 1)) ** 0.7) & (y > 4) & (y < 28)
        P.flat(inner, 0)
        P.flat(inner & (np.abs(x - 22.5) < 1.0) & (np.abs(y - 16) < 5), 2)
        rimr = tear & ~inner
        P.flat(rimr & (x < 22.5), 6)
        P.flat(rimr & (x >= 22.5), 4)
        _spear(P, (3, 28), (20, 12), 1.0)
        P.flat((np.abs(x - 22.5) < 0.9) & (np.abs(y - 4.5) < 1.2), WHITE_I)
    elif n == 1:                                  # Void Dash: a spear streaking right, a teal bolt behind
        _bolt(P, (2.0, 21.0), (17.0, 19.5), T2, rng, 1.4, 3)
        for j, yy in enumerate((11.0, 16.0, 25.0)):
            d, _ = seg_field(x, y, (3 + j * 2, yy), (12 + j * 2, yy))
            P.flat(d <= 0.55, 4 if j != 1 else 3)
        _spear(P, (6, 15.5), (29, 15.5), 1.0)
        _bolt(P, (14.0, 24.0), (25.0, 27.0), T3, rng, 1.2, 2)
        P.flat((np.abs(x - 28.5) < 0.9) & (np.abs(y - 15.5) < 1.0), WHITE_I)
    elif n == 2:                                  # Shard Volley: five shards fanning out of a hot point
        ox, oy = 16.0, 27.0
        for a in (-0.95, -0.48, 0.0, 0.48, 0.95):
            ln = 19.0 if abs(a) < 0.2 else 17.0
            tx, ty = ox + math.sin(a) * ln, oy - math.cos(a) * ln
            nx, ny = math.cos(a), math.sin(a)
            mx, my = ox + math.sin(a) * ln * 0.5, oy - math.cos(a) * ln * 0.5
            poly = [(tx, ty), (mx + nx * 2.4, my + ny * 2.4), (ox + math.sin(a) * 3, oy - math.cos(a) * 3), (mx - nx * 2.4, my - ny * 2.4)]
            cross = []
            for i in range(4):
                p0, p1 = poly[i], poly[(i + 1) % 4]
                cross.append((p1[0] - p0[0]) * (y - p0[1]) - (p1[1] - p0[1]) * (x - p0[0]))
            m = np.all([c >= 0 for c in cross], axis=0) | np.all([c <= 0 for c in cross], axis=0)
            P.shape(m, 6 if a == 0.0 else 5, 1.4, 2.0)
            P.flat(np.hypot(x - tx, y - ty) < 0.9, WHITE_I)
        P.flat(np.hypot(x - ox, y - oy) < 2.2, 7)
        P.flat(np.hypot(x - ox, y - oy) < 1.0, WHITE_I)
    elif n == 3:                                  # Void Chain: links down a diagonal, a hook at the end
        pts = [(6.5, 5.5), (11.0, 10.0), (15.5, 14.5)]
        for i, (px, py) in enumerate(pts):
            if i % 2 == 0:
                d, _ = seg_field(x, y, (px - 1.2, py - 1.2), (px + 1.2, py + 1.2))
                ring = (d <= 3.6) & (d > 1.5)
            else:
                d, _ = seg_field(x, y, (px + 1.2, py - 1.2), (px - 1.2, py + 1.2))
                ring = (d <= 3.0) & (d > 1.1)
            P.shape(ring, 3, 2.5, 1.5)
        hk = _capsules((32, 32), [((20.5, 18.0), (24.0, 23.5), 1.9, 1.9), ((24.0, 23.5), (21.0, 28.0), 1.8, 1.0),
                                  ((24.0, 23.5), (28.5, 25.5), 1.8, 0.8)])
        P.shape(hk, 4, 2.5, 2.5)
        d, _ = seg_field(x, y, (17.0, 16.0), (20.5, 18.0))
        P.shape(d <= 1.1, 3, 1.0, 1.0)
        P.flat((np.hypot(x - 21.0, y - 28.0) < 0.9) | (np.hypot(x - 28.3, y - 25.4) < 0.9), T3)
        P.flat((np.hypot(x - 10, y - 26) < 0.7) | (np.hypot(x - 26, y - 8) < 0.7) | (np.hypot(x - 5, y - 20) < 0.6), T2)
    elif n == 4:                                  # Sky Slam: a spear plunging into a cracked, ringed ground
        ring = (np.abs(((x - 16) / 14.0) ** 2 + ((y - 25.5) / 4.2) ** 2 - 1.0) < 0.20)
        P.flat(ring, 4)
        P.flat(ring & (y > 25.5), 5)
        for sx, ex, ey in ((16, 5, 29.5), (16, 27, 29.0), (16, 11, 31), (16, 22, 31)):
            d, _ = seg_field(x, y, (sx, 26.0), (ex, ey))
            P.flat(d <= 0.55, 3)
        _spear(P, (16, 1.0), (16, 24.5), 1.0)
        P.flat(np.hypot(x - 16, y - 25.5) < 2.6, 7)
        P.flat(np.hypot(x - 16, y - 25.5) < 1.2, WHITE_I)
    return P.out()


def lock():
    """16x16 padlock: a lilac shackle on a violet body, a dark keyhole."""
    P = Paint(16, 16)
    x, y = grid(16, 16)
    ring = (np.abs(np.hypot((x - 8) / 3.7, (y - 6.0) / 4.2) - 1.0) < 0.27) & (y < 8.5)
    P.shape(ring, 5, 1.6, 1.5)
    body = (x > 3.4) & (x < 12.6) & (y > 7.0) & (y < 14.6)
    P.shape(body, 4, 2.0, 2.0)
    P.flat((np.hypot(x - 8, y - 10.2) < 1.35) | ((np.abs(x - 8) < 0.7) & (y > 10) & (y < 12.8)), 0)
    return P.out()


def vignette_void():
    """256x256: a dark void haze that closes in from the corners and edges, with violet at its inner fringe."""
    w = 256
    x, y = grid(w, w)
    dx, dy = (x - 128) / 128.0, (y - 128) / 128.0
    v = (np.abs(dx) ** 3 + np.abs(dy) ** 3) ** (1 / 3.0)
    n = warped(x / w * 4, y / w * 4, 4, 4, 151, warp=1.0, octaves=4)
    a = smoothstep(0.50, 1.16, v + (n - 0.5) * 0.30) * 0.96
    a = np.clip(a + (bayer(w, w) - 0.5) * (0.14 * (a > 0.02)), 0, 1)
    al = levels(a)
    lv = np.round(a * 7)
    idx = np.where(lv >= 4, 0, np.where(lv == 3, 1, np.where(lv == 2, 2, np.where(lv == 1, 3, 0))))
    idx = np.where((lv == 1) & (n > 0.55), 4, idx)
    return to_img(idx, np.where(lv >= 1, al, 0))


def speedlines():
    """256x256: thin lines streaming out from a clear middle; lilac with pale tips, a few white cores."""
    w = 256
    x, y = grid(w, w)
    dx, dy = x - 128, y - 128
    r = np.hypot(dx, dy)
    th = np.arctan2(dy, dx)
    P_ = 90
    k = (th / (2 * math.pi) * P_) % P_
    cell = np.floor(k).astype(int)
    frac = k - cell
    rng = np.random.default_rng(171)
    start = rng.uniform(52, 100, P_)[cell]
    length = rng.uniform(28, 74, P_)[cell]
    on = (rng.random(P_) < 0.62)[cell]
    width = rng.uniform(0.10, 0.20, P_)[cell] * (1 + 0.8 * np.clip((r - start) / 80, 0, 1))
    center = rng.uniform(0.35, 0.65, P_)[cell]
    along = (r - start) / length
    perp = np.abs(frac - center) * r * (2 * math.pi / P_)
    m = on & (along >= 0) & (along <= 1) & (perp <= width * 0.5 * r * (2 * math.pi / P_) * 0.9 + 0.35)
    fade = np.clip(1 - along, 0, 1) ** 0.6 * np.clip(along * 6, 0, 1)
    a = np.where(m, np.clip(fade + 0.25, 0, 1), 0)
    al = levels(a)
    idx = np.where(a > 0.80, 7, np.where(a > 0.5, 6, 5))
    idx = np.where((a > 0.93) & (perp <= 0.5), WHITE_I, idx)
    return to_img(idx, np.where(al > 0, al, 0))


# ------------------------------------------------------------------ build and checks
def build(glow_mode="pixel"):
    out = Out()
    for k in range(8):
        out.add("particle/void_mote_%d" % k, void_mote(k), kind="add", alpha="binary", cover=(0.03, 0.55))
    for k in range(4):
        out.add("particle/spark_%d" % k, spark(k), kind="add", alpha="binary", white=True, cover=(0.01, 0.35))
    for k in range(6):
        out.add("particle/flash_%d" % k, flash(k, glow_mode), kind="add", alpha="glow", white=True, glow=True, cover=(0.03, 0.97))
    for v in range(3):
        out.add("particle/shard_%d" % v, shard(v), kind="add", alpha="binary", white=True, cover=(0.10, 0.60))
    out.add("fx/spear/ribbon_void", ribbon_void(glow_mode), kind="dark", alpha="glow", glow=True, tile="u", min_alpha=4, cover=(0.5, 1.0))
    out.add("fx/spear/beam_bolt", beam_bolt(), kind="add", alpha="binary", teal=True, white=True, frames=(256, 32, 4, "y"), cover=(0.03, 0.40))
    out.add("fx/spear/rift_tear", rift_tear(), kind="dark", alpha="binary", white=True, frames=(64, 128, 8, "x"), cover=(0.04, 0.45))
    out.add("fx/spear/shock_ring", shock_ring(), kind="add", alpha="binary", white=True, frames=(128, 128, 4, "x"), cover=(0.04, 0.60))
    for n in range(4):
        out.add("fx/spear/fissure_%d" % n, fissure(n), kind="dark", alpha="binary", cover=(0.03, 0.40))
        out.add("fx/spear/fissure_glow_%d" % n, fissure_glow(n), kind="add", alpha="binary", white=True, cover=(0.05, 0.60))
    out.add("fx/spear/column", column(), kind="add", alpha="binary", tile="v", cover=(0.25, 0.95))
    link, lmask, llit = chain_link()
    out.add("fx/spear/chain_link", link, kind="dark", alpha="binary", cover=(0.20, 0.60))
    out.add("fx/spear/chain_link_e", chain_link_e(lmask, llit), kind="add", alpha="binary", teal=True, subset_of="fx/spear/chain_link", cover=(0.005, 0.30))
    out.add("fx/spear/hook", hook(), kind="dark", alpha="binary", teal=True, cover=(0.10, 0.50))
    out.add("fx/spear/glow_soft", glow_soft(glow_mode), kind="add", alpha="glow", glow=True, cover=(0.2, 0.9))
    out.add("fx/spear/rite_circle", rite_circle(), kind="add", alpha="binary", white=True, cover=(0.05, 0.40))
    out.add("gui/spear/wheel_ring", wheel_ring(), kind="dark", alpha="binary", cover=(0.40, 0.65))
    out.add("gui/spear/slice_glow", slice_glow(), kind="add", alpha="levels", cover=(0.5, 0.9))
    for n in range(5):
        out.add("gui/spear/icon_%d" % n, icon(n), kind="dark", alpha="binary", teal=(n in (1, 3)), white=True, cover=(0.08, 0.60))
    out.add("gui/spear/lock", lock(), kind="dark", alpha="binary", cover=(0.25, 0.90))
    out.add("gui/spear/vignette_void", vignette_void(), kind="dark", alpha="levels", cover=(0.25, 0.90))
    out.add("gui/spear/speedlines", speedlines(), kind="add", alpha="levels", white=True, cover=(0.02, 0.30))
    return out


SIZES = {
    "particle/void_mote": (16, 16), "particle/spark": (16, 16), "particle/flash": (64, 64), "particle/shard": (16, 32),
    "fx/spear/ribbon_void": (64, 16), "fx/spear/beam_bolt": (256, 128), "fx/spear/rift_tear": (512, 128),
    "fx/spear/shock_ring": (512, 128), "fx/spear/fissure": (128, 128), "fx/spear/fissure_glow": (128, 128),
    "fx/spear/column": (32, 128), "fx/spear/chain_link": (16, 32), "fx/spear/chain_link_e": (16, 32), "fx/spear/hook": (32, 32),
    "fx/spear/glow_soft": (64, 64), "fx/spear/rite_circle": (128, 128), "gui/spear/wheel_ring": (256, 256),
    "gui/spear/slice_glow": (128, 128), "gui/spear/icon": (32, 32), "gui/spear/lock": (16, 16),
    "gui/spear/vignette_void": (256, 256), "gui/spear/speedlines": (256, 256),
}
EXPECTED_NAMES = 49


def _stem(name):
    base = name
    tail = base.rsplit("_", 1)
    if len(tail) == 2 and tail[1].isdigit():
        return tail[0]
    return base


def _dist_to_ramp(rgb):
    """Distance from each rgb (N,3) to the polyline of the main ramp (+ its white tip)."""
    pts = np.array(RAMP + [WHITE], dtype=float)
    best = np.full(len(rgb), 1e9)
    for a, b in zip(pts, pts[1:]):
        ab = b - a
        t = np.clip(((rgb - a) @ ab) / (ab @ ab), 0, 1)
        proj = a + t[:, None] * ab
        best = np.minimum(best, np.linalg.norm(rgb - proj, axis=1))
    return best


def check(out, mode):
    """Every assert of plan 6.4: palette, sizes, frames, alpha, coverage, tiling edges. Returns a list of problems."""
    bad = []
    names = set(out.img)
    for name, im in out.img.items():
        sp = out.spec[name]
        a = np.asarray(im)
        stem = _stem(name)
        want = SIZES.get(stem) or SIZES.get(name)
        if want is None or im.size != want:
            bad.append("%s: size %s, wanted %s" % (name, im.size, want))
            continue
        if im.mode != "RGBA":
            bad.append("%s: mode %s" % (name, im.mode))
        op = a[..., 3] > 0
        frac = float(op.mean())
        lo, hi = sp["cover"]
        if not (lo <= frac <= hi):
            bad.append("%s: alpha coverage %.3f outside %.3f-%.3f" % (name, frac, lo, hi))
        # palette
        rgb = a[..., :3][op]
        allowed = set(MAIN_SET)
        if sp.get("white"):
            allowed.add(WHITE)
        if sp.get("teal"):
            allowed |= TEAL_SET
        smooth = sp.get("glow") and mode == "smooth"
        if smooth:
            d = _dist_to_ramp(rgb.astype(float))
            if len(d) and d.max() > 3.0:
                bad.append("%s: a smooth colour is %.1f off the ramp" % (name, d.max()))
        else:
            cols = {tuple(int(v) for v in c) for c in np.unique(rgb, axis=0)} if len(rgb) else set()
            stray = cols - allowed
            if stray:
                bad.append("%s: colours outside the palette: %s" % (name, sorted(stray)[:4]))
        # alpha
        al = np.unique(a[..., 3])
        if sp["alpha"] == "binary" and not set(al.tolist()) <= {0, 255}:
            bad.append("%s: alpha is not 0/255: %s" % (name, al[:6].tolist()))
        if sp["alpha"] == "levels" or (sp["alpha"] == "glow" and mode == "pixel"):
            extra = set(al.tolist()) - set(A8)
            if extra:
                bad.append("%s: alpha outside the 8 levels: %s" % (name, sorted(extra)[:5]))
        if sp["alpha"] == "glow" and mode == "smooth" and len(al) < sp.get("min_alpha", 12):
            bad.append("%s: smooth alpha has only %d values" % (name, len(al)))
        if not sp.get("white") and (rgb == np.array(WHITE)).all(axis=1).any():
            bad.append("%s: white where only lilac may go" % name)
        if not sp.get("teal"):
            tl = {tuple(int(v) for v in c) for c in np.unique(rgb, axis=0)} & TEAL_SET if len(rgb) else set()
            if tl:
                bad.append("%s: teal outside Dash and chain" % name)
        # transparent pixels carry no colour
        if (a[..., :3][~op] != 0).any():
            bad.append("%s: transparent pixels have colour" % name)
        # frames
        fr = sp.get("frames")
        if fr:
            fw, fh, n, direction = fr
            frames = []
            for i in range(n):
                box = (i * fw, 0, i * fw + fw, fh) if direction == "x" else (0, i * fh, fw, i * fh + fh)
                f = np.asarray(im.crop(box))
                frames.append(f)
                if not (f[..., 3] > 0).any():
                    bad.append("%s: frame %d is empty" % (name, i))
            if im.size != ((fw * n, fh) if direction == "x" else (fw, fh * n)):
                bad.append("%s: %d frames of %dx%d do not fill the sheet" % (name, n, fw, fh))
            for i in range(n):
                for j in range(i + 1, n):
                    if (frames[i] == frames[j]).all():
                        bad.append("%s: frames %d and %d are identical" % (name, i, j))
            if name == "fx/spear/rift_tear":      # a tear sits on the sheet's middle line: nothing at the frame edge columns
                for i, f in enumerate(frames):
                    if (f[:, 0, 3] > 0).any() or (f[:, -1, 3] > 0).any():
                        bad.append("%s: frame %d touches its side edge (bleeds into the next frame)" % (name, i))
            if name == "fx/spear/beam_bolt":      # both ends on the middle row, so segments chain
                for i, f in enumerate(frames):
                    for col in (0, -1):
                        rows = np.nonzero(f[:, col, 3] > 0)[0]
                        if len(rows) == 0 or not (15 in rows or 16 in rows):
                            bad.append("%s: frame %d does not reach the middle row at column %d" % (name, i, col))
        # tiling: the seam must be no rougher than the texture's own neighbouring columns/rows
        tile = sp.get("tile")
        if tile:
            f = a.astype(float)
            if tile == "u":
                seam = np.abs(f[:, 0] - f[:, -1]).mean()
                inner = np.abs(f[:, 1:] - f[:, :-1]).mean()
            else:
                seam = np.abs(f[0] - f[-1]).mean()
                inner = np.abs(f[1:] - f[:-1]).mean()
            if seam > inner * 1.25 + 1.0:
                bad.append("%s: tiling edge mismatch (seam %.1f vs inner %.1f)" % (name, seam, inner))
        sub = sp.get("subset_of")
        if sub:
            parent = np.asarray(out.img[sub])[..., 3] > 0
            if (op & ~parent).any():
                bad.append("%s: pixels outside the silhouette of %s" % (name, sub))
    if len(names) != EXPECTED_NAMES:
        bad.append("expected %d files, built %d" % (EXPECTED_NAMES, len(names)))
    # a dark body: the dark assets must be mostly dark, the additive ones need a hot core
    for name in ("fx/spear/rift_tear", "fx/spear/chain_link", "fx/spear/hook", "gui/spear/wheel_ring"):
        a = np.asarray(out.img[name]).astype(float)
        m = a[..., 3] > 0
        lum = (a[..., :3][m] @ np.array([0.3, 0.59, 0.11])).mean()
        if lum > 120:
            bad.append("%s: not a dark body (mean luminance %.0f)" % (name, lum))
    for name in ("particle/flash_1", "fx/spear/beam_bolt", "fx/spear/fissure_glow_0"):
        a = np.asarray(out.img[name])
        if not (a[..., :3].sum(-1)[a[..., 3] > 0] > 680).any():
            bad.append("%s: no hot (lilac or white) core" % name)
    return bad


def digest(out):
    h = hashlib.sha256()
    for name in sorted(out.img):
        h.update(name.encode())
        h.update(np.asarray(out.img[name]).tobytes())
    return h.hexdigest()


def smooth_name(name):
    """Where the smooth flavour of a glow asset goes beside the pixel one: flash_3 -> flash_smooth_3, glow_soft -> glow_soft_smooth."""
    tail = name.rsplit("_", 1)
    if len(tail) == 2 and tail[1].isdigit():
        return "%s_smooth_%s" % (tail[0], tail[1])
    return name + "_smooth"


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--glow", choices=("both", "pixel", "smooth"), default="both")
    ap.add_argument("--out", default=TEX, help="textures folder to write into (default: the mod's resources)")
    ap.add_argument("--no-write", action="store_true", help="only build and assert")
    args = ap.parse_args(argv)
    modes = ("pixel", "smooth") if args.glow == "both" else (args.glow,)
    built = {}
    problems = []
    for mode in modes:
        out = build(mode)
        problems += ["%s (glow=%s)" % (p, mode) for p in check(out, mode)]
        again = build(mode)
        if digest(out) != digest(again):
            problems.append("the build is not deterministic (two runs differ, glow=%s)" % mode)
        built[mode] = out
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    # what goes where: the first flavour under the plain names, then (both) the smooth glows under their _smooth names
    files = []
    first = built[modes[0]]
    for name, im in first.img.items():
        files.append((name, im))
    if args.glow == "both":
        smooth = built["smooth"]
        for name, im in smooth.img.items():
            if smooth.spec[name].get("glow"):
                twin = first.img[name]
                if im.size != twin.size:
                    print("FAIL %s: the smooth twin is %s, the pixel one %s" % (name, im.size, twin.size))
                    return 1
                files.append((smooth_name(name), im))
    if not args.no_write:
        for name, im in files:
            path = os.path.join(args.out, name + ".png")
            os.makedirs(os.path.dirname(path), exist_ok=True)
            im.save(path, optimize=True)
    print("ok: %d textures (glow=%s), sha256 %s%s" % (len(files), args.glow, " ".join(digest(built[m])[:12] for m in modes),
                                                     "" if not args.no_write else " (not written)"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
