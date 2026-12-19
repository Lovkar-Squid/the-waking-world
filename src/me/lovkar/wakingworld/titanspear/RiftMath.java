package me.lovkar.wakingworld.titanspear;

/**
 * The maths of a rift's pull and burst (round 3 plan 3.7), shared by the thrown spear's Rift Throw and the overcharged Void Dash's own
 * small rift. Pure: no Minecraft classes and no config, so the headless check runs every number.
 *
 * <p>A rift is a pull (a velocity added each tick to every target in its radius, capped) and a burst (damage and an outward push once).
 * The normal Rift Throw is pull radius 7, burst radius 5 for 14, pull cap 0.6, 50 ticks; the overcharged one (the Void Sigil's, held past
 * full charge) is pull radius 10, burst radius 8 for 18, cap 0.8, 60 ticks. The Dash's rift ({@link SpearMotion#DASH_RIFT_PULL_RADIUS} and
 * the {@code DASH_RIFT_*} numbers) uses the same formulas with its own radii.</p>
 */
public final class RiftMath {
    private RiftMath() {
    }

    /** The normal Rift Throw: the ticks from the impact to the burst, the pull and the burst radius, the burst's damage, the pull's cap. */
    public static final int RIFT_TICKS = 50;
    public static final double PULL_RADIUS = 7.0, BURST_RADIUS = 5.0, PULL_CAP = 0.6;
    public static final float BURST_DAMAGE = 14.0F;
    /** The overcharged Rift Throw (round 3 plan section 2, "Overcharge numbers"). */
    public static final int OVER_RIFT_TICKS = 60;
    public static final double OVER_PULL_RADIUS = 10.0, OVER_BURST_RADIUS = 8.0, OVER_PULL_CAP = 0.8;
    public static final float OVER_BURST_DAMAGE = 18.0F;
    /** A target this close to the centre is held (its velocity halved) instead of pulled. */
    public static final double HOLD_RADIUS = 1.2;
    /** The burst throws a hurt target this far up, whatever the radius. */
    public static final double BURST_UP = 0.45;

    /** Ticks from the impact to the burst. */
    public static int riftTicks(boolean over) {
        return over ? OVER_RIFT_TICKS : RIFT_TICKS;
    }

    public static double pullRadius(boolean over) {
        return over ? OVER_PULL_RADIUS : PULL_RADIUS;
    }

    public static double burstRadius(boolean over) {
        return over ? OVER_BURST_RADIUS : BURST_RADIUS;
    }

    public static float burstBase(boolean over) {
        return over ? OVER_BURST_DAMAGE : BURST_DAMAGE;
    }

    public static double pullCap(boolean over) {
        return over ? OVER_PULL_CAP : PULL_CAP;
    }

    /**
     * What a pull adds to a target's velocity each tick, towards the centre: {@code (0.06 + 0.10 (1 - d/R)) (1 - resist)}, half of it for a
     * player, never more than {@code cap}. {@code d} is the distance from the centre to the target's box, {@code R} the pull radius.
     */
    public static double pullStrength(double d, double radius, double resist, boolean isPlayer, double cap) {
        double s = (0.06 + 0.10 * (1.0 - d / radius)) * (1.0 - resist) * (isPlayer ? 0.5 : 1.0);
        return Math.min(s, cap);
    }

    /**
     * The factor (at most 1) that brings a horizontal velocity of {@code (vx, vz)} down to {@code cap}; 1 when it is under it. The pull keeps
     * the vertical part as it is.
     */
    public static double horizontalCap(double vx, double vz, double cap) {
        double h = Math.sqrt(vx * vx + vz * vz);
        return h > cap ? cap / h : 1.0;
    }

    /** The burst's damage at distance {@code d} of a burst of radius {@code radius}: {@code base} at the centre, half of it at the edge, never less. */
    public static double burstDamage(double d, double base, double radius) {
        return base * Math.max(0.5, 1.0 - 0.5 * d / radius);
    }

    /** The burst's outward push before the target's knockback resistance: {@code 1.3 (0.6 + 0.4 (1 - d/R))}, with {@link #BURST_UP} up. */
    public static double burstPush(double d, double radius) {
        return 1.3 * (0.6 + 0.4 * (1.0 - d / radius));
    }
}
