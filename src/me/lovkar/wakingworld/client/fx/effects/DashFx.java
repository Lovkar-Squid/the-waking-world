package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ElementFx;
import me.lovkar.wakingworld.client.spear.ElementRim;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/**
 * Void Dash (plan 2 section 4.2): a teal bolt from the start to the end (8 segments, a new jitter and frame every 2 ticks, a
 * 0.5 core in a 1.2 glow, fading over 10 ticks), a rift torn at the start that opens over ticks 0-3 and snaps shut at the snap
 * (tick 20) with a flash, flashes at both ends at once, 16 teal sparks along the path, and a flash and 6 motes on every living
 * thing within 1.5 blocks of the path whose hurt animation starts in ticks 0-7 (round 3: up to 2 ticks after the dash's last, so 0-12 for a
 * full charge's 10). 40 particles at most. The holder's own comes from his prediction at the release, everyone else's from the server's
 * packet; an ABORT takes the holder's back.
 *
 * <p>An overcharged dash (the Void Sigil, round 3 plan 3.7; the over bit of the packet's seed) has no snap: its rift stays at the start point
 * for {@link SpearMotion#DASH_RIFT_BURST_TICK} ticks - the tear standing, a small turning disc ({@code rift_small}) on the ground and motes
 * drawn in from the pull's radius - and bursts at the end (a flash, a ring out to {@link SpearMotion#DASH_RIFT_BLAST_RADIUS} and sparks).
 * The holder's own client predicted the dash itself at the release, so for his own over packet it plays {@link #riftOnly}: only that rift and
 * its burst, not the bolt again. The sounds of the rift and the burst are the server's (it plays them for everyone near).</p>
 */
public final class DashFx extends Fx {
    // the plan's points are the middle of the body (the server's Dash.plan): the bolt runs there, the tear stands from the feet to over the head
    private static final double LIFT = 0.0, TEAR_LIFT = 0.1, TEAR_HALF_WIDTH = 0.5, TEAR_HALF_HEIGHT = 1.0;
    private static final double CORE = 0.5, GLOW = 1.2;
    private static final int FADE = 10, HIT_WINDOW = 7, HIT_LATE = 2, SPARKS = 16, HIT_MOTES = 6, BUDGET = 40;
    private static final double HIT_RANGE = 1.5;
    private static final ResourceLocation BOLT = SpearRenderTypes.tex("fx/spear/beam_bolt");
    private static final ResourceLocation TEAR = SpearRenderTypes.tex("fx/spear/rift_tear");
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");
    private static final double DISC_RADIUS = 3.2;
    private static final int RING_GROW = 8, RING_FADE = 4, RIFT_MOTES = 3, BURST_PARTICLES = 48;

    private final Vec3 start, end;
    /** The overcharged dash: its rift stays until {@link SpearMotion#DASH_RIFT_BURST_TICK} and bursts; no snap. */
    private final boolean over;
    /** The holder's own over packet: the rift and its burst only (he predicted the bolt at the release). */
    private final boolean riftOnly;
    /** The predicted dash's own tear is handed over to the server's rift (the holder's, once his over packet is here). */
    private boolean tearDropped;
    private final long seed;
    /** The elements on the Dash: the rim of its bolt and tear (0: none, drawn exactly as round 2 made it). */
    private final int elements;
    /** The last tick on which a hurt that has just begun gets the hit flash: {@link #hitWindow(int)} of the dash's ticks. */
    private final int hitWindow;
    private final Set<Integer> hit = new HashSet<>();
    private int spent;
    private final double[] px = new double[SpearFxMath.BOLT_SEGMENTS_MAX + 1], py = new double[SpearFxMath.BOLT_SEGMENTS_MAX + 1],
            pz = new double[SpearFxMath.BOLT_SEGMENTS_MAX + 1];
    private final float[] pu = new float[SpearFxMath.BOLT_SEGMENTS_MAX + 1], pa = new float[SpearFxMath.BOLT_SEGMENTS_MAX + 1];
    /** Two directions across the path, for the bolt's jitter. */
    private final Vec3 across1, across2;

    /** From a server packet: the elements are in the top bits of its seed. */
    public DashFx(Vec3 start, Vec3 end, long seed) {
        this(start, end, seed, SpearFx.elementsOf(seed));
    }

    /** With the elements given: the holder's own predicted dash has a random seed, and reads them from the spear in his hand. */
    public DashFx(Vec3 start, Vec3 end, long seed, int elements) {
        this(start, end, seed, elements, SpearMotion.DASH_TICKS);
    }

    /** With the elements given, of a dash that runs {@code dashTicks} ticks. */
    public DashFx(Vec3 start, Vec3 end, long seed, int elements, int dashTicks) {
        this(start, end, seed, elements, dashTicks, SpearFx.isOver(seed), false);
    }

    /**
     * The holder's own overcharged dash from the server's packet: only the rift at {@code start} and its burst (his client drew the bolt at the
     * release). {@code predicted} is his own dash's effect (or null): its tear has been opening since the release, so the rift goes on from
     * there (at most {@link SpearMotion#DASH_RIFT_FROM} ticks in) instead of opening a second time.
     */
    public static DashFx riftOnly(Vec3 start, long seed, int elements, DashFx predicted) {
        DashFx fx = new DashFx(start, start.add(0.0, 0.0, 1.0), seed, elements, SpearMotion.DASH_TICKS, true, true);
        if (predicted != null) fx.age = Math.max(-1, Math.min(predicted.age, SpearMotion.DASH_RIFT_FROM) - 1);
        return fx;
    }

    private DashFx(Vec3 start, Vec3 end, long seed, int elements, int dashTicks, boolean over, boolean riftOnly) {
        this.over = over;
        this.riftOnly = riftOnly;
        this.start = start;
        this.end = end;
        this.seed = seed;
        this.elements = elements & 63;
        this.hitWindow = hitWindow(dashTicks);
        Vec3 dir = end.subtract(start);
        dir = dir.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : dir.normalize();
        Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
        if (side.lengthSqr() < 1.0E-6) side = new Vec3(1.0, 0.0, 0.0);
        this.across1 = side.normalize();
        this.across2 = dir.cross(across1).normalize();
        this.age = -1;
    }

    @Override
    public boolean tick() {
        age++;
        RandomSource shape = RandomSource.create(seed);
        if (age == 0 && !riftOnly) {
            Vec3 a = start.add(0.0, LIFT, 0.0), b = end.add(0.0, LIFT, 0.0);
            SpearFxClient.particle(WakingParticles.flash(TEAL, 2.0F), a.x, a.y, a.z, 0.0, 0.0, 0.0);
            SpearFxClient.particle(WakingParticles.flash(TEAL, 2.0F), b.x, b.y, b.z, 0.0, 0.0, 0.0);
            // 16 sparks for a short dash, more along a charged one (a spark or two a block), up to the budget
            int n = Math.min(SpearFxClient.budget(SPARKS * Math.max(1, Math.min(3, (int) Math.ceil(a.distanceTo(b) / 8.0)))), SpearFxClient.budget(BUDGET));
            for (int i = 0; i < n; i++) {
                double u = (i + shape.nextDouble()) / n;
                Vec3 at = a.lerp(b, u);
                SpearFxClient.particle(WakingParticles.spark(TEAL, 0.3F), at.x + (shape.nextDouble() - 0.5) * 0.4, at.y + (shape.nextDouble() - 0.5) * 0.4,
                        at.z + (shape.nextDouble() - 0.5) * 0.4, (shape.nextDouble() - 0.5) * 0.12, 0.04 + shape.nextDouble() * 0.06, (shape.nextDouble() - 0.5) * 0.12);
                spent++;
            }
        }
        if (age <= hitWindow && !riftOnly) hits(shape);
        if (over) {
            riftTick(shape);
            return age < SpearMotion.DASH_RIFT_BURST_TICK + RING_GROW + RING_FADE || (!riftOnly && age < FADE);
        }
        if (age == SpearMotion.SNAP_TICK && !tearDropped) {                     // an overcharged dash has no snap: its rift (riftOnly) bursts at 40
            Vec3 a = start.add(0.0, TEAR_LIFT, 0.0);
            SpearFxClient.particle(WakingParticles.flash(TEAL, 3.0F), a.x, a.y, a.z, 0.0, 0.0, 0.0);
        }
        return SpearFxMath.dashTearFrame(age) >= 0 || age < FADE;
    }

    /** The overcharged rift's own tick: motes drawn in over ticks 4 to 39, and at tick 40 the burst. */
    private void riftTick(RandomSource shape) {
        Vec3 c = start;
        if (age >= SpearMotion.DASH_RIFT_FROM && age < SpearMotion.DASH_RIFT_BURST_TICK) {
            RandomSource rand = RandomSource.create(seed + age * 7919L);
            int n = SpearFxClient.budget(RIFT_MOTES);
            for (int k = 0; k < n; k++) {
                double a = (k % 3) * Math.PI * 2.0 / 3.0 + 0.35 * age + (rand.nextDouble() - 0.5) * 0.24;
                double r = SpearMotion.DASH_RIFT_PULL_RADIUS * (0.8 + 0.2 * rand.nextDouble());
                double cos = Math.cos(a), sin = Math.sin(a);
                SpearFxClient.particle(WakingParticles.voidMote(k % 2 == 0 ? WHITE : TEAL, 0.3F), c.x + cos * r, c.y + 0.15 + (rand.nextDouble() - 0.5) * 0.6, c.z + sin * r,
                        -sin * 0.16 - cos * 0.11, (rand.nextDouble() - 0.5) * 0.02, cos * 0.16 - sin * 0.11);
            }
        }
        if (age == SpearMotion.DASH_RIFT_BURST_TICK) {
            Vec3 core = c.add(0.0, TEAR_LIFT + 0.4, 0.0);
            SpearFxClient.particle(WakingParticles.flash(WHITE, 5.0F), core.x, core.y, core.z, 0.0, 0.0, 0.0);
            int n = SpearFxClient.budget(BURST_PARTICLES);
            for (int k = 0; k < n; k++) {
                double a = shape.nextDouble() * Math.PI * 2.0, s = 0.2 + shape.nextDouble() * 0.45, up = (shape.nextDouble() - 0.3) * 0.4;
                double vx = Math.cos(a) * s, vz = Math.sin(a) * s;
                if (k % 2 == 0) SpearFxClient.particle(WakingParticles.voidMote(k % 4 == 0 ? WHITE : TEAL, 0.4F), core.x, core.y, core.z, vx, up * s, vz);
                else SpearFxClient.particle(WakingParticles.spark(k % 3 == 0 ? LILAC : TEAL, 0.3F), core.x, core.y, core.z, vx * 1.3, up * s * 1.3 + 0.08, vz * 1.3);
            }
            ElementFx.burst(elements, c, SpearMotion.DASH_RIFT_BLAST_RADIUS, seed);
        }
    }

    /** Hands the predicted dash's tear to the server's rift: the holder's over packet draws it, so this one stops drawing its own. */
    public void dropTear() {
        tearDropped = true;
    }

    /**
     * The last tick of the hit flash for a dash of {@code dashTicks} ticks: 2 after its last sweep, and never sooner than round 2's tick 7 (a
     * minimum-charge dash runs 5).
     */
    public static int hitWindow(int dashTicks) {
        return Math.max(HIT_WINDOW, dashTicks + HIT_LATE);
    }

    /** A living thing near the path whose hurt animation has just begun: a flash and 6 motes on it, once. */
    private void hits(RandomSource shape) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        AABB box = new AABB(start, end).inflate(HIT_RANGE + 1.0);
        for (LivingEntity e : mc.level.getEntitiesOfClass(LivingEntity.class, box, e -> e.hurtTime > 0 && e.hurtTime >= e.hurtDuration - 1)) {
            if (SpearMotion.segmentBoxDistance(start.add(0.0, LIFT, 0.0), end.add(0.0, LIFT, 0.0), e.getBoundingBox()) > HIT_RANGE) continue;
            if (!hit.add(e.getId())) continue;
            Vec3 at = e.getBoundingBox().getCenter();
            SpearFxClient.particle(WakingParticles.flash(TEAL, 1.5F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
            int n = Math.min(SpearFxClient.budget(HIT_MOTES), SpearFxClient.budget(BUDGET) - spent);
            for (int i = 0; i < n; i++) {
                SpearFxClient.particle(WakingParticles.voidMote(i % 2 == 0 ? TEAL : WHITE, 0.3F), at.x, at.y, at.z,
                        (shape.nextDouble() - 0.5) * 0.3, shape.nextDouble() * 0.2, (shape.nextDouble() - 0.5) * 0.3);
                spent++;
            }
        }
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        float pt = draw.partialTick;
        if (age < 0) return;
        float t = age + pt;
        if (t < FADE && !riftOnly) {
            float alpha = 1.0F - t / FADE;
            int n = SpearFxMath.boltSegments(start.distanceTo(end));
            long seed2 = seed ^ 0x5DEECE66DL;
            for (int i = 0; i <= n; i++) {
                double u = i / (double) n;
                double o1 = SpearFxMath.boltOffset(seed, age, i, n), o2 = SpearFxMath.boltOffset(seed2, age, i, n);
                px[i] = start.x + (end.x - start.x) * u + across1.x * o1 + across2.x * o2;
                py[i] = start.y + LIFT + (end.y - start.y) * u + across1.y * o1 + across2.y * o2;
                pz[i] = start.z + (end.z - start.z) * u + across1.z * o1 + across2.z * o2;
                pu[i] = (float) u;
                pa[i] = alpha;
            }
            int frame = (int) Math.floorMod(age / SpearFxMath.BOLT_STEP + seed, 4L);
            float[] v = SpearFxMath.frameU(frame, 4);
            draw.ribbon(FxRenderer.ADDITIVE, BOLT, px, py, pz, pu, pa, n + 1, CORE, v[0], v[1], WHITE);
            if (!draw.far) {
                for (int i = 0; i <= n; i++) pa[i] = alpha * 0.45F;
                draw.ribbon(FxRenderer.ADDITIVE, BOLT, px, py, pz, pu, pa, n + 1, GLOW, v[0], v[1], TEAL);
                if (elements != 0) {
                    // the element's rim along the bolt (start half, end half), on its core's width (0.5): the lightning the beam texture draws is far
                    // narrower than its 1.2 glow quad, and a rim out at the glow's edge would float beside it. Its U tiles along the length, one
                    // tile per four widths
                    float tiles = (float) (start.distanceTo(end) / (CORE * 4.0));
                    for (int i = 0; i <= n; i++) {
                        pa[i] = alpha;
                        pu[i] = (float) (i / (double) n) * tiles;
                    }
                    ElementRim.ribbon(draw, elements, px, py, pz, pu, pa, n + 1, CORE, ElementRim.ALPHA);
                }
            }
        }
        if (over) {
            riftOver(draw, pt);
            return;
        }
        int frame = tearDropped ? -1 : SpearFxMath.dashTearFrame(age);
        if (frame >= 0) {
            float[] u = SpearFxMath.frameU(frame, SpearFxMath.TEAR_FRAMES);
            draw.upright(FxRenderer.DARK, TEAR, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH, TEAR_HALF_HEIGHT, u[0], 0.0F, u[1], 1.0F, WHITE, 1.0F);
            if (!draw.far) {
                draw.upright(FxRenderer.ADDITIVE, TEAR, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04,
                        u[0], 0.0F, u[1], 1.0F, TEAL, 0.7F);
                ElementRim.tear(draw, elements, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04, u[0], u[1], ElementRim.ALPHA);
            }
        }
    }

    /**
     * The overcharged dash's rift at the start point: the tear standing (opening over 4 ticks, holding, shutting at the burst), the small disc
     * ({@code rift_small}) turning on the ground, and from the burst a ring out to the burst's radius.
     */
    private void riftOver(FxRenderer.Draw draw, float pt) {
        int shut = SpearMotion.DASH_RIFT_BURST_TICK;
        int frame = tearDropped ? -1 : SpearFxMath.dashTearFrame(age, shut);
        if (frame >= 0) {
            float[] u = SpearFxMath.frameU(frame, SpearFxMath.TEAR_FRAMES);
            draw.upright(FxRenderer.DARK, TEAR, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH, TEAR_HALF_HEIGHT, u[0], 0.0F, u[1], 1.0F, WHITE, 1.0F);
            if (!draw.far) {
                draw.upright(FxRenderer.ADDITIVE, TEAR, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04,
                        u[0], 0.0F, u[1], 1.0F, TEAL, 0.7F);
                ElementRim.tear(draw, elements, start.x, start.y + TEAR_LIFT, start.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04, u[0], u[1], ElementRim.ALPHA);
            }
        }
        float t = age + pt;
        if (t < shut + SpearFxMath.CLOSE_STEP) {
            double grow = Math.min(1.0, t / SpearFxMath.DASH_OPEN_TICKS);
            float fade = t < shut - 2 ? 1.0F : Math.max(0.0F, 1.0F - (t - (shut - 2)) / (float) (SpearFxMath.CLOSE_STEP + 2));
            draw.flat(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/rift_small"), start.x, start.y + 0.05, start.z, DISC_RADIUS * grow,
                    Math.toRadians(6.0 * (age + pt)), 0.0F, 0.0F, 1.0F, 1.0F, WHITE, 0.9F * fade);
        }
        int since = age - shut;
        if (since >= 0 && since < RING_GROW + RING_FADE) {
            float k = since + pt;
            double radius = SpearMotion.DASH_RIFT_BLAST_RADIUS * Math.min(1.0, k / RING_GROW);
            float alpha = k < RING_GROW ? 1.0F : Math.max(0.0F, 1.0F - (k - RING_GROW) / RING_FADE);
            float[] u = SpearFxMath.frameU(Math.min(3, (int) (k / 3.0F)), 4);
            draw.flat(FxRenderer.DECAL, RING, start.x, start.y + 0.05, start.z, radius, Math.toRadians(4.0 * (age + pt)), u[0], 0.0F, u[1], 1.0F, TEAL, alpha);
            if (!draw.far) ElementRim.ring(draw, elements, start.x, start.y + 0.05, start.z, radius, Math.toRadians(4.0 * (age + pt)), u[0], u[1], alpha * ElementRim.ALPHA);
        }
    }

    @Override
    public Vec3 centre() {
        return riftOnly ? start : start.lerp(end, 0.5);
    }

    @Override
    public double radius() {
        return riftOnly ? SpearMotion.DASH_RIFT_PULL_RADIUS + 3.0 : start.distanceTo(end) * 0.5 + 2.0;
    }
}
