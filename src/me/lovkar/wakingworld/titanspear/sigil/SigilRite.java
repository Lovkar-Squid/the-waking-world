package me.lovkar.wakingworld.titanspear.sigil;

import net.minecraft.world.phys.Vec3;

/**
 * The binding ritual at the Sigil Altar (sigil plan 5.4): its length and its phases, as constants the server's commit and the client's
 * timeline both read, and the state of one running rite. It imports only vanilla classes; the sessions ({@link SigilSessions}) run it.
 *
 * <p>The length is the owner's 5 seconds and is not in the config. The sigil stays in the holder's inventory until {@link #COMMIT},
 * when the ledger write and the consuming happen in one tick; from then to {@link #TICKS} the rite is only settling.</p>
 */
public final class SigilRite {
    private SigilRite() {
    }

    /** The whole rite, in ticks. */
    public static final int TICKS = 100;
    /** The tick the server commits: the sigil is bound and taken. */
    public static final int COMMIT = TICKS - 20;
    /** Phase starts, in ticks from the Begin. */
    public static final int CALL = 0;
    public static final int RISE = 12;
    public static final int DRAW = 40;
    /** The pause after a broken rite before another may begin (plan 5.5). */
    public static final int ABORT_GAP = 40;

    /** The phases of plan 5.4: Call, Rise, Draw, the one commit tick (Bind), and the Settle after it. */
    public enum Phase {
        CALL, RISE, DRAW, BIND, SETTLE
    }

    /** The phase at tick {@code t} of a rite. */
    public static Phase phaseAt(int t) {
        if (t < RISE) return Phase.CALL;
        if (t < DRAW) return Phase.RISE;
        if (t < COMMIT) return Phase.DRAW;
        return t == COMMIT ? Phase.BIND : Phase.SETTLE;
    }

    /** One running rite: which element, where the holder stood at the Begin, and how many ticks it has run. */
    public static final class State {
        private final int element;
        private final Vec3 start;
        private int age;
        private boolean committed;

        public State(int element, Vec3 start) {
            this.element = element;
            this.start = start;
        }

        public int element() {
            return element;
        }

        public Vec3 start() {
            return start;
        }

        /** Ticks since the Begin (0 on the tick it began). */
        public int age() {
            return age;
        }

        /** True once the commit tick has passed (the sigil is bound; a break now only ends the session). */
        public boolean committed() {
            return committed;
        }

        int step() {
            return ++age;
        }

        void markCommitted() {
            committed = true;
        }
    }
}
