package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.TitanSpearClient;
import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The hand-over rite (plan 2 section 9.1, steps 5 and 6). RITE_START ({@code entityId} the giver, {@code ids[0]} the receiver,
 * {@code ticks[0]} the channel's ticks, {@code a} and {@code b} their places): a rite circle under each of them, 1.2 out and
 * pulsing once a second, and a lilac thread from the giver's spear hand to the receiver, 0.12 wide, with a ghost spear (a shard
 * stretched to 2.75 blocks at half alpha, in a soft halo) running it twice in three seconds - until the RITE_END, or the channel
 * and 40 ticks more if that never comes. Either player missing for 5 ticks is drawn at his packet place.
 * {@link #end RITE_END} ({@code a} the receiver, {@code ticks[0]} 1 sealed / 0 broken): the thread goes out; a sealed rite ends in
 * a 4-block flash, a ring and motes at the receiver, a broken one in a little grey ash.
 */
public final class RiteFx extends Fx {
    private static final double CIRCLE_RADIUS = 1.2, THREAD_WIDTH = 0.12, GHOST_LENGTH = 2.75, GHOST_WIDTH = 0.45, HALO = 0.8;
    private static final int RUN_TICKS = 30, GRACE = 40, POINTS = 9;
    private static final ResourceLocation CIRCLE = SpearRenderTypes.tex("fx/spear/rite_circle");
    private static final ResourceLocation GHOST = SpearRenderTypes.tex("particle/shard_0");

    private final int giverId, receiverId, length;
    private Vec3 giver, receiver;
    private int waited;
    private final double[] px = new double[POINTS], py = new double[POINTS], pz = new double[POINTS];
    private final float[] pu = new float[POINTS], pa = new float[POINTS];

    public RiteFx(SpearFx fx) {
        this.giverId = fx.entityId();
        this.receiverId = fx.ids().length > 0 ? fx.ids()[0] : -1;
        this.length = fx.ticks().length > 0 ? Math.max(1, fx.ticks()[0]) : 60;
        this.giver = fx.a();
        this.receiver = fx.b();
        this.age = -1;
    }

    /** The end of a rite (RITE_END): its own short effect. */
    public static Fx end(SpearFx fx) {
        return new End(fx.a(), fx.ticks().length > 0 && fx.ticks()[0] == 1, fx.seed());
    }

    @Override
    public boolean tick() {
        Entity g = entity(giverId), r = entity(receiverId);
        if (((g == null && giverId >= 0) || (r == null && receiverId >= 0)) && waited < ENTITY_WAIT && age < 0) {
            waited++;
            return true;
        }
        if (g != null) giver = g.position();
        if (r != null) receiver = r.position();
        age++;
        return age <= length + GRACE;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (age < 0) return;
        float pt = draw.partialTick;
        float t = age + pt;
        Entity g = entity(giverId), r = entity(receiverId);
        Vec3 gFeet = g != null ? g.getPosition(pt) : giver;
        Vec3 rFeet = r != null ? r.getPosition(pt) : receiver;
        // the circles, pulsing once a second
        float pulse = Mth.sin(t * Mth.TWO_PI / 20.0F);
        double radius = CIRCLE_RADIUS * (1.0 + 0.05 * pulse);
        float alpha = Math.min(1.0F, t / 5.0F) * (0.7F + 0.25F * pulse);
        draw.flat(FxRenderer.DECAL, CIRCLE, gFeet.x, gFeet.y + 0.02, gFeet.z, radius, t * 0.02, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, alpha);
        draw.flat(FxRenderer.DECAL, CIRCLE, rFeet.x, rFeet.y + 0.02, rFeet.z, radius, -t * 0.02, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, alpha);
        // the thread, from the giver's spear hand to the receiver's chest, sagging a little
        Vec3 from = g instanceof Player p ? TitanSpearClient.hand(p, pt).add(0.0, 0.5, 0.0) : gFeet.add(0.0, 1.2, 0.0);
        Vec3 to = rFeet.add(0.0, r != null ? r.getBbHeight() * 0.6 : 1.1, 0.0);
        double len = from.distanceTo(to);
        float in = Math.min(1.0F, t / 6.0F);
        for (int i = 0; i < POINTS; i++) {
            double u = i / (double) (POINTS - 1);
            px[i] = from.x + (to.x - from.x) * u;
            py[i] = from.y + (to.y - from.y) * u - 0.15 * 4.0 * u * (1.0 - u);
            pz[i] = from.z + (to.z - from.z) * u;
            pu[i] = (float) (u * len / (THREAD_WIDTH * 4.0) - t * 0.1F);
            pa[i] = 0.9F * in;
        }
        draw.ribbon(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/ribbon_void"), px, py, pz, pu, pa, POINTS, THREAD_WIDTH, 0.0F, 1.0F, LILAC);
        // the ghost spear running the thread, twice in three seconds
        double run = (t % RUN_TICKS) / RUN_TICKS;
        Vec3 dir = to.subtract(from);
        if (dir.lengthSqr() > 1.0E-4) {
            dir = dir.normalize();
            double cx = from.x + (to.x - from.x) * run, cy = from.y + (to.y - from.y) * run - 0.15 * 4.0 * run * (1.0 - run), cz = from.z + (to.z - from.z) * run;
            double h = GHOST_LENGTH * 0.5;
            // the shard sprite points up (tip at v0): its tip towards the receiver, turned about the thread to face the camera
            Vec3 side = dir.cross(new Vec3(draw.camX() - cx, draw.camY() - cy, draw.camZ() - cz));
            side = side.lengthSqr() < 1.0E-8 ? new Vec3(0.0, GHOST_WIDTH * 0.5, 0.0) : side.normalize().scale(GHOST_WIDTH * 0.5);
            double fx = cx + dir.x * h, fy = cy + dir.y * h, fz = cz + dir.z * h, bx = cx - dir.x * h, by = cy - dir.y * h, bz = cz - dir.z * h;
            float ga = 0.5F * in;
            draw.quad(FxRenderer.ADDITIVE, GHOST, fx - side.x, fy - side.y, fz - side.z, bx - side.x, by - side.y, bz - side.z,
                    bx + side.x, by + side.y, bz + side.z, fx + side.x, fy + side.y, fz + side.z, 0.0F, 0.0F, 1.0F, 1.0F, WHITE, ga, ga, ga, ga);
            if (!draw.far) {
                draw.billboard(FxRenderer.ADDITIVE, SpearRenderTypes.glow("fx/spear/glow_soft"), cx, cy, cz, HALO, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, LILAC, 0.5F * in);
            }
        }
    }

    @Override
    public Vec3 centre() {
        return giver.lerp(receiver, 0.5);
    }

    @Override
    public double radius() {
        return giver.distanceTo(receiver) * 0.5 + 3.0;
    }

    /** RITE_END: a sealed rite's flash, ring and motes at the receiver, or a broken one's ash. */
    private static final class End extends Fx {
        private static final int RING_GROW = 8, RING_FADE = 4, MOTES = 24, ASH = 8;
        private static final double RING_RADIUS = 2.0;
        private static final ResourceLocation RING = SpearRenderTypes.tex("fx/spear/shock_ring");
        private final Vec3 at;
        private final boolean sealed;
        private final long seed;

        End(Vec3 at, boolean sealed, long seed) {
            this.at = at;
            this.sealed = sealed;
            this.seed = seed;
            this.age = -1;
        }

        @Override
        public boolean tick() {
            age++;
            if (age == 0) {
                RandomSource shape = RandomSource.create(seed);
                Vec3 c = at.add(0.0, 1.0, 0.0);
                if (sealed) {
                    SpearFxClient.particle(WakingParticles.flash(LILAC, 4.0F), c.x, c.y, c.z, 0.0, 0.0, 0.0);
                    for (int i = 0; i < SpearFxClient.budget(MOTES); i++) {
                        double a = shape.nextDouble() * Math.PI * 2.0, s = 0.05 + shape.nextDouble() * 0.2;
                        SpearFxClient.particle(WakingParticles.voidMote(i % 2 == 0 ? WHITE : LILAC, 0.35F), c.x, c.y, c.z,
                                Math.cos(a) * s, 0.02 + shape.nextDouble() * 0.1, Math.sin(a) * s);
                    }
                } else {
                    for (int i = 0; i < SpearFxClient.budget(ASH); i++) {
                        SpearFxClient.particle(WakingParticles.voidMote(DUSK, 0.3F), at.x + (shape.nextDouble() - 0.5) * 0.6,
                                at.y + 0.9 + shape.nextDouble() * 0.5, at.z + (shape.nextDouble() - 0.5) * 0.6, 0.0, 0.02, 0.0);
                    }
                }
            }
            return sealed && age < RING_GROW + RING_FADE;
        }

        @Override
        public void render(FxRenderer.Draw draw) {
            if (!sealed || age < 0) return;
            float t = age + draw.partialTick;
            double radius = RING_RADIUS * Math.min(1.0, t / RING_GROW);
            float alpha = t < RING_GROW ? 1.0F : Math.max(0.0F, 1.0F - (t - RING_GROW) / RING_FADE);
            float[] u = SpearFxMath.frameU(Math.min(3, (int) (t / 3.0F)), 4);
            draw.flat(FxRenderer.DECAL, RING, at.x, at.y + 0.03, at.z, radius, t * 0.05, u[0], 0.0F, u[1], 1.0F, LILAC, alpha);
        }

        @Override
        public Vec3 centre() {
            return at;
        }
    }
}
