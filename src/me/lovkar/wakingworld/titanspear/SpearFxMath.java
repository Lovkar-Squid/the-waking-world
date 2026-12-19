package me.lovkar.wakingworld.titanspear;

import me.lovkar.wakingworld.entity.ThrownTitanSpear;

/**
 * The numbers of the spear's FX engine that do not need a client (plan 2 section 6.2, W8): which frame of a sheet is up, the
 * shape of a jittering bolt, the ripple's size, and the particle budget at a density. Pure functions of their arguments, so the
 * headless check can pin them and every client draws the same thing from the same packet.
 */
public final class SpearFxMath {
    private SpearFxMath() {
    }

    /** The rift tear's sheet: 8 frames in a row (open 0-2, hold 3-5 looping, close 6-7). */
    public static final int TEAR_FRAMES = 8;
    /** Ticks a closing frame (6, 7) stays up. */
    public static final int CLOSE_STEP = 2;
    /** Ticks a hold frame (3-5) stays up. */
    public static final int HOLD_STEP = 3;
    /** The dash's tear: ticks it takes to open. */
    public static final int DASH_OPEN_TICKS = 4;
    /** The bolt's segments (9 points), the most its middle points stray sideways, and the ticks one shape is held. */
    public static final int BOLT_SEGMENTS = 8;
    /** The most segments a bolt has: a charged dash's long one has about a segment a block up to this many (the ribbon draws at most 32 points). */
    public static final int BOLT_SEGMENTS_MAX = 24;
    public static final double BOLT_JITTER = 0.25;
    public static final int BOLT_STEP = 2;
    /** The burst's screen ripple: how long it runs, how far it gets (in screen heights) and how hard it pushes at first. */
    public static final int RIPPLE_TICKS = 10;
    public static final double RIPPLE_RADIUS = 0.6;
    public static final double RIPPLE_AMP = 0.012;

    /** The ripple shader's uniforms (resources/assets/wakingworld/shaders/core/spear_ripple.json declares the same names). */
    public static final String U_CENTER = "Center", U_RADIUS = "Radius", U_AMP = "Amp", U_ASPECT = "Aspect";
    public static final String[] RIPPLE_UNIFORMS = {U_CENTER, U_RADIUS, U_AMP, U_ASPECT};

    /** The texture range [from, to] of frame {@code frame} of a sheet of {@code frames} equal frames along one axis. */
    public static float[] frameU(int frame, int frames) {
        int n = Math.max(1, frames);
        int f = Math.floorMod(frame, n);
        return new float[]{f / (float) n, (f + 1) / (float) n};
    }

    /**
     * The tear frame of a thrown spear's rift at rift tick {@code rt}: 0-2 across the opening ({@link ThrownTitanSpear#OPEN_TICKS}),
     * 3-5 looping while it holds, then 6 and 7 from the burst ({@code riftTicks}: {@link ThrownTitanSpear#riftTicks}, 50, or 60 overcharged) on;
     * -1 once it has shut.
     */
    public static int riftTearFrame(int rt, int riftTicks) {
        int open = ThrownTitanSpear.OPEN_TICKS, burst = riftTicks;
        if (rt < 0) return 0;
        if (rt < open) return Math.min(2, rt * 3 / open);
        if (rt < burst) return 3 + ((rt - open) / HOLD_STEP) % 3;
        int closing = rt - burst;
        if (closing < CLOSE_STEP) return 6;
        if (closing < 2 * CLOSE_STEP) return 7;
        return -1;
    }

    /**
     * The tear frame of a dash's rift at {@code age} ticks: it opens over ticks 0-3, holds (3-5 looping), and snaps shut at the snap
     * ({@link SpearMotion#SNAP_TICK}): 6 there, 7 two ticks later; -1 once it has shut.
     */
    public static int dashTearFrame(int age) {
        return dashTearFrame(age, SpearMotion.SNAP_TICK);
    }

    /**
     * {@link #dashTearFrame(int)} with the tick the rift shuts at given: {@link SpearMotion#SNAP_TICK} for a dash, and for an overcharged
     * one {@link SpearMotion#DASH_RIFT_BURST_TICK}, where its small rift bursts.
     */
    public static int dashTearFrame(int age, int shutTick) {
        if (age < 0) return 0;
        if (age < DASH_OPEN_TICKS) return Math.min(3, age);
        if (age < shutTick) return 3 + ((age - DASH_OPEN_TICKS) / HOLD_STEP) % 3;
        int closing = age - shutTick;
        if (closing < CLOSE_STEP) return 6;
        if (closing < 2 * CLOSE_STEP) return 7;
        return -1;
    }

    /** The point at {@code u} (0..1) of the quadratic curve from {@code a} through control {@code c} to {@code b}, one coordinate. */
    public static double quadratic(double a, double c, double b, double u) {
        if (u <= 0.0) return a;
        if (u >= 1.0) return b;
        double v = 1.0 - u;
        return v * v * a + 2.0 * v * u * c + u * u * b;
    }

    /**
     * How far point {@code i} (0..{@link #BOLT_SEGMENTS}) of a bolt strays sideways at {@code age}: 0 at both ends, at most
     * {@link #BOLT_JITTER}, a new shape every {@link #BOLT_STEP} ticks, the same for the same seed on every client. Call it with
     * two different seeds for the two sideways axes.
     */
    public static double boltOffset(long seed, int age, int i) {
        return boltOffset(seed, age, i, BOLT_SEGMENTS);
    }

    /** {@link #boltOffset(long, int, int)} of a bolt with {@code segments} segments (a long bolt has more, see {@link #boltSegments}). */
    public static double boltOffset(long seed, int age, int i, int segments) {
        if (i <= 0 || i >= segments) return 0.0;
        long step = Math.floorDiv(age, BOLT_STEP);
        long h = mix(mix(seed ^ 0x9E3779B97F4A7C15L) + step * 0xC2B2AE3D27D4EB4FL + i);
        double unit = ((h >>> 11) * 0x1.0p-53) * 2.0 - 1.0;              // -1..1
        double taper = Math.sin(Math.PI * i / segments);                  // calmer near the ends
        return unit * BOLT_JITTER * taper;
    }

    /**
     * The segments of a bolt {@code length} blocks long: {@link #BOLT_SEGMENTS} up to that many blocks, then about one a block up to
     * {@link #BOLT_SEGMENTS_MAX}, so that a 40-block charged dash jags as finely as an 8-block one rather than in 5-block strokes.
     */
    public static int boltSegments(double length) {
        return Math.max(BOLT_SEGMENTS, Math.min(BOLT_SEGMENTS_MAX, (int) Math.ceil(length)));
    }

    /** The ripple's radius, in screen heights, {@code age} ticks after the burst: growing to {@link #RIPPLE_RADIUS} at the end. */
    public static double rippleRadius(double age) {
        if (age <= 0.0) return 0.0;
        return RIPPLE_RADIUS * Math.min(1.0, age / RIPPLE_TICKS);
    }

    /** The ripple's strength (a share of the screen) {@code age} ticks after the burst: {@link #RIPPLE_AMP} falling to 0. */
    public static double rippleAmp(double age) {
        if (age < 0.0 || age >= RIPPLE_TICKS) return 0.0;
        return RIPPLE_AMP * (1.0 - age / RIPPLE_TICKS);
    }

    /** {@code n} particles at a density (1 at "All", 0.5 at "Decreased", 0 at "Minimal"), rounded. */
    public static int scaled(int n, float density) {
        if (n <= 0 || density <= 0.0F) return 0;
        return Math.round(n * Math.min(1.0F, density));
    }

    /** SplitMix64's finaliser. */
    private static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
