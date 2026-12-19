package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.ScreenFx;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ElementFx;
import me.lovkar.wakingworld.client.spear.ElementRim;
import me.lovkar.wakingworld.entity.ThrownTitanSpear;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Rift Throw (plan 2 section 4.1), the thrown spear's own effect, fed once a client tick with what the client sees of it
 * ({@link #observe}): in flight and on the way home a two-layer ribbon from its tail (a dark void core, alpha-blended, and a
 * violet edge of light, 0.35 wide, the last 12 ticks); in the rift a tear standing over its centre, 2.5 tall, opening, holding
 * and shutting with the rift tick, over a turning disc, with three arms of void motes drawn in from 6.5 blocks; and the burst -
 * on the first tick the client sees the rift tick at the burst or the spear on its way home, and only if it saw the rift
 * before - an 8-block flash, a ring growing to the burst's radius, motes and sparks, and a ripple through the picture for a
 * camera within 20 blocks. The ribbon draws at Minimal particles too; it fades out when the spear is gone.
 *
 * <p>An overcharged throw (the Void Sigil, round 3 plan 3.7) has the big rift: its timings and radii come from the spear's own synced
 * overcharge flag ({@link ThrownTitanSpear#riftTicks}, {@link ThrownTitanSpear#burstRadius}, {@link ThrownTitanSpear#pullRadius}: the burst
 * is at tick 60 on the client as on the server), and the swirl, the disc and the motes scale by {@code pull radius / 7}.</p>
 */
public final class RiftFx extends Fx {
    private static final int TRAIL_TICKS = 12;
    private static final double TAIL = 1.2, RIBBON_WIDTH = 0.35;
    /** The tear: its middle above the centre, half its width and height (2.5 tall). */
    private static final double TEAR_LIFT = 1.2, TEAR_HALF_WIDTH = 0.625, TEAR_HALF_HEIGHT = 1.25;
    private static final double DISC_RADIUS = 3.0;
    private static final int ARM_MOTES = 12, CORE_MOTES = 2, BURST_PARTICLES = 120;
    private static final int RING_GROW = 8, RING_FADE = 4, BURST_TICKS = RING_GROW + RING_FADE;
    private static final double RIPPLE_RANGE = 20.0;
    /** Ticks with no sight of the spear after which the effect gives up whatever it still draws. */
    private static final int LOST_LIMIT = 40;
    private static final ResourceLocation TEAR = SpearRenderTypes.tex("fx/spear/rift_tear");
    private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");

    // what was seen of the spear
    private boolean seen;
    private int lost;
    private ThrownTitanSpear.State state = ThrownTitanSpear.State.FLYING;
    private int rt;
    /** The throw is overcharged: its rift lasts 60 ticks, pulls from 10 blocks and bursts over 8. */
    private boolean over;
    private Vec3 centre;
    private double x, y, z, xo, yo, zo, dx, dy = -1.0, dz;
    private boolean placed;
    private long seed;
    private boolean seeded;

    // the ribbon: the tail's last positions, newest first, and the tick each was taken
    private final double[] tx = new double[TRAIL_TICKS + 2], ty = new double[TRAIL_TICKS + 2], tz = new double[TRAIL_TICKS + 2];
    private final int[] born = new int[TRAIL_TICKS + 2];
    private int count;
    private final double[] rx = new double[TRAIL_TICKS + 3], ry = new double[TRAIL_TICKS + 3], rz = new double[TRAIL_TICKS + 3];
    private final float[] ru = new float[TRAIL_TICKS + 3], ra = new float[TRAIL_TICKS + 3];

    /** The elements the thrown spear carries on its Rift, read from the stack it is synced with (sigil plan 7): they tint the burst. */
    private int elements;
    private boolean sawRift, burstDone;
    private int burstAge = -1;
    private Vec3 burstAt;

    /** What the client sees of a thrown spear this tick. */
    public void observe(ThrownTitanSpear spear) {
        if (!seeded) {
            seeded = true;
            seed = spear.getUUID().getLeastSignificantBits();
        }
        elements = ElementFx.maskOn(spear.getStack(), 0);
        over = spear.over();
        observe(spear.state(), spear.riftTick(), spear.centre(), spear.position());
    }

    /** The scale of the rift's swirl: the pull's radius over the normal rift's 7 (1 for a normal throw, 10/7 overcharged). */
    private double scale() {
        return ThrownTitanSpear.pullRadius(over) / ThrownTitanSpear.pullRadius(false);
    }

    /** The same from a script (the {@code /spearfx rift} preview, which has no entity). */
    public void observe(ThrownTitanSpear.State state, int riftTick, Vec3 centre, Vec3 position) {
        this.seen = true;
        this.state = state;
        this.rt = riftTick;
        this.centre = centre;
        if (placed) {
            xo = x;
            yo = y;
            zo = z;
        } else {
            xo = position.x;
            yo = position.y;
            zo = position.z;
            placed = true;
        }
        x = position.x;
        y = position.y;
        z = position.z;
        double mx = x - xo, my = y - yo, mz = z - zo;
        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len > 1.0E-3) {
            dx = mx / len;
            dy = my / len;
            dz = mz / len;
        }
    }

    public void seed(long seed) {
        this.seed = seed;
        this.seeded = true;
    }

    /**
     * A rift with no entity, for the {@code /spearfx rift} preview: seeded, and already seen in the hand at {@code from} on its way
     * to {@code target}. The engine ticks an effect in the tick it is added, and a loop or {@code all} makes this one during a
     * client tick, after that tick's preview scripts have run: had it not been seen yet, that first tick would drop it.
     */
    public static RiftFx preview(long seed, Vec3 target, Vec3 from) {
        RiftFx fx = new RiftFx();
        fx.seed(seed);
        fx.observe(ThrownTitanSpear.State.FLYING, 0, target, from);
        return fx;
    }

    private boolean moving() {
        return state == ThrownTitanSpear.State.FLYING || state == ThrownTitanSpear.State.RETURNING;
    }

    @Override
    public boolean tick() {
        age++;
        boolean alive = seen;
        seen = false;
        lost = alive ? 0 : lost + 1;
        // the ribbon: a new tail point while it flies, and the old ones age out
        if (alive && moving() && (x != xo || y != yo || z != zo)) push(x - dx * TAIL, y - dy * TAIL, z - dz * TAIL);
        while (count > 0 && age - born[count - 1] > TRAIL_TICKS) count--;
        RandomSource rand = RandomSource.create(seed + age * 7919L);
        int burstTick = ThrownTitanSpear.riftTicks(over);
        if (alive && state == ThrownTitanSpear.State.RIFT && rt < burstTick && centre != null) {
            sawRift = true;
            arms(rand);
        }
        boolean burstSeen = (state == ThrownTitanSpear.State.RIFT && rt >= burstTick) || state == ThrownTitanSpear.State.RETURNING;
        if (alive && !burstDone && sawRift && burstSeen && centre != null) {
            burstDone = true;
            burstAge = 0;
            burstAt = centre;
            burst();
        } else if (burstAge >= 0) {
            burstAge++;
        }
        boolean bursting = burstAge >= 0 && burstAge < BURST_TICKS;
        boolean tearing = alive && state == ThrownTitanSpear.State.RIFT && SpearFxMath.riftTearFrame(rt, burstTick) >= 0;
        if (alive && (moving() || tearing)) return true;
        if (lost > LOST_LIMIT) return false;
        return count > 0 || bursting || (alive && state == ThrownTitanSpear.State.RIFT);
    }

    private void push(double px, double py, double pz) {
        int n = Math.min(count, tx.length - 1);
        System.arraycopy(tx, 0, tx, 1, n);
        System.arraycopy(ty, 0, ty, 1, n);
        System.arraycopy(tz, 0, tz, 1, n);
        System.arraycopy(born, 0, born, 1, n);
        tx[0] = px;
        ty[0] = py;
        tz[0] = pz;
        born[0] = age;
        count = n + 1;
    }

    /** Three arms of motes thrown in from 6.5 blocks (tangent 0.18, inward 0.12, turning 0.35 a tick) and a core rising: 14 at most. */
    private void arms(RandomSource rand) {
        Vec3 c = centre;
        int n = SpearFxClient.budget(ARM_MOTES);
        for (int k = 0; k < n; k++) {
            double a = (k % 3) * Math.PI * 2.0 / 3.0 + 0.35 * age + (rand.nextDouble() - 0.5) * 0.24;
            double r = (6.5 + (rand.nextDouble() - 0.5)) * scale();
            double cos = Math.cos(a), sin = Math.sin(a);
            double vx = (-sin * 0.18 - cos * 0.12) * scale(), vz = (cos * 0.18 - sin * 0.12) * scale();
            SpearFxClient.particle(WakingParticles.voidMote(k % 2 == 0 ? WHITE : TITAN, 0.35F), c.x + cos * r, c.y + (rand.nextDouble() - 0.5) * 0.8, c.z + sin * r,
                    vx, (rand.nextDouble() - 0.5) * 0.02, vz);
        }
        int core = SpearFxClient.budget(CORE_MOTES);
        for (int k = 0; k < core; k++) {
            SpearFxClient.particle(WakingParticles.voidMote(WHITE, 0.4F), c.x + (rand.nextDouble() - 0.5) * 0.3, c.y, c.z + (rand.nextDouble() - 0.5) * 0.3,
                    0.0, 0.04 + rand.nextDouble() * 0.04, 0.0);
        }
    }

    /** The burst: the flash, motes and sparks thrown out (120 at most), and the ripple for a camera near enough. */
    private void burst() {
        Vec3 core = burstAt.add(0.0, TEAR_LIFT, 0.0);
        SpearFxClient.particle(WakingParticles.flash(WHITE, 8.0F), core.x, core.y, core.z, 0.0, 0.0, 0.0);
        RandomSource shape = RandomSource.create(seed);
        int n = SpearFxClient.budget(BURST_PARTICLES);
        for (int k = 0; k < n; k++) {
            double a = shape.nextDouble() * Math.PI * 2.0, up = (shape.nextDouble() - 0.3) * 0.6;
            double s = 0.25 + shape.nextDouble() * 0.6;
            double vx = Math.cos(a) * s, vz = Math.sin(a) * s, vy = up * s;
            if (k % 2 == 0) SpearFxClient.particle(WakingParticles.voidMote(k % 4 == 0 ? WHITE : TITAN, 0.45F), core.x, core.y, core.z, vx, vy, vz);
            else SpearFxClient.particle(WakingParticles.spark(k % 3 == 0 ? LILAC : WHITE, 0.35F), core.x, core.y, core.z, vx * 1.3, vy * 1.3 + 0.1, vz * 1.3);
        }
        if (SpearFxClient.camera().distanceTo(core) <= RIPPLE_RANGE) ScreenFx.ripple(core);
        ElementFx.burst(elements, burstAt, ThrownTitanSpear.burstRadius(over), seed);
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        float pt = draw.partialTick;
        ribbon(draw, pt);
        if (centre != null && state == ThrownTitanSpear.State.RIFT && lost == 0) {
            int frame = SpearFxMath.riftTearFrame(rt, ThrownTitanSpear.riftTicks(over));
            if (frame >= 0) {
                float[] u = SpearFxMath.frameU(frame, SpearFxMath.TEAR_FRAMES);
                double ty0 = centre.y + TEAR_LIFT;
                draw.upright(FxRenderer.DARK, TEAR, centre.x, ty0, centre.z, TEAR_HALF_WIDTH, TEAR_HALF_HEIGHT, u[0], 0.0F, u[1], 1.0F, WHITE, 1.0F);
                if (!draw.far) {
                    draw.upright(FxRenderer.ADDITIVE, TEAR, centre.x, ty0, centre.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04, u[0], 0.0F, u[1], 1.0F, TITAN, 0.7F);
                    // the element's rim round the tear (two elements: left and right halves); nothing for a spear with none
                    ElementRim.tear(draw, elements, centre.x, ty0, centre.z, TEAR_HALF_WIDTH * 1.12, TEAR_HALF_HEIGHT * 1.04, u[0], u[1], ElementRim.ALPHA);
                }
            }
            if (rt < ThrownTitanSpear.riftTicks(over)) {
                float[] u = SpearFxMath.frameU((rt / 4) % 4, 4);
                double grow = Math.min(1.0, (rt + pt) / ThrownTitanSpear.OPEN_TICKS);
                draw.flat(FxRenderer.ADDITIVE, RING, centre.x, centre.y + 0.05, centre.z, DISC_RADIUS * scale() * grow, Math.toRadians(4.0 * (age + pt)),
                        u[0], 0.0F, u[1], 1.0F, WHITE, 0.85F);
            }
        }
        if (burstAge >= 0 && burstAge < BURST_TICKS && burstAt != null) {
            float t = burstAge + pt;
            double radius = ThrownTitanSpear.burstRadius(over) * Math.min(1.0, t / RING_GROW);
            float alpha = t < RING_GROW ? 1.0F : Math.max(0.0F, 1.0F - (t - RING_GROW) / RING_FADE);
            float[] u = SpearFxMath.frameU(Math.min(3, (int) (t / 3.0F)), 4);
            draw.flat(FxRenderer.DECAL, RING, burstAt.x, burstAt.y + 0.05, burstAt.z, radius, Math.toRadians(4.0 * (age + pt)), u[0], 0.0F, u[1], 1.0F, TITAN, alpha);
            if (!draw.far) ElementRim.ring(draw, elements, burstAt.x, burstAt.y + 0.05, burstAt.z, radius, Math.toRadians(4.0 * (age + pt)), u[0], u[1], alpha * ElementRim.ALPHA);
        }
    }

    /** The two-layer ribbon: from the spear's tail now (while it is seen in flight) back through the last 12 ticks. */
    private void ribbon(FxRenderer.Draw draw, float pt) {
        int n = 0;
        if (lost == 0 && moving() && placed) {
            rx[n] = xo + (x - xo) * pt - dx * TAIL;
            ry[n] = yo + (y - yo) * pt - dy * TAIL;
            rz[n] = zo + (z - zo) * pt - dz * TAIL;
            ra[n] = 1.0F;
            n++;
        }
        // the newest point is where the head is going: it is drawn by the head itself
        for (int i = n > 0 && count > 0 && born[0] == age ? 1 : 0; i < count && n < rx.length; i++, n++) {
            rx[n] = tx[i];
            ry[n] = ty[i];
            rz[n] = tz[i];
            ra[n] = Math.max(0.0F, 1.0F - (age + pt - born[i]) / TRAIL_TICKS);
        }
        if (n < 2) return;
        // U along the length, one tile per four widths, scrolling back along the ribbon
        float u = -(age + pt) * 0.15F;
        ru[0] = u;
        for (int i = 1; i < n; i++) {
            double ex = rx[i] - rx[i - 1], ey = ry[i] - ry[i - 1], ez = rz[i] - rz[i - 1];
            u += (float) (Math.sqrt(ex * ex + ey * ey + ez * ez) / (RIBBON_WIDTH * 4.0));
            ru[i] = u;
        }
        ResourceLocation tex = SpearRenderTypes.glow("fx/spear/ribbon_void");
        draw.ribbon(FxRenderer.DARK, tex, rx, ry, rz, ru, ra, n, RIBBON_WIDTH, 0.0F, 1.0F, WHITE);
        draw.ribbon(FxRenderer.ADDITIVE, tex, rx, ry, rz, ru, ra, n, RIBBON_WIDTH * 1.6, 0.0F, 1.0F, VIOLET);
        // the element's rim along the violet edge (two elements: the head half and the tail half); nothing for a spear with none
        if (!draw.far) ElementRim.ribbon(draw, elements, rx, ry, rz, ru, ra, n, RIBBON_WIDTH * 1.6, ElementRim.ALPHA);
    }

    @Override
    public Vec3 centre() {
        if (burstAt != null && burstAge >= 0 && burstAge < BURST_TICKS) return burstAt;
        if (centre != null && state == ThrownTitanSpear.State.RIFT) return centre;
        return new Vec3(x, y, z);
    }

    @Override
    public double radius() {
        if (count > 0) return TRAIL_TICKS * ThrownTitanSpear.SPEED + 2.0;
        return 8.0;
    }
}
