package me.lovkar.wakingworld.titanspear;

/**
 * The geometry and the timing of the ability wheel (plan 2 section 3), pure so that HeadlessCheck can test it without a game:
 * which slice a point of the screen is in, where a slice starts and ends, the next and the previous unlocked ability, the
 * tap-or-hold rule of the key and a pick on its way to the server ({@link PendingPick}). It imports nothing from the client;
 * the screen only draws what this says.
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
     * Whether the wheel key's press is taken as a tap by a use that begins now (round 3, R3c's "V and right-click pressed together"): a tap is
     * normally taken on the key's release, which comes after a click made with it, so the use would fire the old ability. A press seen in the
     * use's own tick and not yet handled ({@code clicked}), or one still down that has counted towards a hold but not reached it ({@code down},
     * {@code held} ticks), is the tap now, and the use fires the next ability. A press that was swallowed (it opened the wheel, or it went down
     * while a charge ran) never is, nor one that went down while a screen was open (it has not counted yet). A press once the charge runs is
     * the charge's cancel (plan 3.4), not this.
     */
    public static boolean tapAtUse(boolean clicked, boolean down, int held, boolean swallow) {
        if (swallow) return false;
        return clicked || (down && held > 0 && isTap(held));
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

    /**
     * The ability a use fires (round 3 plan 3.3): the pending pick - what the wheel, the hotbar and a tap show, even when the server has not
     * yet taken it (it drops a second {@code SetSpearAbility} inside {@code SET_GAP}) - and else the stack's selection. So "Slam, V, V, click"
     * fires the second pick on both sides: the client sends it in its use intent.
     */
    public static Ability useAbility(Ability pending, Ability selected) {
        return pending != null ? pending : selected;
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

    /**
     * A pick on its way to the server, pure so that HeadlessCheck can run it (the client keeps one). The server takes one
     * {@code SetSpearAbility} per {@code TitanSpears.SET_GAP} ticks and drops a faster one without a word, so the ability asked
     * for is kept as <i>wanted</i> (what the wheel, the hotbar and the next tap show), sent at once or as soon as
     * {@link #SEND_GAP} allows, sent again while the stack still says otherwise, and let go when the stack's component agrees,
     * the spear leaves the hand or {@link #LIFE} ticks pass. Times are the client's own tick count.
     *
     * <p>A pick back to the ability the stack still shows while another pick is on its way (a quick double tap, Rift to Dash and
     * back to Rift) is not taken as done: that Rift is from before the Dash, which is about to land. Such a pick is sent like any
     * other, and the stack answers it only once it has shown something else first.</p>
     */
    public static final class PendingPick {
        /** Ticks between two sends: the server's gap (4) with room for a slow tick. */
        public static final int SEND_GAP = 6;
        /** Ticks after which a pick the stack still does not show is sent again, and how many sends in all. */
        public static final int RESEND_AFTER = 10, MAX_SENDS = 3;
        /** Ticks after which a pick the stack never showed is dropped, and the stack's own component shows again. */
        public static final int LIFE = 60;

        private Ability wanted;
        private int since, lastSent = -1000, sends;
        /** The stack already showed the wanted ability when it was asked for, from before an earlier pick: no answer yet. */
        private boolean stale;

        /** The ability asked for and not yet on the stack, or null. */
        public Ability wanted() {
            return wanted;
        }

        public void clear() {
            wanted = null;
        }

        /** Asks for {@code ability} at tick {@code now}; {@code onStack} is the stack's own component. True when it is to go out now. */
        public boolean pick(Ability ability, Ability onStack, int now) {
            wanted = ability;
            since = now;
            sends = 0;
            stale = ability == onStack;
            if (now - lastSent < SEND_GAP) return false;
            sent(now);
            return true;
        }

        /** One tick: the ability to send now, or null. {@code spear} says a working spear is still in the main hand. */
        public Ability follow(Ability onStack, boolean spear, int now) {
            if (wanted == null) return null;
            if (!spear || (onStack == wanted && !stale) || now - since > LIFE) {
                wanted = null;
                return null;
            }
            if (onStack != wanted) stale = false;
            if (now - lastSent >= SEND_GAP && (sends == 0 || (sends < MAX_SENDS && now - lastSent >= RESEND_AFTER))) return sent(now);
            return null;
        }

        private Ability sent(int now) {
            lastSent = now;
            sends++;
            return wanted;
        }
    }

    /**
     * The reach of an ability in blocks from the minimum charge to full charge, {@code {low, high}} (round 3 plan 3.1), for the wheel's
     * "Reach 8-40 blocks" line; null for the Slam, which does not reach. The highs are the config's ({@code spearDashRangeFull} and the others).
     */
    public static int[] reach(Ability a, double dashFull, double chainFull, double volleyFull, double riftFull) {
        return switch (a) {
            case RIFT -> new int[] {(int) Math.round(SpearMotion.RIFT_LAND_BASE), (int) Math.round(riftFull)};
            case DASH -> new int[] {(int) Math.round(SpearMotion.DASH_RANGE), (int) Math.round(dashFull)};
            case VOLLEY -> new int[] {(int) Math.round(SpearMotion.VOLLEY_RANGE), (int) Math.round(volleyFull)};
            case CHAIN -> new int[] {(int) Math.round(SpearMotion.CHAIN_RANGE), (int) Math.round(chainFull)};
            case SLAM -> null;
        };
    }

    /** The target chip (the Shard Volley's setting): its height, its padding either side of the text, and the gap from the ring's edge to its bottom. */
    public static final int CHIP_HEIGHT = 12, CHIP_PAD = 6, CHIP_GAP = 14;

    /**
     * Where the target chip goes on a {@code width} x {@code height} screen: {@code {x, y, w, h}} in GUI pixels, centred above the ring (a
     * hovered slice moves out 6 and the rim takes 2, so it stays clear of both) for text {@code textWidth} wide. The caller passes the widest
     * of the four labels, not the shown one, so the chip keeps its size and place whichever mode is set (a quick second click lands on it). On a
     * screen too short to have the room above, it keeps to the top margin, over the ring's edge rather than off the screen.
     */
    public static int[] chip(int width, int height, int textWidth) {
        int w = textWidth + 2 * CHIP_PAD;
        int bottom = height / 2 - (int) Math.ceil(RING_OUTER) - CHIP_GAP;
        int top = Math.max(FOOTER_MARGIN, bottom - CHIP_HEIGHT);
        return new int[] {width / 2 - w / 2, top, w, CHIP_HEIGHT};
    }

    /** Whether a point is on a chip from {@link #chip}. */
    public static boolean chipHit(int[] chip, double x, double y) {
        return x >= chip[0] && x < chip[0] + chip[2] && y >= chip[1] && y < chip[1] + chip[3];
    }

    /** The wheel's extra lines (reach, volleys, relics), in GUI pixels: from one line's top to the next, and the height a line takes. */
    public static final int FOOTER_LINE = 10, FOOTER_TEXT = 8;
    /** From the ring's outer edge to the lines (the rim's 2 and a hovered slice's 6 are inside it), and the lines' margin to the screen's edge. */
    public static final int FOOTER_GAP = 14, FOOTER_MARGIN = 4;
    /** The bottom of the screen the HUD takes (the hotbar, the experience bar and the hearts): lines under the ring stay above it. */
    public static final int FOOTER_HUD = 40;
    /** The widest a line is drawn; a longer one is shrunk. A column beside the ring narrower than {@code FOOTER_SIDE_MIN} is not used. */
    public static final int FOOTER_WIDTH = 190, FOOTER_SIDE_MIN = 60;

    /**
     * Where the wheel's {@code lines} extra lines go on a {@code width} x {@code height} screen (GUI pixels): {@code {x, y, maxWidth}}, x the
     * centre of every line, y the top of the first, the lines {@link #FOOTER_LINE} apart. Under the ring when they all end above the HUD;
     * else in the free column right of the ring, centred on the ring's middle height (the usual case: a 1920 x 1080 window at the automatic GUI
     * scale is 480 x 270, with no room under the ring); on a screen too narrow for that column, as low under the ring as the screen's bottom
     * edge lets them. Every line is on the screen in all three.
     */
    public static int[] footer(int width, int height, int lines) {
        int cx = width / 2, cy = height / 2, ring = (int) Math.ceil(RING_OUTER);
        int block = lines <= 0 ? 0 : (lines - 1) * FOOTER_LINE + FOOTER_TEXT;
        int below = cy + ring + FOOTER_GAP;
        if (below + block <= height - FOOTER_HUD) return new int[] {cx, below, FOOTER_WIDTH};
        int left = cx + ring + FOOTER_GAP, right = width - FOOTER_MARGIN;
        if (right - left >= FOOTER_SIDE_MIN) {
            int y = Math.max(FOOTER_MARGIN, Math.min(height - FOOTER_MARGIN - block, cy - block / 2));
            return new int[] {(left + right) / 2, y, Math.min(FOOTER_WIDTH, right - left)};
        }
        return new int[] {cx, Math.max(FOOTER_MARGIN, Math.min(below, height - FOOTER_MARGIN - block)), Math.min(FOOTER_WIDTH, width - 2 * FOOTER_MARGIN)};
    }
}
