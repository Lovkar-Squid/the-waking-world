package me.lovkar.wakingworld.titanspear.sigil;

import me.lovkar.wakingworld.titanspear.TitanSpearLedger;
import net.minecraft.world.phys.Vec3;

/**
 * The binding ritual at the Sigil Altar (sigil plan 5.4): its length and its phases, as constants the server's commit and the client's
 * timeline both read, and the state of one running rite. It imports only vanilla classes and the ledger's relic bits (compile-time
 * constants); the sessions ({@link SigilSessions}) run it. Round 3 binds the two relics with the same rite (plan 3.7).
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

    /**
     * What a rite can bind, as one index (round 3 plan 3.7): 0 to 5 the six elements in {@code Rites.LANDS} order, 6 the Void Sigil and
     * 7 the Heart of the End, the same numbers the ledger's sigil log keeps.
     */
    public static final int OFFERINGS = 8;
    /** The first relic offering: 6 the Void Sigil, 7 the Heart of the End. */
    public static final int FIRST_RELIC = 6;

    /** The ledger's relic bit of an offering: {@code RELIC_VOID} for 6, {@code RELIC_HEART} for 7, 0 for an element or anything else. */
    public static int relicBit(int offering) {
        return offering == FIRST_RELIC ? TitanSpearLedger.RELIC_VOID : offering == FIRST_RELIC + 1 ? TitanSpearLedger.RELIC_HEART : 0;
    }

    /** One running rite: what it binds (an element or a relic), where the holder stood at the Begin, and how many ticks it has run. */
    public static final class State {
        private final int offering;
        private final Vec3 start;
        private int age;
        private boolean committed;

        public State(int offering, Vec3 start) {
            this.offering = offering;
            this.start = start;
        }

        /** What it binds: 0 to 5 an element, 6 the Void Sigil, 7 the Heart of the End ({@link #OFFERINGS}). */
        public int offering() {
            return offering;
        }

        /** True for a relic's rite (the Void Sigil or the Heart), false for an element's. */
        public boolean isRelic() {
            return offering >= FIRST_RELIC;
        }

        /** The ledger's relic bit this rite binds; 0 for an element's rite. */
        public int relicBit() {
            return SigilRite.relicBit(offering);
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
