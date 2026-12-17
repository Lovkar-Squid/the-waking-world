"""A model check without a game: flat orthographic views of a hand-built cuboid item model.
python -P tools/model_preview.py <model.json> <out.png> [<gui sprite.png>]
(Pillow is only in the user site-packages: -P, not -I.)

Kept small on purpose, no 3D rasteriser: it reads the elements, from/to, face UVs and textures and writes a front view
(looking down -z) and a side view (looking down -x), every face filled with its texture region, painter's order by
depth, element rotations ignored, at 8 px per model pixel, with the GUI sprite at 1x, 2x and 4x next to them. The
sprite defaults to the texture named like the model without its "_3d" suffix.

It exits non-zero when
  - an element leaves -16..32, or a rotation angle is not one of -45, -22.5, 0, 22.5, 45 (or the axis is not x, y or z);
  - a face names a texture variable that is not defined, or a texture file that is missing;
  - two elements z-fight (coplanar faces looking the same way that overlap, rotated elements excepted);
  - an element size is not a whole model pixel;
  - a face's UV span is not its model size x 16 / texture size (one model pixel = one texel, one density everywhere),
    or its UV corners are not whole texels, or it leaves the texture;
  - a face looks at nothing but transparent texels;
  - the atlas painter's region map (tools/out/titan_spear_regions.json) exists and a face leaves its regions.
Single-colour faces of 4 texels or more are listed as notes, they are not an error.
"""
import json
import os
import sys

from PIL import Image

SCALE = 8
LEGAL_ANGLES = (-45.0, -22.5, 0.0, 22.5, 45.0)
FACES = ("north", "south", "east", "west", "up", "down")
HERE = os.path.dirname(os.path.abspath(__file__))
EPS = 1e-6


def whole(v):
    return abs(v - round(v)) < EPS


def resolve_texture(ref, assets_root):
    ns, _, path = ref.partition(":")
    if not path:
        ns, path = "minecraft", ref
    return os.path.join(assets_root, ns, "textures", path + ".png")


def face_size(frm, to, face):
    dx, dy, dz = (to[i] - frm[i] for i in range(3))
    if face in ("north", "south"):
        return dx, dy
    if face in ("east", "west"):
        return dz, dy
    return dx, dz


def plane(frm, to, face):
    """(axis index, coordinate, the two other axes' (lo, hi) ranges) of a face."""
    ax = {"north": 2, "south": 2, "east": 0, "west": 0, "up": 1, "down": 1}[face]
    pos = {"north": frm[2], "south": to[2], "east": to[0], "west": frm[0], "up": to[1], "down": frm[1]}[face]
    others = [i for i in range(3) if i != ax]
    return ax, pos, [(frm[i], to[i]) for i in others]


def main(argv):
    if len(argv) < 3:
        print("usage: model_preview.py <model.json> <out.png> [<gui sprite.png>]")
        return 2
    model_path = os.path.abspath(argv[1])
    out_path = os.path.abspath(argv[2])
    problems, notes = [], []

    def fail(msg):
        problems.append(msg)

    with open(model_path, encoding="utf-8") as f:
        model = json.load(f)
    # <assets>/<ns>/models/item/x.json -> <assets>
    parts = model_path.replace("\\", "/").split("/")
    if "models" not in parts:
        print("FAIL the model is not under a models/ folder")
        return 1
    mi = len(parts) - 1 - parts[::-1].index("models")
    assets_root = "/".join(parts[:mi - 1])

    textures = model.get("textures", {})
    images = {}
    for var, ref in textures.items():
        if ref.startswith("#"):
            continue
        p = resolve_texture(ref, assets_root)
        if not os.path.isfile(p):
            fail("texture %s (%s) is missing: %s" % (var, ref, p))
        else:
            images[var] = Image.open(p).convert("RGBA")

    elements = model.get("elements", [])
    if not elements:
        fail("the model has no elements")
    regions = None
    reg_path = os.path.join(HERE, "out", "titan_spear_regions.json")
    if os.path.isfile(reg_path):
        with open(reg_path, encoding="utf-8") as f:
            regions = json.load(f)["regions"]
    else:
        notes.append("no region map at tools/out/titan_spear_regions.json: the face-in-region check is skipped")

    # --- per element
    faces = []   # (element index, name, face, frm, to, uv, image)
    for i, el in enumerate(elements):
        name = el.get("name", "#%d" % i)
        frm, to = el["from"], el["to"]
        for c in list(frm) + list(to):
            if not (-16 <= c <= 32):
                fail("%s: coordinate %s is outside -16..32" % (name, c))
        for ax in range(3):
            size = to[ax] - frm[ax]
            if size <= 0 or not whole(size):
                fail("%s: size %s on %s is not a whole model pixel" % (name, size, "xyz"[ax]))
        rot = el.get("rotation")
        if rot:
            if float(rot.get("angle", 0)) not in LEGAL_ANGLES:
                fail("%s: rotation angle %s is not one of %s" % (name, rot.get("angle"), LEGAL_ANGLES))
            if rot.get("axis") not in ("x", "y", "z"):
                fail("%s: rotation axis %s" % (name, rot.get("axis")))
        for face, data in el.get("faces", {}).items():
            if face not in FACES:
                fail("%s: unknown face %s" % (name, face))
                continue
            ref = data.get("texture", "")
            var = ref[1:] if ref.startswith("#") else None
            if var is None or var not in textures:
                fail("%s.%s: texture %s is not a defined variable" % (name, face, ref))
                continue
            img = images.get(var)
            if img is None:
                continue
            uv = data.get("uv")
            if uv is None:
                fail("%s.%s: no uv" % (name, face))
                continue
            W, H = img.size
            w, h = face_size(frm, to, face)
            su, sv = abs(uv[2] - uv[0]) * W / 16.0, abs(uv[3] - uv[1]) * H / 16.0
            if abs(su - w) > EPS or abs(sv - h) > EPS:
                fail("%s.%s: uv spans %.4g x %.4g texels but the face is %.4g x %.4g model pixels (density must be 1:1)"
                     % (name, face, su, sv, w, h))
            tex = [uv[0] * W / 16.0, uv[1] * H / 16.0, uv[2] * W / 16.0, uv[3] * H / 16.0]
            if not all(whole(v) for v in tex):
                fail("%s.%s: uv %s is not on whole texels" % (name, face, uv))
            x0, x1 = sorted((tex[0], tex[2]))
            y0, y1 = sorted((tex[1], tex[3]))
            if x0 < -EPS or y0 < -EPS or x1 > W + EPS or y1 > H + EPS:
                fail("%s.%s: uv leaves the texture" % (name, face))
                continue
            ix0, ix1, iy0, iy1 = int(round(x0)), int(round(x1)), int(round(y0)), int(round(y1))
            texels = [img.getpixel((x, y)) for x in range(ix0, ix1) for y in range(iy0, iy1)]
            if not any(t[3] for t in texels):
                fail("%s.%s: the face looks at transparent texels only" % (name, face))
            elif w * h >= 4 and len({t[:3] for t in texels if t[3]}) == 1 and all(t[3] for t in texels):
                notes.append("%s.%s is a flat single-colour face (%g x %g)" % (name, face, w, h))
            if regions is not None and var == "0":
                ok = any(rx <= ix0 and ix1 <= rx + rw and ry <= iy0 and iy1 <= ry + rh for (rx, ry, rw, rh) in regions.values())
                if not ok:
                    fail("%s.%s: texels %d,%d-%d,%d are not inside one painted region" % (name, face, ix0, iy0, ix1, iy1))
            faces.append((i, name, face, frm, to, uv, img, bool(rot)))

    # --- z-fighting: same-facing coplanar faces that overlap (rotated elements are left out)
    for a in range(len(faces)):
        for b in range(a + 1, len(faces)):
            ia, na, fa, fra, toa, _, _, rota = faces[a]
            ib, nb, fb, frb, tob, _, _, rotb = faces[b]
            if ia == ib or fa != fb or rota or rotb:
                continue
            ax1, p1, r1 = plane(fra, toa, fa)
            ax2, p2, r2 = plane(frb, tob, fb)
            if abs(p1 - p2) > EPS:
                continue
            if all(min(h1, h2) - max(l1, l2) > EPS for (l1, h1), (l2, h2) in zip(r1, r2)):
                fail("%s and %s z-fight: their %s faces overlap in the same plane" % (na, nb, fa))

    # --- render
    if not problems:
        def view(axis):
            """axis 'z': the front (south faces, x to the right); 'x': the side (east faces, z to the left)."""
            want = "south" if axis == "z" else "east"
            im = Image.new("RGBA", (16 * SCALE, 44 * SCALE), (0, 0, 0, 0))
            todo = [f for f in faces if f[2] == want]
            todo.sort(key=lambda f: f[4][2] if axis == "z" else f[4][0])   # far to near
            for (_, name, face, frm, to, uv, img, rot) in todo:
                W, H = img.size
                if axis == "z":
                    h0, h1 = frm[0], to[0]
                else:
                    h0, h1 = 16 - to[2], 16 - frm[2]
                X0, X1 = int(round(h0 * SCALE)), int(round(h1 * SCALE))
                Y0, Y1 = int(round((32 - to[1]) * SCALE)), int(round((32 - frm[1]) * SCALE))
                for Y in range(max(Y0, 0), min(Y1, im.height)):
                    fy = (Y + 0.5 - Y0) / (Y1 - Y0)
                    v = uv[1] + fy * (uv[3] - uv[1])
                    ty = min(H - 1, int(v * H / 16.0))
                    for X in range(max(X0, 0), min(X1, im.width)):
                        fx = (X + 0.5 - X0) / (X1 - X0)
                        u = uv[0] + fx * (uv[2] - uv[0])
                        tx = min(W - 1, int(u * W / 16.0))
                        px = img.getpixel((tx, ty))
                        if px[3]:
                            im.putpixel((X, Y), px)
            return im

        sprite_path = argv[3] if len(argv) > 3 else None
        if sprite_path is None:
            stem = os.path.splitext(os.path.basename(model_path))[0]
            if stem.endswith("_3d"):
                stem = stem[:-3]
            sprite_path = os.path.join(assets_root, "wakingworld", "textures", "item", stem + ".png")
        sprite = Image.open(sprite_path).convert("RGBA") if os.path.isfile(sprite_path) else None
        if sprite is None:
            notes.append("no GUI sprite at %s" % sprite_path)
        front, side = view("z"), view("x")
        pad = 12
        col_w = 128
        width = pad + 128 + pad + 128 + pad + col_w + pad
        height = pad + front.height + pad
        rows = []
        for bg in ((110, 110, 118, 255), (22, 22, 28, 255)):
            row = Image.new("RGBA", (width, height), bg)
            row.alpha_composite(front, (pad, pad))
            row.alpha_composite(side, (pad + 128 + pad, pad))
            if sprite is not None:
                x0 = pad + 128 + pad + 128 + pad
                y = pad
                for k in (1, 2, 4):
                    s = sprite.resize((sprite.width * k, sprite.height * k), Image.NEAREST) if k != 1 else sprite
                    row.alpha_composite(s, (x0, y))
                    y += s.height + pad
            rows.append(row)
        out = Image.new("RGBA", (width, height * 2), (0, 0, 0, 255))
        out.paste(rows[0], (0, 0))
        out.paste(rows[1], (0, height))
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        out.save(out_path)

    for n in notes:
        print("note", n)
    if problems:
        for p in problems:
            print("FAIL", p)
        return 1
    print("ok: %d elements, %d faces; wrote %s" % (len(elements), len(faces), out_path))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
