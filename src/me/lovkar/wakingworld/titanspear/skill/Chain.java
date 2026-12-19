package me.lovkar.wakingworld.titanspear.skill;

import me.lovkar.wakingworld.WakingConfig;
import me.lovkar.wakingworld.WakingSounds;
import me.lovkar.wakingworld.network.WakingNet;
import me.lovkar.wakingworld.titanspear.Ability;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Void Chain (plan 2 section 4.4). A 20-block ray from the eye meets, in this order of nearness, an entity the spear may hit
 * (what it never hits does not stop the ray; a colossus' part counts as its parent) or the first block, or nothing:
 *
 * <ul>
 *   <li>{@link State#PULL}: a mob with at most 60 health takes 4 when the hook lands (tick {@code max(1, ceil(d / 2.5))}) and
 *       is pulled to 2 blocks before the holder, at {@code min(1.1, distance x 0.5)} a tick for up to 12 ticks, then slowed;</li>
 *   <li>{@link State#REEL}: a heavier mob, a boss or a colossus' part takes 4 through its parent's {@code hurt} and is not moved;
 *       the holder is reeled to 3 blocks from the box it hit;</li>
 *   <li>{@link State#GRAPPLE}: a block - the holder is carried to it at 1.2 blocks a tick for up to 24 ticks;</li>
 *   <li>{@link State#MISS}: nothing - it retracts in 6 ticks and costs 2 seconds instead of the full cooldown.</li>
 * </ul>
 *
 * <p>The holder's own motion (the reel and the grapple) is his client's: the server never sets it. It runs the timeline for the
 * hits, ends the state when the holder is near enough, sneaks, or the line to a grapple's hook is blocked (looked at every 4
 * ticks), and keeps the fall damage off until 40 ticks after the end.</p>
 *
 * <p>Round 3 (plan 3 section 3.1): the charge fraction {@code f} scales it. The ray is 20 to {@code spearChainRangeFull} (64) blocks, the
 * head 2.5 to 4.0 blocks a tick, the pull's speed cap 1.1 to 2.0 for 12 to 34 ticks, the grapple 1.2 to 2.0 blocks a tick for 24 to 36 ticks.
 * The ray is clipped in 16-block segments and ends at the first segment whose end is not entity-ticking, so it never loads a chunk.</p>
 *
 * <p>Overcharged (the Void Sigil, held past full charge; round 3 plan 3.7): after the primary hook lands, up to four more targets within 4
 * blocks of the hook point, with a clear line to it (tier 1 - an {@code Enemy}, a mob after the holder, a player - before tier 2, nearest
 * first within a tier) are hurt with the chain's own damage, each through the element hooks at site {@code CHAIN}. Only an extra whose hurt
 * landed, whose role is PULL and that still lives is moved: to the holder on the same pull timeline for a PULL primary, to the hook point for
 * a REEL or a GRAPPLE (so the holder arrives in the group). One {@code CHAIN_GROUP} effect names the moved ones.</p>
 */
public final class Chain {
    private Chain() {
    }

    /** What the ray found, and so what the chain does. */
    public enum State {
        PULL, REEL, GRAPPLE, MISS
    }

    /** Test seam: the last plan the server made. */
    public static volatile Plan lastPlan;

    /**
     * The chain's plan: what it does, where the hook lands, when, and on whom. {@code boxIndex} is the box of
     * {@link SpearSkills#hitBoxes} that was hit (0: the entity's own, 1 and on: its parts); {@code box} that box when the hook
     * met an entity, else null.
     */
    public record Plan(State state, Vec3 eye, Vec3 dir, Vec3 hook, double distance, int hookTick, UUID target, int targetId, int boxIndex, AABB box, float f) {
    }

    /** The tick the grapple's or the reel's motion starts: the hook tick. */
    public static int motionStart(Plan plan) {
        return plan.hookTick();
    }

    /** Works out what the ray from the holder's eye hits (the server's rule; the holder's client learns it from the packet). */
    public static Plan plan(ServerLevel level, ServerPlayer player) {
        return plan(level, player, 0.0F);
    }

    /** The reach the ray may use at charge {@code f}: its range, cut at the first 16-block segment whose end is not loaded and entity-ticking. */
    static double usableReach(ServerLevel level, Vec3 eye, Vec3 dir, double range) {
        double ok = 0.0;
        while (ok < range - 1.0E-9) {
            double next = Math.min(range, ok + SpearMotion.CHAIN_SEGMENT);
            if (!SpearReach.loaded(level, BlockPos.containing(eye.add(dir.scale(next))))) break;
            ok = next;
        }
        return ok;
    }

    /** {@link #plan(ServerLevel, ServerPlayer)} at the charge fraction {@code f}. */
    public static Plan plan(ServerLevel level, ServerPlayer player, float f) {
        Vec3 eye = player.getEyePosition();
        Vec3 dir = player.getLookAngle().normalize();
        double range = SpearMotion.chainRange(f, WakingConfig.spearChainRangeFull());
        double speed = SpearMotion.chainSpeed(f);
        double usable = usableReach(level, eye, dir, range);
        Vec3 end = eye.add(dir.scale(usable));
        BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        boolean blocked = block.getType() == HitResult.Type.BLOCK;
        double reach = blocked ? eye.distanceTo(block.getLocation()) : usable;
        Vec3 stop = eye.add(dir.scale(reach));
        // entities: nearest box along the ray that is nearer than the block; what the spear never hits does not count
        LivingEntity best = null;
        AABB bestBox = null;
        int bestIndex = 0;
        double bestDistance = reach + 1.0E-9;
        Vec3 bestPoint = null;
        AABB area = new AABB(eye, stop).inflate(SpearMotion.CHAIN_PICK + 1.0);
        for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
            if (SpearTargets.roleOf(e, player) == SpearTargets.Role.NONE) continue;
            List<AABB> boxes = SpearSkills.hitBoxes(e);
            for (int i = 0; i < boxes.size(); i++) {
                AABB fat = boxes.get(i).inflate(SpearMotion.CHAIN_PICK);
                Vec3 at;
                if (fat.contains(eye)) {
                    at = eye;
                } else {
                    Optional<Vec3> hit = fat.clip(eye, stop);
                    if (hit.isEmpty()) continue;
                    at = hit.get();
                }
                double d = eye.distanceTo(at);
                if (d < bestDistance) {
                    bestDistance = d;
                    best = e;
                    bestBox = boxes.get(i);
                    bestIndex = i;
                    bestPoint = at;
                }
            }
        }
        if (best != null) {
            SpearTargets.Role role = SpearTargets.roleOf(best, player);
            boolean heavy = role == SpearTargets.Role.BURST_ONLY || best.getMaxHealth() > SpearMotion.CHAIN_PULL_MAX_HEALTH;
            return new Plan(heavy ? State.REEL : State.PULL, eye, dir, bestPoint, bestDistance, SpearMotion.chainHookTick(bestDistance, speed),
                    best.getUUID(), best.getId(), bestIndex, bestBox, f);
        }
        if (blocked) {
            return new Plan(State.GRAPPLE, eye, dir, block.getLocation(), reach, SpearMotion.chainHookTick(reach, speed), null, -1, 0, null, f);
        }
        return new Plan(State.MISS, eye, dir, end, usable, SpearMotion.chainHookTick(usable, speed), null, -1, 0, null, f);
    }

    /**
     * Starts a chain on the server: the throw sound, the effect for everyone near (the holder's own client gets it too: it
     * tells him what the ray found, so that he is moved at the hook tick) and the timeline. The cooldown is the caller's, and
     * depends on {@link Run#state()}: a miss costs {@link Ability#CHAIN_MISS_COOLDOWN_TICKS}.
     */
    public static Run start(ServerLevel level, ServerPlayer player) {
        return start(level, player, ElementHooks.resolve(player, player.getMainHandItem(), Ability.CHAIN));
    }

    /** {@link #start(ServerLevel, ServerPlayer)} for a use that has already read its elements ({@link ElementHooks#resolve}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast) {
        return start(level, player, cast, 0.0F);
    }

    /** {@link #start(ServerLevel, ServerPlayer, ElementHooks.Cast)} at the charge fraction {@code f}. */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast, float f) {
        Plan plan = plan(level, player, f);
        lastPlan = plan;
        long now = TitanSpears.now(level.getServer());
        Run run = new Run(player, level, now, plan, cast);
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), WakingSounds.SPEAR_CHAIN_THROW.get(), SoundSource.PLAYERS, 1.0F,
                0.95F + level.random.nextFloat() * 0.1F);
        Vec3 tip = Volley.tipOf(player, plan.dir());
        // for everyone within 96 blocks of the holder or of the hook: a 64-block chain is seen from its far end too; ticks[1] is the charge x 1000 (the holder's client predicts by it)
        WakingNet.sendSpearFxSpan(level, new SpearFx(SpearFx.CHAIN_THROW, player.getId(), tip, plan.hook(),
                new int[] {plan.state().ordinal(), plan.targetId(), plan.boxIndex()}, new int[] {plan.hookTick(), Math.round(1000.0F * plan.f())},
                level.random.nextLong()), tip, plan.hook(), cast.mask(), cast.over());
        SpearSkills.add(run);
        return run;
    }

    /** True when no block lies between {@code from} and {@code to} (the line the chain's hold on a block and its group look along). */
    static boolean clearLine(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() == HitResult.Type.MISS;
    }

    /** An extra target of an overcharged chain that is being moved: where it was, how long it has been pulled, and where to (null: the holder). */
    private static final class Extra {
        final LivingEntity e;
        final Vec3 from;
        final Vec3 to;
        int pulled;

        Extra(LivingEntity e, Vec3 from, Vec3 to) {
            this.e = e;
            this.from = from;
            this.to = to;
        }
    }

    /** The server's timeline of one chain. */
    public static final class Run extends Skill {
        private final Plan plan;
        private int endTick = -1;
        private boolean pulling;
        private int pulled;
        private boolean hurtTarget;
        private Vec3 pullStart = Vec3.ZERO;
        private LivingEntity pullTarget;
        private final ElementHooks.Cast cast;
        private final int pullTicks, grappleTicks;
        private final double pullCap;
        /** The overcharged chain's extra targets that were hurt and are being moved (round 3 plan 3.7). */
        private final List<Extra> extras = new ArrayList<>();
        /** How many extras the group hurt (the hurt landed) and how many of those it moved (test seam). */
        private int groupHurt, groupMoved;

        Run(ServerPlayer player, ServerLevel level, long t0, Plan plan, ElementHooks.Cast cast) {
            super(player, level, t0);
            this.plan = plan;
            this.cast = cast;
            this.pullTicks = SpearMotion.pullTicks(plan.f());
            this.grappleTicks = SpearMotion.grappleTicks(plan.f());
            this.pullCap = SpearMotion.pullSpeedCap(plan.f());
            // a pulled mob gets Earth, Ice and Sand when the pull ends (Earth's root replaces the Slowness); a reeled one at the hook
            cast.deferControl(plan.state() == State.PULL);
        }

        /** The elements this chain carries (test seam). */
        public ElementHooks.Cast cast() {
            return cast;
        }

        public Plan plan() {
            return plan;
        }

        public State state() {
            return plan.state();
        }

        /** The extras the overcharged chain has moved so far: hurt, role PULL, alive (test seam). */
        public int groupMoved() {
            return groupMoved;
        }

        /** The extras of the overcharged chain whose hurt landed (test seam). */
        public int groupHurt() {
            return groupHurt;
        }

        /** The tick the state ended (the hook was let go), or -1 while it runs (test seam). */
        public int endedAt() {
            return endTick;
        }

        /** Whether the target took the chain's 4 (test seam). */
        public boolean hurtTarget() {
            return hurtTarget;
        }

        /** The ticks of pulling that have been applied (test seam). */
        public int pulled() {
            return pulled;
        }

        @Override
        public String name() {
            return "chain";
        }

        @Override
        public boolean moving() {
            return endTick < 0;
        }

        /** No fall damage while the state runs, and until 40 ticks after it ended (a cut chain: until its holder lands, plan 3.3). */
        @Override
        public boolean noFall(long now) {
            if (wasCut()) return cutNoFall(now);
            return endTick < 0 || now - t0 <= endTick + SpearMotion.CHAIN_NO_FALL_AFTER;
        }

        /** A combo release of a moving ability lets the chain go: what it pulled gets its control, then the usual end (CHAIN_END). */
        @Override
        protected void onCut(int t) {
            if (pulling && pullTarget != null) finishPull(pullTarget, t);
            else end(t);
        }

        @Override
        protected void at(int t) {
            if (!extras.isEmpty() && t > plan.hookTick()) extrasStep(t);
            if (endTick >= 0) return;
            int th = plan.hookTick();
            switch (plan.state()) {
                case MISS -> {
                    if (t == th + SpearMotion.MISS_RETRACT) end(t);
                }
                case PULL -> {
                    if (t == th) hook(t);
                    else if (t > th) pullStep(t);
                }
                case REEL, GRAPPLE -> {
                    if (t == th) hook(t);
                    else if (t > th) follow(t);
                }
            }
        }

        @Override
        protected boolean over(int t) {
            if (wasCut()) return cutOver(t);
            return (endTick >= 0 && t > endTick + SpearMotion.CHAIN_NO_FALL_AFTER)
                    || t > plan.hookTick() + Math.max(grappleTicks, pullTicks) + SpearMotion.CHAIN_NO_FALL_AFTER + SpearMotion.STATE_GRACE;
        }

        /** The hook lands: the sounds, and for a mob its 4. */
        private void hook(int t) {
            Vec3 h = plan.hook();
            level.playSound(null, h.x, h.y, h.z, WakingSounds.SPEAR_CHAIN_HOOK.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), WakingSounds.SPEAR_CHAIN_PULL.get(), SoundSource.PLAYERS, 0.8F, 1.0F);
            if (plan.target() == null) {                                         // a grapple: nothing to hurt, but an overcharged chain's group is round the hook
                group(t, null);
                return;
            }
            Entity found = level.getEntity(plan.target());
            if (!(found instanceof LivingEntity target) || !target.isAlive() || target.isRemoved() || target.level() != level) {
                if (plan.state() == State.PULL) end(t);
                return;
            }
            SpearTargets.Role role = SpearTargets.roleOf(target, player);
            if (role == SpearTargets.Role.NONE) {
                if (plan.state() == State.PULL) end(t);
                return;
            }
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_CHAIN, player);
            Vec3 centre = target.getBoundingBox().getCenter();
            Vec3 before = target.getDeltaMovement();
            // through the main entity only, never a part: a part's hit would feed a colossus' core damage
            float base = SpearMotion.CHAIN_DAMAGE * SpearTargets.damageScale(target);
            boolean did = SpearSkills.hurt(target, source, ElementHooks.amount(cast, target, role, base));
            ElementHooks.afterHit(cast, target, role, ElementTable.Site.CHAIN, base, did, 0.0);
            if (did) {
                hurtTarget = true;
                SpearSkills.hitFx(level, centre, Ability.CHAIN.accent());
                target.setDeltaMovement(before);                                  // hurt() knocked it back; the chain pulls it, and what is only damaged is not moved
                if (plan.state() == State.PULL && role == SpearTargets.Role.PULL && target.isAlive()) {
                    pulling = true;
                    pullTarget = target;
                    pullStart = target.position();
                    group(t, target);                                            // an overcharged chain's extras, on the same pull
                    pullStep(t);
                    return;
                }
            }
            if (plan.state() != State.PULL) {
                group(t, target);                                                // a reel: the extras are brought to the hook
                return;
            }
            // nothing to pull (a blocked or lethal hit), but the hook landed: an overcharged chain's group is still brought in on the
            // pull's timeline, and the chain is let go once it is in (extrasStep); with no group it is let go now
            group(t, target);
            if (extras.isEmpty()) end(t);
        }

        /** One tick of the pull: the mob's velocity towards the point before the holder, until it is near or the 12 ticks are used. */
        private void pullStep(int t) {
            if (!pulling) return;
            LivingEntity e = pullTarget;
            if (e == null || !e.isAlive() || e.isRemoved() || e.level() != level) {
                end(t);
                return;
            }
            int th = plan.hookTick();
            boolean isPlayer = e instanceof Player;
            Vec3 point = SpearMotion.pullPoint(player.position(), e.position());
            boolean done = pulled >= pullTicks || e.position().distanceTo(point) <= SpearMotion.PULL_DONE
                    || (isPlayer && e.position().distanceTo(pullStart) >= SpearMotion.PLAYER_PULL_MAX) || t - th >= pullTicks;
            if (done) {
                finishPull(e, t);
                return;
            }
            double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
            Vec3 v = SpearMotion.pullVelocity(e.position(), point, resist, pullCap);
            if (isPlayer) v = v.scale(SpearMotion.PLAYER_PULL_SCALE);
            e.setDeltaMovement(v);
            e.hurtMarked = true;
            pulled++;
        }

        private void finishPull(LivingEntity e, int t) {
            pulling = false;
            if (e.isAlive()) {
                boolean rooted = ElementHooks.applyControl(cast, e, SpearTargets.Role.PULL, ElementTable.Site.CHAIN, 0.0);
                if (!rooted) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SpearMotion.PULL_SLOW_TICKS, 1));
            }
            end(t);
        }

        /** A reel or a grapple, from the tick after the hook: the end conditions. The holder's own motion is his client's. */
        private void follow(int t) {
            int th = plan.hookTick();
            boolean grapple = plan.state() == State.GRAPPLE;
            if (t - th >= grappleTicks || player.isShiftKeyDown() || player.isPassenger() || player.isFallFlying()) {
                end(t);
                return;
            }
            Vec3 eye = player.getEyePosition();
            if (grapple) {
                if (eye.distanceTo(plan.hook()) <= SpearMotion.GRAPPLE_END) {
                    end(t);
                } else if ((t - th) % SpearMotion.GRAPPLE_LOS_EVERY == 0 && !lineClear(eye)) {
                    end(t);
                }
                return;
            }
            // a reel: to 3 blocks from the box that was hit, which moves with its mob
            Entity found = level.getEntity(plan.target());
            AABB box = plan.box();
            if (found instanceof LivingEntity living && living.isAlive()) {
                List<AABB> boxes = SpearSkills.hitBoxes(living);
                box = boxes.get(Math.min(plan.boxIndex(), boxes.size() - 1));
            }
            if (box == null || SpearMotion.distanceToBox(box, eye) <= SpearMotion.REEL_DISTANCE) end(t);
        }

        /** True when no block lies between the holder's eye and the grapple's hook (the hook itself is on a face, so stops a little short). */
        private boolean lineClear(Vec3 eye) {
            Vec3 to = plan.hook();
            Vec3 near = to.subtract(to.subtract(eye).normalize().scale(0.05));
            return clearLine(level, player, eye, near);
        }

        // ---- the overcharged chain's group (round 3 plan 3.7) ------------------------------------------------------------

        /**
         * The hook has landed on {@code primary} (null: on a block). An overcharged chain picks up to four more targets within 4 blocks of the
         * hook with a clear line to it (tier 1 before tier 2, nearest first within a tier), hurts each with {@code VOID_CHAIN} damage through the
         * element hooks, and moves those the hurt landed on, whose role is PULL and that still live: to the holder for a PULL primary, to the
         * hook point otherwise. A target that took no damage (a protection, a cancelled hit) is never moved. One CHAIN_GROUP names the moved.
         */
        private void group(int t, LivingEntity primary) {
            if (!cast.over()) return;
            Vec3 hook = plan.hook();
            Vec3 start = hook.subtract(plan.dir().scale(0.05));                  // the hook sits on a face or inside a box: look from just in front of it
            AABB area = new AABB(hook, hook).inflate(SpearMotion.CHAIN_GROUP_RADIUS + 0.5);
            List<LivingEntity> cands = new ArrayList<>();
            List<Double> dists = new ArrayList<>();
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                if (e == primary || SpearTargets.roleOf(e, player) == SpearTargets.Role.NONE) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, hook));
                if (d > SpearMotion.CHAIN_GROUP_RADIUS || !clearLine(level, player, start, SpearSkills.aimPoint(e, start))) continue;
                cands.add(e);
                dists.add(d);
            }
            if (cands.isEmpty()) return;
            int[] tiers = new int[cands.size()];
            double[] distances = new double[cands.size()];
            for (int i = 0; i < tiers.length; i++) {
                tiers[i] = SpearTargets.firstTier(cands.get(i), player) ? 1 : 2;
                distances[i] = dists.get(i);
            }
            boolean toHolder = plan.state() == State.PULL;
            if (!toHolder) cast.deferControl(true);                              // an extra is rooted only once it has been brought in
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_CHAIN, player);
            List<Integer> moved = new ArrayList<>();
            int picked = 0;
            for (int i : SpearMotion.volleyOrder(tiers, distances)) {
                if (picked >= SpearMotion.CHAIN_GROUP_MAX) break;
                picked++;
                LivingEntity e = cands.get(i);
                SpearTargets.Role role = SpearTargets.roleOf(e, player);
                Vec3 centre = e.getBoundingBox().getCenter();
                Vec3 before = e.getDeltaMovement();
                float base = SpearMotion.CHAIN_DAMAGE * SpearTargets.damageScale(e);
                boolean did = SpearSkills.hurt(e, source, ElementHooks.amount(cast, e, role, base));
                ElementHooks.afterHit(cast, e, role, ElementTable.Site.CHAIN, base, did, 0.0);
                if (!did) continue;
                groupHurt++;
                SpearSkills.hitFx(level, centre, Ability.CHAIN.accent());
                e.setDeltaMovement(before);
                if (role == SpearTargets.Role.PULL && e.isAlive()) {
                    extras.add(new Extra(e, e.position(), toHolder ? null : hook));
                    moved.add(e.getId());
                    groupMoved++;
                }
            }
            if (!toHolder) cast.deferControl(false);
            if (moved.isEmpty()) return;
            int[] ids = new int[moved.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = moved.get(i);
            WakingNet.sendSpearFxSpan(level, new SpearFx(SpearFx.CHAIN_GROUP, player.getId(), hook, player.getEyePosition(), ids, new int[] {t},
                    level.random.nextLong()), hook, player.getEyePosition(), cast.mask(), cast.over());
        }

        /** One tick of the extras' pull: the same speed cap and timeline as the primary's pull, until each is near, has used its ticks, or the chain ended. */
        private void extrasStep(int t) {
            int th = plan.hookTick();
            for (Extra x : List.copyOf(extras)) {
                LivingEntity e = x.e;
                if (!e.isAlive() || e.isRemoved() || e.level() != level) {
                    extras.remove(x);
                    continue;
                }
                boolean isPlayer = e instanceof Player;
                // to the holder as the primary is, or along the ground to the hook's column (not up to the hook's height: nothing is lifted off the floor)
                Vec3 point = x.to == null ? SpearMotion.pullPoint(player.position(), e.position()) : new Vec3(x.to.x, e.getY(), x.to.z);
                boolean done = x.pulled >= pullTicks || t - th >= pullTicks || e.position().distanceTo(point) <= SpearMotion.PULL_DONE
                        || (isPlayer && e.position().distanceTo(x.from) >= SpearMotion.PLAYER_PULL_MAX);
                if (done) {
                    finishExtra(x);
                    extras.remove(x);
                    continue;
                }
                double resist = Mth.clamp(e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0, 1.0);
                Vec3 v = SpearMotion.pullVelocity(e.position(), point, resist, pullCap);
                if (isPlayer) v = v.scale(SpearMotion.PLAYER_PULL_SCALE);
                e.setDeltaMovement(v);
                e.hurtMarked = true;
                x.pulled++;
            }
            // a pull whose primary was not pulled (a blocked or lethal hit) held the chain only for its group: let go once the group is in
            if (extras.isEmpty() && !pulling && plan.state() == State.PULL) end(t);
        }

        private void finishExtra(Extra x) {
            LivingEntity e = x.e;
            if (!e.isAlive()) return;
            boolean rooted = ElementHooks.applyControl(cast, e, SpearTargets.Role.PULL, ElementTable.Site.CHAIN, 0.0);
            if (!rooted) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SpearMotion.PULL_SLOW_TICKS, 1));
        }

        /** The chain is let go: every extra still on it gets its control and slowness now. */
        private void finishExtras() {
            for (Extra x : extras) finishExtra(x);
            extras.clear();
        }

        /** The state is over: the chain is let go, and the fall protection runs 40 ticks more. */
        private void end(int t) {
            if (endTick >= 0) return;
            endTick = t;
            finishExtras();
            Vec3 at = player.getEyePosition();
            level.playSound(null, at.x, at.y, at.z, WakingSounds.SPEAR_CHAIN_RELEASE.get(), SoundSource.PLAYERS, 0.9F, 1.0F);
            ElementHooks.finish(cast, level, at);
            WakingNet.sendSpearFx(level, new SpearFx(SpearFx.CHAIN_END, player.getId(), at, plan.hook(), cast.ids(), cast.ticks(), level.random.nextLong()), cast.mask(), cast.over());
        }
    }
}
