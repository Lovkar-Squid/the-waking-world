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
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Sky Slam (plan 2 section 4.5). The holder's own client moves him ({@link SpearMotion#slamVelocity}): up 0.55 a tick for 12
 * ticks, a hang of 4, then straight down at 2.2 until the ground or water, or tick 46. This is the server's side of it: it
 * refuses a slam with no ground within 40 blocks below (or in water or lava, riding, gliding or flying), watches the holder from
 * tick 17 on for the ground, and at the impact hurts everything within 6 blocks of the holder's box distance
 * ({@code 14 - 7 x d/6}, plus a bonus for a high leap), throws it outward and slows it. Colossi and the like only take the
 * damage. There is no fall damage from the release until 40 ticks after the impact.
 *
 * <p>Overcharged (the Void Sigil, held past full charge; round 3 plan 3.7): radius 9 (4.5 in water), {@code 18 - 9 x d/9} plus the bonus
 * ({@link SpearMotion#slamDamageOver}) and the knockback x1.2. The impact's effect carries the overcharge bit and its radius, from which the
 * clients know whether it was a water slam ({@link SpearMotion#slamWater}).</p>
 */
public final class Slam {
    private Slam() {
    }

    /**
     * True when there is ground (a collision shape or a fluid, which can be landed in) within 40 blocks below the holder's feet,
     * looked for in five columns of his box. A chunk that is not loaded counts as nothing: the scan never loads one.
     */
    public static boolean groundBelow(Level level, Player player) {
        AABB box = player.getBoundingBox();
        double[] xs = {player.getX(), box.minX + 0.05, box.maxX - 0.05, box.minX + 0.05, box.maxX - 0.05};
        double[] zs = {player.getZ(), box.minZ + 0.05, box.minZ + 0.05, box.maxZ - 0.05, box.maxZ - 0.05};
        int first = (int) Math.ceil(box.minY - 1.0E-4) - 1;                  // standing: the block under the feet
        for (int i = 0; i < xs.length; i++) {
            for (int k = 0; k <= SpearMotion.SLAM_GROUND_SCAN; k++) {
                BlockPos pos = BlockPos.containing(xs[i], first - k, zs[i]);
                if (!level.isLoaded(pos)) break;
                BlockState state = level.getBlockState(pos);
                if (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty()) return true;
            }
        }
        return false;
    }

    /** True when the holder's feet are in the fluid of that tag (water or lava) - read from the blocks, so it holds for a player who does not tick. */
    public static boolean inFluid(Level level, Player player, TagKey<Fluid> tag) {
        AABB box = player.getBoundingBox().deflate(0.001);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            FluidState fluid = level.getFluidState(pos);
            if (fluid.is(tag) && pos.getY() + fluid.getHeight(level, pos) >= box.minY) return true;
        }
        return false;
    }

    public static boolean inWater(Level level, Player player) {
        return inFluid(level, player, FluidTags.WATER);
    }

    public static boolean inLava(Level level, Player player) {
        return inFluid(level, player, FluidTags.LAVA);
    }

    /** Starts a slam on the server: the effect for everyone near and the timeline. The cooldown is the caller's. */
    public static Run start(ServerLevel level, ServerPlayer player) {
        return start(level, player, ElementHooks.resolve(player, player.getMainHandItem(), Ability.SLAM));
    }

    /** {@link #start(ServerLevel, ServerPlayer)} for a use that has already read its elements ({@link ElementHooks#resolve}). */
    public static Run start(ServerLevel level, ServerPlayer player, ElementHooks.Cast cast) {
        long now = TitanSpears.now(level.getServer());
        Run run = new Run(player, level, now, cast);
        WakingNet.sendSpearFx(level, SpearFx.of(SpearFx.SLAM_START, player.getId(), player.position(), player.getLookAngle(), level.random.nextLong()), cast.mask(), cast.over());
        SpearSkills.add(run);
        return run;
    }

    /** The server's timeline of one slam. */
    public static final class Run extends Skill {
        private double apexY;
        private double landY;
        private int endTick = -1;
        private boolean impacted;
        private int hurtCount;
        private final ElementHooks.Cast cast;

        Run(ServerPlayer player, ServerLevel level, long t0, ElementHooks.Cast cast) {
            super(player, level, t0);
            this.cast = cast;
            this.apexY = player.getY();
            this.landY = player.getY();
        }

        @Override
        public String name() {
            return "slam";
        }

        /** The elements this slam carries (test seam). */
        public ElementHooks.Cast cast() {
            return cast;
        }

        @Override
        public boolean moving() {
            return endTick < 0;
        }

        /** True once the impact happened (test seam). */
        public boolean impacted() {
            return impacted;
        }

        /** The tick the slam ended - the impact, or the end of the dive without one - or -1 (test seam). */
        public int endedAt() {
            return endTick;
        }

        public double apexY() {
            return apexY;
        }

        /** How many targets the impact hurt (test seam). */
        public int hurtCount() {
            return hurtCount;
        }

        /** No fall damage from the release until 40 ticks after the impact (a cut slam: until its holder lands, plan 3.3). */
        @Override
        public boolean noFall(long now) {
            if (wasCut()) return cutNoFall(now);
            return endTick < 0 || now - t0 <= endTick + SpearMotion.SLAM_NO_FALL_AFTER;
        }

        /** A combo release of a moving ability cuts the slam: no dive and no impact (SLAM_IMPACT is never sent); the leap just ends. */
        @Override
        protected void onCut(int t) {
            endTick = t;
        }

        @Override
        protected void at(int t) {
            if (endTick >= 0) return;
            apexY = Math.max(apexY, player.getY());
            if (t == 1) {
                level.playSound(null, player.getX(), player.getY(), player.getZ(), WakingSounds.SPEAR_SLAM_LIFT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            }
            if (t < SpearMotion.SLAM_DIVE_START) return;
            boolean water = inWater(level, player);
            if (player.onGround() || water || inLava(level, player)) {
                impact(t, water);
            } else if (t >= SpearMotion.SLAM_DIVE_END) {
                endTick = t;                                                       // the dive ran out without ground: nothing lands
                SpearSkills.abort(player);
            }
        }

        @Override
        protected boolean over(int t) {
            if (wasCut()) return cutOver(t);
            return (endTick >= 0 && t > endTick + SpearMotion.SLAM_NO_FALL_AFTER) || t > SpearMotion.SLAM_DIVE_END + SpearMotion.SLAM_NO_FALL_AFTER + SpearMotion.STATE_GRACE;
        }

        private void impact(int t, boolean water) {
            endTick = t;
            impacted = true;
            Vec3 at = player.position();
            landY = at.y;
            boolean over = cast.over();
            double radius = SpearMotion.slamRadius(water, over);
            int bonus = SpearMotion.slamBonus(apexY, landY);
            player.resetFallDistance();
            level.playSound(null, at.x, at.y, at.z, WakingSounds.SPEAR_SLAM_IMPACT.get(), SoundSource.PLAYERS, 1.0F, 1.0F);
            level.playSound(null, at.x, at.y, at.z, WakingSounds.SPEAR_BURST.get(), SoundSource.PLAYERS, 0.6F, 0.8F);
            DamageSource source = SpearSkills.source(level, SpearDamage.VOID_SLAM, player);
            AABB area = new AABB(at, at).inflate(radius + 0.5);
            for (LivingEntity e : SpearSkills.parentsIn(level, player, area)) {
                SpearTargets.Role role = SpearTargets.roleOf(e, player);
                if (role == SpearTargets.Role.NONE) continue;
                double d = Double.MAX_VALUE;
                for (AABB box : SpearSkills.hitBoxes(e)) d = Math.min(d, SpearMotion.distanceToBox(box, at));
                if (d > radius) continue;
                Vec3 centre = e.getBoundingBox().getCenter();
                Vec3 before = e.getDeltaMovement();
                float base = SpearMotion.slamDamage(d, bonus, over) * SpearTargets.damageScale(e);
                boolean did = SpearSkills.hurt(e, source, ElementHooks.amount(cast, e, role, base));
                if (did) {
                    hurtCount++;
                    e.setDeltaMovement(before);                                  // hurt() knocked it back its own way; the slam throws it outward, and the bosses are not moved
                    if (role != SpearTargets.Role.BURST_ONLY && e.isAlive()) {
                        Vec3 out = new Vec3(centre.x - at.x, 0.0, centre.z - at.z);
                        if (out.lengthSqr() < 1.0E-6) {
                            double a = (e.getId() % 8) * (Math.PI / 4.0);        // right under the impact: a direction by the entity's id
                            out = new Vec3(Math.cos(a), 0.0, Math.sin(a));
                        }
                        out = out.normalize().scale(SpearMotion.slamKnockback(d, over));
                        SpearSkills.push(e, new Vec3(out.x, SpearMotion.SLAM_UP, out.z));
                        e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SpearMotion.SLAM_SLOW_TICKS, 1));
                    }
                    SpearSkills.hitFx(level, centre, Ability.SLAM.accent());
                }
                ElementHooks.afterHit(cast, e, role, ElementTable.Site.SLAM, base, did, d);
            }
            // Sea's band, the allies' Regeneration and Sand's Speed; then the one packet, now that every status the impact landed is known
            ElementHooks.slamBand(cast, level, at, radius, SpearMotion.slamDamage(radius, bonus, over));
            ElementHooks.finish(cast, level, at);
            WakingNet.sendSpearFx(level, new SpearFx(SpearFx.SLAM_IMPACT, player.getId(), at, new Vec3(radius, bonus, apexY - landY),
                    cast.ids(), cast.ticks(), level.random.nextLong()), cast.mask(), over);
        }
    }
}
