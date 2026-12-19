package me.lovkar.wakingworld.titanspear.skill;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.particle.WakingParticles;
import me.lovkar.wakingworld.titanspear.Ability;
import me.lovkar.wakingworld.titanspear.RiftMath;
import me.lovkar.wakingworld.titanspear.SpearDamage;
import me.lovkar.wakingworld.titanspear.SpearFx;
import me.lovkar.wakingworld.titanspear.SpearMotion;
import me.lovkar.wakingworld.titanspear.SpearReach;
import me.lovkar.wakingworld.titanspear.SpearSkills;
import me.lovkar.wakingworld.titanspear.SpearTargets;
import me.lovkar.wakingworld.titanspear.TitanSpears;
import me.lovkar.wakingworld.titanspear.sigil.ElementHooks;
import me.lovkar.wakingworld.titanspear.sigil.ElementTable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Void Dash (plan 2 section 4.2). The plan: along the look (pitch clamped to 30 degrees) up to 8 blocks (at the minimum charge; a longer
 * hold goes up to 40, see below), clipped by sweeping the player's box in 0.25-block steps, at 1.6 blocks a tick on ticks 1-5 (up to 4.0
 * a tick over 10 at full charge). This class is that plan ({@link #plan}, run by the
 * holder's client to move and by the server to know the path) and the server's timeline ({@link Run}): every mob within 1.2
 * blocks of the path takes 8 once as the plan passes it and is pushed 0.4 sideways and 0.2 up; at tick 20 the rift behind
 * snaps shut for 4 within 2.5 blocks of the start and a 0.3 tug inward; no fall damage until tick 26.
 *
 * <p>Round 3 (plan 3 section 3.1): the charge fraction {@code f} scales it. The range runs from 8 to {@code spearDashRangeFull} (40), the
 * speed from 1.6 to 4.0 blocks a tick and the ticks to {@code ceil(range / speed)}; the plan also stops at the first step that is not
 * loaded (on the server: not entity-ticking). The fall protection lasts until the holder has landed (a dash that climbed lands long after
 * its motion ended), and the run stays until then.</p>
 *
 * <p>Overcharged (the Void Sigil, held past full charge; round 3 plan 3.7): the same 40 blocks, but no snap. A small rift stays at the start
 * point instead: from tick 4 to 39 it pulls the targets within 6 blocks that {@link SpearTargets#pullableBeforeHurt} accepts towards it
 * ({@link RiftMath#pullStrength}, cap 0.6), and at tick 40 it bursts in radius 4.5 for {@link RiftMath#burstDamage} of 12 (12 at the centre,
 * 6 at the edge), pushing only what the burst hurt.</p>
 */
public final class Dash {
    private Dash() {
    }

    /** Test seam: the last plan the server made (the probes read how far the wall let it go). */
    public static volatile Plan lastPlan;

    /**
     * A dash plan: where it starts (the middle of the player's body), the unit direction, how many blocks of the {@code range} the world
     * lets it go, and the charge's own {@code speed}, {@code ticks} and fraction {@code f}. The motion each tick comes from
     * {@link SpearMotion#dashVelocity(Vec3, int, double, double, double, int)}.
     */
    public record Plan(Vec3 start, Vec3 dir, double length, double range, double speed, int ticks, float f) {
        /** A plan at the minimum charge (f = 0): 8 blocks at 1.6 a tick for 5 ticks, as in round 2. */
        public Plan(Vec3 start, Vec3 dir, double length) {
            this(start, dir, length, SpearMotion.DASH_RANGE, SpearMotion.DASH_SPEED, SpearMotion.DASH_TICKS, 0.0F);
        }

        /** Where the plan ends. */
        public Vec3 end() {
            return start.add(dir.scale(length));
        }

        /** The point {@code distance} blocks along the plan. */
        public Vec3 at(double distance) {
            return start.add(dir.scale(distance));
        }
    }

    /**
     * Works the plan out for a player on either side (the holder's client moves by it, the server hits along it). A look
     * downward from the ground is flattened, so a dash never digs into the floor; the player's box is then swept along the
     * line, and a step the box can get over by climbing 0.6 blocks does not stop it. A wall ends the plan at the last step
     * that was free.
     */
    public static Plan plan(Level level, Player player) {
        return plan(level, player, 0.0F);
    }

    /** {@link #plan(Level, Player)} at the charge fraction {@code f}: the range, speed and ticks of that charge; it also stops at ground that is not loaded. */
    public static Plan plan(Level level, Player player, float f) {
        float pitch = SpearMotion.clampPitch(player.getXRot());
        Vec3 dir = SpearMotion.dashDirection(player.getYRot(), pitch);
        if (player.onGround() && dir.y < 0.0) {
            dir = new Vec3(dir.x, 0.0, dir.z);
            double l = dir.length();
            dir = l < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : dir.scale(1.0 / l);
        }
        double range = SpearMotion.dashRange(f, WakingConfig.spearDashRangeFull());
        double speed = SpearMotion.dashSpeed(f);
        AABB box = player.getBoundingBox();
        Vec3 from = player.position();
        double length = 0.0;
        for (double s = SpearMotion.CLIP_STEP; s <= range + 1.0E-9; s += SpearMotion.CLIP_STEP) {
            if (!SpearReach.loaded(level, BlockPos.containing(from.add(dir.scale(s))))) break;
            AABB at = box.move(dir.scale(s));
            boolean free = isFree(level, player, at) || isFree(level, player, at.move(0.0, SpearMotion.CLIP_LIFT, 0.0));
            if (!free) break;
            length = Math.min(s, range);
        }
        return new Plan(player.position().add(0.0, player.getBbHeight() * 0.5, 0.0), dir, length, range, speed, SpearMotion.dashTicks(range, speed), f);
    }

    private static boolean isFree(Level level, Player player, AABB box) {
        return !level.getBlockCollisions(player, box).iterator().hasNext();
    }

    /**
     * Starts a dash on the server: the sounds, the effect for everyone near, and the timeline. The cooldown is the caller's
     * (the item writes it onto the stack in hand). Returns the running skill.
     */
    public static Run start(ServerLevel level, ServerPlayer player) {
        return start(level, player, ElementHooks.resolve(player, player.getMainHandItem(), Ability.DASH));
    }

    /** {@link #start(ServerLevel, ServerPlayer)} for a use that has already read its elements ({@link ElementHooks#resolve}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast) {
        return start(level, player, cast, 0.0F);
    }

    /** {@link #start(ServerLevel, ServerPlayer, ElementHooks.Cast)} at the charge fraction {@code f} (the reconciled held count's, see {@code SpearCharge.fraction}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast, float f) {
        Plan plan = plan(level, player, f);
        lastPlan = plan;
        long now = TitanSpears.now(level.getServer());
        Run run = new Run(player, level, now, plan, cast);
        // a Sea splash must not take what the path will hit itself a moment later
        cast.avoid(e -> {
            double d = Double.MAX_VALUE;
            for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.segmentBoxDistance(plan.start(), plan.end(), box));
            return d <= SpearMotion.DASH_HIT_RADIUS + 0.5;
        });
        // t0: the zip at the holder, the tearing behind him at the start point; the effect for everybody near the path (a 40-block dash is seen from its far end too)
        level.playSound(null, player.getX(), player.getY(), player.getZ(), WakingSounds.SPEAR_DASH.get(), SoundSource.PLAYERS, 1.0F, 0.95F + level.random.nextFloat() * 0.1F);
        level.playSound(null, plan.start().x, plan.start().y, plan.start().z, WakingSounds.SPEAR_DASH_RIFT.get(), SoundSource.PLAYERS, 0.9F, 1.0F);
        WakingNet.sendSpearFxSpan(level, new SpearFx(SpearFx.DASH, player.getId(), plan.start(), plan.end(), new int[0],
                new int[] {plan.ticks(), Math.round(1000.0F * plan.f())}, level.random.nextLong()), plan.start(), plan.end(), cast.mask(), cast.over());
        SpearSkills.add(run);
        return run;
    }

    /** The server's timeline of one dash. */
    public static final class Run extends Skill {
        private final Plan plan;
        private final Set<UUID> hit = new HashSet<>();
        /** The closing event is done: the snap (tick 20), or an overcharged dash's burst (tick 40). */
        private boolean snapped;
        private final ElementHooks.Cast cast;
        /** The overcharged dash's rift at the start point (no snap) rather than the snap. */
        private final boolean overcharged;
        /** The first tick after the motion at which the holder was on the ground, in a fluid, on a ladder or gliding; -1 until then. */
        private int landedAt = -1;

        Run(ServerPlayer player, ServerLevel level, long t0, Plan plan, ElementHooks.Cast cast) {
            super(player, level, t0);
            this.plan = plan;
            this.cast = cast;
            this.overcharged = cast.over();
        }

        /** Whether this is the overcharged dash, with the rift at its start point (test seam). */
        public boolean overcharged() {
            return overcharged;
        }

        /** The elements this dash carries (test seam). */
        public ElementHooks.Cast cast() {
            return cast;
        }

        public Plan plan() {
            return plan;
        }

        /** Who the passing dash has hurt so far (test seam). */
        public Set<UUID> hit() {
            return hit;
        }

        @Override
        public String name() {
            return "dash";
        }

        /** The ticks of the dash itself: the sweep runs on 1 to this, and the motion is over after it (plus the coast). */
        public int ticks() {
            return plan.ticks();
        }

        /** The first tick after the dash at which the holder was seen landed, or -1 (test seam). */
        public int landedAt() {
            return landedAt;
        }

        /** The tick the motion ends at: the plan's last, or the tick a cut (round 3 plan 3.3) stopped the travel at. */
        private int motionEnd() {
            return wasCut() ? Math.min(cutAt(), plan.ticks()) : plan.ticks();
        }

        /** No fall damage from the release until he has landed (two ticks after the first touch-down; at most 120 ticks after the dash's motion or its cut). */
        @Override
        public boolean noFall(long now) {
            return SpearMotion.noFall((int) Math.min(Integer.MAX_VALUE, now - t0), motionEnd(), landedAt);
        }

        /** Moving while the plan is flown (through its last tick), and until a cut stops the travel. */
        @Override
        public boolean moving() {
            return !wasCut() && ran() <= plan.ticks();
        }

        // a cut needs nothing more of the dash: its travel stops where it is (motionEnd, the sweep ends there), the protection runs from this tick,
        // and the snap still fires at its own tick, at the rift behind the start

        @Override
        protected void at(int t) {
            if (t >= 1 && t <= motionEnd()) sweep(t);
            if (landedAt < 0 && t > motionEnd() && landedNow()) landedAt = t;
            if (overcharged) {
                if (t >= SpearMotion.DASH_RIFT_FROM && t < SpearMotion.DASH_RIFT_BURST_TICK) riftPull();
                if (t == SpearMotion.DASH_RIFT_BURST_TICK) riftBurst();
            } else if (t == SpearMotion.SNAP_TICK) {
                snap();
            }
        }

        /** Over once the protection has run out and the snap is done: a dash that climbed stays until its holder lands. */
        @Override
        protected boolean over(int t) {
            return (!SpearMotion.noFall(t, motionEnd(), landedAt) && snapped) || t > motionEnd() + SpearMotion.NO_FALL_CAP + SpearMotion.STATE_GRACE;
        }

        /** The stretch of the path the plan covers on tick {@code t}: everything within 1.2 blocks of it that has not been hit takes the blow. */
        private void sweep(int t) {
            Vec3 from = plan.at(SpearMotion.dashDistance(t - 1, plan.length(), plan.speed(), plan.ticks()));
            Vec3 to = plan.at(SpearMotion.dashDistance(t, plan.length(), plan.speed(), plan.ticks()));
            if (from.distanceToSqr(to) < 1.0E-9 && t > 1) return;
            AABB area = new AABB(from, to).inflate(SpearMotion.DASH_HIT_RADIUS + 0.5);
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_DASH, player);
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                if (hit.contains(e.getUUID())) continue;
                SpearTargets.Role role = SpearTargets.roleOf(e, player);
                if (role == SpearTargets.Role.NONE) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.segmentBoxDistance(from, to, box));
                if (d > SpearMotion.DASH_HIT_RADIUS) continue;
                hit.add(e.getUUID());                                            // once, hurt or not: a blocked blow is still the plan passing it
                Vec3 centre = e.getBoundingBox().getCenter();
                Vec3 before = e.getDeltaMovement();
                float base = SpearMotion.DASH_DAMAGE * SpearTargets.damageScale(e);
                boolean did = SpearSkills.hurt(e, source, ElementHooks.amount(cast, e, role, base));
                if (did) {
                    // the plan's shove replaces the knockback hurt() gave (as the R1 burst and the snap do); the bosses are only ever damaged
                    e.setDeltaMovement(before);
                    if (role != SpearTargets.Role.BURST_ONLY && e.isAlive()) {
                        Vec3 side = SpearMotion.sideAway(plan.dir(), from, e.getBoundingBox().getCenter(), (e.getId() & 1) == 0 ? 1 : -1);
                        SpearSkills.push(e, new Vec3(side.x * SpearMotion.DASH_SIDEWAYS, SpearMotion.DASH_UP, side.z * SpearMotion.DASH_SIDEWAYS));
                    }
                    SpearSkills.hitFx(level, centre, Ability.DASH.accent());
                }
                ElementHooks.afterHit(cast, e, role, ElementTable.Site.DASH_PATH, base, did, 0.0);
            }
        }

        /**
         * The overcharged dash's rift, ticks 4 to 39: every target {@link SpearTargets#pullableBeforeHurt} accepts within 6 blocks of the start
         * point is drawn towards it ({@link RiftMath#pullStrength}, cap 0.6), as the thrown spear's rift draws. What only a hurt could settle
         * (an animal, a golem, a neutral mob not after the holder, a claim that refuses damage) is never moved here, only by the burst's hurt.
         */
        private void riftPull() {
            Vec3 centre = plan.start();
            double radius = SpearMotion.DASH_RIFT_PULL_RADIUS, cap = RiftMath.PULL_CAP;
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_DASH, player);
            AABB area = new AABB(centre, centre).inflate(radius + 0.5);
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                if (!SpearTargets.pullableBeforeHurt(e, player, source, -1)) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, centre));
                if (d > radius) continue;
                Vec3 v = e.getDeltaMovement();
                if (d <= RiftMath.HOLD_RADIUS) {
                    v = v.scale(0.5);                                            // held, as in the thrown spear's rift
                } else {
                    double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                    double strength = RiftMath.pullStrength(d, radius, resist, e instanceof Player, cap);
                    Vec3 dir = centre.subtract(e.getBoundingBox().getCenter()).normalize();
                    v = v.add(dir.x * strength, Mth.clamp(dir.y * strength, -0.04, 0.04), dir.z * strength);
                    double scale = RiftMath.horizontalCap(v.x, v.z, cap);
                    if (scale < 1.0) v = new Vec3(v.x * scale, v.y, v.z * scale);
                }
                e.setDeltaMovement(v);
                e.hurtMarked = true;
            }
        }

        /**
         * Tick 40, an overcharged dash: the small rift bursts in radius 4.5, {@link RiftMath#burstDamage} of 12 down to 6 at the edge, at site
         * {@code DASH_SNAP} for the element riders; a target it hurt, and that still lives, is thrown outward (the bosses are only damaged).
         */
        private void riftBurst() {
            if (snapped) return;
            snapped = true;
            Vec3 at = plan.start();
            double radius = SpearMotion.DASH_RIFT_BLAST_RADIUS;
            level.playSound(null, at.x, at.y, at.z, WakingSounds.SPEAR_BURST.get(), SoundSource.PLAYERS, 1.2F, 1.1F);
            level.sendParticles(WakingParticles.ring(Ability.DASH.accent(), 1.6F), at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_DASH, player);
            AABB area = new AABB(at, at).inflate(radius + 0.5);
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                SpearTargets.Role role = SpearTargets.roleOf(e, player);
                if (role == SpearTargets.Role.NONE) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, at));
                if (d > radius) continue;
                Vec3 centre = e.getBoundingBox().getCenter();
                Vec3 before = e.getDeltaMovement();
                float base = (float) RiftMath.burstDamage(d, SpearMotion.DASH_RIFT_BURST_DAMAGE, radius) * SpearTargets.damageScale(e);
                boolean did = SpearSkills.hurt(e, source, ElementHooks.amount(cast, e, role, base));
                if (did) {
                    if (role != SpearTargets.Role.PULL) {
                        e.setDeltaMovement(before);                              // the bosses take the burst but are never moved
                    } else if (e.isAlive()) {
                        Vec3 out = new Vec3(centre.x - at.x, 0.0, centre.z - at.z);
                        if (out.lengthSqr() < 1.0E-4) {
                            double a = (e.getId() % 8) * (Math.PI / 4.0);
                            out = new Vec3(Math.cos(a), 0.0, Math.sin(a));
                        }
                        out = out.normalize();
                        double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                        double horizontal = RiftMath.burstPush(d, radius) * (1.0 - resist);
                        e.setDeltaMovement(out.x * horizontal, RiftMath.BURST_UP, out.z * horizontal);
                        e.hurtMarked = true;
                    }
                    SpearSkills.hitFx(level, centre, Ability.DASH.accent());
                }
                ElementHooks.afterHit(cast, e, role, ElementTable.Site.DASH_SNAP, base, did, d);
            }
            ElementHooks.finish(cast, level, at);
        }

        /** Tick 20: the rift behind snaps shut - 4 damage and a 0.3 tug inward within 2.5 blocks of the start. */
        private void snap() {
            if (snapped) return;
            snapped = true;
            Vec3 at = plan.start();
            level.playSound(null, at.x, at.y, at.z, WakingSounds.SPEAR_DASH_SNAP.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            level.sendParticles(WakingParticles.ring(Ability.DASH.accent(), 1.6F), at.x, at.y, at.z, 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_DASH, player);
            AABB area = new AABB(at, at).inflate(SpearMotion.SNAP_RADIUS + 0.5);
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                SpearTargets.Role role = SpearTargets.roleOf(e, player);
                if (role == SpearTargets.Role.NONE) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, at));
                if (d > SpearMotion.SNAP_RADIUS) continue;
                Vec3 centre = e.getBoundingBox().getCenter();
                Vec3 before = e.getDeltaMovement();
                float base = SpearMotion.SNAP_DAMAGE * SpearTargets.damageScale(e);
                boolean did = SpearSkills.hurt(e, source, ElementHooks.amount(cast, e, role, base));
                if (did) {
                    e.setDeltaMovement(before);                                  // hurt() knocked it outwards; the rift pulls it in, and the bosses are not moved
                    if (role != SpearTargets.Role.BURST_ONLY && e.isAlive()) {
                        Vec3 in = at.subtract(centre);
                        if (in.lengthSqr() > 1.0E-6) SpearSkills.push(e, in.normalize().scale(SpearMotion.SNAP_TUG));
                    }
                    SpearSkills.hitFx(level, centre, Ability.DASH.accent());
                }
                ElementHooks.afterHit(cast, e, role, ElementTable.Site.DASH_SNAP, base, did, 0.0);
            }
            ElementHooks.finish(cast, level, at);
        }
    }
}
