package me.lovkar.wakingworld.client.fx.effects;

import me.lovkar.wakingworld.client.fx.FxRenderer;
import me.lovkar.wakingworld.client.fx.SpearFxClient;
import me.lovkar.wakingworld.client.fx.SpearRenderTypes;
import me.lovkar.wakingworld.client.spear.ElementRim;
import me.lovkar.wakingworld.client.particle.ShardParticle;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearFxMath;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import net.minecraft.client.particle.Particle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Shard Volley (plan 2 section 4.3): one shard per entry of the packet ({@code a} the spear's tip, {@code b} the far end of its reach,
 * {@code ids} the target of each or -1, {@code ticks} the tick each lands). A shard leaves on its wave from its place in the fan
 * and flies the stand-in's curve - a quadratic from the tip, out along the fan, to its target's aim point (the last one seen if
 * the target is gone, a straight 16 blocks if it had none) - and arrives on its tick, drawn as a shard particle stretched along
 * its flight with a 10-tick lilac ribbon behind it. A landing is a 2-block flash and 4 sparks; a fizzle fades with 3 motes.
 * The shards draw at Minimal particles too; 20 particles at most.
 *
 * <p>An overcharged volley (the over bit of the packet's seed, round 3 plan 3.7) is a ring: the shards leave
 * {@link SpearMotion#VOLLEY_RING_STEP_DEGREES} degrees apart in yaw round the holder (shard {@code s} at {@code 72 s}) and then curve to their
 * targets, which may be anywhere round him.</p>
 */
public final class VolleyFx extends Fx {
    private static final int TRAIL_TICKS = 10, HIT_SPARKS = 4, FIZZLE_MOTES = 3, FIZZLE_FADE = 4;
    private static final double TRAIL_WIDTH = 0.15;
    private static final float SHARD_SIZE = 0.5F;

    private final Vec3 tip;
    private final long seed;
    /** The ring volley of an overcharged use: the shards leave round the holder, not in a fan. */
    private final boolean ring;
    /** The elements on the Volley (the top bits of the packet's seed): the rim of every trail; 0 draws exactly what round 2 drew. */
    private final int mask;
    private final Shard[] shards;
    /** How far the volley reaches from its tip (20 at the minimum charge, up to 60). */
    private final double reach;
    private final double[] rx = new double[TRAIL_TICKS + 3], ry = new double[TRAIL_TICKS + 3], rz = new double[TRAIL_TICKS + 3];
    private final float[] ru = new float[TRAIL_TICKS + 3], ra = new float[TRAIL_TICKS + 3];

    public VolleyFx(SpearFx fx) {
        this.tip = fx.a();
        this.seed = fx.seed();
        this.ring = SpearFx.isOver(fx.seed());
        this.mask = SpearFx.elementsOf(fx.seed());
        int n = Math.min(Math.min(fx.ids().length, fx.ticks().length), SpearMotion.SHARDS);
        this.shards = new Shard[n];
        // b is the far end of the volley's reach (round 3): the direction of the look is from the tip to it
        Vec3 look = fx.b().subtract(tip);
        look = look.lengthSqr() < 1.0E-9 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
        this.reach = Math.max(SpearMotion.VOLLEY_RANGE, fx.b().distanceTo(tip));
        for (int s = 0; s < n; s++) shards[s] = new Shard(s, fx.ids()[s], fx.ticks()[s], look);
        this.age = -1;
    }

    @Override
    public boolean tick() {
        age++;
        boolean any = false;
        for (Shard s : shards) any |= s.tick();
        return any;
    }

    @Override
    public void render(FxRenderer.Draw draw) {
        if (draw.pass != FxRenderer.ADDITIVE) return;
        ResourceLocation tex = SpearRenderTypes.glow("fx/spear/ribbon_void");
        for (Shard s : shards) s.render(draw, tex);
    }

    @Override
    public void discard() {
        for (Shard s : shards) {
            if (s.particle != null) s.particle.remove();
        }
    }

    @Override
    public Vec3 centre() {
        return tip;
    }

    @Override
    public double radius() {
        return reach * SpearMotion.SHARD_LIVE_FACTOR;
    }

    private final class Shard {
        private final int index, targetId, hitTick, leave;
        private final Vec3 fan;
        private Vec3 lastAim;
        private boolean lost;
        private ShardParticle particle;
        /** 0 waiting, 1 flying, 2 fizzling, 3 over. */
        private int phase;
        private int fade;
        private double x, y, z, xo, yo, zo;
        private final double[] tx = new double[TRAIL_TICKS + 2], ty = new double[TRAIL_TICKS + 2], tz = new double[TRAIL_TICKS + 2];
        private final int[] born = new int[TRAIL_TICKS + 2];
        private int count;

        Shard(int index, int targetId, int hitTick, Vec3 look) {
            this.index = index;
            this.targetId = targetId;
            this.leave = SpearMotion.waveTick(index);
            this.hitTick = Math.max(leave + 1, hitTick);
            this.fan = SpearMotion.turnedAboutY(look, ring ? SpearMotion.ringDegrees(index) : SpearMotion.fanDegrees(index)).normalize();
        }

        /** One tick; false once it is over and its ribbon has faded. */
        boolean tick() {
            while (count > 0 && age - born[count - 1] > TRAIL_TICKS) count--;
            if (phase == 0 && age >= leave) {
                phase = 1;
                x = xo = tip.x;
                y = yo = tip.y;
                z = zo = tip.z;
                Particle p = SpearFxClient.particle(WakingParticles.shard(WHITE, SHARD_SIZE), tip.x, tip.y, tip.z, fan.x, fan.y, fan.z);
                particle = p instanceof ShardParticle shard ? shard : null;
            }
            if (phase == 1) {
                double u = Math.min(1.0, (age - leave) / (double) (hitTick - leave));
                Vec3 at = position(u);
                xo = x;
                yo = y;
                zo = z;
                x = at.x;
                y = at.y;
                z = at.z;
                if (particle != null) particle.guide(at);
                push(at);
                if (age >= hitTick) land(at);
            } else if (phase == 2) {
                xo = x;
                yo = y;
                zo = z;
                fade--;
                if (particle != null) particle.fade(fade / (float) FIZZLE_FADE);
                if (fade <= 0) {
                    if (particle != null) particle.remove();
                    phase = 3;
                }
            }
            return phase < 3 || count > 0;
        }

        private void land(Vec3 at) {
            RandomSource shape = RandomSource.create(seed + index * 31L);
            if (targetId >= 0 && !lost) {
                SpearFxClient.particle(WakingParticles.flash(LILAC, 2.0F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
                for (int i = 0; i < SpearFxClient.budget(HIT_SPARKS); i++) {
                    SpearFxClient.particle(WakingParticles.spark(i % 2 == 0 ? LILAC : WHITE, 0.3F), at.x, at.y, at.z,
                            (shape.nextDouble() - 0.5) * 0.3, shape.nextDouble() * 0.2, (shape.nextDouble() - 0.5) * 0.3);
                }
                if (particle != null) particle.remove();
                phase = 3;
            } else {
                for (int i = 0; i < SpearFxClient.budget(FIZZLE_MOTES); i++) {
                    SpearFxClient.particle(WakingParticles.voidMote(LILAC, 0.3F), at.x, at.y, at.z,
                            (shape.nextDouble() - 0.5) * 0.1, 0.02, (shape.nextDouble() - 0.5) * 0.1);
                }
                fade = FIZZLE_FADE;
                phase = 2;
            }
        }

        private void push(Vec3 at) {
            int n = Math.min(count, tx.length - 1);
            System.arraycopy(tx, 0, tx, 1, n);
            System.arraycopy(ty, 0, ty, 1, n);
            System.arraycopy(tz, 0, tz, 1, n);
            System.arraycopy(born, 0, born, 1, n);
            tx[0] = at.x;
            ty[0] = at.y;
            tz[0] = at.z;
            born[0] = age;
            count = n + 1;
        }

        /**
         * The shard's place at {@code u} of its flight (the stand-in's curve): a quadratic from the tip, out along the fan, to the
         * target's aim point (a straight 16 blocks when there is none); a target removed mid-flight leaves it flying to where it
         * last was, to fizzle there.
         */
        private Vec3 position(double u) {
            Entity target = targetId >= 0 && !lost ? entity(targetId) : null;
            if (target instanceof LivingEntity living && !target.isRemoved()) {
                lastAim = SpearSkills.aimPoint(living, tip);
            } else if (targetId >= 0) {
                lost = true;
            }
            if (lastAim == null) return tip.add(fan.scale(SpearMotion.FIZZLE_RANGE * u));
            Vec3 aim = lastAim;
            Vec3 control = tip.add(fan.scale(tip.distanceTo(aim) * 0.5));
            return new Vec3(SpearFxMath.quadratic(tip.x, control.x, aim.x, u), SpearFxMath.quadratic(tip.y, control.y, aim.y, u),
                    SpearFxMath.quadratic(tip.z, control.z, aim.z, u));
        }

        void render(FxRenderer.Draw draw, ResourceLocation tex) {
            float pt = draw.partialTick;
            int n = 0;
            if (phase == 1) {
                rx[n] = xo + (x - xo) * pt;
                ry[n] = yo + (y - yo) * pt;
                rz[n] = zo + (z - zo) * pt;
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
            float u = 0.0F;
            ru[0] = 0.0F;
            for (int i = 1; i < n; i++) {
                double ex = rx[i] - rx[i - 1], ey = ry[i] - ry[i - 1], ez = rz[i] - rz[i - 1];
                u += (float) (Math.sqrt(ex * ex + ey * ey + ez * ez) / (TRAIL_WIDTH * 4.0));
                ru[i] = u;
            }
            draw.ribbon(FxRenderer.ADDITIVE, tex, rx, ry, rz, ru, ra, n, TRAIL_WIDTH, 0.0F, 1.0F, LILAC);
            // the element's rim along the trail (two elements: the head half and the tail half); nothing for a spear with none
            if (!draw.far) ElementRim.ribbon(draw, mask, rx, ry, rz, ru, ra, n, TRAIL_WIDTH, ElementRim.ALPHA);
        }
    }
}
