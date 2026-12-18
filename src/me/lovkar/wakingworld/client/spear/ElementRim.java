package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import net.minecraft.resources.ResourceLocation;

/**
 * The element rims on round 2's violet cores (sigil plan 7, "element as the outer rim of the violet core, two-tone for two"): the Rift's
 * tear, ribbon and burst ring, the Dash's bolt and tear, the Volley's trails, the Chain's hook and contact tear, the Slam's impact
 * ring. Each of those effects draws its core as before and, when the cast carries elements, one more additive layer on top of it from
 * here; a mask of 0 draws nothing at all (every method returns at once), so a spear with no elements looks exactly as round 2 made it.
 *
 * <p><b>The look, one rule for all five.</b> One element: the whole rim in its colour ({@link ElementFx#colour}, its land's
 * {@code Rites.color}). Two elements: the rim is split in halves, the lower element's colour on the first and the other's on the second:
 * a ribbon by its length (the head half, then the tail half), a tear, a hook or a ring by its texture (left half, right half; a ring
 * turns, so its halves turn with it). More than two bits in a mask (the server never sends them) use the first two.</p>
 *
 * <p><b>The textures</b> are {@code tools/textures/sigil_fx.py}'s greyscale outlines, tinted here: {@code rim_ribbon} (the band along
 * a ribbon's two edges) and the outlines of the round-2 tear, shock ring and hook, each on a canvas a little larger than the core's own
 * so that it is drawn with the core's numbers times the {@code *_SCALE} below. All four go through {@link SpearRenderTypes#glow}, so
 * hard pixel art by default and the smooth twin with {@code spearSmoothGlow}. They are a second glow layer: callers skip them far away
 * ({@code draw.far}) like the other second layers.</p>
 */
public final class ElementRim {
    private ElementRim() {
    }

    /** The rim's textures (paths under {@code textures/}; each has a {@code _smooth} twin). */
    public static final String RIBBON = "fx/spear/sigil/rim_ribbon", TEAR = "fx/spear/sigil/rim_tear", RING = "fx/spear/sigil/rim_ring",
            HOOK = "fx/spear/sigil/rim_hook";
    /** A rim ribbon is this much wider than the violet ribbon it edges (the band is its outer 3/16 on each side). */
    public static final double RIBBON_REACH = 1.3;
    /** The padded canvases of the outline textures over the round-2 frames they are cut from (80/64, 144/128, 152/128, 40/32). */
    public static final double TEAR_SCALE_W = 80.0 / 64.0, TEAR_SCALE_H = 144.0 / 128.0, RING_SCALE = 152.0 / 128.0, HOOK_SCALE = 40.0 / 32.0;
    /** The rim's own brightness: it sits on top of a violet that is already lit. */
    public static final float ALPHA = 0.9F;

    /**
     * The colours of the rim for an element mask: none for 0 (no rim at all), one colour for one element, two for two (the lower element
     * first). This is the whole decision of what a rim shows; the draw calls below only place it.
     */
    public static int[] colours(int mask) {
        int[] list = ElementFx.listOf(mask);
        int n = Math.min(2, list.length);
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = ElementFx.colour(list[i]);
        return out;
    }

    /** How many rim layers a mask draws: 0 with no elements, else 1 (one colour, or two as halves of one rim). */
    public static int layers(int mask) {
        return colours(mask).length == 0 ? 0 : 1;
    }

    // ---- ribbons --------------------------------------------------------------------------------------------------------

    private static final double[] SX = new double[32], SY = new double[32], SZ = new double[32];
    private static final float[] SU = new float[32], SA = new float[32];

    /**
     * The rim along a ribbon: {@code width} is the violet ribbon's own width (the rim is {@link #RIBBON_REACH} times that), the points are
     * the ribbon's, newest first, {@code us} its U along the length and {@code alphas} its fade; one element draws the whole ribbon, two
     * draw the first half of the points in the first colour and the rest in the second. Additive; nothing for mask 0.
     */
    public static void ribbon(FxRenderer.Draw draw, int mask, double[] xs, double[] ys, double[] zs, float[] us, float[] alphas, int n, double width, float alpha) {
        int[] c = colours(mask);
        if (c.length == 0 || n < 2) return;
        n = Math.min(n, 32);
        ResourceLocation tex = SpearRenderTypes.glow(RIBBON);
        double w = width * RIBBON_REACH;
        if (c.length == 1 || n < 4) {
            strip(draw, tex, xs, ys, zs, us, alphas, 0, n, w, c[0], alpha);
            return;
        }
        int m = (n - 1) / 2;                                    // the two halves share the middle point, so the rim has no gap
        strip(draw, tex, xs, ys, zs, us, alphas, 0, m + 1, w, c[0], alpha);
        strip(draw, tex, xs, ys, zs, us, alphas, m, n, w, c[1], alpha);
    }

    private static void strip(FxRenderer.Draw draw, ResourceLocation tex, double[] xs, double[] ys, double[] zs, float[] us, float[] alphas, int from, int to,
                              double width, int rgb, float alpha) {
        int k = to - from;
        for (int i = 0; i < k; i++) {
            SX[i] = xs[from + i];
            SY[i] = ys[from + i];
            SZ[i] = zs[from + i];
            SU[i] = us[from + i];
            SA[i] = alphas[from + i] * alpha;
        }
        draw.ribbon(FxRenderer.ADDITIVE, tex, SX, SY, SZ, SU, SA, k, width, 0.0F, 1.0F, rgb);
    }

    // ---- quads: tears, hooks, rings -----------------------------------------------------------------------------------------

    /**
     * A quad centred on (cx, cy, cz) spanned by {@code a} (the half extent along the texture's U) and {@code b} (the half extent whose
     * far end is V = v0), the way {@code FxRenderer.Draw.quad} lays its corners. One element: the whole quad; two: its left half (U from
     * u0 to the middle) in the first colour and its right half in the second.
     */
    public static void quad(FxRenderer.Draw draw, int kind, String texture, int mask, double cx, double cy, double cz, double ax, double ay, double az,
                            double bx, double by, double bz, float u0, float v0, float u1, float v1, float alpha) {
        int[] c = colours(mask);
        if (c.length == 0) return;
        ResourceLocation tex = SpearRenderTypes.glow(texture);
        if (c.length == 1) {
            part(draw, kind, tex, cx, cy, cz, ax, ay, az, bx, by, bz, u0, v0, u1, v1, c[0], alpha);
            return;
        }
        float um = (u0 + u1) * 0.5F;
        part(draw, kind, tex, cx - ax * 0.5, cy - ay * 0.5, cz - az * 0.5, ax * 0.5, ay * 0.5, az * 0.5, bx, by, bz, u0, v0, um, v1, c[0], alpha);
        part(draw, kind, tex, cx + ax * 0.5, cy + ay * 0.5, cz + az * 0.5, ax * 0.5, ay * 0.5, az * 0.5, bx, by, bz, um, v0, u1, v1, c[1], alpha);
    }

    private static void part(FxRenderer.Draw draw, int kind, ResourceLocation tex, double cx, double cy, double cz, double ax, double ay, double az,
                             double bx, double by, double bz, float u0, float v0, float u1, float v1, int rgb, float alpha) {
        draw.quad(kind, tex, cx - ax + bx, cy - ay + by, cz - az + bz, cx - ax - bx, cy - ay - by, cz - az - bz,
                cx + ax - bx, cy + ay - by, cz + az - bz, cx + ax + bx, cy + ay + by, cz + az + bz, u0, v0, u1, v1, rgb, alpha, alpha, alpha, alpha);
    }

    /**
     * The rim of an upright tear (the Rift's, the Dash's, the Chain's contact): the same call as the core's own {@code draw.upright} with
     * its half size, {@code (u0, u1)} the frame's U range in the rim sheet (the same fractions as the tear's). Turns to face the camera.
     */
    public static void tear(FxRenderer.Draw draw, int mask, double x, double y, double z, double halfWidth, double halfHeight, float u0, float u1, float alpha) {
        if (mask == 0) return;
        double tx = draw.camX() - x, tz = draw.camZ() - z, len = Math.sqrt(tx * tx + tz * tz);
        double rx, rz;
        if (len < 1.0E-4) {
            rx = halfWidth * TEAR_SCALE_W;
            rz = 0.0;
        } else {
            rx = tz / len * halfWidth * TEAR_SCALE_W;
            rz = -tx / len * halfWidth * TEAR_SCALE_W;
        }
        quad(draw, FxRenderer.ADDITIVE, TEAR, mask, x, y, z, rx, 0.0, rz, 0.0, halfHeight * TEAR_SCALE_H, 0.0, u0, 0.0F, u1, 1.0F, alpha);
    }

    /** The rim of a ring lying on the ground (the Rift's burst, the Slam's impact): the core's own radius and turn; {@code (u0, u1)} the frame's range. */
    public static void ring(FxRenderer.Draw draw, int mask, double x, double y, double z, double radius, double angle, float u0, float u1, float alpha) {
        if (mask == 0) return;
        double r = radius * RING_SCALE, ax = Math.cos(angle) * r, az = Math.sin(angle) * r;
        // FxRenderer.Draw.flat: U runs along (ax, az), V0 lies on the side of -(−az, ax)
        quad(draw, FxRenderer.DECAL, RING, mask, x, y, z, ax, 0.0, az, az, 0.0, -ax, u0, 0.0F, u1, 1.0F, alpha);
    }

    /**
     * The rim of the hook's head, one of its two crossed quads: {@code d} the direction its V runs along (the chain's last stretch) and
     * {@code s} the side its U runs along, with the core quad's half length and half width.
     */
    public static void hook(FxRenderer.Draw draw, int mask, double cx, double cy, double cz, double dx, double dy, double dz, double sx, double sy, double sz,
                            double halfLength, double halfWidth, float alpha) {
        if (mask == 0) return;
        double l = halfLength * HOOK_SCALE, w = halfWidth * HOOK_SCALE;
        // ChainFx.quad: U along s, V = 0 at the -d end
        quad(draw, FxRenderer.ADDITIVE, HOOK, mask, cx, cy, cz, sx * w, sy * w, sz * w, -dx * l, -dy * l, -dz * l, 0.0F, 0.0F, 1.0F, 1.0F, alpha);
    }
}
