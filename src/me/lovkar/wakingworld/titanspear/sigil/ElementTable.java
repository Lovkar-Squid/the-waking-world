package me.lovkar.wakingworld.titanspear.sigil;

/**
 * The element x ability table of sigil plan 3 and the rider rules of plan 2, as plain arithmetic with no game in it so HeadlessCheck can
 * try them. {@code h} is the base damage of a hit. Nothing here reads the config: {@code ElementHooks} multiplies by the config
 * (power, PvP control, Strain scale) where it uses these numbers. The numbers are first-pass targets, not playtested.
 */
public final class ElementTable {
    private ElementTable() {
    }

    /** Where in an ability an element is applied: the places the abilities hurt. */
    public enum Site {
        RIFT_HIT(0), RIFT_BURST(0), DASH_PATH(1), DASH_SNAP(1), VOLLEY(2), CHAIN(3), SLAM(4);

        private final int ability;

        Site(int ability) {
            this.ability = ability;
        }

        /** The ability index (0-4) whose site this is. */
        public int ability() {
            return ability;
        }
    }

    // ---- the caps -------------------------------------------------------------------------------------------

    /** One element adds at most this share of the base damage a target took from the cast. */
    public static final float CAP_ELEMENT = 0.40F;
    /** Both elements together add at most this share. */
    public static final float CAP_PAIR = 0.60F;
    /** Stone: this share of each hit ignores armour. */
    public static final float STONE_SHARE = 0.30F;
    /** Shatter: this share of the hit's base, on a target frozen by an earlier cast. */
    public static final float SHATTER_SHARE = 0.30F;
    /** A Cracked target takes this much more from the holder's spear hits (outside the caps); a player 1.08. */
    public static final float CRACK = 1.12F;
    public static final float CRACK_PLAYER = 1.08F;
    /** A splash is worth at most this share of the hit that splashed. */
    public static final float SPLASH_CAP = 0.40F;
    /** Chill: at most this many stacks per target per cast, one more on a Soaked target. */
    public static final int CHILL_PER_CAST = 2;
    /** Chill stacks that freeze. */
    public static final int FREEZE_AT = 3;
    /** A bosses' Strain on the Titan is halved, and lands once per this many ticks. */
    public static final float TITAN_STRAIN = 0.5F;
    public static final int TITAN_GAP = 20;
    /** The Titan takes at most this much Grove healing, a boss 2. */
    public static final float GROVE_BOSS_CAP = 2.0F;
    public static final float GROVE_TITAN_CAP = 1.0F;
    /** Sea's Slam band takes this share of the edge hit. */
    public static final float SLAM_BAND_SHARE = 0.40F;
    /** Statuses: Soaked, Chill (each stack), the freeze, in ticks. */
    public static final int SOAKED_TICKS = 100;
    public static final int CHILL_TICKS = 100;
    public static final int FREEZE_TICKS = 30;
    /** Players: the freeze is shorter, Dusted is Blindness for this long at most once per {@link #BLIND_GAP} ticks. */
    public static final int PVP_FREEZE_TICKS = 15;
    public static final int PVP_ROOT_CAP_TICKS = 20;
    public static final int BLIND_TICKS = 10;
    public static final int BLIND_GAP = 160;
    /** Speed I for the holder when Sand dusted anyone. */
    public static final int SAND_SPEED_TICKS = 60;
    /** Cracked on a player is 8 %; Chill on a player 10 % a stack instead of 15. */
    public static final double CHILL_SLOW = 0.15;
    public static final double CHILL_SLOW_PLAYER = 0.10;
    /** A root or freeze on a player is Slowness-IV-like: this speed modifier instead of -100 %. */
    public static final double PVP_HOLD_SLOW = -0.60;

    // ---- the table ------------------------------------------------------------------------------------------

    /** Seconds Cracked lasts, by ability: Rift 5, Dash 3, Volley 4, Chain 5, Slam 6. */
    public static double crackedSeconds(int ability) {
        return switch (ability) {
            case 0, 3 -> 5.0;
            case 1 -> 3.0;
            case 2 -> 4.0;
            default -> 6.0;
        };
    }

    /** Seconds Earth roots a target at this site; {@code dist} is the box distance (Slam: 2.5 within 3 blocks, else 1.5). */
    public static double rootSeconds(Site site, double dist) {
        return switch (site) {
            case RIFT_HIT, RIFT_BURST -> 2.0;
            case DASH_PATH -> 1.0;
            case DASH_SNAP, CHAIN -> 1.5;
            case VOLLEY -> 0.5;
            case SLAM -> dist <= 3.0 ? 2.5 : 1.5;
        };
    }

    /** A Volley's root is at most this many seconds per target per cast. */
    public static final double VOLLEY_ROOT_MAX = 1.0;

    /** Seconds Sand dusts a target at this site. */
    public static double dustSeconds(Site site) {
        return switch (site) {
            case RIFT_HIT, RIFT_BURST, CHAIN -> 4.0;
            case DASH_PATH, DASH_SNAP -> 3.0;
            case VOLLEY -> 2.0;
            case SLAM -> 5.0;
        };
    }

    /** Chill stacks Ice gives at this site (the cast's cap of {@link #CHILL_PER_CAST} still applies). */
    public static int chillStacks(Site site, double dist) {
        return switch (site) {
            case CHAIN -> 2;
            case SLAM -> dist <= 3.0 ? 2 : 1;
            default -> 1;
        };
    }

    /** The share of the source hit a Sea splash is worth at this site (0: none). */
    public static float splashShare(Site site) {
        return switch (site) {
            case RIFT_HIT, DASH_PATH, CHAIN -> 0.40F;
            case VOLLEY -> 0.30F;
            default -> 0F;
        };
    }

    /** How many other targets one splash reaches. */
    public static int splashTargets(Site site) {
        return switch (site) {
            case RIFT_HIT, CHAIN -> 2;
            case DASH_PATH, VOLLEY -> 1;
            default -> 0;
        };
    }

    /** The most splash hurts one cast may make (the Dash and the Volley: 2). */
    public static int splashCap(int ability) {
        return switch (ability) {
            case 0 -> 2;
            case 1, 2 -> 2;
            case 3 -> 2;
            default -> 0;
        };
    }

    /** The radius a splash looks for neighbours in, round its source (Chain: round the line). */
    public static final double SPLASH_RADIUS = 3.0;

    /**
     * What a target with no base hit takes from a Sea splash or Slam's band: {@code share} of the source hit times the element power, never
     * more than {@link #SPLASH_CAP} of that hit (plan 2, rule 4), so a power above 1 cannot lift a splash past the cap.
     */
    public static float splashAmount(float share, float sourceHit, double power) {
        return Math.min(Math.max(0F, share) * (float) Math.max(0.0, power), SPLASH_CAP) * sourceHit;
    }

    /** HP Grove heals per landed hit at this site (Rift 1 per target, Dash 1 per path mob, Volley 0.5 per shard, Chain 2, Slam 1). */
    public static float healHp(Site site) {
        return switch (site) {
            case RIFT_HIT, RIFT_BURST, DASH_PATH, SLAM -> 1.0F;
            case VOLLEY -> 0.5F;
            case CHAIN -> 2.0F;
            case DASH_SNAP -> 0F;
        };
    }

    /** The most HP one cast heals: Rift 3, Dash 3, Volley 2, Chain 2, Slam 4. */
    public static float healCap(int ability) {
        return switch (ability) {
            case 0, 1 -> 3.0F;
            case 2, 3 -> 2.0F;
            default -> 4.0F;
        };
    }

    /** Ticks of Regeneration I Grove gives allies after a Rift (3 s) or a Slam (4 s); 0 for the others. */
    public static int regenTicks(int ability) {
        return ability == 0 ? 60 : ability == 4 ? 80 : 0;
    }

    /** What Strain adds, as a share of the base hit, by element: Stone 30, Ice, Earth and Sea 20, Sand 10, Grove 0 percent. */
    public static float strainShare(int element) {
        return switch (element) {
            case 0 -> 0.30F;
            case 1, 3, 4 -> 0.20F;
            case 2 -> 0.10F;
            default -> 0F;
        };
    }

    /** The cooldown of an ability with these elements: the base, plus {@code dualSeconds} when it carries two. */
    public static int dualCooldownTicks(int mask, int baseTicks, int dualSeconds) {
        return Integer.bitCount(mask) >= 2 ? baseTicks + Math.max(0, dualSeconds) * 20 : baseTicks;
    }

    // ---- statuses on players (soft) ---------------------------------------------------------------------------

    /** Ticks a root lasts on a player: the seconds scaled by the PvP control scale, at most 1.0 s. */
    public static int pvpRootTicks(double seconds, double controlScale) {
        return (int) Math.max(0, Math.min(PVP_ROOT_CAP_TICKS, Math.round(seconds * controlScale * 20.0)));
    }

    /** The tick a target stops ignoring holds again: the end of the hold plus the immunity. */
    public static long holdImmuneUntil(long holdEnd, int immunityTicks) {
        return holdEnd + Math.max(0, immunityTicks);
    }

    // ---- the rider arithmetic ---------------------------------------------------------------------------------

    /** The damage of one hit once riders are folded in, before Cracked: the pieces and the total, as {@link Tally#plan} made them. */
    public static final class Fold {
        /** The hit's base damage. */
        public float base;
        /** What each element adds, by element. */
        public final float[] rider = new float[Element.COUNT];
        /** The part of the riders that ignores armour (Stone's share). */
        public float pierce;
        /** A Shatter is part of the fold: the freeze it breaks must be consumed. */
        public boolean shatter;
        /** Cracked's factor (1 when the target is not Cracked). */
        public float crack = 1F;
        /** The Titan's Strain is part of the fold: it may not land again for {@link #TITAN_GAP} ticks once the hit lands. */
        public boolean titanStrain;

        /** Base plus every rider, before Cracked. */
        public float sum() {
            float s = base;
            for (float r : rider) s += r;
            return s;
        }

        /** The damage the hit asks for: {@link #sum} times the Cracked factor. */
        public float total() {
            return sum() * crack;
        }
    }

    /** What one target has taken from one cast: the book the caps are kept in. Commit happens only after a landed hit. */
    public static final class Tally {
        /** The base damage this target took from the cast so far. */
        public float h;
        public final float[] paid = new float[Element.COUNT];
        public float pairPaid;
        public int chill;
        public boolean frozeHere;
        public boolean hit;
        public boolean splashed;
        public boolean healed;
        public int landed;
        public double rootSeconds;

        /** A plan for one hit: the room each element has once this hit's base is counted in H. */
        public Plan plan(float base) {
            return new Plan(this, base);
        }

        /** Books a landed hit: its base into H, what each element paid, and the hit itself. */
        public void commit(Fold fold) {
            h += fold.base;
            for (int e = 0; e < Element.COUNT; e++) {
                paid[e] += fold.rider[e];
                pairPaid += fold.rider[e];
            }
            hit = true;
            landed++;
        }

        /** How many chill stacks a cast may still give this target (it holds {@code CHILL_PER_CAST}, one more when Soaked). */
        public int chillRoom(boolean soaked) {
            return Math.max(0, CHILL_PER_CAST + (soaked ? 1 : 0) - chill);
        }

        /** Books up to {@code want} chill stacks; returns how many were given. */
        public int giveChill(int want, boolean soaked) {
            int give = Math.max(0, Math.min(want, chillRoom(soaked)));
            chill += give;
            return give;
        }
    }

    /** One hit's draft against a {@link Tally}: asks for riders and gets what the caps leave. Nothing is booked until the hit lands. */
    public static final class Plan {
        private final float eRoomBase;
        private final float[] paid;
        private float pair;
        private final float hAfter;

        private Plan(Tally t, float base) {
            this.hAfter = t.h + base;
            this.paid = t.paid.clone();
            this.pair = t.pairPaid;
            this.eRoomBase = hAfter;
        }

        /** Grants up to {@code want} to element {@code el}: at most 40 % of H for it, 60 % of H for all the elements together. */
        public float give(int el, float want) {
            if (!(want > 0F)) return 0F;
            float element = CAP_ELEMENT * eRoomBase - paid[el];
            float both = CAP_PAIR * eRoomBase - pair;
            float granted = Math.max(0F, Math.min(want, Math.min(element, both)));
            paid[el] += granted;
            pair += granted;
            return granted;
        }
    }
}
