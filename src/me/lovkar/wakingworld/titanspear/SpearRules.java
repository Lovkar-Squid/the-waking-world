package me.lovkar.wakingworld.titanspear;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Who gets the Titan's Void Spear, as plain arithmetic with no game in it, so HeadlessCheck can try
 * every case without a server (plan 2.4 and 2.7).
 *
 * <p>The ranking is by damage, highest first; a tie goes to whoever hit first. The top player always
 * counts; anybody else counts only with at least {@code minShare} of all the players' damage. Under the
 * limited scope (a dedicated server, by default) there are only {@code cap} copies ever and one per
 * player, so the spear goes to the first counted player who has none yet - and if the top player
 * already carries one, it passes down. Under the unlimited scope (singleplayer and LAN) the top player
 * simply gets one more.</p>
 */
public final class SpearRules {
    private SpearRules() {
    }

    /** One player's part in the fight: how much they did, and when they first counted (game time). */
    public record Entry(UUID id, String name, double damage, long firstHit) {
    }

    /**
     * TOP: the top player wins. PASSED: the top player already has a copy and it passes to someone lower.
     * NOBODY: nobody here may have one (or nobody did any damage at all). ALL_CLAIMED: the cap is reached.
     */
    public enum Reason {
        TOP, PASSED, NOBODY, ALL_CLAIMED
    }

    /**
     * The decision. {@code winner} is null unless the reason is TOP or PASSED; {@code top} is null only
     * when nobody did any damage; {@code ranking} is every player with damage, best first.
     */
    public record Result(Reason reason, Entry winner, Entry top, List<Entry> ranking) {
        public boolean hasWinner() {
            return winner != null;
        }
    }

    /** Below this a share is rounding noise, not less than the minimum. */
    private static final double SHARE_EPSILON = 1e-9;

    /**
     * Whether the cap applies (plan 2.7): {@code "always"} everywhere, {@code "never"} nowhere, and
     * {@code "dedicated"} (the default, and anything unknown) only on a dedicated server - LAN and
     * singleplayer are the host's own world.
     */
    public static boolean limited(boolean dedicatedServer, String limitOn) {
        if ("always".equals(limitOn)) return true;
        if ("never".equals(limitOn)) return false;
        return dedicatedServer;
    }

    /** Players with any damage, best first; a tie goes to the earlier first hit. */
    public static List<Entry> rank(Collection<Entry> entries) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (e != null && e.damage() > 0) out.add(e);
        out.sort(Comparator.comparingDouble(Entry::damage).reversed().thenComparingLong(Entry::firstHit));
        return List.copyOf(out);
    }

    /**
     * Plan 2.4, rules 1-6.
     *
     * @param hasCopy      whether a player already claimed a limited copy (only asked under the limited scope)
     * @param limited      the scope (see {@link #limited})
     * @param claimed      limited copies issued so far (the count, which never goes down)
     * @param cap          {@code spearMaxCopies}
     * @param passDown     {@code spearPassDown}: a top player who has one passes it to the next counted player
     * @param minShare     {@code spearMinShare}: the share of all players' damage a player below the top needs
     */
    public static Result pick(Collection<Entry> entries, Predicate<UUID> hasCopy, boolean limited, int claimed, int cap,
                              boolean passDown, double minShare) {
        List<Entry> ranking = rank(entries);
        if (ranking.isEmpty()) return new Result(Reason.NOBODY, null, null, ranking);
        Entry top = ranking.get(0);
        if (!limited) return new Result(Reason.TOP, top, top, ranking);
        if (claimed >= cap) return new Result(Reason.ALL_CLAIMED, null, top, ranking);
        double total = 0;
        for (Entry e : ranking) total += e.damage();
        for (int i = 0; i < ranking.size(); i++) {
            if (i > 0 && !passDown) break;
            Entry e = ranking.get(i);
            boolean counts = i == 0 || e.damage() / total + SHARE_EPSILON >= minShare;
            if (!counts) continue;
            if (hasCopy.test(e.id())) continue;
            return new Result(i == 0 ? Reason.TOP : Reason.PASSED, e, top, ranking);
        }
        return new Result(Reason.NOBODY, null, top, ranking);
    }

    private static final int[] VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] SYMBOLS = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    /** A copy's number in Roman numerals, 1-3999 (I, II, ... IV ...); anything outside that range in plain digits. */
    public static String roman(int n) {
        if (n < 1 || n > 3999) return Integer.toString(n);
        StringBuilder sb = new StringBuilder();
        int left = n;
        for (int i = 0; i < VALUES.length; i++) {
            while (left >= VALUES[i]) {
                sb.append(SYMBOLS[i]);
                left -= VALUES[i];
            }
        }
        return sb.toString();
    }
}
