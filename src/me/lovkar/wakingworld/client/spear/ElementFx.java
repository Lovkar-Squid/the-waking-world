package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.fx.effects.Fx;
import me.lovkar.wakingworld.ritual.Rites;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.WakingComponents;
import me.lovkar.wakingworld.titanspear.sigil.SpearSigils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The look of the six elements on the spear's casts (sigil plan 7): one tinted engine over the FX engine of round 2, drawn from the textures
 * of {@code tools/textures/sigil_fx.py}. Each element has a colour (its land's {@code Rites.color}, two-tone when a power carries two), a mote
 * (Stone a chip, Earth a crumb, Sand a grain and a glint, Ice a flake, Sea a droplet and a bubble, Grove a leaf) and a ground decal (a crack
 * ring, roots, a dust ring, frost, a ripple, a vine). A cast's elements come in the top six bits of the packet's seed
 * ({@link #elementsOf}), for the thrown Rift from the stack the spear carries; nothing here changes what the server did.
 *
 * <p>Pieces: {@link Cast} (what an ability leaves at a place or along a line: halo, ring, decals, Sand's dust, Ice's shatter ring, motes) and
 * {@link Marks} (a glyph and a rim over the targets a status landed on: {@code ELEMENT_APPLY}, and the targets a Chain or a Slam carries).
 * Sand's cloud at the Rift's burst and its trail behind the Dash are only the look: they dust nobody (the server dusts only the mobs the
 * ability hit; owner answer of 18 Dec 2026). The soft textures go through {@link SpearRenderTypes#glow}, so {@code spearSmoothGlow} picks
 * their flavour (pixel by default); every mote is made here, none through the particle engine, and the particle setting scales their number.</p>
 *
 * <p>The element's rim on round 2's own violet cores (the Rift's tear, ribbon and burst ring, the Dash's bolt and tear, the Volley's trails, the
 * Chain's hook and contact tear, the Slam's impact ring) is not drawn here: each of those effects calls {@link ElementRim}. This class is the
 * extra layer beside them, and {@code spearElementHalos} switches its glows and rings off.</p>
 */
public final class ElementFx {
    private ElementFx() {
    }

    public static final int COUNT = 6;
    /** Which decal cell each element lays (root, frost, crack, ripple, dust, vine are cells 0-5 of {@code decals}). */
    private static final int[] DECAL_CELL = {2, 0, 4, 1, 3, 5};
    private static final ResourceLocation MOTES = SpearRenderTypes.tex("fx/spear/sigil/motes");
    private static final ResourceLocation DECALS = SpearRenderTypes.tex("fx/spear/sigil/decals");
    private static final ResourceLocation SHATTER = SpearRenderTypes.tex("fx/spear/sigil/shatter_ring");
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");
    public static final ResourceLocation GLYPHS_8 = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/sigil/glyphs_8.png");
    public static final ResourceLocation GLYPHS_16 = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/sigil/glyphs_16.png");
    public static final ResourceLocation GLYPHS_32 = ResourceLocation.fromNamespaceAndPath("wakingworld", "textures/gui/sigil/glyphs_32.png");
    private static final int WHITE = 0xFFFFFF;

    // ---- the elements of a cast -------------------------------------------------------------------------------------

    /** The colour of an element by index 0-5 (its land's {@code Rites.color}), of a relic by its offering 6 or 7; white for anything else. */
    public static int colour(int element) {
        if (element == VOID_RELIC) return VOID_RELIC_COLOUR;
        if (element == HEART_RELIC) return HEART_RELIC_COLOUR;
        return element < 0 || element >= COUNT ? WHITE : Rites.color(Rites.LANDS[element]);
    }

    /** The two relics as offerings of the altar's rite (round 3 plan 3.7): 6 the Void Sigil, 7 the Heart of the End. */
    public static final int VOID_RELIC = 6, HEART_RELIC = 7;
    /** Their colours: the Void Sigil a deep violet, the Heart of the End a pale lilac drawn round a near-white core (draft look). */
    public static final int VOID_RELIC_COLOUR = 0x7A3CFF, HEART_RELIC_COLOUR = 0xF0DCFF;

    /** True for an offering whose effects carry a near-white core inside their colour: only the Heart of the End. */
    public static boolean whiteCore(int offering) {
        return offering == HEART_RELIC;
    }

    /** The element mask a spear effect carries (the top six bits of its seed; 0 for none). */
    public static int elementsOf(SpearFx fx) {
        return SpearFxClient.elementsOf(fx);
    }

    /** The holder's own predicted dash from {@code start} to {@code end} (feet): the element trail behind it. */
    public static void dash(int mask, Vec3 start, Vec3 end, long seed) {
        if (mask != 0) SpearFxClient.add(Cast.line(mask, start.add(0.0, 0.9, 0.0), end.add(0.0, 0.9, 0.0), seed, 60), true);
    }

    /** The elements on one ability of a spear stack, as a mask (read from the synced component; 0 for none). */
    public static int maskOn(ItemStack stack, int ability) {
        if (stack == null || stack.isEmpty()) return 0;
        return stack.getOrDefault(WakingComponents.TITAN_SPEAR_SIGILS.get(), SpearSigils.NONE).maskOn(ability);
    }

    /** The element indices in a mask, lowest first. */
    public static int[] listOf(int mask) {
        int n = Integer.bitCount(mask & 63);
        int[] out = new int[n];
        int k = 0;
        for (int e = 0; e < COUNT; e++) if ((mask & (1 << e)) != 0) out[k++] = e;
        return out;
    }

    /** The colour of the i-th mote of a cast: the element colours of the mask in turn (two-tone for two). */
    public static int tone(int mask, int i) {
        int[] list = listOf(mask);
        return list.length == 0 ? WHITE : colour(list[Math.floorMod(i, list.length)]);
    }

    /** The glyph's texture range along a sheet of the six glyphs: {@code {u0, u1}}. */
    public static float[] glyphU(int element) {
        return SpearFxMath.frameU(element, COUNT);
    }

    // ---- routing: what each spear effect adds ---------------------------------------------------------------------

    /**
     * Called by the FX engine for a spear effect that carries elements (the mask in its seed): lays the companion effect of its kind. Dash:
     * a trail; Volley and Chain: a halo and motes at the tip, a puff at the hook; Slam's impact: a ring and decals; the statuses of
     * {@code ELEMENT_APPLY}, the Chain and the Slam: marks over their targets. The Rift's own burst comes from the thrown spear
     * ({@link #burst}). Nothing here when the mask is 0.
     */
    public static void cast(SpearFx fx, boolean preview) {
        int mask = elementsOf(fx);
        if (mask == 0) return;
        switch (fx.kind()) {
            case SpearFx.DASH -> SpearFxClient.add(Cast.line(mask, fx.a().add(0.0, 0.9, 0.0), fx.b().add(0.0, 0.9, 0.0), fx.seed(), 60), preview);
            case SpearFx.VOLLEY -> {
                SpearFxClient.add(Cast.point(mask, fx.a(), fx.seed(), 0.0, 16, false, false), preview);
                for (int id : fx.ids()) {
                    Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(id);
                    if (e != null) SpearFxClient.add(Cast.point(mask, e.position().add(0.0, e.getBbHeight() * 0.5, 0.0), fx.seed() + id, 0.0, 14, false, false), preview);
                }
            }
            case SpearFx.CHAIN_THROW -> {
                if (fx.ids().length > 0 && fx.ids()[0] != 3) SpearFxClient.add(Cast.point(mask, fx.b(), fx.seed(), 0.0, 16, false, false), preview);
            }
            case SpearFx.CHAIN_END -> marks(mask, statusTargets(fx), fx.ticks(), preview);
            case SpearFx.SLAM_IMPACT -> {
                double radius = fx.b().x > 0.0 ? fx.b().x : 6.0;
                SpearFxClient.add(Cast.point(mask, fx.a(), fx.seed(), radius * 0.55, 60, true, false), preview);
                marks(mask, statusTargets(fx), fx.ticks(), preview);
            }
            case SpearFx.ELEMENT_APPLY -> marks(mask, statusTargets(fx), fx.ticks(), preview);
            default -> {
            }
        }
    }

    /**
     * The targets a status landed on that a spear effect names, for the marks over them. {@code CHAIN_END}, {@code SLAM_IMPACT} and
     * {@code ELEMENT_APPLY} all carry them the same way, from index 0 of {@code ids} with their durations at the same index of {@code ticks}
     * (the server sends {@code ElementHooks.Cast.ids()} and {@code ticks()} as they are); every other kind names none here ({@code CHAIN_THROW}'s
     * ids are the hook's state, target and box, not statuses).
     */
    public static int[] statusTargets(SpearFx fx) {
        return switch (fx.kind()) {
            case SpearFx.CHAIN_END, SpearFx.SLAM_IMPACT, SpearFx.ELEMENT_APPLY -> fx.ids();
            default -> new int[0];
        };
    }

    /** The Rift's burst (called by the thrown spear's effect): a ring, the decals of its elements, Sand's cloud, Ice's shatter ring, motes. */
    public static void burst(int mask, Vec3 at, double radius, long seed) {
        if (mask == 0 || at == null) return;
        SpearFxClient.add(Cast.point(mask, at, seed, radius * 0.5, 60, true, true), false);
    }

    private static void marks(int mask, int[] ids, int[] ticks, boolean preview) {
        for (int i = 0; i < ids.length && i < SpearFx.MAX_LIST; i++) {
            SpearFxClient.add(new Marks(mask, ids[i], i < ticks.length ? ticks[i] : 60), preview);
        }
    }

    // ---- the motes --------------------------------------------------------------------------------------------------

    /** The ground under a point, within four blocks below: the top of the first solid block, else the point itself. */
    static double groundBelow(Vec3 at) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return at.y;
        BlockPos p = BlockPos.containing(at.x, at.y, at.z);
        for (int i = 0; i < 5; i++) {
            BlockPos q = p.below(i);
            BlockState s = level.getBlockState(q);
            if (!s.getCollisionShape(level, q).isEmpty()) return q.getY() + s.getCollisionShape(level, q).max(net.minecraft.core.Direction.Axis.Y);
        }
        return at.y;
    }

    /**
     * A pool of motes of the six elements, ticked and drawn by the effect that owns it (billboards of the {@code motes} sheet: row = element,
     * four frames). Chips and crumbs fall, grains drift, flakes sink slowly, droplets arc, leaves spiral. At most {@link #MAX} live.
     */
    static final class Motes {
        static final int MAX = 64;
        private static final float[] GRAVITY = {0.045F, 0.035F, 0.008F, 0.004F, 0.04F, 0.006F};
        private static final float[] SIZE = {0.10F, 0.09F, 0.07F, 0.11F, 0.09F, 0.12F};
        final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX], vx = new double[MAX], vy = new double[MAX], vz = new double[MAX];
        final int[] row = new int[MAX], life = new int[MAX], age = new int[MAX], variant = new int[MAX];
        final int[] tint = new int[MAX];
        int n;

        void emit(int element, int colour, double px, double py, double pz, double ax, double ay, double az, int ticks, int var) {
            if (n >= MAX) return;
            int i = n++;
            x[i] = px;
            y[i] = py;
            z[i] = pz;
            vx[i] = ax;
            vy[i] = ay;
            vz[i] = az;
            row[i] = element;
            tint[i] = colour;
            life[i] = Math.max(2, ticks);
            age[i] = 0;
            variant[i] = var;
        }

        void tick() {
            for (int i = 0; i < n; i++) {
                int e = row[i];
                x[i] += vx[i];
                y[i] += vy[i];
                z[i] += vz[i];
                vy[i] -= GRAVITY[e];
                double drag = e == 2 || e == 3 || e == 5 ? 0.9 : 0.96;
                vx[i] *= drag;
                vz[i] *= drag;
                if (e == 3 || e == 5) vy[i] = Math.max(vy[i], -0.035);          // a flake or a leaf sinks, it does not fall
                if (e == 5) {                                                   // a leaf turns as it drifts
                    double a = (age[i] + variant[i] * 3) * 0.35;
                    vx[i] += Math.cos(a) * 0.004;
                    vz[i] += Math.sin(a) * 0.004;
                }
                if (e == 4 && variant[i] % 2 == 1) vy[i] = Math.max(vy[i], 0.01);   // a bubble rises
                if (++age[i] >= life[i]) {
                    int last = --n;
                    if (i != last) {
                        x[i] = x[last];
                        y[i] = y[last];
                        z[i] = z[last];
                        vx[i] = vx[last];
                        vy[i] = vy[last];
                        vz[i] = vz[last];
                        row[i] = row[last];
                        life[i] = life[last];
                        age[i] = age[last];
                        variant[i] = variant[last];
                        tint[i] = tint[last];
                    }
                    i--;
                }
            }
        }

        /** The frame of mote i: Sand's two grains and glints, Sea's droplets and bubbles by its variant, the rest by its age. */
        int frame(int i) {
            int e = row[i];
            int t = Math.min(3, age[i] * 4 / Math.max(1, life[i]));
            return switch (e) {
                case 2 -> variant[i] % 2 == 0 ? Math.min(1, t / 2) : 2 + Math.min(1, t / 2);
                case 4 -> variant[i] % 2 == 0 ? Math.min(1, t / 2) : 2 + Math.min(1, t / 2);
                default -> t;
            };
        }

        void render(FxRenderer.Draw draw) {
            if (draw.far) return;
            float pt = draw.partialTick;
            for (int i = 0; i < n; i++) {
                int e = row[i];
                float fadeOut = Mth.clamp((life[i] - age[i] - pt) / Math.max(4.0F, life[i] * 0.35F), 0.0F, 1.0F);
                float v0 = e / 6.0F, v1 = (e + 1) / 6.0F;
                float[] u = SpearFxMath.frameU(frame(i), 4);
                draw.billboard(FxRenderer.ADDITIVE, MOTES, x[i] + vx[i] * pt, y[i] + vy[i] * pt, z[i] + vz[i] * pt, SIZE[e] * (e == 1 ? 1.0F : 1.1F),
                        e == 3 || e == 5 ? (age[i] + pt) * 0.12F + variant[i] : 0.0F, u[0], v0, u[1], v1, tint[i], fadeOut);
            }
        }
    }

    // ---- what an ability leaves ----------------------------------------------------------------------------------------

    /**
     * What a cast with elements leaves at a place or along a line: a halo and a ring in the element colours (two-tone for two), the element's
     * decal on the ground, Sand's low dust cloud (a cloud at the burst or along the dash: only the look), Ice's shatter ring, and motes that
     * fly out and settle. Everything is drawn from the packet's seed. 40 motes at most (half at Decreased, none at Minimal). The halo, the
     * ring, Sand's dust cloud and Ice's shatter ring are this layer's extra glows: the client key {@code spearElementHalos} (default on)
     * turns them off and leaves the decals (Sand then lays its dust decal) and the motes, beside the rims {@link ElementRim} draws on round
     * 2's own cores.
     */
    static final class Cast extends Fx {
        private static final int RING_TICKS = 10;
        private final Vec3 from, to;
        private final int mask;
        private final long seed;
        private final double radius;
        private final int life;
        private final boolean cloud, ring;
        private final int[] list;
        private final Motes motes = new Motes();
        private final double groundY;
        private final double[] stampX, stampZ;

        static Cast point(int mask, Vec3 at, long seed, double radius, int life, boolean cloud, boolean ring) {
            return new Cast(mask, at, null, seed, radius, life, cloud, ring);
        }

        static Cast line(int mask, Vec3 a, Vec3 b, long seed, int life) {
            return new Cast(mask, a, b, seed, 0.9, life, true, false);
        }

        private Cast(int mask, Vec3 from, Vec3 to, long seed, double radius, int life, boolean cloud, boolean ring) {
            this.mask = mask;
            this.from = from;
            this.to = to;
            this.seed = seed;
            this.radius = radius;
            this.life = Math.max(RING_TICKS, life);
            this.cloud = cloud;
            this.ring = ring;
            this.list = listOf(mask);
            this.groundY = groundBelow(to == null ? from : from.lerp(to, 0.5));
            int stamps = to == null ? 1 : Math.max(2, Math.min(7, (int) Math.ceil(from.distanceTo(to) / 2.2)));
            this.stampX = new double[stamps];
            this.stampZ = new double[stamps];
            for (int i = 0; i < stamps; i++) {
                double f = stamps == 1 ? 0.0 : i / (double) (stamps - 1);
                Vec3 p = to == null ? from : from.lerp(to, f);
                stampX[i] = p.x;
                stampZ[i] = p.z;
            }
            this.age = -1;
        }

        @Override
        public boolean tick() {
            age++;
            if (age == 0) burst();
            motes.tick();
            return age < life || motes.n > 0;
        }

        /** The motes of every element in the cast, thrown out of the place (or along the line) on its first tick. */
        private void burst() {
            RandomSource r = RandomSource.create(seed ^ 0x5EEDL);
            int per = SpearFxClient.budget(Math.max(6, 22 / Math.max(1, list.length)));
            for (int e : list) {
                int c = colour(e);
                for (int k = 0; k < per; k++) {
                    Vec3 p = to == null ? from : from.lerp(to, r.nextDouble());
                    double a = r.nextDouble() * Math.PI * 2.0, s = 0.03 + r.nextDouble() * (to == null ? 0.16 : 0.08);
                    double ox = to == null ? (r.nextDouble() - 0.5) * 0.4 : (r.nextDouble() - 0.5) * 0.8, oz = to == null ? (r.nextDouble() - 0.5) * 0.4 : (r.nextDouble() - 0.5) * 0.8;
                    double up = 0.03 + r.nextDouble() * (e == 0 || e == 1 || e == 4 ? 0.22 : 0.08);
                    motes.emit(e, c, p.x + ox, p.y + (to == null ? 0.0 : -0.4) + r.nextDouble() * 0.5, p.z + oz, Math.cos(a) * s, up, Math.sin(a) * s, 14 + r.nextInt(18), k);
                }
            }
        }

        @Override
        public void render(FxRenderer.Draw draw) {
            if (age < 0) return;
            float pt = draw.partialTick;
            float t = age + pt;
            Vec3 c = to == null ? from : from.lerp(to, 0.5);
            // the extra glows are the client switch spearElementHalos (default on): the halo, the element-coloured ring, Sand's dust cloud
            // (off: Sand lays its dust decal like the others) and Ice's ring of shards. The rims on round 2's cores, the decals, the motes and
            // the marks over targets always show
            boolean halos = WakingConfig.spearElementHalos();
            // the halo: the first 6 ticks, two-tone by alternating
            if (halos && t < 6.0F && !draw.far) {
                for (int i = 0; i < list.length; i++) {
                    Vec3 p = to == null ? from : from.lerp(to, i == 0 ? 0.0 : 1.0);
                    draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), p.x, p.y, p.z, 0.7 + 0.3 * (t / 6.0F), 0.0F, 0.0F, 0.0F, 1.0F, 1.0F,
                            colour(list[i]), 0.65F * (1.0F - t / 6.0F));
                }
            }
            // the ring: the element colour round the burst
            if (halos && ring && t < RING_TICKS + 4) {
                double rr = radius * 2.0 * Math.min(1.0, t / 8.0);
                float a = t < 8.0F ? 0.9F : Math.max(0.0F, 1.0F - (t - 8.0F) / 4.0F);
                float[] u = SpearFxMath.frameU(Math.min(3, (int) (t / 3.0F)), 4);
                draw.flat(FxRenderer.DECAL, RING, from.x, groundY + 0.06, from.z, rr, t * 0.04, u[0], 0.0F, u[1], 1.0F, tone(mask, 1), a);
            }
            // the decals and the clouds, on the ground
            for (int j = 0; j < list.length; j++) {
                int e = list[j];
                float fade = Mth.clamp((life - t) / 10.0F, 0.0F, 1.0F) * Math.min(1.0F, t / 3.0F);
                float[] u = SpearFxMath.frameU(DECAL_CELL[e], 6);
                if (e == 2 && cloud && halos) {
                    // Sand's dust: low sheets over the ground, two frames breathing (a cloud at the burst, a trail along the dash)
                    float[] f = SpearFxMath.frameU(((int) (t / 6.0F)) % 2, 2);
                    ResourceLocation dust = SpearRenderTypes.glow("fx/spear/sigil/dust_sheet");
                    double half = to == null ? Math.max(1.6, radius * 1.1) : 1.2;
                    for (int s = 0; s < stampX.length; s++) {
                        draw.flat(FxRenderer.DECAL, dust, stampX[s], groundY + 0.08, stampZ[s], half * (0.85 + 0.15 * Math.min(1.0F, t / 12.0F)), t * 0.012 + s * 1.3, f[0], 0.0F, f[1], 1.0F,
                                colour(2), 0.8F * fade);
                    }
                    continue;
                }
                if (to == null) {
                    draw.flat(FxRenderer.DECAL, DECALS, from.x, groundY + 0.05 + j * 0.01, from.z, Math.max(1.2, radius), (seed & 7) * 0.8 + j, u[0], 0.0F, u[1], 1.0F, colour(e), 0.8F * fade);
                } else {
                    for (int s = 0; s < stampX.length; s += 2) {
                        draw.flat(FxRenderer.DECAL, DECALS, stampX[s], groundY + 0.05 + j * 0.01, stampZ[s], 0.9, s * 1.7 + j, u[0], 0.0F, u[1], 1.0F, colour(e), 0.7F * fade);
                    }
                }
                if (halos && e == 3 && ring && t < 8.0F) {      // Ice: a ring of glass shards flung out of the burst
                    float a = 1.0F - t / 8.0F;
                    draw.flat(FxRenderer.DECAL, SHATTER, from.x, groundY + 0.1, from.z, Math.max(1.4, radius) * (0.5 + t / 8.0F), 0.0, 0.0F, 0.0F, 1.0F, 1.0F, colour(3), a);
                }
            }
            motes.render(draw);
        }

        @Override
        public Vec3 centre() {
            return to == null ? from : from.lerp(to, 0.5);
        }

        @Override
        public double radius() {
            return to == null ? Math.max(3.0, radius * 2.0 + 1.0) : from.distanceTo(to) * 0.5 + 2.0;
        }
    }

    // ---- what a status leaves on its target ------------------------------------------------------------------------------

    /**
     * Over a target a status landed on: a rim of the element colours round it (a soft halo at its middle) and, with {@code spearElementGlyphs}
     * on, the glyphs of the cast's elements floating over its head. It follows the target, lasts as long as the status was told to (at most
     * 100 ticks), and ends when the target does.
     */
    static final class Marks extends Fx {
        private final int mask, id, life;
        private final int[] list;
        private Vec3 last = Vec3.ZERO;

        Marks(int mask, int id, int ticks) {
            this.mask = mask;
            this.id = id;
            this.life = Mth.clamp(ticks, 10, 100);
            this.list = listOf(mask);
            this.age = -1;
            Entity e = entity(id);
            if (e != null) last = e.position();
        }

        @Override
        public boolean tick() {
            age++;
            Entity e = entity(id);
            if (e != null) {
                if (!e.isAlive()) return false;
                last = e.position();
            }
            return age < life;
        }

        @Override
        public void render(FxRenderer.Draw draw) {
            if (age < 0) return;
            float pt = draw.partialTick;
            float t = age + pt;
            Entity e = entity(id);
            Vec3 feet = e != null ? e.getPosition(pt) : last;
            double h = e != null ? e.getBbHeight() : 1.8;
            float fade = Mth.clamp((life - t) / 8.0F, 0.0F, 1.0F) * Math.min(1.0F, t / 4.0F);
            double r = e != null ? Math.max(0.5, e.getBbWidth() * 0.9) : 0.7;
            if (!draw.far) {
                float pulse = 0.5F + 0.5F * Mth.sin(t * 0.35F);
                for (int i = 0; i < list.length; i++) {
                    draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), feet.x, feet.y + h * 0.5, feet.z, r + 0.15 * pulse + i * 0.1, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F,
                            colour(list[i]), (0.22F + 0.10F * pulse) * fade / list.length);
                }
            }
            if (!WakingConfig.spearElementGlyphs() || draw.far) return;
            // side by side across the viewer's line of sight (the camera's right, flattened), a little above the head
            double tx = draw.camX() - feet.x, tz = draw.camZ() - feet.z, len = Math.max(1.0E-4, Math.hypot(tx, tz));
            double rx = tz / len, rz = -tx / len, gap = 0.34, start = -(list.length - 1) * gap * 0.5;
            for (int i = 0; i < list.length; i++) {
                float[] u = glyphU(list[i]);
                double bob = 0.06 * Mth.sin(t * 0.18F + i), off = start + i * gap;
                draw.upright(FxRenderer.DARK, GLYPHS_8, feet.x + rx * off, feet.y + h + 0.45 + bob, feet.z + rz * off, 0.14, 0.14, u[0], 0.0F, u[1], 1.0F, WHITE, fade);
            }
        }

        @Override
        public Vec3 centre() {
            return last;
        }

        @Override
        public double radius() {
            return 3.0;
        }
    }
}
