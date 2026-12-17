"""Look sheet for the Titan's Void Spear effect textures (gate R1, plan 6.5).

    python -P tools/spear_fx_preview.py [--only <name prefix>] [--out DIR]

Builds every texture of tools/textures/spear_fx.py in memory (both glow flavours, nothing is written to the mod) and writes,
into tools/out/ (git-ignored):
  spear_fx_sheet.png    every frame of every asset on black, over night grass and over lit stone, drawn the way the client
                        draws it (additive assets add, dark ones blend); `flash`, `glow_soft` and `ribbon_void` twice,
                        pixel on the left of each pair and smooth on the right (plan question 16)
  spear_fx_<group>.gif  one animation per sheet or sprite group (frames in order; tiling assets scroll)
The orchestrator sends them to the owner; docs/FX-LOOK.md marks each asset draft or approved.
Pillow and numpy: run it as python -P.
"""
import argparse
import importlib.util
import os
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, ".."))
OUT = os.path.join(ROOT, "tools", "out")


def load_fx():
    spec = importlib.util.spec_from_file_location("spear_fx", os.path.join(HERE, "textures", "spear_fx.py"))
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


FX = load_fx()


# ------------------------------------------------------------------ backgrounds (procedural, nothing copied from the game)
def block_bg(w, h, seed, base, var, block=16):
    rng = np.random.default_rng(seed)
    out = np.zeros((h, w, 3), dtype=float)
    for by in range(0, h, block):
        for bx in range(0, w, block):
            tile = np.zeros((block, block, 3)) + np.array(base, dtype=float)
            tile += (rng.random((block, block, 1)) - 0.5) * var
            tile += (rng.random() - 0.5) * var * 0.6
            out[by:by + block, bx:bx + block] = tile[:min(block, h - by), :min(block, w - bx)]
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")


def backgrounds(w, h):
    return [("black", Image.new("RGB", (w, h), (0, 0, 0))),
            ("night grass", block_bg(w, h, 3, (18, 38, 22), 26)),
            ("lit stone", block_bg(w, h, 4, (118, 118, 124), 30))]


def composite(im, bg, additive):
    """Draw `im` (RGBA) over `bg` (RGB) the way the client does: additive adds alpha*colour, dark blends normally."""
    a = np.asarray(im).astype(float)
    b = np.asarray(bg).astype(float)
    al = a[..., 3:4] / 255.0
    if additive:
        out = b + a[..., :3] * al
    else:
        out = b * (1 - al) + a[..., :3] * al
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGB")


FONT = None


def font(size=15):
    global FONT
    if FONT is None:
        try:
            FONT = ImageFont.load_default(size=size)
        except TypeError:
            FONT = ImageFont.load_default()
    return FONT


def frames_of(out, key):
    """The frame images of a group in order: sprite files, sheet slices, or the one image."""
    sp = out.spec
    if key in sp and sp[key].get("frames"):
        fw, fh, n, d = sp[key]["frames"]
        im = out.img[key]
        return [im.crop((i * fw, 0, i * fw + fw, fh)) if d == "x" else im.crop((0, i * fh, fw, i * fh + fh)) for i in range(n)]
    if key in out.img:
        return [out.img[key]]
    n = FX.GROUPS.get(key, 0)
    return [out.img["%s_%d" % (key, i)] for i in range(n)]


def is_add(key):
    return key in FX.ADDITIVE


def scale_for(fw, fh, n):
    s = max(1, min(8, 1500 // (fw * max(n, 1) + 8 * n), 520 // fh if fh * 2 > 260 else 99))
    return max(s, 1)


def strip(frames, scale, additive, gap=8, rows_bg=None):
    """One horizontal strip of frames, once per background, stacked."""
    fw, fh = frames[0].size
    W = (fw * scale + gap) * len(frames) + gap
    H = fh * scale + gap * 2
    rows = []
    for name, bg in backgrounds(W, H):
        row = bg.copy()
        for i, f in enumerate(frames):
            big = f.resize((fw * scale, fh * scale), Image.NEAREST)
            sub = row.crop((gap + i * (fw * scale + gap), gap, gap + i * (fw * scale + gap) + fw * scale, gap + fh * scale))
            row.paste(composite(big, sub, additive), (gap + i * (fw * scale + gap), gap))
        d = ImageDraw.Draw(row)
        d.text((4, 2), name, fill=(150, 150, 150), font=font(11))
        rows.append(row)
    return rows


def panel(title, rows, note=""):
    W = max(r.width for r in rows)
    H = 26 + sum(r.height + 4 for r in rows)
    im = Image.new("RGB", (W, H), (28, 24, 36))
    d = ImageDraw.Draw(im)
    d.text((6, 4), title + (("   " + note) if note else ""), fill=(230, 212, 255), font=font(15))
    y = 26
    for r in rows:
        im.paste(r, (0, y))
        y += r.height + 4
    return im


def side_by_side(a, b):
    W = a.width + b.width + 16
    im = Image.new("RGB", (W, max(a.height, b.height)), (60, 50, 80))
    im.paste(a, (0, 0))
    im.paste(b, (a.width + 16, 0))
    return im


def tiled(frame, n, axis):
    w, h = frame.size
    im = Image.new("RGBA", (w * n, h) if axis == "u" else (w, h * n), (0, 0, 0, 0))
    for i in range(n):
        im.paste(frame, (i * w, 0) if axis == "u" else (0, i * h))
    return im


# ------------------------------------------------------------------ the sheet
PANELS = [   # (key, title, paired-glow?)
    ("particle/void_mote", "particle/void_mote_0..7  16x16  (born -> swell -> dissolve)", False),
    ("particle/spark", "particle/spark_0..3  16x16  (tinted teal in the game for the Dash)", False),
    ("particle/flash", "particle/flash_0..5  64x64  pixel | smooth  (Q16)", True),
    ("particle/shard", "particle/shard_0..2  16x32", False),
    ("fx/spear/ribbon_void", "fx/spear/ribbon_void  64x16, tiled x4 in U  pixel | smooth  (Q16)", True),
    ("fx/spear/beam_bolt", "fx/spear/beam_bolt  256x128 = 4 frames of 256x32 (Dash lightning)", False),
    ("fx/spear/rift_tear", "fx/spear/rift_tear  512x128 = 8 frames: open 0-2, hold 3-5, close 6-7", False),
    ("fx/spear/shock_ring", "fx/spear/shock_ring  512x128 = 4 frames of 128x128", False),
    ("fx/spear/fissure", "fx/spear/fissure_0..3  128x128  (dark crack, drawn translucent)", False),
    ("fx/spear/fissure_glow", "fx/spear/fissure_glow_0..3  128x128  (the same cracks, additive glow)", False),
    ("fx/spear/column", "fx/spear/column  32x128, tiled x3 in V", False),
    ("fx/spear/chain_link", "fx/spear/chain_link  16x32", False),
    ("fx/spear/chain_link_e", "fx/spear/chain_link_e  16x32  (emissive layer, additive)", False),
    ("fx/spear/hook", "fx/spear/hook  32x32", False),
    ("fx/spear/glow_soft", "fx/spear/glow_soft  64x64  pixel | smooth  (Q16)", True),
    ("fx/spear/rite_circle", "fx/spear/rite_circle  128x128", False),
    ("gui/spear/wheel_ring", "gui/spear/wheel_ring  256x256", False),
    ("gui/spear/slice_glow", "gui/spear/slice_glow  128x128  (lilac, tinted by the client)", False),
    ("gui/spear/icon", "gui/spear/icon_0..4  32x32  Rift Throw, Void Dash, Shard Volley, Void Chain, Sky Slam", False),
    ("gui/spear/lock", "gui/spear/lock  16x16", False),
    ("gui/spear/vignette_void", "gui/spear/vignette_void  256x256", False),
    ("gui/spear/speedlines", "gui/spear/speedlines  256x256", False),
]


def panel_for(key, title, paired, outs):
    px, sm = outs["pixel"], outs["smooth"]
    add = is_add(key)

    def rows(o):
        fr = frames_of(o, key)
        if key == "fx/spear/ribbon_void":
            fr = [tiled(fr[0], 4, "u")]
        if key == "fx/spear/column":
            fr = [tiled(fr[0], 3, "v")]
        fw, fh = fr[0].size
        if key == "fx/spear/beam_bolt":
            return strip(fr[:2], 2, add), strip(fr[2:], 2, add)
        sc = {"fx/spear/ribbon_void": 3, "fx/spear/column": 2, "gui/spear/wheel_ring": 1, "gui/spear/vignette_void": 1,
              "gui/spear/speedlines": 1, "gui/spear/slice_glow": 1, "fx/spear/rite_circle": 2, "fx/spear/shock_ring": 1,
              "fx/spear/fissure": 1, "fx/spear/fissure_glow": 1, "fx/spear/glow_soft": 2, "particle/flash": 2,
              "fx/spear/rift_tear": 2, "gui/spear/icon": 4}.get(key)
        if sc is None:
            sc = scale_for(fw, fh, len(fr))
        if key == "particle/flash":
            return strip(fr[:3], sc, add), strip(fr[3:], sc, add)
        return (strip(fr, sc, add),)
    if not paired:
        parts = rows(px)
        allrows = [r for p in parts for r in p]
        return panel(title, allrows)
    a, b = rows(px), rows(sm)
    merged = []
    for pa, pb in zip(a, b):
        for ra, rb in zip(pa, pb):
            merged.append(side_by_side(ra, rb))
    return panel(title, merged)


# ------------------------------------------------------------------ GIFs
def gif(path, frames, durations, loop=0):
    pal = [f.convert("P", palette=Image.ADAPTIVE, colors=160) for f in frames]
    pal[0].save(path, save_all=True, append_images=pal[1:], duration=durations, loop=loop, disposal=2, optimize=False)


def anim_frames(key, o, add, scale, bgcolor=(0, 0, 0)):
    fr = frames_of(o, key)
    fw, fh = fr[0].size
    outf = []
    for f in fr:
        bg = Image.new("RGB", (fw * scale + 16, fh * scale + 16), bgcolor)
        big = f.resize((fw * scale, fh * scale), Image.NEAREST)
        sub = bg.crop((8, 8, 8 + fw * scale, 8 + fh * scale))
        bg.paste(composite(big, sub, add), (8, 8))
        outf.append(bg)
    return outf


def scroll_frames(frame, add, axis, scale, steps, reps=4):
    w, h = frame.size
    base = tiled(frame, reps + 1, axis)
    outf = []
    n = w if axis == "u" else h
    for i in range(steps):
        off = (n * i) // steps
        crop = base.crop((off, 0, off + w * reps, h)) if axis == "u" else base.crop((0, off, w, off + h * reps))
        big = crop.resize((crop.width * scale, crop.height * scale), Image.NEAREST)
        bg = Image.new("RGB", (big.width + 16, big.height + 16), (0, 0, 0))
        sub = bg.crop((8, 8, 8 + big.width, 8 + big.height))
        bg.paste(composite(big, sub, add), (8, 8))
        outf.append(bg)
    return outf


def hjoin(a, b):
    out = []
    for fa, fb in zip(a, b):
        im = Image.new("RGB", (fa.width + fb.width + 12, max(fa.height, fb.height)), (60, 50, 80))
        im.paste(fa, (0, 0))
        im.paste(fb, (fa.width + 12, 0))
        out.append(im)
    return out


def write_gifs(outs, outdir, only):
    px, sm = outs["pixel"], outs["smooth"]
    made = []

    def put(name, frames, dur):
        if only and not name.startswith(only.replace("/", "_")):
            return
        p = os.path.join(outdir, "spear_fx_%s.gif" % name)
        gif(p, frames, dur)
        made.append(p)

    put("void_mote", anim_frames("particle/void_mote", px, True, 8), 110)
    put("spark", anim_frames("particle/spark", px, True, 8), 130)
    put("flash", hjoin(anim_frames("particle/flash", px, True, 4), anim_frames("particle/flash", sm, True, 4)), 110)
    put("shard", anim_frames("particle/shard", px, True, 8), 400)
    put("ribbon_void", hjoin(scroll_frames(px.img["fx/spear/ribbon_void"], False, "u", 4, 16),
                             scroll_frames(sm.img["fx/spear/ribbon_void"], False, "u", 4, 16)), 70)
    put("beam_bolt", anim_frames("fx/spear/beam_bolt", px, True, 3), 80)
    tear = anim_frames("fx/spear/rift_tear", px, False, 2, (14, 24, 16))
    order = [0, 1, 2] + [3, 4, 5] * 3 + [6, 7]
    put("rift_tear", [tear[i] for i in order], [90] * 3 + [110] * 9 + [90] * 2)
    put("shock_ring", anim_frames("fx/spear/shock_ring", px, True, 3), 120)
    put("column", scroll_frames(px.img["fx/spear/column"], True, "v", 3, 16, 3), 70)
    put("glow_soft", hjoin(anim_frames("fx/spear/glow_soft", px, True, 4), anim_frames("fx/spear/glow_soft", sm, True, 4)), 300)
    return made


def main(argv):
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("--only", default="", help="only panels whose key starts with this (and GIFs of that name)")
    ap.add_argument("--out", default=OUT)
    ap.add_argument("--no-gif", action="store_true")
    ap.add_argument("--force", action="store_true", help="draw the sheet even when an assert fails")
    args = ap.parse_args(argv)
    os.makedirs(args.out, exist_ok=True)
    outs = {m: FX.build(m) for m in ("pixel", "smooth")}
    problems = []
    for m, o in outs.items():
        problems += ["[%s] %s" % (m, p) for p in FX.check(o, m)]
    if problems:
        print("\n".join("FAIL " + p for p in problems))
        if not args.force:
            return 1
    panels = [panel_for(k, t, p, outs) for (k, t, p) in PANELS if k.startswith(args.only)]
    cols = [[], []]
    heights = [0, 0]
    for p in panels:                         # two columns, each panel goes under the shorter one
        c = 0 if heights[0] <= heights[1] else 1
        cols[c].append(p)
        heights[c] += p.height + 10
    widths = [max([p.width for p in col] or [0]) for col in cols]
    sheet = Image.new("RGB", (widths[0] + 14 + widths[1], max(heights)), (12, 10, 18))
    for c, col in enumerate(cols):
        y = 0
        for p in col:
            sheet.paste(p, (0 if c == 0 else widths[0] + 14, y))
            y += p.height + 10
    path = os.path.join(args.out, "spear_fx_sheet.png" if not args.only else "spear_fx_sheet_part.png")
    sheet.save(path, optimize=True)
    print("sheet:", path, sheet.size)
    if not args.no_gif:
        for g in write_gifs(outs, args.out, args.only):
            print("gif:", g)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
