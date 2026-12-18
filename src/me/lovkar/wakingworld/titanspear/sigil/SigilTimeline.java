package me.lovkar.wakingworld.titanspear.sigil;

/**
 * The numbers of the binding ritual's client timeline (sigil plan 5.4) that need no client, so HeadlessCheck can pin them to the server's own
 * phase starts ({@link SigilRite}): how high the ghost spear stands over the altar at a tick of the rite, and how far it has turned. The
 * client ({@code client/spear/SigilRiteFx}) reads these and nothing else for the ghost, so the Rise starts and ends where the server's phases
 * do and the Settle lowers it between the commit and the end.
 */
public final class SigilTimeline {
    private SigilTimeline() {
    }

    /** The ghost's height over the cradle at the top of the Rise, in blocks, and the turn it makes each tick, in degrees. */
    public static final float GHOST_LIFT = 1.8F;
    public static final float GHOST_SPIN = 4.0F;
    /** Ticks before the end of the rite at which the ghost is back on the cradle: it lowers from the commit to here. */
    public static final int LANDED_BEFORE_END = 2;

    private static float smooth(float x) {
        float c = Math.max(0.0F, Math.min(1.0F, x));
        return c * c * (3.0F - 2.0F * c);
    }

    /** The ghost's height at tick {@code t} of the rite: on the cradle through the Call, up over the Rise, held through the Draw, lowered from the commit. */
    public static float lift(float t) {
        float up = smooth((t - SigilRite.RISE) / (float) (SigilRite.DRAW - SigilRite.RISE));
        float down = smooth((t - SigilRite.COMMIT) / (float) (SigilRite.TICKS - SigilRite.COMMIT - LANDED_BEFORE_END));
        return GHOST_LIFT * up * (1.0F - down);
    }

    /** How far the ghost has turned at tick {@code t}, in degrees: it spins from the start of the Rise until the commit. */
    public static float spin(float t) {
        return GHOST_SPIN * Math.max(0.0F, Math.min(t, SigilRite.COMMIT) - SigilRite.RISE);
    }
}
