package me.lovkar.wakingworld.titanspear;

/**
 * The geometry and the timing of the ability wheel (plan 2 section 3), pure so that HeadlessCheck can test it without a game:
 * which slice a point of the screen is in, where a slice starts and ends, the next and the previous unlocked ability, and the
 * tap-or-hold rule of the key. It imports nothing from the client; the screen only draws what this says.
 *
 * <p>Five slices of 72 degrees, slice 0 (the Rift Throw) centred on the top, the rest clockwise in table order. Angles are
 * degrees clockwise from straight up; a point is its offset from the wheel's centre in GUI pixels, y growing downwards as on
 * the screen.</p>
 */
public final class WheelMath {
    private WheelMath() {
    }

    /** One slice per ability. */
    public static final int SLICES = Ability.COUNT;
    /** The width of a slice, in degrees. */
    public static final double SLICE_DEGREES = 360.0 / SLICES;
    /** The empty strip between two drawn slices, in degrees (it is split evenly between the two). */
    public static final double GAP_DEGREES = 3.0;
    /** Inside this many GUI pixels from the centre nothing is hovered, so releasing there keeps the current ability. */
    public static final double DEAD_ZONE = 14.0;
    /** Inner and outer radius of the ring, in GUI pixels. */
    public static final double RING_INNER = 38.9;
    public static final double RING_OUTER = 96.0;
    /** A press of fewer ticks than this is a tap (it cycles); a key held this long opens the wheel. */
    public static final int HOLD_TICKS = 5;
    /** The wheel fades and grows in over this many ticks. */
    public static final int OPEN_TICKS = 4;
    /** The runes of the rim turn this many degrees a tick. */
    public static final double RUNE_DEGREES_PER_TICK = 0.6;

    /** The angle of an offset from the centre, in degrees clockwise from the top, 0 (inclusive) to 360 (exclusive). */
    public static double angle(double dx, double dy) {
        double a = Math.toDegrees(Math.atan2(dx, -dy));
        return a < 0 ? a + 360.0 : a;
    }

    /** The slice under an offset from the centre, or -1 inside {@link #DEAD_ZONE}. */
    public static int sliceAt(double dx, double dy) {
        return sliceAt(dx, dy, DEAD_ZONE);
    }

    /** The slice under an offset from the centre, or -1 closer to the centre than {@code deadZone}. */
    public static int sliceAt(double dx, double dy, double deadZone) {
        if (Math.hypot(dx, dy) < deadZone) return -1;
        return (int) Math.floor((angle(dx, dy) + SLICE_DEGREES / 2.0) / SLICE_DEGREES) % SLICES;
    }

    /** The angle of a slice's middle, in degrees clockwise from the top. */
    public static double centre(int slice) {
        return slice * SLICE_DEGREES;
    }

    /** Where a slice's drawn arc starts (the counter-clockwise edge), the gap already taken off; may be below 0 for slice 0. */
    public static double start(int slice) {
        return centre(slice) - SLICE_DEGREES / 2.0 + GAP_DEGREES / 2.0;
    }

    /** Where a slice's drawn arc ends (the clockwise edge), the gap already taken off. */
    public static double end(int slice) {
        return centre(slice) + SLICE_DEGREES / 2.0 - GAP_DEGREES / 2.0;
    }

    /** The offset from the centre of the point at an angle and a radius (the inverse of {@link #angle}): {x, y} in GUI pixels. */
    public static double[] point(double degrees, double radius) {
        double r = Math.toRadians(degrees);
        return new double[] {Math.sin(r) * radius, -Math.cos(r) * radius};
    }

    /** True for a press that ended before the wheel opened: it cycles to the next ability. A press that never counted (0 ticks) is a tap too. */
    public static boolean isTap(int ticksHeld) {
        return ticksHeld < HOLD_TICKS;
    }

    /**
     * The next ({@code direction} above 0) or the previous (below 0) unlocked ability after {@code from} in wheel order,
     * wrapping round; {@code from} itself when it is the only one unlocked, or none is.
     */
    public static Ability cycle(int unlockedMask, Ability from, int direction) {
        if (direction >= 0) return Ability.next(unlockedMask, from);
        for (int i = 1; i <= Ability.COUNT; i++) {
            Ability a = Ability.values()[Math.floorMod(from.ordinal() - i, Ability.COUNT)];
            if (Ability.has(unlockedMask, a)) return a;
        }
        return from;
    }

    /** The share of a cooldown still to run, 0-1, for the clock-wipe on a slice and on the hotbar. A total below the remainder counts as the remainder. */
    public static double wipe(long remaining, long total) {
        if (remaining <= 0) return 0.0;
        return Math.min(1.0, (double) remaining / Math.max(1L, Math.max(remaining, total)));
    }

    /** How far the wheel has opened, 0-1, after {@code ticks} (a fraction counts) since it opened. */
    public static double openProgress(double ticks) {
        return Math.max(0.0, Math.min(1.0, ticks / OPEN_TICKS));
    }

    /** The wheel's scale while it opens: 0.85 growing to 1, easing out. */
    public static double openScale(double progress) {
        double u = 1.0 - Math.max(0.0, Math.min(1.0, progress));
        return 0.85 + 0.15 * (1.0 - u * u * u);
    }
}
