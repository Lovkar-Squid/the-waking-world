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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The stand-in effects of Void Dash, Shard Volley, Void Chain and Sky Slam (plan 2 section 4, FX): the round-1 particles ({@code ember}, {@code ring}) and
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
    private static final int VIOLET = Ability.CHAIN.accent();
    private static final int TITAN = Ability.SLAM.accent();
    private static final int WHITE = 0xFFFFFF;
    /** A broken rite's ash: a dim grey violet. */
    private static final int DUSK = 0x4A3F5C;

    private interface Fx {
        /** Advances one client tick; true when it is over. */
        boolean tick(ClientLevel level, RandomSource rand);
    }

    private static final List<Fx> LIVE = new ArrayList<>();
    private static DashFx dash;
    private static final Map<Integer, ChainFx> CHAINS = new HashMap<>();
    private static final Map<Integer, SlamFx> SLAMS = new HashMap<>();
    private static final Map<Integer, RiteFx> RITES = new HashMap<>();

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SpearFallbackFx::onClientTick);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            LIVE.clear();
            CHAINS.clear();
            SLAMS.clear();
            RITES.clear();
            dash = null;
            return;
        }
        if (mc.isPaused()) return;
        RandomSource rand = level.random;
        LIVE.removeIf(fx -> fx.tick(level, rand));
        CHAINS.values().removeIf(c -> !LIVE.contains(c));
        SLAMS.values().removeIf(c -> !LIVE.contains(c));
        RITES.values().removeIf(c -> !LIVE.contains(c));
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

    // ---- Void Chain ---------------------------------------------------------------------------------------------

    /**
     * A chain thrown (plan 2 section 4.4): the head flies from the holder's hand to the hook in {@code ticks[0]} ticks, then the
     * chain hangs between the hand and what it holds - a mob (its middle, or a colossus' part), or the hook's point - tightening
     * as it takes the strain. Two violet motes a tick are drawn along it, and two teal sparks at the hook. {@code ids} =
     * [what it found (0 pull, 1 reel, 2 grapple, 3 miss), the target's id, the box that was hit].
     */
    public static void chain(SpearFx fx) {
        if (density() <= 0.0F) return;
        ChainFx old = CHAINS.remove(fx.entityId());
        if (old != null) LIVE.remove(old);
        ChainFx c = new ChainFx(fx);
        CHAINS.put(fx.entityId(), c);
        add(c);
        if (!LIVE.contains(c)) CHAINS.remove(fx.entityId());
    }

    /** The server let the chain go: it flashes at the hook and is gone on the next tick. */
    public static void chainEnd(SpearFx fx) {
        ChainFx c = CHAINS.get(fx.entityId());
        if (c != null) c.released = true;
    }

    private static final class ChainFx implements Fx {
        private final int holderId, mode, targetId, box, hookTick;
        private final Vec3 hook;
        private final long seed;
        private int age;
        private boolean released;
        private Vec3 last;

        ChainFx(SpearFx fx) {
            this.holderId = fx.entityId();
            this.mode = fx.ids().length > 0 ? fx.ids()[0] : 3;
            this.targetId = fx.ids().length > 1 ? fx.ids()[1] : -1;
            this.box = fx.ids().length > 2 ? fx.ids()[2] : 0;
            this.hookTick = fx.ticks().length > 0 ? Math.max(1, fx.ticks()[0]) : 1;
            this.hook = fx.b();
            this.seed = fx.seed();
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            Entity holder = level.getEntity(holderId);
            if (holder == null || holder.isRemoved() || age > 120) return true;
            Vec3 start = holder.getEyePosition().add(holder.getLookAngle().scale(0.8)).add(0.0, -0.3, 0.0);
            Vec3 attach = attachPoint(level, start);
            Vec3 head;
            if (age < hookTick) head = start.lerp(hook, (age + 1) / (double) hookTick);
            else if (mode == 3) head = hook.lerp(start, Math.min(1.0, (age - hookTick + 1) / (double) SpearMotion.MISS_RETRACT));
            else head = attach;
            last = head;
            if (released) {
                level.addParticle(ParticleTypes.FLASH, head.x, head.y, head.z, 0.0, 0.0, 0.0);
                for (int i = 0; i < Math.round(8 * density()); i++) {
                    level.addParticle(WakingParticles.ember(VIOLET, 0.3F), head.x, head.y, head.z, (rand.nextDouble() - 0.5) * 0.2, 0.03 + rand.nextDouble() * 0.05, (rand.nextDouble() - 0.5) * 0.2);
                }
                return true;
            }
            if (age == hookTick && mode != 3) {
                level.addParticle(WakingParticles.ring(VIOLET, 0.35F), head.x, head.y + 0.05, head.z, 0.0, 0.0, 0.0);
            }
            // the chain: a violet mote or two along a sagging line from the hand to the head, taut once the hook has bitten
            double length = start.distanceTo(head);
            double slack = age < hookTick ? 1.0 : Math.max(0.0, 1.0 - (age - hookTick) / 6.0);
            RandomSource shape = RandomSource.create(seed + age * 31L);
            int n = Math.max(1, Math.round(2 * density()));
            for (int i = 0; i < n; i++) {
                double u = shape.nextDouble();
                double sag = 0.08 * length * 4.0 * u * (1.0 - u) * slack;
                Vec3 at = start.lerp(head, u).add(0.0, -sag, 0.0);
                level.addParticle(WakingParticles.ember(VIOLET, 0.28F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
            }
            if (age >= hookTick && mode != 3) {
                for (int i = 0; i < Math.max(1, Math.round(2 * density())); i++) {
                    level.addParticle(WakingParticles.ember(TEAL, 0.22F), head.x + (rand.nextDouble() - 0.5) * 0.3, head.y + (rand.nextDouble() - 0.5) * 0.3,
                            head.z + (rand.nextDouble() - 0.5) * 0.3, 0.0, 0.02, 0.0);
                }
            }
            age++;
            return false;
        }

        /** The chain's far end now: the target's middle (a part's box for a colossus), or the hook. */
        private Vec3 attachPoint(ClientLevel level, Vec3 from) {
            if (targetId >= 0 && (mode == 0 || mode == 1)) {
                Entity found = level.getEntity(targetId);
                if (found instanceof LivingEntity living && !living.isRemoved()) {
                    if (mode == 1) {
                        List<AABB> boxes = SpearSkills.hitBoxes(living);
                        return boxes.get(Math.min(Math.max(box, 0), boxes.size() - 1)).getCenter();
                    }
                    return SpearSkills.aimPoint(living, from);
                }
            }
            return hook;
        }
    }

    // ---- Sky Slam -----------------------------------------------------------------------------------------------

    private static SlamFx ownSlam;

    /**
     * A slam begun: the effect follows the leaper. LIFT (ticks 1-12) rises as white motes round him, HANG (13-16) gathers motes
     * onto the spear's tip, and DIVE (17 on) trails a white-to-violet streak until the impact packet ends it. {@code own}: the
     * local player's predicted slam (the one an ABORT takes back); another player's comes from the server's SLAM_START.
     */
    public static void slam(int entityId, long seed, boolean own) {
        if (density() <= 0.0F) return;
        SlamFx old = SLAMS.remove(entityId);
        if (old != null) LIVE.remove(old);
        SlamFx fx = new SlamFx(entityId, seed);
        SLAMS.put(entityId, fx);
        if (own) ownSlam = fx;
        add(fx);
        if (!LIVE.contains(fx)) SLAMS.remove(entityId);
    }

    /** The server refused the local player's slam. */
    public static void cancelSlam() {
        if (ownSlam != null) LIVE.remove(ownSlam);
        ownSlam = null;
    }

    private static final class SlamFx implements Fx {
        private final int entityId;
        private final long seed;
        private int age;

        SlamFx(int entityId, long seed) {
            this.entityId = entityId;
            this.seed = seed;
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            Entity e = level.getEntity(entityId);
            if (e == null || e.isRemoved() || age > SpearMotion.SLAM_DIVE_END + 4) return true;
            age++;
            Vec3 p = e.position();
            RandomSource shape = RandomSource.create(seed + age);
            float d = density();
            if (age <= SpearMotion.SLAM_LIFT_END) {
                // our white embers are the column; a vanilla end rod is only an accent (plan 2 section 6.1)
                for (int i = 0; i < Math.round(3 * d); i++) {
                    double a = shape.nextDouble() * Math.PI * 2.0;
                    double x = p.x + Math.cos(a) * 0.7, y = p.y + shape.nextDouble() * 1.6, z = p.z + Math.sin(a) * 0.7;
                    if (i == 2) level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0, 0.12, 0.0);
                    else level.addParticle(WakingParticles.ember(WHITE, 0.35F), x, y, z, 0.0, 0.12, 0.0);
                }
            } else if (age <= SpearMotion.SLAM_HANG_END) {
                Vec3 tip = p.add(0.0, e.getBbHeight() + 0.6, 0.0);
                for (int i = 0; i < Math.round(8 * d); i++) {
                    Vec3 from = tip.add((shape.nextDouble() - 0.5) * 5.0, (shape.nextDouble() - 0.5) * 3.0, (shape.nextDouble() - 0.5) * 5.0);
                    Vec3 v = tip.subtract(from).scale(0.1);
                    level.addParticle(WakingParticles.ember(WHITE, 0.3F), from.x, from.y, from.z, v.x, v.y, v.z);
                }
            } else {
                Vec3 mid = p.add(0.0, e.getBbHeight() * 0.5, 0.0);
                for (int i = 0; i < Math.round(3 * d); i++) {
                    double along = i * 0.9;
                    int colour = age < SpearMotion.SLAM_DIVE_START + 8 ? WHITE : TITAN;
                    level.addParticle(WakingParticles.ember(colour, 0.4F), mid.x, mid.y + along, mid.z, 0.0, 0.0, 0.0);
                }
            }
            return false;
        }
    }

    /**
     * The impact (SLAM_IMPACT: {@code a} = the place, {@code b} = [radius, bonus, height of the leap]): a flash, a violet shock ring
     * widening to the radius over 10 ticks, rays of embers over the ground where the cracks go, a burst of motes and sparks, and
     * the debris of the blocks the leaper stood on.
     */
    public static void slamImpact(SpearFx fx) {
        SlamFx s = SLAMS.remove(fx.entityId());
        if (s != null) LIVE.remove(s);
        if (ownSlam == s) ownSlam = null;
        if (density() <= 0.0F) return;
        add(new ImpactFx(fx.a(), fx.b().x, fx.seed()));
    }

    private static final class ImpactFx implements Fx {
        private final Vec3 at;
        private final double radius;
        private final long seed;
        private int age;

        ImpactFx(Vec3 at, double radius, long seed) {
            this.at = at;
            this.radius = radius;
            this.seed = seed;
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            float d = density();
            if (age == 0) {
                level.addParticle(ParticleTypes.FLASH, at.x, at.y + 0.2, at.z, 0.0, 0.0, 0.0);
                level.addParticle(WakingParticles.ring(TITAN, (float) (radius / 3.0)), at.x, at.y, at.z, 0.0, radius / 10.0, 0.0);
                RandomSource shape = RandomSource.create(seed);
                for (int i = 0; i < Math.round(60 * d); i++) {
                    double a = shape.nextDouble() * Math.PI * 2.0, s = 0.15 + shape.nextDouble() * 0.5;
                    level.addParticle(WakingParticles.ember(i % 3 == 0 ? WHITE : TITAN, 0.45F), at.x, at.y + 0.1, at.z, Math.cos(a) * s, 0.05 + shape.nextDouble() * 0.2, Math.sin(a) * s);
                }
                for (int i = 0; i < Math.round(24 * d); i++) {
                    double a = shape.nextDouble() * Math.PI * 2.0, s = 0.2 + shape.nextDouble() * 0.5;
                    level.addParticle(ParticleTypes.END_ROD, at.x, at.y + 0.2, at.z, Math.cos(a) * s, 0.1 + shape.nextDouble() * 0.3, Math.sin(a) * s);
                }
                // ten rays of embers where the cracks run, and the debris of the ground under them
                int rays = Math.max(1, Math.round(10 * d));
                for (int r = 0; r < rays; r++) {
                    double a = (r + shape.nextDouble() * 0.5) * Math.PI * 2.0 / rays;
                    for (int k = 1; k <= 3; k++) {
                        double out = radius * 0.2 * k * (0.8 + shape.nextDouble() * 0.4) * 1.6;
                        level.addParticle(WakingParticles.ember(TITAN, 0.3F), at.x + Math.cos(a) * out, at.y + 0.1, at.z + Math.sin(a) * out, 0.0, 0.02, 0.0);
                    }
                    if (r < 12) {
                        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(at.x + Math.cos(a) * 2.0, at.y - 0.5, at.z + Math.sin(a) * 2.0);
                        BlockState state = level.getBlockState(pos);
                        if (!state.isAir()) Minecraft.getInstance().particleEngine.destroy(pos, state);
                    }
                }
            }
            if (age == 3 || age == 6) {
                level.addParticle(WakingParticles.ring(TITAN, (float) (radius / 3.0) * (1.0F - age / 12.0F)), at.x, at.y, at.z, 0.0, radius / 10.0, 0.0);
            }
            return ++age > 6;
        }
    }

    // ---- the hand-over rite -------------------------------------------------------------------------------------

    /**
     * The rite begins (RITE_START: {@code entityId} = the giver, {@code ids[0]} = the receiver, {@code ticks[0]} = how long): a violet
     * circle of embers at each one's feet, a thread of motes from the spear to the receiver and a ghost spear drifting along it, until the
     * server's RITE_END. Everyone near sees it, both players too.
     */
    public static void rite(SpearFx fx) {
        if (density() <= 0.0F || fx.ids().length < 1) return;
        RiteFx old = RITES.remove(fx.entityId());
        if (old != null) LIVE.remove(old);
        RiteFx rite = new RiteFx(fx.entityId(), fx.ids()[0], fx.ticks().length > 0 ? fx.ticks()[0] : 60);
        RITES.put(fx.entityId(), rite);
        add(rite);
    }

    /**
     * The rite is over (RITE_END: {@code a} = the receiver, {@code ticks[0]} = 1 when it was sealed, 0 when it broke): the thread goes
     * out; a sealed one ends in a flash, a ring and a burst of sparks at the receiver, a broken one in a little grey ash (all our own sprites).
     */
    public static void riteEnd(SpearFx fx) {
        RiteFx rite = RITES.remove(fx.entityId());
        if (rite != null) LIVE.remove(rite);
        if (density() <= 0.0F) return;
        boolean sealed = fx.ticks().length > 0 && fx.ticks()[0] == 1;
        add(new RiteEndFx(fx.a(), sealed, fx.seed()));
    }

    private static final class RiteFx implements Fx {
        private final int giverId, receiverId, length;
        private int age;

        RiteFx(int giverId, int receiverId, int length) {
            this.giverId = giverId;
            this.receiverId = receiverId;
            this.length = length;
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            Entity giver = level.getEntity(giverId), receiver = level.getEntity(receiverId);
            if (giver == null || receiver == null || age > length + 40) return true;     // a lost RITE_END ends it by itself
            float d = density();
            if (age % 8 == 0) {
                for (Entity e : new Entity[]{giver, receiver}) {
                    level.addParticle(WakingParticles.ring(VIOLET, 0.9F), e.getX(), e.getY() + 0.05, e.getZ(), 0.0, 0.0, 0.0);
                }
            }
            Vec3 from = giver.position().add(0.0, giver.getBbHeight() * 0.6, 0.0);
            Vec3 to = receiver.position().add(0.0, receiver.getBbHeight() * 0.6, 0.0);
            int motes = Math.round(4 * d);
            for (int i = 0; i < motes; i++) {
                Vec3 at = from.lerp(to, rand.nextDouble()).add((rand.nextDouble() - 0.5) * 0.12, (rand.nextDouble() - 0.5) * 0.12, (rand.nextDouble() - 0.5) * 0.12);
                level.addParticle(WakingParticles.ember(i % 2 == 0 ? LILAC : VIOLET, 0.3F), at.x, at.y, at.z, 0.0, 0.004, 0.0);
            }
            // the ghost spear: a bright spark that runs the thread, twice in the three seconds, with a short tail behind it
            double u = (age % 30) / 30.0;
            for (int k = 0; k < 3; k++) {
                Vec3 at = from.lerp(to, Math.max(0.0, u - k * 0.03));
                level.addParticle(WakingParticles.ember(WHITE, k == 0 ? 0.5F : 0.25F), at.x, at.y, at.z, 0.0, 0.0, 0.0);
            }
            age++;
            return false;
        }
    }

    private static final class RiteEndFx implements Fx {
        private final Vec3 at;
        private final boolean sealed;
        private final long seed;

        RiteEndFx(Vec3 at, boolean sealed, long seed) {
            this.at = at;
            this.sealed = sealed;
            this.seed = seed;
        }

        @Override
        public boolean tick(ClientLevel level, RandomSource rand) {
            float d = density();
            RandomSource shape = RandomSource.create(seed);
            if (sealed) {
                level.addParticle(WakingParticles.ember(WHITE, 1.6F), at.x, at.y + 1.0, at.z, 0.0, 0.0, 0.0);
                level.addParticle(WakingParticles.ring(VIOLET, 1.4F), at.x, at.y + 0.05, at.z, 0.0, 0.0, 0.0);
                for (int i = 0; i < Math.round(24 * d); i++) {
                    double a = shape.nextDouble() * Math.PI * 2.0, s = 0.05 + shape.nextDouble() * 0.2;
                    level.addParticle(WakingParticles.ember(i % 2 == 0 ? WHITE : LILAC, 0.35F), at.x, at.y + 1.0, at.z,
                            Math.cos(a) * s, 0.02 + shape.nextDouble() * 0.1, Math.sin(a) * s);
                }
            } else {
                for (int i = 0; i < Math.round(8 * d); i++) {
                    level.addParticle(WakingParticles.ember(DUSK, 0.3F), at.x + (shape.nextDouble() - 0.5) * 0.6, at.y + 0.9 + shape.nextDouble() * 0.5, at.z + (shape.nextDouble() - 0.5) * 0.6,
                            0.0, 0.02, 0.0);
                }
            }
            return true;
        }
    }
}
