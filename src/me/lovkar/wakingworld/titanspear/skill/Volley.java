package me.lovkar.wakingworld.titanspear.skill;

import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpears;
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
 * Shard Volley (plan 2 section 4.3). Up to five targets within 20 blocks and 60 degrees of the look, in line of sight, nearest
 * first; five shards go out in three waves (0-1 at tick 0, 2-3 at tick 4, 4 at tick 8), shard {@code s} to target
 * {@code s mod k}, at most three to one (the extras fizzle). A shard lands on tick {@code wave + 2 + ceil(distance / 1.6)} for 4,
 * if its target is alive and within 30 blocks then; it never touches the target's hurt-immunity
 * ({@link SpearSkills#hurtKeepingImmunity}). With no target the shards fly 16 blocks and fizzle, and the cooldown is spent all
 * the same (the item writes it).
 */
public final class Volley {
    private Volley() {
    }

    /** Test seam: the last volley the server planned (the probes read who was picked and what each shard was given). */
    public static volatile Plan lastPlan;

    /** One shard: when it leaves, when it lands, whom it is for (null: it fizzles) and where it was aimed. */
    public record Shard(int index, int wave, int hitTick, UUID target, int targetId) {
    }

    /** A planned volley: the targets, nearest first, and the five shards. */
    public record Plan(Vec3 tip, Vec3 look, List<UUID> targets, List<Shard> shards) {
    }

    /** Starts a volley on the server: picks the targets, plans the shards, sends the effect and runs the timeline. */
    public static Run start(ServerLevel level, ServerPlayer player) {
        return start(level, player, ElementHooks.resolve(player, player.getMainHandItem(), Ability.VOLLEY));
    }

    /** {@link #start(ServerLevel, ServerPlayer)} for a use that has already read its elements ({@link ElementHooks#resolve}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        Vec3 tip = tipOf(player, look);
        List<LivingEntity> targets = pick(level, player, eye, look);
        int[] assign = SpearMotion.assign(SpearMotion.SHARDS, targets.size());
        List<Shard> shards = new ArrayList<>();
        int[] ids = new int[SpearMotion.SHARDS];
        int[] ticks = new int[SpearMotion.SHARDS];
        for (int s = 0; s < SpearMotion.SHARDS; s++) {
            int wave = SpearMotion.waveTick(s);
            if (assign[s] < 0) {
                int fizzle = SpearMotion.hitTick(wave, SpearMotion.FIZZLE_RANGE);
                shards.add(new Shard(s, wave, fizzle, null, -1));
                ids[s] = -1;
                ticks[s] = fizzle;
            } else {
                LivingEntity target = targets.get(assign[s]);
                double distance = tip.distanceTo(SpearSkills.aimPoint(target, tip));
                int hit = SpearMotion.hitTick(wave, distance);
                shards.add(new Shard(s, wave, hit, target.getUUID(), target.getId()));
                ids[s] = target.getId();
                ticks[s] = hit;
            }
        }
        List<UUID> picked = new ArrayList<>();
        List<Integer> pickedIds = new ArrayList<>();
        for (LivingEntity t : targets) {
            picked.add(t.getUUID());
            pickedIds.add(t.getId());
        }
        cast.exclude(pickedIds);                                                 // a Sea splash never takes a shard's own target
        Plan plan = new Plan(tip, look, picked, List.copyOf(shards));
        lastPlan = plan;
        WakingNet.sendSpearFx(level, new SpearFx(SpearFx.VOLLEY, player.getId(), tip, look, ids, ticks, level.random.nextLong()), cast.mask());
        Run run = new Run(player, level, TitanSpears.now(level.getServer()), plan, cast);
        SpearSkills.add(run);
        return run;
    }

    /** Where the shards leave: in front of the hand, at chest height. */
    public static Vec3 tipOf(ServerPlayer player, Vec3 look) {
        return player.getEyePosition().add(look.scale(0.8)).add(0.0, -0.3, 0.0);
    }

    /** The volley's targets: alive, hittable, within range and cone of the look, in line of sight; nearest first, at most five. */
    static List<LivingEntity> pick(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 look) {
        AABB area = new AABB(eye, eye).inflate(SpearMotion.VOLLEY_RANGE);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
            if (SpearTargets.roleOf(e, player) == SpearTargets.Role.NONE) continue;
            Vec3 aim = SpearSkills.aimPoint(e, eye);
            Vec3 to = aim.subtract(eye);
            if (to.length() > SpearMotion.VOLLEY_RANGE || SpearMotion.angleDegrees(look, to) > SpearMotion.VOLLEY_CONE_DEGREES) continue;
            if (!clear(level, player, eye, aim)) continue;
            out.add(e);
        }
        out.sort(Comparator.comparingDouble((LivingEntity e) -> eye.distanceToSqr(SpearSkills.aimPoint(e, eye))));
        return out.size() > SpearMotion.SHARDS ? new ArrayList<>(out.subList(0, SpearMotion.SHARDS)) : out;
    }

    /** True when no solid block lies between the eye and the aim point. */
    private static boolean clear(ServerLevel level, ServerPlayer player, Vec3 eye, Vec3 aim) {
        return level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** The server's timeline of one volley. */
    public static final class Run extends Skill {
        private final Plan plan;
        private int landed, fizzled, harmless;
        private final ElementHooks.Cast cast;
        private final int lastTick;

        Run(ServerPlayer player, ServerLevel level, long t0, Plan plan, ElementHooks.Cast cast) {
            super(player, level, t0);
            this.plan = plan;
            this.cast = cast;
            int last = 0;
            for (Shard s : plan.shards()) last = Math.max(last, s.hitTick());
            this.lastTick = last;
        }

        /** The elements this volley carries (test seam). */
        public ElementHooks.Cast cast() {
            return cast;
        }

        public Plan plan() {
            return plan;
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
            if (t == 0 || t == 4 || t == 8) {
                level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), WakingSounds.SPEAR_SHARD_FIRE.get(), SoundSource.PLAYERS, 1.0F,
                        0.9F + level.random.nextFloat() * 0.3F);
            }
            for (Shard shard : plan.shards()) {
                if (shard.hitTick() != t) continue;
                if (shard.target() == null) {
                    fizzled++;
                } else {
                    land(shard);
                }
            }
            if (t == lastTick) ElementHooks.finish(cast, level, plan.tip());
        }

        @Override
        protected boolean over(int t) {
            int last = 0;
            for (Shard s : plan.shards()) last = Math.max(last, s.hitTick());
            return t >= last;
        }

        private void land(Shard shard) {
            Entity found = level.getEntity(shard.target());
            if (!(found instanceof LivingEntity target) || !target.isAlive() || target.isRemoved() || target.level() != level
                    || SpearSkills.aimPoint(target, player.getEyePosition()).distanceTo(player.getEyePosition()) > SpearMotion.SHARD_LIVE_RANGE
                    || SpearTargets.roleOf(target, player) == SpearTargets.Role.NONE) {
                harmless++;
                return;
            }
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_SHARD, player);
            Vec3 aim = SpearSkills.aimPoint(target, plan.tip());
            Vec3 before = target.getDeltaMovement();
            SpearTargets.Role role = SpearTargets.roleOf(target, player);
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
    }
}
