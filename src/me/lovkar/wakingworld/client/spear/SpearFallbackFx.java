package me.lovkar.wakingworld.client.spear;

import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.List;

/**
 * The stand-in effects of Void Dash and Shard Volley (plan 2 section 4, FX): the round-1 particles ({@code ember}, {@code ring}) and
 * a few vanilla accents, kept in one place so that the FX engine (plan 2 W8) replaces them without touching the abilities. The
 * server decides and sends one {@link SpearFx}; this only performs it, within the client's budgets (plan 2.4): the particle
 * setting halves them at Decreased and stops them at Minimal, and at most {@link #MAX_FX} effects live at once.
 */
public final class SpearFallbackFx {
    private SpearFallbackFx() {
    }

    /** The most effect objects alive at once. */
    static final int MAX_FX = 64;
    private static final int DASH_PARTICLES = 40;
    private static final int TEAL = Ability.DASH.accent();
    private static final int LILAC = Ability.VOLLEY.accent();

    private interface Fx {
        /** Advances one client tick; true when it is over. */
        boolean tick(ClientLevel level, RandomSource rand);
    }

    private static final List<Fx> LIVE = new ArrayList<>();
    private static DashFx dash;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearFallbackFx::onClientTick);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            LIVE.clear();
            dash = null;
            return;
        }
        if (mc.isPaused()) return;
        RandomSource rand = level.random;
        LIVE.removeIf(fx -> fx.tick(level, rand));
    }

    /** 1 at "All" particles, a half at "Decreased", 0 at "Minimal". */
    private static float density() {
        ParticleStatus status = Minecraft.getInstance().options.particles().get();
        return status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.5F : 0.0F;
    }

    private static void add(Fx fx) {
        if (LIVE.size() < MAX_FX) LIVE.add(fx);
    }

    // ---- Void Dash ----------------------------------------------------------------------------------------------

    /**
     * A dash from {@code start} to {@code end}: the rift tearing open at the start, a ribbon of teal embers with a white core
     * along the path, and - 20 ticks later - the rift snapping shut with a ring and a flash. {@code own}: the local player's
     * predicted dash (the one an ABORT takes back), not another player's from the server's packet.
     */
    public static void dash(Vec3 start, Vec3 end, long seed, boolean own) {
        if (density() <= 0.0F) return;
        DashFx fx = new DashFx(start, end, seed);
        if (own) {
            // only the local player's predicted dash can be taken back by an ABORT; another player's dash never replaces it
            cancelDash();
            dash = fx;
        }
        add(fx);
    }

    /** The server refused the local player's dash: the snap that was waiting is not coming. */
    public static void cancelDash() {
        if (dash != null) LIVE.remove(dash);
        dash = null;
    }

    private static final class DashFx implements Fx {
        private final Vec3 start, end;
        private final long seed;
        private int age;

        DashFx(Vec3 start, Vec3 end, long seed) {
            this.start = start;
            this.end = end;
            this.seed = seed;
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            if (age == 0) {
                level.addParticle(WakingParticles.ring(TEAL, 1.2F), start.x, start.y, start.z, 0.0, 0.0, 0.0);
                RandomSource shape = RandomSource.create(seed);
                int n = Math.round(DASH_PARTICLES * density());
                for (int i = 0; i < n; i++) {
                    double u = (i + shape.nextDouble()) / n;
                    Vec3 at = start.lerp(end, u).add((shape.nextDouble() - 0.5) * 0.5, (shape.nextDouble() - 0.5) * 0.5, (shape.nextDouble() - 0.5) * 0.5);
                    if (i % 2 == 0) level.addParticle(WakingParticles.ember(TEAL, 0.45F), at.x, at.y, at.z, 0.0, 0.01, 0.0);
                    else level.addParticle(ParticleTypes.END_ROD, at.x, at.y, at.z, 0.0, 0.0, 0.0);
                }
                level.addParticle(WakingParticles.ring(TEAL, 0.8F), end.x, end.y, end.z, 0.0, 0.0, 0.0);
            }
            if (age == SpearMotion.SNAP_TICK) {
                level.addParticle(WakingParticles.ring(TEAL, 1.6F), start.x, start.y, start.z, 0.0, 0.0, 0.0);
                level.addParticle(ParticleTypes.FLASH, start.x, start.y, start.z, 0.0, 0.0, 0.0);
                return true;
            }
            age++;
            return false;
        }
    }

    // ---- Shard Volley -------------------------------------------------------------------------------------------

    /**
     * A volley: one shard per entry of the packet's lists (the id of its target or -1 for a fizzle, and its landing tick), each
     * leaving on its wave in its place in the fan and flying to its target's aim point on a curve, with a lilac trail; a landing
     * is a ring and sparks, a fizzle a few motes.
     */
    public static void volley(SpearFx fx) {
        if (density() <= 0.0F) return;
        int n = Math.min(Math.min(fx.ids().length, fx.ticks().length), SpearMotion.SHARDS);
        for (int s = 0; s < n; s++) add(new ShardFx(s, fx.ids()[s], fx.ticks()[s], fx.a(), fx.b()));
    }

    private static final class ShardFx implements Fx {
        private final int shard, targetId, hitTick;
        private final Vec3 tip, fan;
        private int age;
        /** Where the target was last seen, and whether it has been removed since (the shard then fizzles there). */
        private Vec3 lastAim;
        private boolean lost;

        ShardFx(int shard, int targetId, int hitTick, Vec3 tip, Vec3 look) {
            this.shard = shard;
            this.targetId = targetId;
            this.hitTick = hitTick;
            this.tip = tip;
            this.fan = SpearMotion.turnedAboutY(look, SpearMotion.fanDegrees(shard)).normalize();
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            int leave = SpearMotion.waveTick(shard);
            if (age >= leave) {
                double u = Math.min(1.0, (age - leave) / (double) Math.max(1, hitTick - leave));
                Vec3 at = position(level, u);
                boolean every = (age & 1) == 0 || density() >= 1.0F;
                if (every && age < hitTick) {
                    level.addParticle(WakingParticles.ember(LILAC, 0.35F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
                    if (rand.nextFloat() < density()) level.addParticle(ParticleTypes.END_ROD, at.x, at.y, at.z, 0.0, 0.0, 0.0);
                }
                if (age == hitTick) {
                    if (targetId >= 0 && !lost) {
                        level.addParticle(WakingParticles.ring(LILAC, 0.5F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
                        for (int i = 0; i < 4 * density(); i++) {
                            level.addParticle(ParticleTypes.END_ROD, at.x, at.y, at.z, (rand.nextDouble() - 0.5) * 0.2, (rand.nextDouble() - 0.5) * 0.2, (rand.nextDouble() - 0.5) * 0.2);
                        }
                    } else {
                        for (int i = 0; i < 3 * density(); i++) {
                            level.addParticle(WakingParticles.ember(LILAC, 0.3F), at.x, at.y, at.z, (rand.nextDouble() - 0.5) * 0.1, 0.02, (rand.nextDouble() - 0.5) * 0.1);
                        }
                    }
                    return true;
                }
            }
            age++;
            return false;
        }

        /**
         * The shard's place at {@code u} of its flight: a quadratic curve from the tip, out along the fan, to the target's aim
         * point (a straight 16 blocks when there is none). A target that is removed mid-flight leaves the shard flying to
         * where it last was, to fizzle there, instead of jumping onto the straight line.
         */
        private Vec3 position(ClientLevel level, double u) {
            Entity target = targetId >= 0 && !lost ? level.getEntity(targetId) : null;
            if (target instanceof LivingEntity living && !target.isRemoved()) {
                lastAim = SpearSkills.aimPoint(living, tip);
            } else if (targetId >= 0) {
                lost = true;
            }
            if (lastAim == null) {
                return tip.add(fan.scale(SpearMotion.FIZZLE_RANGE * u));
            }
            Vec3 aim = lastAim;
            Vec3 control = tip.add(fan.scale(tip.distanceTo(aim) * 0.5));
            double v = 1.0 - u;
            return tip.scale(v * v).add(control.scale(2.0 * v * u)).add(aim.scale(u * u));
        }
    }
}
