package me.lovkar.wakingworld.titanspear.skill;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.VolleyTargets;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Shard Volley (plan 2 section 4.3, round 3 section 3.1). Up to five targets within range and 60 degrees of the look, in line of sight, in
 * priority order; five shards go out in three waves (0-1 at the volley's tick 0, 2-3 at 4, 4 at 8), shard {@code s} to target
 * {@code s mod k}, at most three to one (the extras fizzle). A shard lands on tick {@code wave + 2 + ceil(distance / speed)} for 4, if its
 * target is alive and within 1.5 times the range then; it never touches the target's hurt-immunity
 * ({@link SpearSkills#hurtKeepingImmunity}). With no target the shards fly 16 blocks and fizzle, and the cooldown is spent all the same
 * (the item writes it).
 *
 * <p>The charge fraction {@code f} scales it: {@code 1 + floor((spearVolleysFull - 1) f)} volleys (1 to 4), one every 12 ticks, each of
 * which looks for its targets again from where the holder stands and looks <em>at that tick</em>; the range runs from 20 to
 * {@code spearVolleyRangeFull} (60) and the shards from 1.6 to 3.2 blocks a tick. A volley's candidates are ordered by tier (the entity
 * under the crosshair, then what is after the holder, then every other mob the spear may hit), then by distance, and only the first 24
 * get the line-of-sight test. The targets of tiers 0 and 1 share the shards first (shard {@code s} to {@code s mod} their number, three at
 * most to one) and only what they cannot take goes round the rest the same way ({@link SpearMotion#assign(int, int, int)}): a zombie in a
 * herd of sheep takes three, two sheep one each. With no tier-2 target that is round 2's spread. No cap holds across volleys.</p>
 *
 * <p>Overcharged (the Void Sigil, held past full charge; round 3 plan 3.7) the volley fires in a ring: the cone test is skipped, so a mob
 * behind the holder is a target as well as one in front, in tiers 1 and 2 only (there is no crosshair tier), and the five shards leave
 * {@link SpearMotion#VOLLEY_RING_STEP_DEGREES} degrees apart in yaw round the holder (the clients draw that) and then home on their targets.
 * The volley count is the same (4 at full charge).</p>
 */
public final class Volley {
    private Volley() {
    }

    /** Test seam: the first volley the server planned (the probes read who was picked and what each shard was given). */
    public static volatile Plan lastPlan;

    /**
     * One shard: when it leaves ({@code wave}, from its volley's start), when it lands ({@code hitTick}, from the release: for the first
     * volley the same thing), whom it is for (null: it fizzles) and where it was aimed.
     */
    public record Shard(int index, int wave, int hitTick, UUID target, int targetId) {
    }

    /** A planned volley: the targets, in priority order, and the five shards. */
    public record Plan(Vec3 tip, Vec3 look, List<UUID> targets, List<Shard> shards) {
    }

    /**
     * Starts a volley on the server: picks the targets, plans the shards, sends the effect and runs the timeline. Whom it may aim at is the
     * spear's target setting ({@link VolleyTargets}), read from the stack in the holder's main hand when the volley starts and kept for all of it.
     */
    public static Run start(ServerLevel level, ServerPlayer player) {
        return start(level, player, ElementHooks.resolve(player, player.getMainHandItem(), Ability.VOLLEY));
    }

    /** {@link #start(ServerLevel, ServerPlayer)} for a use that has already read its elements ({@link ElementHooks#resolve}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast) {
        return start(level, player, cast, 0.0F);
    }

    /** {@link #start(ServerLevel, ServerPlayer, ElementHooks.Cast)} at the charge fraction {@code f}: the first volley is planned and sent now. */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast, float f) {
        return start(level, player, cast, f, TitanSpears.volleyTargetsOf(player.getMainHandItem()));
    }

    /** {@link #start(ServerLevel, ServerPlayer, ElementHooks.Cast, float)} with the target setting given (a test seam; the item reads it off the stack). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast, float f, VolleyTargets mode) {
        int volleys = SpearMotion.volleys(f, WakingConfig.spearVolleysFull());
        double range = SpearMotion.volleyRange(f, WakingConfig.spearVolleyRangeFull());
        double speed = SpearMotion.shardSpeed(f);
        // a Sea splash off a shard keeps to the same setting: a No players volley never splashes a player, a Monsters one never a pig
        if (mode != VolleyTargets.ALL) cast.avoid(e -> SpearTargets.volleyRole(e, player, mode) == SpearTargets.Role.NONE);
        Run run = new Run(player, level, TitanSpears.now(level.getServer()), cast, volleys, range, speed, mode);
        run.launch(0);
        lastPlan = run.plans.get(0);
        SpearSkills.add(run);
        return run;
    }

    /** Where the shards leave: in front of the hand, at chest height. */
    public static Vec3 tipOf(ServerPlayer player, Vec3 look) {
        return player.getEyePosition().add(look.scale(0.8)).add(0.0, -0.3, 0.0);
    }

    /**
     * The volley's targets: alive, hittable, within {@code range} and the cone of the look, in line of sight, in priority order (the
     * entity under the crosshair, then what is after the holder, then the rest; nearest first within a tier), at most five. Only the first
     * {@link SpearMotion#LOS_CHECKS} candidates in that order get the line-of-sight test. {@code priority} counts the first targets that are
     * of tier 0 or 1: they take the shards first ({@link SpearMotion#assign(int, int, int)}).
     */
    public record Picked(List<LivingEntity> targets, int priority) {
    }

    static Picked pick(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look, double range) {
        return pick(level, player, eye, look, range, false, VolleyTargets.ALL);
    }

    /**
     * {@link #pick(ServerLevel, ServerPlayer, Vec3, Vec3, double)}; {@code ring}: no cone and no crosshair tier (the overcharged volley);
     * {@code mode}: the spear's target setting, which only takes candidates away from what {@code roleOf} allows.
     */
    public static Picked pick(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look, double range, boolean ring, VolleyTargets mode) {
        AABB area = new AABB(eye, eye).inflate(range);
        List<LivingEntity> cands = new ArrayList<>();
        List<Vec3> aims = new ArrayList<>();
        for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
            if (SpearTargets.volleyRole(e, player, mode) == SpearTargets.Role.NONE) continue;
            Vec3 aim = SpearSkills.aimPoint(e, eye);
            Vec3 to = aim.subtract(eye);
            if (to.length() > range || (!ring && SpearMotion.angleDegrees(look, to) > SpearMotion.VOLLEY_CONE_DEGREES)) continue;
            cands.add(e);
            aims.add(aim);
        }
        if (cands.isEmpty()) return new Picked(cands, 0);
        int cross = ring ? -1 : crosshair(cands, eye, look, range);
        int[] tiers = new int[cands.size()];
        double[] distances = new double[cands.size()];
        for (int i = 0; i < tiers.length; i++) {
            LivingEntity e = cands.get(i);
            tiers[i] = i == cross ? 0 : SpearTargets.firstTier(e, player) ? 1 : 2;
            distances[i] = eye.distanceToSqr(aims.get(i));
        }
        List<LivingEntity> out = new ArrayList<>();
        int checked = 0, priority = 0;
        for (int i : SpearMotion.volleyOrder(tiers, distances)) {
            if (out.size() >= SpearMotion.SHARDS || checked >= SpearMotion.LOS_CHECKS) break;
            checked++;
            if (!clear(level, player, eye, aims.get(i))) continue;
            out.add(cands.get(i));
            if (tiers[i] <= 1) priority++;
        }
        return new Picked(out, priority);
    }

    /** The candidate the holder's look ray meets first within {@code range} (its boxes grown by the chain's pick radius), or -1. */
    private static int crosshair(List<LivingEntity> cands, Vec3 eye, Vec3 look, double range) {
        Vec3 end = eye.add(look.scale(range));
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < cands.size(); i++) {
            for (AABB box : SpearSkills.hitBoxes(cands.get(i))) {
                AABB fat = box.inflate(SpearMotion.CHAIN_PICK);
                Vec3 at = fat.contains(eye) ? eye : fat.clip(eye, end).orElse(null);
                if (at == null) continue;
                double d = eye.distanceTo(at);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = i;
                }
            }
        }
        return best;
    }

    /** True when no solid block lies between the eye and the aim point. */
    private static boolean clear(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 aim) {
        return level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** The server's timeline of one charged volley: up to four volleys, each planned at its own start. */
    public static final class Run extends Skill {
        private final ElementHooks.Cast cast;
        /** Whom this volley may aim at, read when it started: a change of the setting mid-flight does not touch a volley in the air. */
        private final VolleyTargets mode;
        private final int volleys;
        private final double range, speed, liveRange;
        /** Every volley planned so far, in order; shard ticks in a plan are counted from the release. */
        private final List<Plan> plans = new ArrayList<>();
        private final List<Shard> pending = new ArrayList<>();
        private final List<Integer> pickedIds = new ArrayList<>();
        private int lastTick;
        private int landed, fizzled, harmless;

        Run(ServerPlayer player, ServerLevel level, long t0, ElementHooks.Cast cast, int volleys, double range, double speed, VolleyTargets mode) {
            super(player, level, t0);
            this.cast = cast;
            this.mode = mode;
            this.volleys = volleys;
            this.range = range;
            this.speed = speed;
            this.liveRange = SpearMotion.shardLiveRange(range);
        }

        /**
         * Plans volley {@code v}: its targets from the holder's eye and look now, its five shards (ticks from the release) and the effect for
         * everyone near, which spans from the tip to the far end of its reach.
         */
        private void launch(int v) {
            int base = SpearMotion.volleyStart(v);
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle().normalize();
            Vec3 tip = tipOf(player, look);
            Picked pickedNow = pick(level, player, eye, look, range, cast.over(), mode);
            List<LivingEntity> targets = pickedNow.targets();
            // the crosshair's and what is after the holder take the shards first (up to three each), the rest get what is left
            int[] assign = SpearMotion.assign(SpearMotion.SHARDS, targets.size(), pickedNow.priority());
            boolean[] shot = new boolean[targets.size()];
            for (int s : assign) if (s >= 0) shot[s] = true;
            List<Shard> shards = new ArrayList<>();
            int[] ids = new int[SpearMotion.SHARDS];
            int[] ticks = new int[SpearMotion.SHARDS];
            for (int s = 0; s < SpearMotion.SHARDS; s++) {
                int wave = SpearMotion.waveTick(s);
                if (assign[s] < 0) {
                    int fizzle = SpearMotion.hitTick(wave, SpearMotion.FIZZLE_RANGE, speed);
                    shards.add(new Shard(s, wave, base + fizzle, null, -1));
                    ids[s] = -1;
                    ticks[s] = fizzle;
                } else {
                    LivingEntity target = targets.get(assign[s]);
                    double distance = tip.distanceTo(SpearSkills.aimPoint(target, tip));
                    int hit = SpearMotion.hitTick(wave, distance, speed);
                    shards.add(new Shard(s, wave, base + hit, target.getUUID(), target.getId()));
                    ids[s] = target.getId();
                    ticks[s] = hit;
                }
            }
            // the plan's targets are the ones a shard flies to (a sheep that was picked but got none is not one)
            List<UUID> picked = new ArrayList<>();
            for (int i = 0; i < targets.size(); i++) {
                if (!shot[i]) continue;
                picked.add(targets.get(i).getUUID());
                pickedIds.add(targets.get(i).getId());
            }
            cast.exclude(pickedIds);                                             // a Sea splash never takes a shard's own target
            Plan plan = new Plan(tip, look, picked, List.copyOf(shards));
            plans.add(plan);
            pending.addAll(plan.shards());
            for (Shard sh : plan.shards()) lastTick = Math.max(lastTick, sh.hitTick());
            Vec3 far = tip.add(look.scale(range));
            WakingNet.sendSpearFxSpan(level, new SpearFx(SpearFx.VOLLEY, player.getId(), tip, far, ids, ticks, level.random.nextLong()), tip, far, cast.mask(), cast.over());
        }

        /** The elements this volley carries (test seam). */
        public ElementHooks.Cast cast() {
            return cast;
        }

        /** The target setting this volley went by (test seam). */
        public VolleyTargets mode() {
            return mode;
        }

        /** The first volley's plan. */
        public Plan plan() {
            return plans.get(0);
        }

        /** Every volley planned so far (test seam). */
        public List<Plan> plans() {
            return List.copyOf(plans);
        }

        /** How many volleys this charge fires. */
        public int volleys() {
            return volleys;
        }

        /** Shards that hurt their target so far (test seam). */
        public int landed() {
            return landed;
        }

        /** Shards that found their target dead, gone, too far or off the list at their tick (test seam). */
        public int harmless() {
            return harmless;
        }

        /** Shards that had no target at all (test seam). */
        public int fizzled() {
            return fizzled;
        }

        @Override
        public String name() {
            return "volley";
        }

        @Override
        protected void at(int t) {
            for (int v = 1; v < volleys; v++) {
                if (t == SpearMotion.volleyStart(v)) launch(v);
            }
            for (int v = 0; v < Math.min(volleys, plans.size()); v++) {
                int local = t - SpearMotion.volleyStart(v);
                if (local == 0 || local == 4 || local == 8) {
                    level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), WakingSounds.SPEAR_SHARD_FIRE.get(), SoundSource.PLAYERS, 1.0F,
                            0.9F + level.random.nextFloat() * 0.3F);
                }
            }
            for (Shard shard : List.copyOf(pending)) {
                if (shard.hitTick() != t) continue;
                pending.remove(shard);
                if (shard.target() == null) {
                    fizzled++;
                } else {
                    land(shard);
                }
            }
            if (plans.size() >= volleys && t == lastTick) ElementHooks.finish(cast, level, plans.get(plans.size() - 1).tip());
        }

        @Override
        protected boolean over(int t) {
            return plans.size() >= volleys && t >= lastTick;
        }

        private void land(Shard shard) {
            Entity found = level.getEntity(shard.target());
            if (!(found instanceof LivingEntity target) || !target.isAlive() || target.isRemoved() || target.level() != level
                    || SpearSkills.aimPoint(target, player.getEyePosition()).distanceTo(player.getEyePosition()) > liveRange
                    || SpearTargets.volleyRole(target, player, mode) == SpearTargets.Role.NONE) {
                harmless++;
                return;
            }
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_SHARD, player);
            Vec3 tip = tipFor(shard);
            Vec3 aim = SpearSkills.aimPoint(target, tip);
            Vec3 before = target.getDeltaMovement();
            SpearTargets.Role role = SpearTargets.volleyRole(target, player, mode);
            float base = SpearMotion.SHARD_DAMAGE * SpearTargets.damageScale(target);
            boolean did = SpearSkills.hurtKeepingImmunity(target, source, ElementHooks.amount(cast, target, role, base));
            if (did) {
                landed++;
                // knockback 0.15 (plan 4.3) in place of the 0.4 vanilla's hurt() gave; the bosses are only ever damaged
                target.setDeltaMovement(before);
                if (role != SpearTargets.Role.BURST_ONLY && target.isAlive()) {
                    Vec3 away = new Vec3(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
                    if (away.lengthSqr() > 1.0E-6) SpearSkills.push(target, away.normalize().scale(SpearMotion.SHARD_KNOCKBACK));
                }
                level.playSound(null, aim.x, aim.y, aim.z, WakingSounds.SPEAR_SHARD_HIT.get(), SoundSource.PLAYERS, 0.9F, 0.95F + level.random.nextFloat() * 0.1F);
                SpearSkills.hitFx(level, aim, Ability.VOLLEY.accent());
            } else {
                harmless++;
            }
            ElementHooks.afterHit(cast, target, role, ElementTable.Site.VOLLEY, base, did, 0.0);
        }

        /** The tip of the volley this shard belongs to. */
        private Vec3 tipFor(Shard shard) {
            for (Plan p : plans) {
                if (p.shards().contains(shard)) return p.tip();
            }
            return plans.get(0).tip();
        }
    }
}
