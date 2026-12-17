package me.lovkar.wakingworld.titanspear;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The numbers and the geometry of Void Dash and Shard Volley (plan 2 sections 4.2 and 4.3), as pure functions with no world
 * in them: the server runs this timeline for damage, fall protection and cleanup, and the holder's client runs the very same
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
}
