package me.lovkar.wakingworld.titanspear;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The numbers and the geometry of Void Dash, Shard Volley, Void Chain and Sky Slam (plan 2 sections 4.2 to 4.5), as pure
 * functions with no world in them: the server runs this timeline for damage, fall protection and cleanup, and the holder's client runs the very same
 * one to move the player (plan 2.4: "predicted like vanilla's Riptide"). Everything here is tested without a game
 * (HeadlessCheck); the damage paths that use it are tested by the {@code spearskills} probe.
 */
public final class SpearMotion {
    private SpearMotion() {
    }

    // ---- Void Dash ----------------------------------------------------------------------------------------------

    /** The plan: how far the dash is meant to go, in blocks, before the world clips it. */
    public static final double DASH_RANGE = 8.0;
    /** Blocks per tick on ticks 1-5. */
    public static final double DASH_SPEED = 1.6;
    /** The ticks the dash itself runs. */
    public static final int DASH_TICKS = 5;
    /** What is left on tick 6 of an unclipped plan: a short coast out of the dash. */
    public static final double DASH_EXIT_SPEED = 0.3;
    /** The sweep of the clip: the player's box is moved along the plan in steps this long. */
    public static final double CLIP_STEP = 0.25;
    /** How far the box may climb to get over a step on the plan (a player's own step height). */
    public static final double CLIP_LIFT = 0.6;
    /** A plan shorter than this (a wall right in front) is refused: it would only spend the cooldown. */
    public static final double MIN_DASH = 1.0;
    /** The pitch of the look is clamped to this many degrees either way: a dash never dives or climbs steeply. */
    public static final float PITCH_LIMIT = 30.0F;
    /** An entity within this many blocks of the path takes the hit as the plan passes it. */
    public static final double DASH_HIT_RADIUS = 1.2;
    public static final float DASH_DAMAGE = 8.0F;
    /** What the passing dash does to a mob it hurts: this far sideways (away from the path) and this far up. */
    public static final double DASH_SIDEWAYS = 0.4, DASH_UP = 0.2;
    /** The rift behind the dasher snaps shut this many ticks after the release. */
    public static final int SNAP_TICK = 20;
    public static final float SNAP_DAMAGE = 4.0F;
    /** The snap reaches this far from the start point, and tugs this hard (blocks a tick) towards it. */
    public static final double SNAP_RADIUS = 2.5, SNAP_TUG = 0.3;
    /** There is no fall damage until this tick after the release (the player may land anywhere after a dash). */
    public static final int NO_FALL_UNTIL = 26;
    /** A state older than this many ticks past the plan's end is dropped whatever it is waiting for. */
    public static final int STATE_GRACE = 60;

    /** The look pitch a dash uses: the real one, clamped to {@link #PITCH_LIMIT}. */
    public static float clampPitch(float pitch) {
        return Mth.clamp(pitch, -PITCH_LIMIT, PITCH_LIMIT);
    }

    /** The unit vector of a look (yaw and pitch in degrees, as the game has them), with the pitch clamped for a dash. */
    public static Vec3 dashDirection(float yaw, float pitch) {
        float p = clampPitch(pitch) * (Mth.PI / 180.0F);
        float y = -yaw * (Mth.PI / 180.0F);
        float cy = Mth.cos(y), sy = Mth.sin(y), cp = Mth.cos(p), sp = Mth.sin(p);
        return new Vec3(sy * cp, -sp, cy * cp);
    }

    /** How far along a plan of {@code length} blocks the dasher is at the end of tick {@code tick} (0 before the release). */
    public static double dashDistance(int tick, double length) {
        if (tick <= 0) return 0.0;
        return Math.min(Math.max(length, 0.0), DASH_SPEED * Math.min(tick, DASH_TICKS));
    }

    /** The speed in blocks per tick on tick {@code tick} (1-5: {@link #DASH_SPEED} until the plan is used up; 6: the coast). */
    public static double dashSpeed(int tick, double length) {
        if (tick < 1) return 0.0;
        if (tick <= DASH_TICKS) return dashDistance(tick, length) - dashDistance(tick - 1, length);
        if (tick == DASH_TICKS + 1) return length >= DASH_RANGE - 1.0E-9 ? DASH_EXIT_SPEED : 0.0;
        return 0.0;
    }

    /** The velocity the holder's client sets on tick {@code tick}: the plan's direction at that tick's speed. */
    public static Vec3 dashVelocity(Vec3 dir, int tick, double length) {
        return dir.scale(dashSpeed(tick, length));
    }

    /** The shortest distance from a segment to a box (0 when they touch), found by sampling the segment every 0.1 blocks. */
    public static double segmentBoxDistance(Vec3 from, Vec3 to, AABB box) {
        double length = from.distanceTo(to);
        int steps = Math.max(1, (int) Math.ceil(length / 0.1));
        double best = Double.MAX_VALUE;
        for (int i = 0; i <= steps; i++) {
            double d = distanceToBox(box, from.lerp(to, i / (double) steps));
            if (d < best) best = d;
        }
        return best;
    }

    /** The distance from a point to the nearest point of a box (0 when the point is inside it). */
    public static double distanceToBox(AABB box, Vec3 p) {
        double dx = Math.max(Math.max(box.minX - p.x, 0.0), p.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - p.y, 0.0), p.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - p.z, 0.0), p.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * The unit vector, flat, from the dash's path towards a point: the way a hit mob is pushed sideways. {@code dir} is the
     * path's direction, {@code from} a point on it. A point right on the path gets {@code fallback} (1 or -1) to the right.
     */
    public static Vec3 sideAway(Vec3 dir, Vec3 from, Vec3 point, int fallback) {
        Vec3 flat = new Vec3(dir.x, 0.0, dir.z);
        if (flat.lengthSqr() < 1.0E-9) flat = new Vec3(0.0, 0.0, 1.0);
        flat = flat.normalize();
        Vec3 right = new Vec3(-flat.z, 0.0, flat.x);
        double side = (point.x - from.x) * right.x + (point.z - from.z) * right.z;
        double sign = Math.abs(side) < 0.05 ? (fallback >= 0 ? 1.0 : -1.0) : Math.signum(side);
        return right.scale(sign);
    }

    // ---- Shard Volley -------------------------------------------------------------------------------------------

    /** Shards in a volley, and in the three waves they leave in. */
    public static final int SHARDS = 5;
    /** The volley picks its targets within this many blocks and this many degrees of the look. */
    public static final double VOLLEY_RANGE = 20.0, VOLLEY_CONE_DEGREES = 60.0;
    /** One target takes at most this many shards of one volley; the rest fizzle. */
    public static final int MAX_PER_TARGET = 3;
    /** The fan the two shards of a wave leave in, degrees either way. */
    public static final double FAN_DEGREES = 25.0;
    /** Blocks a tick a shard flies. */
    public static final double SHARD_SPEED = 1.6;
    /** A shard hurts only a target still alive and within this many blocks of the holder at its tick. */
    public static final double SHARD_LIVE_RANGE = 30.0;
    public static final float SHARD_DAMAGE = 4.0F;
    /** The push a shard gives a mob it hurts. */
    public static final double SHARD_KNOCKBACK = 0.15;
    /** With no target a shard flies this far straight and fizzles. */
    public static final double FIZZLE_RANGE = 16.0;

    /**
     * Which target each shard goes to: shard {@code s} -> target {@code s mod targets}, at most {@link #MAX_PER_TARGET} to one
     * (the extras are -1: they fizzle). With no target every shard is -1.
     */
    public static int[] assign(int shards, int targets) {
        int[] out = new int[Math.max(0, shards)];
        int[] taken = new int[Math.max(1, targets)];
        for (int s = 0; s < out.length; s++) {
            if (targets <= 0) {
                out[s] = -1;
                continue;
            }
            int t = s % targets;
            if (taken[t] >= MAX_PER_TARGET) {
                out[s] = -1;
            } else {
                taken[t]++;
                out[s] = t;
            }
        }
        return out;
    }

    /** The tick shard {@code s} leaves: shards 0-1 at 0, 2-3 at 4, 4 at 8. */
    public static int waveTick(int shard) {
        return 4 * (Math.max(0, shard) / 2);
    }

    /** The tick a shard lands: its wave + 2 + ceil(distance / 1.6). */
    public static int hitTick(int waveTick, double distance) {
        return waveTick + 2 + (int) Math.ceil(Math.max(0.0, distance) / SHARD_SPEED - 1.0E-9);
    }

    /** The angle in the fan shard {@code s} leaves at, degrees: -25 and +25 for a pair, 0 for the lone shard of the last wave. */
    public static double fanDegrees(int shard) {
        if (shard >= 4) return 0.0;
        return shard % 2 == 0 ? -FAN_DEGREES : FAN_DEGREES;
    }

    /** The angle shard {@code s} of an overcharged (ring) volley leaves at, degrees about the vertical: {@code 72 s}, five shards round the holder. */
    public static double ringDegrees(int shard) {
        return VOLLEY_RING_STEP_DEGREES * shard;
    }

    /** The angle between two vectors in degrees (180 when either has no length). */
    public static double angleDegrees(Vec3 a, Vec3 b) {
        double la = a.length(), lb = b.length();
        if (la < 1.0E-9 || lb < 1.0E-9) return 180.0;
        double cos = Mth.clamp(a.dot(b) / (la * lb), -1.0, 1.0);
        return Math.toDegrees(Math.acos(cos));
    }

    /** The direction {@code look} turned {@code degrees} about the vertical axis (positive: to the right when seen from above). */
    public static Vec3 turnedAboutY(Vec3 look, double degrees) {
        double r = Math.toRadians(degrees);
        double c = Math.cos(r), s = Math.sin(r);
        return new Vec3(look.x * c - look.z * s, look.y, look.x * s + look.z * c);
    }

    // ---- Void Chain ---------------------------------------------------------------------------------------------

    /** The chain's ray: this far from the eye, and the blocks a tick its head flies. */
    public static final double CHAIN_RANGE = 20.0, CHAIN_SPEED = 2.5;
    public static final float CHAIN_DAMAGE = 4.0F;
    /** A target with more health than this (or a boss) is not pulled: the holder is reeled to it instead. */
    public static final float CHAIN_PULL_MAX_HEALTH = 60.0F;
    /** The chain's pick radius: an entity's box is this much fatter for the ray. */
    public static final double CHAIN_PICK = 0.3;
    /** A pulled mob is brought to this many blocks before the holder, and the pull stops within {@link #PULL_DONE} of that point. */
    public static final double PULL_STOP = 2.0, PULL_DONE = 1.0;
    /** The pull's speed: {@code min(PULL_SPEED_CAP, distance x PULL_GAIN)} blocks a tick, up at most {@link #PULL_UP_CAP}. */
    public static final double PULL_SPEED_CAP = 1.1, PULL_GAIN = 0.5, PULL_UP_CAP = 0.6;
    /** The pull lasts this many ticks at most; the mob is then Slowness II for {@link #PULL_SLOW_TICKS}. */
    public static final int PULL_TICKS = 12, PULL_SLOW_TICKS = 30;
    /** A player is pulled at half strength and at most this far. */
    public static final double PLAYER_PULL_SCALE = 0.5, PLAYER_PULL_MAX = 3.0;
    /** The holder reeled to a heavy target stops this far from its box. */
    public static final double REEL_DISTANCE = 3.0;
    /** The grapple: blocks a tick, the longest it lasts, and how near the hook it ends. */
    public static final double GRAPPLE_SPEED = 1.2, GRAPPLE_END = 2.0;
    public static final int GRAPPLE_TICKS = 24;
    /** The server looks along the chain this often, and ends the grapple when the line is blocked. */
    public static final int GRAPPLE_LOS_EVERY = 4;
    /** At the end of a grapple or a reel the velocity is halved and, when the hook is above the eyes, given this hop. */
    public static final double GRAPPLE_EXIT_SCALE = 0.5, GRAPPLE_HOP = 0.25;
    /** A chain that hit nothing retracts in this many ticks. */
    public static final int MISS_RETRACT = 6;
    /** No fall damage until this many ticks after the chain's state ended. */
    public static final int CHAIN_NO_FALL_AFTER = 40;

    /** The tick the hook lands for a hit {@code distance} blocks out: {@code max(1, ceil(d / 2.5))}. */
    public static int chainHookTick(double distance) {
        return Math.max(1, (int) Math.ceil(Math.max(0.0, distance) / CHAIN_SPEED - 1.0E-9));
    }

    /**
     * The velocity of a pulled mob: from where it is towards {@code point} at {@code min(1.1, distance x 0.5)} blocks a tick,
     * less by its knockback resistance, and up by no more than 0.6.
     */
    public static Vec3 pullVelocity(Vec3 from, Vec3 point, double knockbackResistance) {
        Vec3 to = point.subtract(from);
        double d = to.length();
        if (d < 1.0E-6) return Vec3.ZERO;
        double speed = Math.min(PULL_SPEED_CAP, d * PULL_GAIN) * (1.0 - Mth.clamp(knockbackResistance, 0.0, 1.0));
        Vec3 v = to.scale(speed / d);
        return v.y > PULL_UP_CAP ? new Vec3(v.x, PULL_UP_CAP, v.z) : v;
    }

    /** The point {@link #PULL_STOP} blocks before the holder, on the way to the mob, at the holder's height. */
    public static Vec3 pullPoint(Vec3 holder, Vec3 mob) {
        Vec3 flat = new Vec3(mob.x - holder.x, 0.0, mob.z - holder.z);
        if (flat.lengthSqr() < 1.0E-9) return holder;
        Vec3 n = flat.normalize();
        return new Vec3(holder.x + n.x * PULL_STOP, holder.y, holder.z + n.z * PULL_STOP);
    }

    /** The holder's velocity while he grapples or is reeled: towards {@code to} at 1.2 blocks a tick, never past it. */
    public static Vec3 grappleVelocity(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double l = d.length();
        if (l < 1.0E-6) return Vec3.ZERO;
        return d.scale(Math.min(GRAPPLE_SPEED, l) / l);
    }

    /** What is left of the holder's velocity when a grapple or a reel ends: half of it, and a hop when the hook is above the eyes. */
    public static Vec3 grappleExit(Vec3 velocity, boolean hookAboveEyes) {
        Vec3 v = velocity.scale(GRAPPLE_EXIT_SCALE);
        return hookAboveEyes ? v.add(0.0, GRAPPLE_HOP, 0.0) : v;
    }

    // ---- Sky Slam -------------------------------------------------------------------------------------------------

    /** The ticks of the slam: the lift ends at 12, the hang at 16, the dive starts at 17 and is over at 46 at the latest. */
    public static final int SLAM_LIFT_END = 12, SLAM_HANG_END = 16, SLAM_DIVE_START = 17, SLAM_DIVE_END = 46;
    /** Up a tick in the lift, down a tick in the dive. */
    public static final double SLAM_LIFT_SPEED = 0.55, SLAM_DIVE_SPEED = 2.2;
    /** The horizontal velocity is multiplied by this in the lift and in the hang; in the dive it is the look's, at the third. */
    public static final double SLAM_LIFT_HORIZONTAL = 0.6, SLAM_HANG_HORIZONTAL = 0.5, SLAM_DIVE_HORIZONTAL = 0.4;
    /** No ground this far below (blocks) and the slam is refused. */
    public static final int SLAM_GROUND_SCAN = 40;
    /** The impact: its radius on land and in water, and the damage at box distance 0 and its drop over six blocks. */
    public static final double SLAM_RADIUS = 6.0, SLAM_WATER_RADIUS = 3.0, SLAM_REACH = 6.0;
    public static final float SLAM_DAMAGE = 14.0F, SLAM_DAMAGE_DROP = 7.0F;
    /** The fall bonus: one per 2 blocks of height beyond 6, at most 6. */
    public static final int SLAM_BONUS_MAX = 6;
    /** The knockback: {@code 1.1 x (1 - 0.5 x d/6)} out and 0.5 up; Slowness II for 40 ticks. */
    public static final double SLAM_KNOCKBACK = 1.1, SLAM_UP = 0.5;
    public static final int SLAM_SLOW_TICKS = 40;
    /** No fall damage from the release until this many ticks after the impact. */
    public static final int SLAM_NO_FALL_AFTER = 40;

    /**
     * The holder's velocity on tick {@code tick} of a slam (1 is the first tick after the release): up 0.55 with the horizontal
     * motion x 0.6 in the lift (1-12), still with it x 0.5 in the hang (13-16), then straight down 2.2 with the look's flat
     * direction at 0.4 in the dive (17 and on). {@code current} is what he has now; {@code look} his look vector.
     */
    public static Vec3 slamVelocity(int tick, Vec3 current, Vec3 look) {
        if (tick < 1) return current;
        if (tick <= SLAM_LIFT_END) return new Vec3(current.x * SLAM_LIFT_HORIZONTAL, SLAM_LIFT_SPEED, current.z * SLAM_LIFT_HORIZONTAL);
        if (tick <= SLAM_HANG_END) return new Vec3(current.x * SLAM_HANG_HORIZONTAL, 0.0, current.z * SLAM_HANG_HORIZONTAL);
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        double l = flat.length();
        Vec3 h = l < 1.0E-6 ? Vec3.ZERO : flat.scale(SLAM_DIVE_HORIZONTAL / l);
        return new Vec3(h.x, -SLAM_DIVE_SPEED, h.z);
    }

    /** The impact radius: 6 blocks, 3 in water. */
    public static double slamRadius(boolean water) {
        return water ? SLAM_WATER_RADIUS : SLAM_RADIUS;
    }

    /** The fall bonus: {@code min(6, floor(max(0, apex - land - 6) / 2))}. */
    public static int slamBonus(double apexY, double landY) {
        return Math.min(SLAM_BONUS_MAX, (int) Math.floor(Math.max(0.0, apexY - landY - 6.0) / 2.0));
    }

    /** The damage at box distance {@code d}: {@code 14 - 7 x d/6} plus the fall bonus. */
    public static float slamDamage(double d, int bonus) {
        return (float) (SLAM_DAMAGE - SLAM_DAMAGE_DROP * Mth.clamp(d, 0.0, SLAM_REACH) / SLAM_REACH) + bonus;
    }

    /** The push away from the impact at box distance {@code d}: {@code 1.1 x (1 - 0.5 x d/6)}. */
    public static double slamKnockback(double d) {
        return SLAM_KNOCKBACK * (1.0 - 0.5 * Mth.clamp(d, 0.0, SLAM_REACH) / SLAM_REACH);
    }

    // ---- Round 3, R3e: the Void Sigil's overcharge (plan 3 section 2 "Overcharge numbers", 3.7) ---------------------------------
    //
    // Only at full charge (f = 1), past it by spearOverchargeTicks, with the Void Sigil bound: the numbers below are the stronger versions.

    /** The overcharged Slam: radius 9 on land and 4.5 in water, {@code 18 - 9 d/9} plus the fall bonus, the knockback x1.2. */
    public static final double SLAM_RADIUS_OVER = 9.0, SLAM_WATER_RADIUS_OVER = 4.5, SLAM_REACH_OVER = 9.0, SLAM_KNOCKBACK_OVER_SCALE = 1.2;
    public static final float SLAM_DAMAGE_OVER = 18.0F, SLAM_DAMAGE_DROP_OVER = 9.0F;

    /** The overcharged Dash has no snap: a small rift stays at the start point, pulling from tick 4 to 39 and bursting at tick 40. */
    public static final int DASH_RIFT_FROM = 4, DASH_RIFT_BURST_TICK = 40;
    public static final double DASH_RIFT_PULL_RADIUS = 6.0, DASH_RIFT_BLAST_RADIUS = 4.5;
    public static final float DASH_RIFT_BURST_DAMAGE = 12.0F;

    /** The overcharged Chain takes up to this many more targets within {@link #CHAIN_GROUP_RADIUS} blocks of the hook. */
    public static final int CHAIN_GROUP_MAX = 4;
    public static final double CHAIN_GROUP_RADIUS = 4.0;

    /** The overcharged Volley fires in a ring: this many shards, {@code 360 / 5} = 72 degrees apart in yaw round the holder. */
    public static final double VOLLEY_RING_STEP_DEGREES = 72.0;

    /** The impact radius: 6 blocks, 3 in water; overcharged 9 and 4.5. */
    public static double slamRadius(boolean water, boolean over) {
        return over ? (water ? SLAM_WATER_RADIUS_OVER : SLAM_RADIUS_OVER) : slamRadius(water);
    }

    /** The overcharged damage at box distance {@code d}: {@code 18 - 9 x d/9} plus the fall bonus. */
    public static float slamDamageOver(double d, int bonus) {
        return (float) (SLAM_DAMAGE_OVER - SLAM_DAMAGE_DROP_OVER * Mth.clamp(d, 0.0, SLAM_REACH_OVER) / SLAM_REACH_OVER) + bonus;
    }

    /** The damage of a slam at box distance {@code d}: the normal curve or the overcharged one. */
    public static float slamDamage(double d, int bonus, boolean over) {
        return over ? slamDamageOver(d, bonus) : slamDamage(d, bonus);
    }

    /** The push away from an overcharged impact at box distance {@code d}: the normal one over the 9-block reach, x1.2. */
    public static double slamKnockbackOver(double d) {
        return SLAM_KNOCKBACK_OVER_SCALE * SLAM_KNOCKBACK * (1.0 - 0.5 * Mth.clamp(d, 0.0, SLAM_REACH_OVER) / SLAM_REACH_OVER);
    }

    public static double slamKnockback(double d, boolean over) {
        return over ? slamKnockbackOver(d) : slamKnockback(d);
    }

    /**
     * Whether a SLAM_IMPACT of radius {@code radius} was a slam in water. A normal one: a radius under 4.5 (the old rule: 3 in water, 6 on land).
     * An overcharged one: exactly the overcharged water radius, 4.5, which that rule would take for land and draw fissures for (9 is land). The
     * impact's own radius and its overcharge bit say it; the packet's lists carry the statuses and have no room for a flag.
     */
    public static boolean slamWater(double radius, boolean over) {
        return over ? Math.abs(radius - SLAM_WATER_RADIUS_OVER) < 0.01 : radius < 4.5;
    }

    // ---- Round 3: the charge scales the abilities (plan 3 sections 2 and 3.1) ------------------------------------------------
    //
    // f is the charge fraction, 0 at the ability's minimum charge and 1 at full charge ({@link SpearCharge#fraction}); lerp(a, b, f)
    // runs from today's number (f = 0: exactly the round-2 constant above) to the full-charge one. Everything here is pure.

    /** The dash's speed at full charge, blocks a tick. */
    public static final double DASH_SPEED_FULL = 4.0;
    /** A fall-protected dash that never touched down is protected for at most this many ticks after its motion ended. */
    public static final int NO_FALL_CAP = 120;
    /** After a landing the fall protection lasts this many ticks more. */
    public static final int NO_FALL_AFTER_LANDING = 2;

    /** The chain's head, pull and grapple at full charge: head speed, pull speed cap, pull ticks, grapple speed, grapple ticks. */
    public static final double CHAIN_SPEED_FULL = 4.0, PULL_SPEED_CAP_FULL = 2.0, GRAPPLE_SPEED_FULL = 2.0;
    public static final int PULL_TICKS_FULL = 34, GRAPPLE_TICKS_FULL = 36;
    /** The chain's ray is looked along and clipped in segments of this many blocks, and ends at the first one that is not alive. */
    public static final double CHAIN_SEGMENT = 16.0;

    /** A volley starts every this many ticks. */
    public static final int VOLLEY_GAP = 12;
    /** The shards' speed at full charge. */
    public static final double SHARD_SPEED_FULL = 3.2;
    /** A volley's shard lives this many times the volley's range. */
    public static final double SHARD_LIVE_FACTOR = 1.5;
    /** The volley's line-of-sight test runs on at most this many candidates, in priority order. */
    public static final int LOS_CHECKS = 24;

    /** The thrown spear's speed at full charge, its f = 0 path in blocks, and how far a level f = 0 throw lands on flat ground. */
    public static final double RIFT_SPEED_FULL = 4.0, RIFT_PATH_BASE = 65.0, RIFT_LAND_BASE = 20.2;
    /** The gravity of the spear at f = 0, the bisection's lowest gravity, and the height of the eye above the ground it solves from. */
    public static final double RIFT_GRAVITY = 0.05, RIFT_GRAVITY_MIN = 0.0005, RIFT_THROW_HEIGHT = 1.52;
    /** The thrown spear's drag per tick. */
    public static final double RIFT_DRAG = 0.99;

    public static double lerp(double a, double b, float f) {
        return a + (b - a) * f;
    }

    // -- Void Dash

    /** The blocks the dash is meant to go at charge {@code f}: 8 at f = 0, {@code full} at f = 1. */
    public static double dashRange(float f, double full) {
        return lerp(DASH_RANGE, full, f);
    }

    /** The dash's speed at charge {@code f}: 1.6 at f = 0, 4.0 at f = 1. */
    public static double dashSpeed(float f) {
        return lerp(DASH_SPEED, DASH_SPEED_FULL, f);
    }

    /** The ticks the dash runs: {@code ceil(range / speed)} (5 at f = 0, 10 at full charge). */
    public static int dashTicks(double range, double speed) {
        return Math.max(1, (int) Math.ceil(Math.max(0.0, range) / Math.max(1.0E-6, speed) - 1.0E-9));
    }

    /** How far along a plan of {@code length} blocks the dasher is at the end of tick {@code tick}, going {@code speed} a tick for {@code ticks} ticks. */
    public static double dashDistance(int tick, double length, double speed, int ticks) {
        if (tick <= 0) return 0.0;
        return Math.min(Math.max(length, 0.0), speed * Math.min(tick, ticks));
    }

    /**
     * The speed on tick {@code tick}: the plan's own until it is used up, then (tick {@code ticks + 1}) the 0.3 coast, only for a plan that
     * reached its whole {@code range} (a wall's clip is not coasted out of).
     */
    public static double dashSpeed(int tick, double length, double range, double speed, int ticks) {
        if (tick < 1) return 0.0;
        if (tick <= ticks) return dashDistance(tick, length, speed, ticks) - dashDistance(tick - 1, length, speed, ticks);
        if (tick == ticks + 1) return length >= range - 1.0E-9 ? DASH_EXIT_SPEED : 0.0;
        return 0.0;
    }

    /** The velocity the holder's client sets on tick {@code tick} of a scaled dash. */
    public static Vec3 dashVelocity(Vec3 dir, int tick, double length, double range, double speed, int ticks) {
        return dir.scale(dashSpeed(tick, length, range, speed, ticks));
    }

    /**
     * Whether the dash's fall damage is cancelled on tick {@code t} after the release: until the first landing (a dash that climbed lands long
     * after its motion ended), at most {@link #NO_FALL_CAP} ticks after {@code motionEnd}; after a landing ({@code landedAt >= 0}) two ticks more.
     */
    public static boolean noFall(int t, int motionEnd, int landedAt) {
        if (landedAt < 0) return t <= motionEnd + NO_FALL_CAP;
        return t <= landedAt + NO_FALL_AFTER_LANDING;
    }

    // -- the vanilla floating counter (anti-cheat)

    /** Vanilla's floating check counts a move packet whose dy is at least this (and that is airborne, with no block around). */
    public static final double FLOAT_DY = -0.03125;
    /** From this count on a spear mode sags at its first tick that is not rising; at {@link #SAG_FORCE} whatever the plan. Vanilla kicks above 80. */
    public static final int SAG_SOFT = 60, SAG_FORCE = 76;
    /** The y velocity a sag sets (below {@link #FLOAT_DY}, so it resets the counter), and the planned y velocity that counts as rising. */
    public static final double SAG_VELOCITY = -0.0625, SAG_RISING = 0.1;

    /** The next counter value and whether the next tick's y velocity is set to {@link #SAG_VELOCITY}. */
    public record Sag(int count, boolean sag) {
    }

    /**
     * Mirrors vanilla's floating counter ({@code aboveGroundTickCount}): a tick that is airborne with {@code dy >= -0.03125} counts, a tick
     * on the ground or with a lower dy resets it. While a spear mode (or its fall-protection tail) is active ({@code spearActive}) the next
     * tick sags - its y velocity becomes -0.0625 - from a count of 60 at the first tick whose planned y velocity ({@code plannedVy}) is
     * below 0.1, and from 76 whatever the plan. The server never sets the holder's velocity: the holder's own client does.
     */
    public static Sag sagCounter(int count, boolean airborne, double dy, double plannedVy, boolean spearActive) {
        int next = airborne && dy >= FLOAT_DY ? count + 1 : 0;
        boolean sag = spearActive && airborne && (next >= SAG_FORCE || (next >= SAG_SOFT && plannedVy < SAG_RISING));
        return new Sag(next, sag);
    }

    // -- Void Chain

    /** The ray's length at charge {@code f}: 20 at f = 0, {@code full} (64) at f = 1. */
    public static double chainRange(float f, double full) {
        return lerp(CHAIN_RANGE, full, f);
    }

    public static double chainSpeed(float f) {
        return lerp(CHAIN_SPEED, CHAIN_SPEED_FULL, f);
    }

    /** The tick the hook lands for a hit {@code distance} blocks out when the head flies {@code speed} a tick. */
    public static int chainHookTick(double distance, double speed) {
        return Math.max(1, (int) Math.ceil(Math.max(0.0, distance) / Math.max(1.0E-6, speed) - 1.0E-9));
    }

    public static double pullSpeedCap(float f) {
        return lerp(PULL_SPEED_CAP, PULL_SPEED_CAP_FULL, f);
    }

    public static int pullTicks(float f) {
        return (int) Math.round(lerp(PULL_TICKS, PULL_TICKS_FULL, f));
    }

    public static double grappleSpeed(float f) {
        return lerp(GRAPPLE_SPEED, GRAPPLE_SPEED_FULL, f);
    }

    public static int grappleTicks(float f) {
        return (int) Math.round(lerp(GRAPPLE_TICKS, GRAPPLE_TICKS_FULL, f));
    }

    /** {@link #pullVelocity(Vec3, Vec3, double)} with the speed cap of the charge. */
    public static Vec3 pullVelocity(Vec3 from, Vec3 point, double knockbackResistance, double cap) {
        Vec3 to = point.subtract(from);
        double d = to.length();
        if (d < 1.0E-6) return Vec3.ZERO;
        double speed = Math.min(cap, d * PULL_GAIN) * (1.0 - Mth.clamp(knockbackResistance, 0.0, 1.0));
        Vec3 v = to.scale(speed / d);
        return v.y > PULL_UP_CAP ? new Vec3(v.x, PULL_UP_CAP, v.z) : v;
    }

    /** {@link #grappleVelocity(Vec3, Vec3)} at the charge's speed. */
    public static Vec3 grappleVelocity(Vec3 from, Vec3 to, double speed) {
        Vec3 d = to.subtract(from);
        double l = d.length();
        if (l < 1.0E-6) return Vec3.ZERO;
        return d.scale(Math.min(speed, l) / l);
    }

    // -- Shard Volley

    /** How many volleys a charge fires: {@code 1 + floor((full - 1) f)} (1 at f = 0, {@code full} at f = 1). */
    public static int volleys(float f, int full) {
        return 1 + (int) Math.floor(Math.max(0, full - 1) * Math.max(0.0F, Math.min(1.0F, f)) + 1.0E-6);
    }

    /** The tick volley {@code v} (0-based) starts. */
    public static int volleyStart(int v) {
        return VOLLEY_GAP * Math.max(0, v);
    }

    /** The volley's reach: 20 at f = 0, {@code full} (60) at f = 1. */
    public static double volleyRange(float f, double full) {
        return lerp(VOLLEY_RANGE, full, f);
    }

    /** How far a shard lives: {@link #SHARD_LIVE_FACTOR} times the volley's range (30 at f = 0). */
    public static double shardLiveRange(double volleyRange) {
        return volleyRange * SHARD_LIVE_FACTOR;
    }

    public static double shardSpeed(float f) {
        return lerp(SHARD_SPEED, SHARD_SPEED_FULL, f);
    }

    /** The tick a shard lands when it flies {@code speed} a tick: its wave + 2 + ceil(distance / speed). */
    public static int hitTick(int waveTick, double distance, double speed) {
        return waveTick + 2 + (int) Math.ceil(Math.max(0.0, distance) / Math.max(1.0E-6, speed) - 1.0E-9);
    }

    /**
     * The order a volley looks at its candidates in: by {@code tiers} (0 the entity under the crosshair, 1 something after the holder, 2
     * anything else the spear may hit), then by {@code distances}, nearest first. Returns the indices; equal ones keep their place.
     */
    public static int[] volleyOrder(int[] tiers, double[] distances) {
        Integer[] idx = new Integer[tiers.length];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (x, y) -> {
            int c = Integer.compare(tiers[x], tiers[y]);
            return c != 0 ? c : Double.compare(distances[x], distances[y]);
        });
        int[] out = new int[idx.length];
        for (int i = 0; i < out.length; i++) out[i] = idx[i];
        return out;
    }

    /**
     * {@link #assign(int, int)} with a priority (round 3 plan 3.1, "the zombie before the sheep"): the first {@code priority} of the
     * {@code targets} (tiers 0 and 1 of {@link #volleyOrder}: the crosshair's and what is after the holder) share the shards first, shard
     * {@code s} -> {@code s mod priority}, at most {@link #MAX_PER_TARGET} to one; only the shards they cannot take go round the others in
     * the same way. With no priority target, or only priority targets, it is {@link #assign(int, int)} itself (round 2's spread).
     */
    public static int[] assign(int shards, int targets, int priority) {
        int p = Math.max(0, Math.min(priority, targets));
        if (p == 0 || p == targets) return assign(shards, targets);
        int[] out = assign(shards, p);
        int rest = targets - p, k = 0;
        int[] taken = new int[rest];
        for (int s = 0; s < out.length; s++) {
            if (out[s] >= 0) continue;
            int t = k++ % rest;
            if (taken[t] >= MAX_PER_TARGET) continue;
            taken[t]++;
            out[s] = p + t;
        }
        return out;
    }

    // -- the Rift Throw

    /** The thrown spear's speed at charge {@code f}: 2.5 at f = 0, 4.0 at f = 1. */
    public static double riftSpeed(float f) {
        return lerp(2.5, RIFT_SPEED_FULL, f);
    }

    /** The path the spear flies before it opens in mid air, in blocks: {@code max(65, lerp(65, full, f))}. */
    public static double riftPath(float f, double full) {
        return Math.max(RIFT_PATH_BASE, lerp(RIFT_PATH_BASE, full, f));
    }

    /** The ticks of flight whose path ({@code speed (1 - 0.99^n) / 0.01}) first reaches {@link #riftPath}: 30 at f = 0, 47 at 150 blocks. */
    public static int riftMaxFlight(float f, double full) {
        double speed = riftSpeed(f), path = riftPath(f, full);
        int n = 1;
        while (n < 1000 && speed * (1.0 - Math.pow(RIFT_DRAG, n)) / (1.0 - RIFT_DRAG) < path - 1.0E-9) n++;
        return n;
    }

    /**
     * How far a level throw from {@link #RIFT_THROW_HEIGHT} above flat ground lands with gravity {@code g}, in blocks, stepping as the
     * entity does (move, then drag, then gravity); the crossing of the ground is interpolated inside its tick.
     */
    public static double riftLanding(double speed, double g) {
        double x = 0.0, y = RIFT_THROW_HEIGHT, vx = speed, vy = 0.0;
        for (int i = 0; i < 2000; i++) {
            double nx = x + vx, ny = y + vy;
            if (ny <= 0.0) return x + vx * (y / (y - ny));
            x = nx;
            y = ny;
            vx *= RIFT_DRAG;
            vy = vy * RIFT_DRAG - g;
        }
        return x;
    }

    /**
     * The gravity of a thrown spear at charge {@code f}: exactly 0.05 at f = 0, else the gravity (bisected in 30 steps between 0.0005 and
     * 0.05) at which a level throw lands at {@code lerp(20.2, full, f)} blocks. About 0.0192 at f = 0.1, 0.00377 at 0.5, 0.00164 at 1.
     */
    public static double riftGravity(float f, double full) {
        if (f <= 0.0F) return RIFT_GRAVITY;
        double speed = riftSpeed(f), target = lerp(RIFT_LAND_BASE, full, f);
        double lo = RIFT_GRAVITY_MIN, hi = RIFT_GRAVITY;
        for (int i = 0; i < 30; i++) {
            double mid = (lo + hi) * 0.5;
            if (riftLanding(speed, mid) < target) hi = mid;               // lands too short: less gravity
            else lo = mid;
        }
        return (lo + hi) * 0.5;
    }

}
